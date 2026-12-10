package me.magnum.melonds.ui.romlist.boxart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.magnum.melonds.common.network.SharedOkHttpClient
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.sgw.SgwInstalledMetaStore
import me.magnum.melonds.sgw.SgwPlatform
import me.magnum.melonds.sgw.SgwSmartDns
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BoxArtRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sgwInstalledMetaStore: SgwInstalledMetaStore,
) {
    companion object {
        private const val TAG = "BoxArtRepository"
        private const val REPO_DS = "Nintendo_-_Nintendo_DS"
        private const val REPO_DSI = "Nintendo_-_Nintendo_DSi"
        private const val REPO_DSIWARE = "Nintendo_-_Nintendo_DSiWare"
        private const val LIBRETRO_NAME_DS = "Nintendo%20-%20Nintendo%20DS"
        private const val LIBRETRO_NAME_DSI = "Nintendo%20-%20Nintendo%20DSi"
        private const val LIBRETRO_NAME_DSIWARE = "Nintendo%20-%20Nintendo%20DSiWare"
        private const val FOLDER_BOXARTS = "Named_Boxarts"
        private const val FOLDER_TITLES = "Named_Titles"
        private const val FOLDER_SNAPS = "Named_Snaps"
        private val LIBRETRO_FOLDERS = listOf(FOLDER_BOXARTS, FOLDER_TITLES, FOLDER_SNAPS)
        private const val BASE_URL_DS = "https://cdn.jsdelivr.net/gh/libretro-thumbnails/$REPO_DS@master/$FOLDER_BOXARTS/"
        private const val BASE_URL_DSI = "https://cdn.jsdelivr.net/gh/libretro-thumbnails/$REPO_DSI@master/$FOLDER_BOXARTS/"
        private const val TREE_API_DS = "https://api.github.com/repos/libretro-thumbnails/$REPO_DS/git/trees/master?recursive=1"
        private const val TREE_API_DSI = "https://api.github.com/repos/libretro-thumbnails/$REPO_DSI/git/trees/master?recursive=1"
        private const val JSDELIVR_TREE_API_DS = "https://data.jsdelivr.com/v1/package/gh/libretro-thumbnails/$REPO_DS@master/flat"
        private const val JSDELIVR_TREE_API_DSI = "https://data.jsdelivr.com/v1/package/gh/libretro-thumbnails/$REPO_DSI@master/flat"
        private const val INDEX_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
        private const val NO_MATCH = "-"
        private const val INDEX_RETRY_BACKOFF_MS = 10L * 60 * 1000
        private val CODE4_IN_LONG_REGEX = Regex("""(?:NTR|TWL|USG)-([A-Z0-9]{4})(?:-|$)""", RegexOption.IGNORE_CASE)
        private val CODE4_PLAIN_REGEX = Regex("""^[A-Z0-9]{4}$""", RegexOption.IGNORE_CASE)
        private val LIBRETRO_FORBIDDEN_CHARS_REGEX = Regex("""[&*/:?<>|]""")
        private const val MAX_FAILED_COVER_URLS = 2000
        private const val FAILED_URL_TTL_MS = 90L * 1000

        private fun folderRankFor(folder: String): Int = when (folder) {
            FOLDER_BOXARTS -> 0
            FOLDER_TITLES -> 1
            FOLDER_SNAPS -> 2
            else -> 3
        }

        fun sanitizeLibretroFileName(rawTitle: String): String {
            return LIBRETRO_FORBIDDEN_CHARS_REGEX.replace(rawTitle, "_").trim()
        }

        fun mapPlatformToLibretroRepo(platformName: String): String {
            val norm = platformName.trim().lowercase()
            return when {
                norm == "nintendo dsiware" || norm == "dsiware" -> REPO_DSI
                norm == "nintendo dsi" || norm == "dsi" -> REPO_DSI
                else -> REPO_DS
            }
        }

        private fun libretroNamesForPlatform(isDsi: Boolean, isDsiWare: Boolean = false): List<Pair<String, String>> {
            return when {
                isDsiWare -> listOf(
                    REPO_DSI to LIBRETRO_NAME_DSI,
                    REPO_DSI to LIBRETRO_NAME_DSIWARE,
                )
                isDsi -> listOf(REPO_DSI to LIBRETRO_NAME_DSI)
                else -> listOf(REPO_DS to LIBRETRO_NAME_DS)
            }
        }

        private fun buildLibretroCdnUrls(
            isDsi: Boolean,
            folder: String,
            encodedFileName: String,
        ): List<String> {
            val repo = if (isDsi) REPO_DSI else REPO_DS
            val libretroName = if (isDsi) LIBRETRO_NAME_DSI else LIBRETRO_NAME_DS
            return listOf(
                "https://raw.githubusercontent.com/libretro-thumbnails/$repo/master/$folder/$encodedFileName",
                "https://thumbnails.libretro.com/$libretroName/$folder/$encodedFileName",
                "https://cdn.jsdelivr.net/gh/libretro-thumbnails/$repo@master/$folder/$encodedFileName",
                "https://fastly.jsdelivr.net/gh/libretro-thumbnails/$repo@master/$folder/$encodedFileName",
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Always keep index, matches, winners and failed-URL caches on fast internal storage
    // rather than scoped external FUSE storage, avoiding multi-second cold-start I/O stalls.
    private val cacheDir: File by lazy {
        File(context.filesDir, "boxart").apply { mkdirs() }
    }
    private val indexFile: File by lazy { File(cacheDir, "named_boxarts_index_v5.txt") }
    private val legacyIndexFile: File by lazy { File(cacheDir, "named_boxarts_index_v4.txt") }
    private val matchesFile: File by lazy { File(cacheDir, "matches_v3.json") }
    private val sgwWinnersFile: File by lazy { File(cacheDir, "sgw_cover_winners_v1.json") }
    private val sgwFailedFile: File by lazy { File(cacheDir, "sgw_cover_failed_v1.json") }

    private val mutex = Mutex()
    private val coverSemaphore = Semaphore(6)
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val sgwCoverCache = ConcurrentHashMap<String, List<String>>()
    private val sgwCoverWinners = ConcurrentHashMap<String, String>()
    private val failedCoverUrls = ConcurrentHashMap<String, Long>()
    private val explicitSgwCoverUrls = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val sgwCachesReady = CompletableDeferred<Unit>()
    private val sgwWinnersLoaded = AtomicBoolean(false)
    private val sgwWinnersPersistQueued = AtomicBoolean(false)
    private val sgwWinnersDirty = AtomicBoolean(false)
    private val sgwFailedPersistQueued = AtomicBoolean(false)
    private val sgwFailedDirty = AtomicBoolean(false)
    private val indexLock = Any()
    @Volatile private var indexEntries: List<IndexEntry>? = null
    private val exactIndexMap = HashMap<String, IndexEntry>()
    private val exactIndexMultiMap = HashMap<String, List<IndexEntry>>()
    private val indexDownloadInFlight = AtomicBoolean(false)
    @Volatile private var lastIndexDownloadFailure = 0L
    private var isMatchesLoaded = false
    @Volatile private var isDirty = false
    private val dirtyVersion = AtomicLong(0L)
    private val persistQueued = AtomicBoolean(false)
    private val httpClient by lazy {
        SharedOkHttpClient.instance.newBuilder()
            .dns(SgwSmartDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val _coverUpdates = MutableSharedFlow<Pair<String, String?>>(extraBufferCapacity = 32)
    val coverUpdates: SharedFlow<Pair<String, String?>> = _coverUpdates.asSharedFlow()

    private val _indexReady = MutableStateFlow(false)
    val indexReady: StateFlow<Boolean> = _indexReady.asStateFlow()

    sealed interface BoxArtResult {
        data class Found(val url: String) : BoxArtResult
        data object NotFound : BoxArtResult
        data object IndexPending : BoxArtResult
    }

    private data class IndexEntry(
        val fullUrl: String,
        val encodedFileName: String,
        val folder: String,
        val folderRank: Int,
        val normalized: String,
        val tokens: Set<String>,
        val regionTag: String = "",
        val regionScore: Int = 0,
        val isDsi: Boolean = false,
    )

    init {
        scope.launch {
            migrateExternalCacheToInternalIfNeeded()
            loadSgwWinners()
            loadFailedUrls()
            sgwCachesReady.complete(Unit)
            loadMatches()
            loadIndex()
        }
    }

    private fun migrateExternalCacheToInternalIfNeeded() {
        runCatching {
            val externalDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/covers/boxart")
            if (!externalDir.isDirectory) return
            val filesToMigrate = listOf(
                "named_boxarts_index_v4.txt",
                "matches_v3.json",
                "sgw_cover_winners_v1.json",
            )
            for (name in filesToMigrate) {
                val dest = File(cacheDir, name)
                if (dest.isFile && dest.length() > 0L) continue
                val src = File(externalDir, name)
                if (src.isFile && src.length() > 0L) {
                    runCatching { src.copyTo(dest, overwrite = false) }
                }
            }
        }
    }

    suspend fun awaitSgwCachesReady() {
        sgwCachesReady.await()
    }

    fun getSanitizedCoverKey(rom: Rom): String {
        val base = rom.fileName.substringBeforeLast('.').ifBlank { rom.name }.ifBlank { "game" }
        return base.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }

    suspend fun migrateCover(oldRom: Rom, newUri: Uri, newFileName: String) = withContext(Dispatchers.IO) {
        runCatching {
            loadMatches()
            val oldKey = oldRom.uri.toString()
            val newKey = newUri.toString()
            val previousUrl = if (oldKey != newKey) memoryCache.remove(oldKey) else memoryCache[oldKey]
            val oldCover = getCustomCoverFile(oldRom)
            if (oldCover != null && oldCover.isFile && oldCover.length() > 0) {
                val newSanitized = newFileName.substringBeforeLast('.').ifBlank { oldRom.name }
                    .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
                val ext = oldCover.extension.ifBlank { "png" }
                val dest = File(oldCover.parentFile, "$newSanitized.$ext")
                if (dest.absolutePath != oldCover.absolutePath) {
                    oldCover.copyTo(dest, overwrite = true)
                    memoryCache[newKey] = "file://${dest.absolutePath}?t=${dest.lastModified()}"
                    _coverUpdates.emit(newKey to memoryCache[newKey])
                }
            } else if (previousUrl != null && previousUrl != NO_MATCH) {
                memoryCache[newKey] = previousUrl
                _coverUpdates.emit(newKey to previousUrl)
            }
            if (oldKey != newKey) {
                _coverUpdates.emit(oldKey to null)
            }
            schedulePersistMatches()
        }
    }

    fun getCustomCoverFile(rom: Rom): File? {
        val key = getSanitizedCoverKey(rom)
        val primaryDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/covers")
        val fallbackDir = File(context.filesDir, "custom_covers")

        val extensions = listOf("png", "jpg", "jpeg", "webp")
        for (ext in extensions) {
            val f = File(primaryDir, "$key.$ext")
            if (f.isFile && f.length() > 0) return f
        }
        for (ext in extensions) {
            val f = File(fallbackDir, "$key.$ext")
            if (f.isFile && f.length() > 0) return f
        }
        return null
    }

    fun hasCustomCover(rom: Rom): Boolean {
        return getCustomCoverFile(rom) != null
    }

    suspend fun saveCustomCover(context: Context, rom: Rom, sourceUri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext false

            val origWidth = options.outWidth
            val origHeight = options.outHeight
            if (origWidth <= 0 || origHeight <= 0) return@withContext false

            var inSampleSize = 1
            val maxDimension = 1024
            while (origWidth / inSampleSize > maxDimension * 2 || origHeight / inSampleSize > maxDimension * 2) {
                inSampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOptions)
            } ?: return@withContext false

            val scaledBitmap = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
                val ratio = minOf(maxDimension.toFloat() / bitmap.width, maxDimension.toFloat() / bitmap.height)
                val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                if (scaled != bitmap) bitmap.recycle()
                scaled
            } else {
                bitmap
            }

            val key = getSanitizedCoverKey(rom)
            val primaryDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/covers").apply { mkdirs() }
            val targetFile = if (primaryDir.exists() && primaryDir.canWrite()) {
                File(primaryDir, "$key.png")
            } else {
                val fallbackDir = File(context.filesDir, "custom_covers").apply { mkdirs() }
                File(fallbackDir, "$key.png")
            }

            FileOutputStream(targetFile).use { out ->
                scaledBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            scaledBitmap.recycle()

            loadMatches()
            val cacheBustUrl = "file://${targetFile.absolutePath}?t=${targetFile.lastModified()}"
            val romKey = rom.uri.toString()
            memoryCache[romKey] = cacheBustUrl
            schedulePersistMatches()
            _coverUpdates.emit(romKey to cacheBustUrl)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save custom cover for ${rom.name}", e)
            false
        }
    }

    suspend fun clearCustomCover(context: Context, rom: Rom): Boolean = withContext(Dispatchers.IO) {
        try {
            val key = getSanitizedCoverKey(rom)
            val primaryDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/covers")
            val fallbackDir = File(context.filesDir, "custom_covers")
            val extensions = listOf("png", "jpg", "jpeg", "webp")
            for (ext in extensions) {
                File(primaryDir, "$key.$ext").takeIf { it.exists() }?.delete()
                File(fallbackDir, "$key.$ext").takeIf { it.exists() }?.delete()
            }

            loadMatches()
            val romKey = rom.uri.toString()
            memoryCache.remove(romKey)
            schedulePersistMatches()
            val fallbackUrl = getBoxArtUrl(rom)
            _coverUpdates.emit(romKey to fallbackUrl)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to clear custom cover for ${rom.name}", e)
            false
        }
    }

    fun resolveSgwFallbackCoverUrl(rom: Rom, explicitSgwCoverUrl: String? = null): String? {
        val explicit = explicitSgwCoverUrl?.trim()?.takeIf { it.isNotBlank() }
        if (explicit != null) return explicit
        val key = rom.uri.toString()
        sgwInstalledMetaStore.findByUri(key)?.coverUrl?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        sgwInstalledMetaStore.findByFileName(rom.fileName)?.coverUrl?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        return null
    }

    suspend fun getBoxArtUrl(rom: Rom, sgwCoverUrl: String? = null): String? = when (val result = resolveBoxArt(rom, sgwCoverUrl)) {
        is BoxArtResult.Found -> result.url
        BoxArtResult.NotFound, BoxArtResult.IndexPending -> null
    }

    suspend fun resolveBoxArt(rom: Rom, sgwCoverUrl: String? = null): BoxArtResult = withContext(Dispatchers.IO) {
        val key = rom.uri.toString()
        val effectiveSgwCover = resolveSgwFallbackCoverUrl(rom, sgwCoverUrl)

        // 1. Check for local user custom cover first
        val customCover = getCustomCoverFile(rom)
        if (customCover != null && customCover.exists() && customCover.length() > 0) {
            val customUrl = "file://${customCover.absolutePath}?t=${customCover.lastModified()}"
            memoryCache[key] = customUrl
            return@withContext BoxArtResult.Found(customUrl)
        }

        // 2. Instant in-memory check without lock
        val cached = memoryCache[key]
        if (cached != null) {
            if (cached != NO_MATCH) {
                return@withContext BoxArtResult.Found(cached)
            }
            if (effectiveSgwCover != null) {
                return@withContext BoxArtResult.Found(effectiveSgwCover)
            }
            return@withContext BoxArtResult.NotFound
        }

        if (!isMatchesLoaded) {
            loadMatches()
            val stored = memoryCache[key]
            if (stored != null) {
                if (stored != NO_MATCH) {
                    return@withContext BoxArtResult.Found(stored)
                }
                if (effectiveSgwCover != null) {
                    return@withContext BoxArtResult.Found(effectiveSgwCover)
                }
                return@withContext BoxArtResult.NotFound
            }
        }

        val entries = indexEntries ?: loadIndex()
        if (entries == null) {
            return@withContext if (effectiveSgwCover != null) {
                BoxArtResult.Found(effectiveSgwCover)
            } else {
                BoxArtResult.IndexPending
            }
        }

        val fileBase = rom.fileName.substringBeforeLast('.').replace('_', ' ')
            .replace(Regex("""^\d{3,5}\s*-\s*"""), "")
        val candidates = buildList {
            rom.config.customName?.let { if (it.isNotBlank()) add(it) }
            if (fileBase.isNotBlank()) add(fileBase)
            if (rom.name.isNotBlank() && rom.name != fileBase) add(rom.name)
        }.filter { it.isNotBlank() }
        val wantDsi = rom.isDsiWareTitle || rom.isInstalledDsiWareShortcut || rom.fileName.endsWith(".dsi", ignoreCase = true)
        val preferredRegions = inferPreferredLibretroRegions(rom)

        val match = findBestMatch(candidates, entries, wantDsi = wantDsi, preferredRegions = preferredRegions)
        if (entries.size < 500) {
            return@withContext when {
                match != null -> BoxArtResult.Found(match.fullUrl)
                effectiveSgwCover != null -> BoxArtResult.Found(effectiveSgwCover)
                else -> BoxArtResult.IndexPending
            }
        }
        if (match != null) {
            memoryCache[key] = match.fullUrl
            schedulePersistMatches()
            return@withContext BoxArtResult.Found(match.fullUrl)
        }
        if (effectiveSgwCover != null) {
            return@withContext BoxArtResult.Found(effectiveSgwCover)
        }
        memoryCache[key] = NO_MATCH
        schedulePersistMatches()

        BoxArtResult.NotFound
    }

    suspend fun getAllCachedMatches(): Map<String, String> = withContext(Dispatchers.IO) {
        if (!isMatchesLoaded) {
            loadMatches()
        }
        memoryCache.filterValues { value ->
            if (value == NO_MATCH) return@filterValues false
            if (value.startsWith("file://", ignoreCase = true)) {
                val path = value.removePrefix("file://").substringBefore('?')
                File(path).let { it.isFile && it.length() > 0 }
            } else {
                true
            }
        }
    }

    private suspend fun loadMatches() {
        if (isMatchesLoaded) return
        mutex.withLock {
            if (isMatchesLoaded) return
            runCatching {
                if (matchesFile.isFile) {
                    val json = JSONObject(matchesFile.readText())
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        memoryCache[k] = json.optString(k, NO_MATCH)
                    }
                }
            }
            isMatchesLoaded = true
        }
    }

    private fun schedulePersistMatches() {
        isDirty = true
        dirtyVersion.incrementAndGet()
        if (!persistQueued.compareAndSet(false, true)) {
            return
        }
        scope.launch {
            var lastWriteSucceeded = true
            try {
                while (isDirty) {
                    delay(750L)
                    val targetVersion = dirtyVersion.get()
                    val wrote = mutex.withLock {
                        runCatching {
                            matchesFile.parentFile?.mkdirs()
                            val json = JSONObject()
                            memoryCache.forEach { (k, v) ->
                                json.put(k, v)
                            }
                            val tmpFile = File(matchesFile.parentFile, "${matchesFile.name}.tmp")
                            tmpFile.writeText(json.toString())
                            if (!tmpFile.renameTo(matchesFile)) {
                                tmpFile.copyTo(matchesFile, overwrite = true)
                                tmpFile.delete()
                            }
                        }.isSuccess
                    }
                    if (wrote) {
                        if (dirtyVersion.get() == targetVersion) {
                            isDirty = false
                        }
                    } else {
                        lastWriteSucceeded = false
                        break
                    }
                }
            } finally {
                persistQueued.set(false)
                if (lastWriteSucceeded && isDirty) {
                    schedulePersistMatches()
                }
            }
        }
    }

    private fun loadIndex(): List<IndexEntry>? {
        indexEntries?.let { return it }

        if (indexFile.isFile) {
            val raw = runCatching { indexFile.readText() }.getOrNull()
            if (raw != null) {
                val entries = parseIndex(raw)
                indexEntries = entries
                if (System.currentTimeMillis() - indexFile.lastModified() >= INDEX_MAX_AGE_MS) {
                    scheduleIndexDownload()
                }
                return entries
            }
        }

        if (legacyIndexFile.isFile) {
            val raw = runCatching { legacyIndexFile.readText() }.getOrNull()
            if (raw != null) {
                val entries = parseIndex(raw)
                indexEntries = entries
                // Upgrade v4 (Named_Boxarts only) to v5 (Boxarts + Titles + Snaps) in background.
                scheduleIndexDownload()
                return entries
            }
        }

        // First time - schedule background download without stalling callers
        scheduleIndexDownload()
        return null
    }

    /**
     * Downloads the libretro index at most once at a time, with a back-off after a failure, so a slow or
     * blocked connection is not flooded by one download per visible cover.
     */
    private fun scheduleIndexDownload() {
        val now = System.currentTimeMillis()
        if (now - lastIndexDownloadFailure < INDEX_RETRY_BACKOFF_MS) return
        if (!indexDownloadInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val content = downloadIndex()
                if (content != null) {
                    runCatching {
                        val tmpIndex = File(indexFile.parentFile, "${indexFile.name}.tmp")
                        tmpIndex.writeText(content)
                        if (!tmpIndex.renameTo(indexFile)) {
                            tmpIndex.copyTo(indexFile, overwrite = true)
                            tmpIndex.delete()
                        }
                        indexEntries = parseIndex(content)
                    }
                } else {
                    lastIndexDownloadFailure = System.currentTimeMillis()
                }
            } finally {
                indexDownloadInFlight.set(false)
            }
        }
    }

    private fun parseIndex(raw: String): List<IndexEntry> {
        val newExactMap = HashMap<String, IndexEntry>()
        val newExactMultiMap = HashMap<String, MutableList<IndexEntry>>()
        val entries = raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('\t')
                val (prefix, folder, encoded) = when {
                    parts.size >= 3 -> Triple(parts[0], parts[1].ifBlank { FOLDER_BOXARTS }, parts[2])
                    parts.size == 2 -> Triple(parts[0], FOLDER_BOXARTS, parts[1])
                    else -> Triple("DS", FOLDER_BOXARTS, line)
                }
                val isDsi = prefix == "DSI" || prefix == "DSIWARE"
                val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
                val regionScore = when {
                    decoded.contains("(USA, Europe", ignoreCase = true) -> 5
                    decoded.contains("(USA", ignoreCase = true) -> 4
                    decoded.contains("(World", ignoreCase = true) -> 3
                    decoded.contains("(Europe", ignoreCase = true) -> 2
                    decoded.contains("(Japan", ignoreCase = true) -> 1
                    else -> 0
                }
                val regionTag = when {
                    decoded.contains("(USA", ignoreCase = true) -> "USA"
                    decoded.contains("(Europe", ignoreCase = true) -> "EUROPE"
                    decoded.contains("(Japan", ignoreCase = true) -> "JAPAN"
                    decoded.contains("(World", ignoreCase = true) -> "WORLD"
                    else -> ""
                }
                val cleanName = decoded.removeSuffix(".png").substringBefore(" (").substringBefore(" [")
                val normalized = normalize(cleanName)
                if (normalized.isNotBlank()) {
                    val rank = folderRankFor(folder)
                    val primaryUrl = buildLibretroCdnUrls(isDsi, folder, encoded).first()
                    val entry = IndexEntry(
                        fullUrl = primaryUrl,
                        encodedFileName = encoded,
                        folder = folder,
                        folderRank = rank,
                        normalized = normalized,
                        tokens = normalized.split(' ').filter { it.isNotEmpty() }.toSet(),
                        regionTag = regionTag,
                        regionScore = regionScore,
                        isDsi = isDsi,
                    )
                    val prev = newExactMap[normalized]
                    if (prev == null || entry.folderRank < prev.folderRank ||
                        (entry.folderRank == prev.folderRank && entry.regionScore > prev.regionScore)
                    ) {
                        newExactMap[normalized] = entry
                    }
                    newExactMultiMap.getOrPut(normalized) { ArrayList(2) }.add(entry)
                    entry
                } else null
            }
            .toList()
        synchronized(indexLock) {
            exactIndexMap.clear()
            exactIndexMap.putAll(newExactMap)
            exactIndexMultiMap.clear()
            exactIndexMultiMap.putAll(newExactMultiMap)
            sgwCoverCache.clear()
            indexEntries = entries
            _indexReady.value = entries.size >= 500
        }
        return entries
    }

    fun ensureIndexLoaded() {
        loadSgwWinnersAsync()
        if (!_indexReady.value && indexEntries == null) {
            scope.launch {
                loadIndex()
            }
        }
    }

    fun getCachedSgwCoverWinner(entryKey: String): String? {
        if (!sgwWinnersLoaded.get()) {
            loadSgwWinnersAsync()
        }
        val winner = sgwCoverWinners[entryKey]?.takeIf { it.isNotBlank() } ?: return null
        return if (isCoverUrlFailed(winner)) null else winner
    }

    fun recordSgwCoverWinner(entryKey: String, url: String) {
        if (entryKey.isBlank() || url.isBlank()) return
        if (failedCoverUrls.remove(url) != null) {
            schedulePersistFailedUrls()
        }
        val prev = sgwCoverWinners.put(entryKey, url)
        if (prev != url) {
            sgwWinnersDirty.set(true)
            if (sgwWinnersPersistQueued.compareAndSet(false, true)) {
                scope.launch {
                    delay(1200L)
                    sgwWinnersPersistQueued.set(false)
                    if (sgwWinnersDirty.compareAndSet(true, false)) {
                        saveSgwWinners()
                    }
                }
            }
        }
    }

    fun markExplicitSgwCoverUrl(url: String?) {
        val clean = url?.trim()?.takeIf { it.isNotBlank() } ?: return
        explicitSgwCoverUrls.add(clean)
        if (failedCoverUrls.remove(clean) != null) {
            schedulePersistFailedUrls()
        }
    }

    private fun isExplicitSgwCoverUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        return explicitSgwCoverUrls.contains(clean) ||
            clean.contains("stormgamesworld.ru", ignoreCase = true)
    }

    fun recordFailedCoverUrl(url: String) {
        if (url.isBlank() || isExplicitSgwCoverUrl(url)) return
        val now = System.currentTimeMillis()
        if (failedCoverUrls.size >= MAX_FAILED_COVER_URLS) {
            // Evict expired entries first, then oldest half instead of dropping all negative caches.
            val iterator = failedCoverUrls.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.value >= FAILED_URL_TTL_MS) {
                    iterator.remove()
                }
            }
            if (failedCoverUrls.size >= MAX_FAILED_COVER_URLS) {
                val oldestKeys = failedCoverUrls.entries
                    .sortedBy { it.value }
                    .take(MAX_FAILED_COVER_URLS / 2)
                    .map { it.key }
                for (k in oldestKeys) {
                    failedCoverUrls.remove(k)
                }
            }
        }
        val prev = failedCoverUrls.put(url, now)
        if (prev == null || now - prev > 60_000L) {
            schedulePersistFailedUrls()
        }
    }

    fun isCoverUrlFailed(url: String): Boolean {
        if (url.isBlank() || isExplicitSgwCoverUrl(url)) return false
        val failedAt = failedCoverUrls[url] ?: return false
        if (System.currentTimeMillis() - failedAt >= FAILED_URL_TTL_MS) {
            failedCoverUrls.remove(url, failedAt)
            schedulePersistFailedUrls()
            return false
        }
        return true
    }

    private fun loadSgwWinnersAsync() {
        if (sgwWinnersLoaded.compareAndSet(false, true)) {
            scope.launch {
                loadSgwWinners()
            }
        }
    }

    private fun loadSgwWinners() {
        sgwWinnersLoaded.set(true)
        runCatching {
            val f = sgwWinnersFile
            if (!f.isFile || f.length() <= 2L) return
            val json = JSONObject(f.readText(Charsets.UTF_8))
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = json.optString(k, "").trim()
                if (k.isNotBlank() && v.isNotBlank()) {
                    sgwCoverWinners.putIfAbsent(k, v)
                }
            }
        }
    }

    private fun loadFailedUrls() {
        runCatching {
            val f = sgwFailedFile
            if (!f.isFile || f.length() <= 2L) return
            val now = System.currentTimeMillis()
            val json = JSONObject(f.readText(Charsets.UTF_8))
            val keys = json.keys()
            while (keys.hasNext()) {
                val url = keys.next()
                val ts = json.optLong(url, 0L)
                if (url.isNotBlank() && !isExplicitSgwCoverUrl(url) && ts > 0L && now - ts < FAILED_URL_TTL_MS) {
                    failedCoverUrls.putIfAbsent(url, ts)
                }
            }
        }
    }

    private fun schedulePersistFailedUrls() {
        sgwFailedDirty.set(true)
        if (sgwFailedPersistQueued.compareAndSet(false, true)) {
            scope.launch {
                delay(1500L)
                sgwFailedPersistQueued.set(false)
                if (sgwFailedDirty.compareAndSet(true, false)) {
                    saveFailedUrls()
                }
            }
        }
    }

    private fun saveSgwWinners() {
        val json = JSONObject()
        for ((k, v) in sgwCoverWinners.entries) {
            json.put(k, v)
        }
        writeJsonAtomically(sgwWinnersFile, json)
    }

    private fun saveFailedUrls() {
        val now = System.currentTimeMillis()
        val json = JSONObject()
        for ((url, ts) in failedCoverUrls.entries) {
            if (now - ts < FAILED_URL_TTL_MS) {
                json.put(url, ts)
            }
        }
        writeJsonAtomically(sgwFailedFile, json)
    }

    private fun writeJsonAtomically(target: File, json: JSONObject) {
        runCatching {
            val tmp = File(cacheDir, "${target.name}.tmp")
            FileOutputStream(tmp, false).use { out ->
                out.write(json.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun buildGameTdbCoverCandidates(
        codeName: String?,
        serialId: String?,
        regions: List<String>,
        preferThumbnail: Boolean = true,
    ): List<String> {
        val code4 = extract4CharGameCode(codeName) ?: extract4CharGameCode(serialId) ?: return emptyList()
        val orderedRegions = LinkedHashSet<String>()
        var hasRuOrWw = regions.isEmpty()
        for (raw in regions) {
            val u = raw.trim().uppercase()
            when {
                u == "US" || u == "USA" || "USA" in u -> orderedRegions.add("US")
                u == "JP" || u == "JPN" || u == "JAPAN" || "JAPAN" in u -> orderedRegions.add("JA")
                u == "EU" || u == "EUR" || u == "EUROPE" || "EUROPE" in u -> orderedRegions.add("EN")
                u == "WW" || u == "WORLD" || u == "WLD" || u == "МИР" || "WORLD" in u -> {
                    hasRuOrWw = true
                    orderedRegions.add("US")
                    orderedRegions.add("EN")
                }
                u == "RU" || u == "RUS" || u == "RUSSIA" || u == "РОССИЯ" -> {
                    hasRuOrWw = true
                    orderedRegions.add("US")
                    orderedRegions.add("EN")
                }
            }
        }
        when (code4[3]) {
            'E' -> orderedRegions.add("US")
            'J' -> orderedRegions.add("JA")
            'D' -> orderedRegions.add("DE")
            'F' -> orderedRegions.add("FR")
            'I' -> orderedRegions.add("IT")
            'S' -> orderedRegions.add("ES")
            'K' -> orderedRegions.add("KO")
            'P', 'X', 'Y' -> orderedRegions.add("EN")
        }
        orderedRegions.add("US")
        orderedRegions.add("EN")
        orderedRegions.add("JA")

        val urls = LinkedHashSet<String>()
        val topRegions = if (hasRuOrWw) {
            (orderedRegions.take(2) + listOf("US", "EN")).distinct()
        } else {
            orderedRegions.take(2)
        }
        if (preferThumbnail) {
            for (reg in topRegions) {
                urls.add("https://art.gametdb.com/ds/cover/$reg/$code4.jpg")
            }
            topRegions.firstOrNull()?.let { primaryReg ->
                urls.add("https://art.gametdb.com/ds/coverM/$primaryReg/$code4.jpg")
            }
        } else {
            for (reg in topRegions) {
                urls.add("https://art.gametdb.com/ds/box/$reg/$code4.png")
                urls.add("https://art.gametdb.com/ds/coverM/$reg/$code4.jpg")
            }
        }
        return urls.toList()
    }

    private fun extract4CharGameCode(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        val matched = CODE4_IN_LONG_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?: clean.takeIf { CODE4_PLAIN_REGEX.matches(it) }
        return matched?.uppercase()?.takeIf { it.length == 4 }
    }

    private suspend fun downloadIndex(): String? = coroutineScope {
        runCatching {
            val dsDeferred = async(Dispatchers.IO) {
                downloadRepoIndexWithRetry(TREE_API_DS, JSDELIVR_TREE_API_DS, "DS")
            }
            val dsiDeferred = async(Dispatchers.IO) {
                downloadRepoIndexWithRetry(TREE_API_DSI, JSDELIVR_TREE_API_DSI, "DSI")
            }
            val dsLines = dsDeferred.await()
            val dsiLines = dsiDeferred.await()
            if (dsLines.size < 500 && dsiLines.size < 5) return@runCatching null
            (dsLines + dsiLines).joinToString("\n").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private suspend fun downloadRepoIndexWithRetry(
        githubTreeApiUrl: String,
        jsDelivrTreeApiUrl: String,
        prefix: String,
    ): List<String> {
        coverSemaphore.withPermit {
            val backoffs = longArrayOf(0L, 350L, 900L)
            for (delayMs in backoffs) {
                if (delayMs > 0L) delay(delayMs)
                val gh = downloadRepoIndexFromGitHub(githubTreeApiUrl, prefix)
                if (gh.isNotEmpty()) return gh
            }
            for (delayMs in backoffs) {
                if (delayMs > 0L) delay(delayMs)
                val jsd = downloadRepoIndexFromJsDelivr(jsDelivrTreeApiUrl, prefix)
                if (jsd.isNotEmpty()) return jsd
            }
            return emptyList()
        }
    }

    private fun downloadRepoIndexFromGitHub(treeApiUrl: String, prefix: String): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(treeApiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "STORM-DS/9.5.1")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) return@runCatching emptyList()
                val json = JSONObject(body.string())
                val tree = json.optJSONArray("tree") ?: return@runCatching emptyList()
                val out = ArrayList<String>(tree.length())
                for (i in 0 until tree.length()) {
                    val obj = tree.optJSONObject(i) ?: continue
                    val path = obj.optString("path", "")
                    appendLibretroIndexLine(path, prefix, out)
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    private fun downloadRepoIndexFromJsDelivr(treeApiUrl: String, prefix: String): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(treeApiUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "STORM-DS/9.5.1")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) return@runCatching emptyList()
                val json = JSONObject(body.string())
                val files = json.optJSONArray("files") ?: return@runCatching emptyList()
                val out = ArrayList<String>(files.length())
                for (i in 0 until files.length()) {
                    val obj = files.optJSONObject(i) ?: continue
                    val rawName = obj.optString("name", "").trimStart('/')
                    appendLibretroIndexLine(rawName, prefix, out)
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    private fun appendLibretroIndexLine(path: String, prefix: String, out: MutableList<String>) {
        if (!path.endsWith(".png", ignoreCase = true)) return
        val folder = LIBRETRO_FOLDERS.firstOrNull { path.startsWith("$it/") } ?: return
        val fileName = path.removePrefix("$folder/")
        if (fileName.isBlank() || fileName.contains('/')) return
        val encoded = Uri.encode(fileName)
        out.add("$prefix\t$folder\t$encoded")
    }

    private fun buildDirectLibretroFallbackUrls(
        title: String,
        wantDsi: Boolean,
        isDsiWare: Boolean,
        preferredRegions: List<String>,
    ): List<String> {
        val baseClean = sanitizeLibretroFileName(
            title.replace(Regex("""\[[^]]*]|\([^)]*\)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim(),
        )
        if (baseClean.isBlank()) return emptyList()
        val regionSuffixes = buildList {
            for (r in preferredRegions) {
                when (r.uppercase()) {
                    "USA" -> add("(USA)")
                    "EUROPE" -> add("(Europe)")
                    "JAPAN" -> add("(Japan)")
                    "WORLD" -> add("(World)")
                }
            }
            add("(USA)")
            add("(Europe)")
            add("(USA, Europe)")
            add("(World)")
            add("(Japan)")
        }.distinct()
        val repos = libretroNamesForPlatform(isDsi = wantDsi, isDsiWare = isDsiWare)
        val urls = LinkedHashSet<String>()
        for ((repo, libretroName) in repos) {
            for (suffix in regionSuffixes.take(3)) {
                val encoded = Uri.encode("$baseClean $suffix.png")
                urls.add("https://cdn.jsdelivr.net/gh/libretro-thumbnails/$repo@master/$FOLDER_BOXARTS/$encoded")
                urls.add("https://thumbnails.libretro.com/$libretroName/$FOLDER_BOXARTS/$encoded")
            }
        }
        return urls.toList()
    }

    private fun inferPreferredLibretroRegions(rom: Rom): List<String> {
        val raw = "${rom.fileName} ${rom.name}".uppercase()
        val out = LinkedHashSet<String>()
        if (raw.contains("(USA") || raw.contains("[USA") || raw.contains(" (U)")) out.add("USA")
        if (raw.contains("(EUR") || raw.contains("[EUR") || raw.contains(" (E)") || raw.contains("PAL")) out.add("EUROPE")
        if (raw.contains("(JAP") || raw.contains("(JPN") || raw.contains(" (J)")) out.add("JAPAN")
        if (raw.contains("(WORLD") || raw.contains("(WW")) out.add("WORLD")
        val fourth = rom.gameCode.getOrNull(3)?.uppercaseChar()
        when (fourth) {
            'E' -> out.add("USA")
            'J' -> out.add("JAPAN")
            'P', 'X', 'Y', 'D', 'F', 'I', 'S', 'U' -> out.add("EUROPE")
        }
        if (out.isEmpty()) {
            out.add("USA")
            out.add("EUROPE")
            out.add("WORLD")
        }
        return out.toList()
    }

    private fun findBestMatch(
        candidates: List<String>,
        entries: List<IndexEntry>,
        wantDsi: Boolean = false,
        preferredRegions: List<String> = emptyList(),
    ): IndexEntry? {
        // Order candidates so more specific (longer token) titles like "Prince of Persia - The Forgotten Sands"
        // are evaluated before short internal banners like "Prince of Persia".
        val orderedCandidates = candidates.sortedByDescending {
            normalizeSgwCoverTitle(it).split(' ').count { t -> t.isNotEmpty() }
        }
        // Pass 1: Instant O(1) exact map lookup with platform & region preference
        for (candidate in orderedCandidates) {
            val stripped = candidate.substringBefore(" (").substringBefore(" [").ifBlank { candidate }
            val norms = listOf(normalize(stripped), normalizeSgwCoverTitle(stripped)).distinct().filter { it.isNotBlank() }
            for (norm in norms) {
                val bucket = synchronized(indexLock) { exactIndexMultiMap[norm] }
                if (!bucket.isNullOrEmpty()) {
                    pickBestSgwEntry(bucket, wantDsi, preferredRegions)?.let { return it }
                }
                synchronized(indexLock) { exactIndexMap[norm] }?.let { return it }
                entries.firstOrNull { it.normalized == norm }?.let { return it }
            }
        }

        // Pass 2: Token similarity
        var best: IndexEntry? = null
        var bestScore = 0.0
        for (candidate in orderedCandidates) {
            val tokens = normalizeSgwCoverTitle(candidate).split(' ').filter { it.isNotEmpty() }.toSet()
            if (tokens.isEmpty()) continue
            for (entry in entries) {
                if (entry.tokens.isEmpty()) continue
                val intersectionCount = countTokenIntersection(tokens, entry.tokens)
                if (intersectionCount == 0) continue
                val intersection = intersectionCount.toDouble()
                val union = (tokens.size + entry.tokens.size - intersectionCount).toDouble()
                var score = intersection / union
                if (entry.isDsi == wantDsi) score += 0.02
                if (regionMatchRank(entry, preferredRegions) > 0) score += 0.02
                if (score > bestScore) {
                    bestScore = score
                    best = entry
                    if (score >= 0.98) return best
                }
            }
        }
        return best.takeIf { bestScore >= 0.70 }
    }

    /**
     * Non-blocking O(1) Libretro exact lookup against the in-memory index so SGW cards can
     * immediately queue a Libretro CDN candidate without waiting for disk/network index loads or
     * running O(N) fuzzy token matching.
     */
    fun resolveExactLibretroCoverFast(
        title: String,
        platform: SgwPlatform,
        regions: List<String>,
    ): String? = resolveExactLibretroCoverCandidatesFast(title, platform, regions).firstOrNull()

    fun resolveExactLibretroCoverCandidatesFast(
        title: String,
        platform: SgwPlatform,
        regions: List<String>,
    ): List<String> {
        if (title.isBlank()) return emptyList()
        val entries = indexEntries
        if (entries.isNullOrEmpty()) {
            return buildDirectLibretroFallbackUrls(
                title = title,
                wantDsi = platform.isDsiFamily,
                isDsiWare = platform == SgwPlatform.DSIWARE,
                preferredRegions = mapSgwRegionsToLibretro(regions),
            )
        }

        val preferredRegions = mapSgwRegionsToLibretro(regions)
        val baseNorm = normalizeSgwCoverTitle(title)
        if (baseNorm.isBlank()) return emptyList()

        val cacheKey = "${platform.name}|${preferredRegions.joinToString(",")}|$baseNorm"
        sgwCoverCache[cacheKey]?.let { cached ->
            return cached
        }

        val wantDsi = platform.isDsiFamily
        val matches = findExactSgwEntries(buildSgwTitleVariants(title), wantDsi, preferredRegions)
        if (matches.isEmpty()) return emptyList()
        val urls = expandEntriesToCdnCandidates(matches)
        if (entries.size >= 500 && urls.isNotEmpty()) {
            sgwCoverCache[cacheKey] = urls
        }
        return urls
    }

    private fun findExactSgwEntry(
        titleVariants: List<String>,
        wantDsi: Boolean,
        preferredRegions: List<String>,
    ): IndexEntry? {
        return findExactSgwEntries(titleVariants, wantDsi, preferredRegions).firstOrNull()
    }

    private fun findExactSgwEntries(
        titleVariants: List<String>,
        wantDsi: Boolean,
        preferredRegions: List<String>,
    ): List<IndexEntry> {
        for (variant in titleVariants) {
            val normA = normalize(variant)
            val normB = normalizeSgwCoverTitle(variant)
            val norms = if (normA == normB) listOf(normA) else listOf(normA, normB)
            for (norm in norms) {
                if (norm.isBlank()) continue
                val bucket = synchronized(indexLock) { exactIndexMultiMap[norm] }
                if (!bucket.isNullOrEmpty()) {
                    val ordered = sortSgwEntries(bucket, wantDsi, preferredRegions)
                    if (ordered.isNotEmpty()) return ordered
                }
            }
        }
        return emptyList()
    }

    suspend fun resolveCoverUrlForSgw(
        title: String,
        platform: SgwPlatform,
        regions: List<String>,
    ): String? = resolveCoverCandidatesForSgw(title, platform, regions).firstOrNull()

    suspend fun resolveCoverCandidatesForSgw(
        title: String,
        platform: SgwPlatform,
        regions: List<String>,
    ): List<String> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()

        val preferredRegions = mapSgwRegionsToLibretro(regions)
        val baseNorm = normalizeSgwCoverTitle(title)
        if (baseNorm.isBlank()) return@withContext emptyList()

        val cacheKey = "${platform.name}|${preferredRegions.joinToString(",")}|$baseNorm"
        sgwCoverCache[cacheKey]?.let { cached ->
            return@withContext cached
        }

        coverSemaphore.withPermit {
            sgwCoverCache[cacheKey]?.let { cached ->
                return@withPermit cached
            }
            val wantDsi = platform.isDsiFamily
            val entries = indexEntries ?: loadIndex()
            if (entries == null) {
                return@withPermit buildDirectLibretroFallbackUrls(
                    title = title,
                    wantDsi = wantDsi,
                    isDsiWare = platform == SgwPlatform.DSIWARE,
                    preferredRegions = preferredRegions,
                )
            }

            val titleVariants = buildSgwTitleVariants(title)
            val exactMatches = findExactSgwEntries(titleVariants, wantDsi, preferredRegions)

            val resolvedEntries = if (exactMatches.isNotEmpty()) {
                exactMatches
            } else {
                listOfNotNull(findBestSgwFuzzyMatch(titleVariants, entries, wantDsi, preferredRegions))
            }
            val urls = expandEntriesToCdnCandidates(resolvedEntries).ifEmpty {
                buildDirectLibretroFallbackUrls(
                    title = title,
                    wantDsi = wantDsi,
                    isDsiWare = platform == SgwPlatform.DSIWARE,
                    preferredRegions = preferredRegions,
                )
            }
            if (entries.size >= 500 && resolvedEntries.isNotEmpty()) {
                sgwCoverCache[cacheKey] = urls
            }
            urls
        }
    }

    private fun expandEntriesToCdnCandidates(entries: List<IndexEntry>): List<String> {
        if (entries.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        val byFolder = entries.sortedBy { it.folderRank }
        // Emit primary and indexed folder variants across all 4 CDNs in exact order:
        // cdn.jsdelivr.net -> fastly.jsdelivr.net -> thumbnails.libretro.com -> raw.githubusercontent.com
        for (entry in byFolder.take(3)) {
            if (entry.encodedFileName.isNotBlank()) {
                out.addAll(buildLibretroCdnUrls(entry.isDsi, entry.folder, entry.encodedFileName))
            } else if (entry.fullUrl.isNotBlank()) {
                out.add(entry.fullUrl)
            }
        }
        // Always include Named_Titles and Named_Snaps fallbacks for the primary matched filename
        // if they were not already emitted from indexed entries.
        val primary = byFolder.first()
        if (primary.encodedFileName.isNotBlank()) {
            for (fallbackFolder in listOf(FOLDER_TITLES, FOLDER_SNAPS)) {
                out.addAll(buildLibretroCdnUrls(primary.isDsi, fallbackFolder, primary.encodedFileName))
            }
        }
        return out.toList()
    }

    private fun mapSgwRegionsToLibretro(regions: List<String>): List<String> {
        if (regions.isEmpty()) return listOf("USA", "EUROPE", "WORLD")
        val mapped = LinkedHashSet<String>()
        var hasRuOrWw = false
        for (raw in regions) {
            val u = raw.trim().uppercase()
            when {
                u == "US" || u == "USA" || "USA" in u -> mapped.add("USA")
                u == "EU" || u == "EUR" || u == "EUROPE" || "EUROPE" in u -> mapped.add("EUROPE")
                u == "JP" || u == "JPN" || u == "JAPAN" || "JAPAN" in u -> mapped.add("JAPAN")
                u == "WW" || u == "WORLD" || u == "WLD" || u == "МИР" || "WORLD" in u -> {
                    hasRuOrWw = true
                    mapped.add("WORLD")
                }
                u == "RU" || u == "RUS" || u == "RUSSIA" || u == "РОССИЯ" -> {
                    hasRuOrWw = true
                }
            }
        }
        if (hasRuOrWw) {
            // Never drop [US]/[EU] covers on [RU]/[WW] releases.
            mapped.add("USA")
            mapped.add("EUROPE")
            mapped.add("WORLD")
        }
        return mapped.toList()
    }

    private fun sortSgwEntries(
        candidates: List<IndexEntry>,
        wantDsi: Boolean,
        preferredRegions: List<String>,
    ): List<IndexEntry> {
        if (candidates.isEmpty()) return emptyList()
        return candidates.sortedWith { a, b ->
            val aFolder = a.folderRank
            val bFolder = b.folderRank
            if (aFolder != bFolder) return@sortedWith aFolder.compareTo(bFolder)

            val aRegRank = regionMatchRank(a, preferredRegions)
            val bRegRank = regionMatchRank(b, preferredRegions)
            if (aRegRank != bRegRank) return@sortedWith bRegRank.compareTo(aRegRank)

            val aPlat = if (a.isDsi == wantDsi) 1 else 0
            val bPlat = if (b.isDsi == wantDsi) 1 else 0
            if (aPlat != bPlat) return@sortedWith bPlat.compareTo(aPlat)

            b.regionScore.compareTo(a.regionScore)
        }
    }

    private fun pickBestSgwEntry(
        candidates: List<IndexEntry>,
        wantDsi: Boolean,
        preferredRegions: List<String>,
    ): IndexEntry? = sortSgwEntries(candidates, wantDsi, preferredRegions).firstOrNull()

    private fun regionMatchRank(entry: IndexEntry, preferredRegions: List<String>): Int {
        if (preferredRegions.isEmpty()) return 0
        for ((idx, target) in preferredRegions.withIndex()) {
            val priority = preferredRegions.size - idx
            if (entry.regionTag == target) return priority * 2
            if (target == "EUROPE" && entry.fullUrl.contains("Europe", ignoreCase = true)) return priority
            if (target == "USA" && entry.fullUrl.contains("USA", ignoreCase = true)) return priority
        }
        return 0
    }

    private fun buildSgwTitleVariants(rawTitle: String): List<String> {
        val stripped = rawTitle
            .replace(Regex("""\[[^]]*]|\([^)]*\)"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val out = LinkedHashSet<String>()
        if (stripped.isNotBlank()) {
            out.add(stripped)
            if (stripped.startsWith("The ", ignoreCase = true)) {
                out.add(stripped.drop(4) + ", The")
            }
            if (stripped.contains(" - ")) {
                out.add(stripped.substringBefore(" - ").trim())
            }
            if (stripped.contains(": ")) {
                out.add(stripped.replace(": ", " - "))
            }
        }
        if (rawTitle.isNotBlank()) {
            out.add(rawTitle)
        }
        return out.toList()
    }

    private fun findBestSgwFuzzyMatch(
        variants: List<String>,
        entries: List<IndexEntry>,
        wantDsi: Boolean,
        preferredRegions: List<String>,
    ): IndexEntry? {
        var best: IndexEntry? = null
        var bestScore = 0.0
        for (variant in variants) {
            val norm = normalizeSgwCoverTitle(variant)
            if (norm.length < 2) continue
            val tokens = norm.split(' ').filter { it.isNotEmpty() }.toSet()
            if (tokens.isEmpty()) continue
            for (entry in entries) {
                if (entry.tokens.isEmpty()) continue
                val interCount = countTokenIntersection(tokens, entry.tokens)
                if (interCount == 0) continue
                val inter = interCount.toDouble()
                val union = (tokens.size + entry.tokens.size - interCount).toDouble()
                val jaccard = inter / union
                val contain = inter / minOf(tokens.size, entry.tokens.size).toDouble()
                var score = jaccard * 0.72 + contain * 0.28
                if (entry.normalized.startsWith(norm) || norm.startsWith(entry.normalized)) {
                    score += 0.08
                }
                if (entry.isDsi == wantDsi) {
                    score += 0.05
                }
                if (regionMatchRank(entry, preferredRegions) > 0) {
                    score += 0.04
                }
                score += entry.regionScore * 0.005
                if (score > bestScore) {
                    bestScore = score
                    best = entry
                }
            }
        }
        return best.takeIf { bestScore >= 0.58 }
    }

    private fun countTokenIntersection(a: Set<String>, b: Set<String>): Int {
        val (smaller, larger) = if (a.size <= b.size) a to b else b to a
        var count = 0
        for (token in smaller) {
            if (larger.contains(token)) count++
        }
        return count
    }

    private fun normalizeSgwCoverTitle(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace("&", " and ")
            .replace("'", "")
            .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }
}
