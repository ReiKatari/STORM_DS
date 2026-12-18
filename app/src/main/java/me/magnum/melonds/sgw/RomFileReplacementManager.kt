package me.magnum.melonds.sgw

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.Os
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.github.junrar.Archive
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.magnum.melonds.R
import me.magnum.melonds.common.uridelegates.UriHandler
import me.magnum.melonds.database.MelonDatabase
import me.magnum.melonds.domain.model.SaveStateSlot
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.repositories.RomsRepository
import me.magnum.melonds.domain.repositories.SettingsRepository
import me.magnum.melonds.ui.quickresume.QuickResumeStore
import me.magnum.melonds.ui.romlist.boxart.BoxArtRepository
import me.magnum.melonds.utils.FileUtils
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

@Singleton
class RomFileReplacementManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val apiClient: SgwApiClient,
    private val settingsRepository: SettingsRepository,
    private val romsRepository: RomsRepository,
    private val boxArtRepository: BoxArtRepository,
    private val database: MelonDatabase,
    private val uriHandler: UriHandler,
    private val installedMetaStore: SgwInstalledMetaStore,
) {
    companion object {
        private const val TAG = "RomFileReplacement"
        private const val MIN_VALID_ROM_BYTES = 512L
        private const val RESCAN_MATCH_TIMEOUT_MS = 4_000L
    }

    private val romExtensions = setOf("nds", "dsi", "srl")

    suspend fun downloadNewRom(
        entry: SgwGameEntry,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): SgwReplaceResult = withContext(Dispatchers.IO) {
        val targetDirDoc = resolveInstallDirectoryDoc(registerIfEmpty = true)
            ?: return@withContext SgwReplaceResult(success = false, errorMessage = "No writable ROM folder configured")

        val workDir = File(context.cacheDir, "sgw_stage").apply { mkdirs() }
        val partFile = File(workDir, "entry_${entry.id}_${entry.translationReleaseId ?: 0}.part")
        var extractedTempFile: File? = null

        try {
            val outcome = apiClient.downloadWithResume(entry, partFile, onProgress, isCancelled)
            if (!outcome.success) {
                return@withContext SgwReplaceResult(
                    success = false,
                    httpStatusCode = outcome.httpStatusCode,
                    errorMessage = if (outcome.httpStatusCode == 404) {
                        context.getString(R.string.sgw_err_file_missing_on_server)
                    } else {
                        outcome.errorMessage ?: "Download failed"
                    },
                )
            }

            if (isCancelled() || !currentCoroutineContext().isActive) {
                return@withContext SgwReplaceResult(success = false, errorMessage = "Cancelled by user")
            }

            val (romPayload, cleanTargetFileName) = prepareRomPayload(partFile, outcome.suggestedFileName, entry)
            extractedTempFile = if (romPayload.absolutePath != partFile.absolutePath) romPayload else null
            verifyRomPayload(romPayload)

            if (isCancelled() || !currentCoroutineContext().isActive) {
                return@withContext SgwReplaceResult(success = false, errorMessage = "Cancelled by user")
            }

            // If a matching installed ROM exists at the destination filename, migrate its saves before clean overwrite
            val staleDoc = findFileIgnoreCase(targetDirDoc, cleanTargetFileName)
            val existingLibraryRom = if (staleDoc != null) {
                val allRoms = romsRepository.getRoms().firstOrNull().orEmpty()
                allRoms.firstOrNull { isSameDocument(staleDoc, it.uri) }
                    ?: allRoms.firstOrNull { it.fileName.equals(cleanTargetFileName, ignoreCase = true) }
            } else {
                null
            }

            var migratedSaves = 0
            var migratedStates = 0
            if (existingLibraryRom != null) {
                val oldBase = existingLibraryRom.fileName.substringBeforeLast('.')
                val newBase = cleanTargetFileName.substringBeforeLast('.')
                if (oldBase.isNotBlank() && newBase.isNotBlank() && oldBase != newBase) {
                    migratedSaves = migrateSaveFilesAndOptions(existingLibraryRom, oldBase, newBase)
                    migratedStates = migrateSaveStates(existingLibraryRom, oldBase, newBase)
                }
                deleteDocumentSafely(existingLibraryRom.uri)
            }
            if (staleDoc != null) {
                deleteDocumentSafely(staleDoc.uri)
            }

            val writtenDoc = writeFileIntoDocumentDirClean(targetDirDoc, romPayload, cleanTargetFileName)
                ?: return@withContext SgwReplaceResult(success = false, errorMessage = "Failed to write ROM file")

            if (writtenDoc.length() < MIN_VALID_ROM_BYTES) {
                runCatching { writtenDoc.delete() }
                return@withContext SgwReplaceResult(success = false, errorMessage = "Written ROM file is invalid or empty")
            }

            val resolvedNewName = writtenDoc.name ?: cleanTargetFileName
            if (existingLibraryRom != null) {
                migrateUriMetadata(existingLibraryRom, writtenDoc.uri, resolvedNewName, entry)
                installedMetaStore.migrateUri(
                    oldUri = existingLibraryRom.uri.toString(),
                    newUri = writtenDoc.uri.toString(),
                    updatedMeta = buildInstalledMeta(writtenDoc.uri.toString(), resolvedNewName, entry),
                )
            } else {
                installedMetaStore.recordInstalled(
                    buildInstalledMeta(writtenDoc.uri.toString(), resolvedNewName, entry)
                )
            }

            partFile.delete()
            extractedTempFile?.delete()
            val scanSeqBefore = romsRepository.observeScanCompletionSequence().value
            romsRepository.rescanRoms()

            if (existingLibraryRom != null) {
                restoreLibraryRomState(existingLibraryRom, writtenDoc.uri, resolvedNewName, scanSeqBefore)
            }

            SgwReplaceResult(
                success = true,
                newRomUri = writtenDoc.uri,
                newFileName = resolvedNewName,
                migratedSavesCount = migratedSaves,
                migratedStatesCount = migratedStates,
            )
        } catch (t: Throwable) {
            SgwReplaceResult(success = false, errorMessage = t.message ?: t::class.java.simpleName)
        } finally {
            extractedTempFile?.takeIf { it.exists() }?.delete()
        }
    }

    suspend fun downloadAndReplaceRom(
        oldRom: Rom,
        entry: SgwGameEntry,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): SgwReplaceResult = withContext(Dispatchers.IO) {
        val parentDirDoc = resolveParentDirectoryForRom(oldRom)
            ?: return@withContext SgwReplaceResult(
                success = false,
                errorMessage = "ROM folder is read-only or unavailable",
            )

        val workDir = File(context.cacheDir, "sgw_stage").apply { mkdirs() }
        val partFile = File(workDir, "replace_${entry.id}_${entry.translationReleaseId ?: 0}.part")
        var extractedTempFile: File? = null

        try {
            val outcome = apiClient.downloadWithResume(entry, partFile, onProgress, isCancelled)
            if (!outcome.success) {
                // Critical safety check: never touch or delete oldRom on HTTP 404 or download failure
                return@withContext SgwReplaceResult(
                    success = false,
                    httpStatusCode = outcome.httpStatusCode,
                    errorMessage = if (outcome.httpStatusCode == 404) {
                        context.getString(R.string.sgw_err_file_missing_on_server)
                    } else {
                        outcome.errorMessage ?: "Download failed"
                    },
                )
            }

            if (isCancelled() || !currentCoroutineContext().isActive) {
                return@withContext SgwReplaceResult(success = false, errorMessage = "Cancelled by user")
            }

            val (romPayload, cleanTargetFileName) = prepareRomPayload(partFile, outcome.suggestedFileName, entry)
            extractedTempFile = if (romPayload.absolutePath != partFile.absolutePath) romPayload else null
            verifyRomPayload(romPayload)

            if (isCancelled() || !currentCoroutineContext().isActive) {
                return@withContext SgwReplaceResult(success = false, errorMessage = "Cancelled by user")
            }

            val oldBase = oldRom.fileName.substringBeforeLast('.')
            val newBase = cleanTargetFileName.substringBeforeLast('.')

            var migratedSaves = 0
            var migratedStates = 0
            if (oldBase.isNotBlank() && newBase.isNotBlank() && oldBase != newBase) {
                migratedSaves = migrateSaveFilesAndOptions(oldRom, oldBase, newBase)
                migratedStates = migrateSaveStates(oldRom, oldBase, newBase)
            }

            if (isCancelled() || !currentCoroutineContext().isActive) {
                return@withContext SgwReplaceResult(success = false, errorMessage = "Cancelled by user")
            }

            // Delete old ROM and any stale destination matching cleanTargetFileName AFTER verified payload & save migration
            val oldDeleted = deleteDocumentSafely(oldRom.uri)
            if (!oldDeleted) {
                Log.w(TAG, "Failed to delete old ROM before writing replacement: ${oldRom.uri}")
            }
            findFileIgnoreCase(parentDirDoc, cleanTargetFileName)?.let { staleDoc ->
                if (!isSameDocument(staleDoc, oldRom.uri)) {
                    deleteDocumentSafely(staleDoc.uri)
                }
            }

            val newDoc = writeFileIntoDocumentDirClean(parentDirDoc, romPayload, cleanTargetFileName)
                ?: return@withContext SgwReplaceResult(success = false, errorMessage = "Failed to write replacement ROM")

            if (newDoc.length() < MIN_VALID_ROM_BYTES) {
                runCatching { newDoc.delete() }
                return@withContext SgwReplaceResult(success = false, errorMessage = "Replacement ROM verification failed")
            }

            val resolvedNewName = newDoc.name ?: cleanTargetFileName
            migrateUriMetadata(oldRom, newDoc.uri, resolvedNewName, entry)
            installedMetaStore.migrateUri(
                oldUri = oldRom.uri.toString(),
                newUri = newDoc.uri.toString(),
                updatedMeta = buildInstalledMeta(newDoc.uri.toString(), resolvedNewName, entry),
            )

            partFile.delete()
            extractedTempFile?.delete()
            val scanSeqBefore = romsRepository.observeScanCompletionSequence().value
            romsRepository.rescanRoms()

            restoreLibraryRomState(oldRom, newDoc.uri, resolvedNewName, scanSeqBefore)

            SgwReplaceResult(
                success = true,
                newRomUri = newDoc.uri,
                newFileName = resolvedNewName,
                migratedSavesCount = migratedSaves,
                migratedStatesCount = migratedStates,
            )
        } catch (t: Throwable) {
            SgwReplaceResult(success = false, errorMessage = t.message ?: t::class.java.simpleName)
        } finally {
            extractedTempFile?.takeIf { it.exists() }?.delete()
        }
    }

    private suspend fun migrateUriMetadata(oldRom: Rom, newUri: Uri, resolvedNewName: String, entry: SgwGameEntry) {
        migrateSaveStateScreenshots(oldRom.uri, newUri)
        migrateSaveStateCustomNames(oldRom.uri, newUri)
        migrateQuickResumeKeys(oldRom, newUri, resolvedNewName)
        boxArtRepository.migrateCover(oldRom, newUri, resolvedNewName)
        migratePlayStats(oldRom.uri, newUri, entry.title)
    }

    private suspend fun restoreLibraryRomState(
        oldRom: Rom,
        newUri: Uri,
        resolvedNewName: String,
        scanSeqBefore: Long,
    ) {
        withTimeoutOrNull(RESCAN_MATCH_TIMEOUT_MS) {
            romsRepository.observeScanCompletionSequence().first { it > scanSeqBefore }
        }
        val rescannedRom = withTimeoutOrNull(1_500L) {
            romsRepository.getRoms()
                .mapNotNull { list ->
                    list.firstOrNull { it.uri == newUri }
                        ?: list.firstOrNull { it.fileName.equals(resolvedNewName, ignoreCase = true) }
                }
                .first()
        }
        val targetRom = rescannedRom ?: oldRom.copy(
            fileName = resolvedNewName,
            uri = newUri,
        )
        romsRepository.updateRomConfig(targetRom, oldRom.config)
        if (oldRom.isFavorite && !targetRom.isFavorite) {
            romsRepository.setRomFavorite(targetRom, true)
        }
        val oldLastPlayed = oldRom.lastPlayed
        if (oldLastPlayed != null && (targetRom.lastPlayed == null || oldLastPlayed.after(targetRom.lastPlayed))) {
            romsRepository.setRomLastPlayed(targetRom, oldLastPlayed)
        }
        if (oldRom.totalPlayTime > targetRom.totalPlayTime && targetRom.totalPlayTime == Duration.ZERO) {
            val delta = oldRom.totalPlayTime - targetRom.totalPlayTime
            if (delta > Duration.ZERO) {
                romsRepository.addRomPlayTime(targetRom, delta)
            }
        }
    }

    private fun buildInstalledMeta(romUri: String, fileName: String, entry: SgwGameEntry): SgwInstalledMeta {
        val baseVer = entry.gameVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
            ?: SgwApiClient.stripVersionPrefix(entry.version).ifBlank { "1.0" }
        val transVer = entry.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
        return SgwInstalledMeta(
            romUri = romUri,
            fileName = fileName,
            gameId = entry.id,
            releaseId = entry.translationReleaseId ?: 0,
            platform = entry.platform,
            version = baseVer,
            translationVersion = transVer,
            regions = entry.regions,
            isTranslated = entry.hasTranslation,
            md5 = entry.md5,
            crc = entry.crc,
            coverUrl = entry.coverUrl?.trim()?.takeIf { it.isNotBlank() },
        )
    }

    private fun prepareRomPayload(partFile: File, suggestedName: String?, entry: SgwGameEntry): Pair<File, String> {
        val ioBuf = ParallelRangeDownloader.IO_BUFFER_BYTES
        val isZip = isZipFile(partFile) || (suggestedName?.endsWith(".zip", ignoreCase = true) == true)
        if (isZip) {
            ZipInputStream(FileInputStream(partFile).buffered(ioBuf)).use { zis ->
                var zipEntry = zis.nextEntry
                while (zipEntry != null) {
                    if (!zipEntry.isDirectory) {
                        val cleanName = sanitizeArchiveRomEntryName(zipEntry.name.orEmpty())
                        if (cleanName != null) {
                            val ext = cleanName.substringAfterLast('.').lowercase()
                            val outTemp = File(partFile.parentFile, "extracted_${entry.id}_${entry.translationReleaseId ?: 0}.$ext")
                            BufferedOutputStream(FileOutputStream(outTemp, false), ioBuf).use { out ->
                                copyBuffered(zis, out, ioBuf)
                                out.flush()
                            }
                            if (outTemp.length() > 0L) {
                                return outTemp to cleanName
                            }
                        }
                    }
                    zipEntry = zis.nextEntry
                }
            }
            throw IllegalStateException("ZIP archive contains no .nds/.dsi/.srl ROM file")
        }

        val is7z = isSevenZFile(partFile) || (suggestedName?.endsWith(".7z", ignoreCase = true) == true)
        if (is7z) {
            SevenZFile.Builder().setFile(partFile).get().use { sevenZ ->
                var sevenZEntry = sevenZ.nextEntry
                while (sevenZEntry != null) {
                    if (!sevenZEntry.isDirectory) {
                        val cleanName = sanitizeArchiveRomEntryName(sevenZEntry.name.orEmpty())
                        if (cleanName != null) {
                            val ext = cleanName.substringAfterLast('.').lowercase()
                            val outTemp = File(partFile.parentFile, "extracted_${entry.id}_${entry.translationReleaseId ?: 0}.$ext")
                            sevenZ.getInputStream(sevenZEntry).use { input ->
                                BufferedOutputStream(FileOutputStream(outTemp, false), ioBuf).use { out ->
                                    copyBuffered(input, out, ioBuf)
                                    out.flush()
                                }
                            }
                            if (outTemp.length() > 0L) {
                                return outTemp to cleanName
                            }
                        }
                    }
                    sevenZEntry = sevenZ.nextEntry
                }
            }
            throw IllegalStateException("7z archive contains no .nds/.dsi/.srl ROM file")
        }

        val isRar = isRarFile(partFile) || (suggestedName?.endsWith(".rar", ignoreCase = true) == true)
        if (isRar) {
            Archive(partFile).use { archive ->
                val headers = archive.fileHeaders.orEmpty()
                for (header in headers) {
                    if (!header.isDirectory) {
                        val cleanName = sanitizeArchiveRomEntryName(header.fileName.orEmpty())
                        if (cleanName != null) {
                            val ext = cleanName.substringAfterLast('.').lowercase()
                            val outTemp = File(partFile.parentFile, "extracted_${entry.id}_${entry.translationReleaseId ?: 0}.$ext")
                            archive.getInputStream(header).use { input ->
                                BufferedOutputStream(FileOutputStream(outTemp, false), ioBuf).use { out ->
                                    copyBuffered(input, out, ioBuf)
                                    out.flush()
                                }
                            }
                            if (outTemp.length() > 0L) {
                                return outTemp to cleanName
                            }
                        }
                    }
                }
            }
            throw IllegalStateException("RAR archive contains no .nds/.dsi/.srl ROM file")
        }

        val defaultExt = if (entry.platform.isDsiFamily) "dsi" else "nds"
        val rawCandidate = suggestedName?.trim()?.takeIf { it.isNotBlank() }
            ?: entry.fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: "${entry.title}.$defaultExt"
        val name = normalizeRomFilename(rawCandidate, defaultExt)
        return partFile to name
    }

    private fun copyBuffered(input: InputStream, output: OutputStream, bufferSize: Int = ParallelRangeDownloader.IO_BUFFER_BYTES) {
        val buf = ByteArray(bufferSize)
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            if (read > 0) {
                output.write(buf, 0, read)
            }
        }
    }

    private fun sanitizeArchiveRomEntryName(rawEntryName: String): String? {
        val normalized = rawEntryName.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty() || segments.any { it == ".." }) {
            return null
        }
        val base = segments.last().replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        if (base.isBlank()) return null
        val ext = base.substringAfterLast('.', "").lowercase()
        return if (ext in romExtensions) base else null
    }

    private fun verifyRomPayload(payload: File) {
        if (!payload.isFile || payload.length() < MIN_VALID_ROM_BYTES) {
            throw IllegalStateException("ROM payload is missing or smaller than $MIN_VALID_ROM_BYTES bytes")
        }
        if (isZipFile(payload) || isSevenZFile(payload) || isRarFile(payload)) {
            throw IllegalStateException("ROM payload is still an unextracted archive")
        }
        val head = ByteArray(64)
        val read = FileInputStream(payload).use { it.read(head) }
        if (read > 0) {
            val headText = String(head, 0, read, Charsets.UTF_8).trimStart().lowercase()
            if (
                headText.startsWith("<html") ||
                headText.startsWith("<!doc") ||
                headText.startsWith("<?xml") ||
                headText.startsWith("<head") ||
                headText.startsWith("<body") ||
                headText.startsWith("<script")
            ) {
                throw IllegalStateException("Downloaded payload is HTML/XML instead of a ROM")
            }
        }
    }

    private fun isZipFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val sig = ByteArray(4)
                fis.read(sig) == 4 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    private fun isSevenZFile(file: File): Boolean {
        if (!file.isFile || file.length() < 6L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val sig = ByteArray(6)
                fis.read(sig) == 6 &&
                    sig[0] == 0x37.toByte() &&
                    sig[1] == 0x7A.toByte() &&
                    sig[2] == 0xBC.toByte() &&
                    sig[3] == 0xAF.toByte() &&
                    sig[4] == 0x27.toByte() &&
                    sig[5] == 0x1C.toByte()
            }
        }.getOrDefault(false)
    }

    private fun isRarFile(file: File): Boolean {
        if (!file.isFile || file.length() < 7L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val sig = ByteArray(4)
                fis.read(sig) == 4 &&
                    sig[0] == 0x52.toByte() &&
                    sig[1] == 0x61.toByte() &&
                    sig[2] == 0x72.toByte() &&
                    sig[3] == 0x21.toByte()
            }
        }.getOrDefault(false)
    }

    private fun normalizeRomFilename(rawName: String, fallbackExt: String): String {
        val clean = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        val ext = clean.substringAfterLast('.', "").lowercase()
        val base = clean.substringBeforeLast('.').trim()
        return if (ext in romExtensions && base.isNotBlank()) clean else "${base.ifBlank { "game" }}.$fallbackExt"
    }

    private fun findFileIgnoreCase(dirDoc: DocumentFile, fileName: String): DocumentFile? {
        if (dirDoc.uri.scheme == "file" && !dirDoc.uri.path.isNullOrBlank()) {
            val dir = File(dirDoc.uri.path!!)
            val match = dir.listFiles()?.firstOrNull { it.isFile && it.name.equals(fileName, ignoreCase = true) }
            return match?.let(DocumentFile::fromFile)
        }
        return dirDoc.findFile(fileName)?.takeIf { !it.isDirectory }
            ?: dirDoc.listFiles().firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }
    }

    private fun isSameDocument(a: DocumentFile, bUri: Uri?): Boolean {
        if (bUri == null) return false
        if (a.uri == bUri) return true
        if (a.uri.scheme == "file" && bUri.scheme == "file") {
            return a.uri.path == bUri.path
        }
        val aId = runCatching { DocumentsContract.getDocumentId(a.uri) }.getOrNull()
        val bId = runCatching { DocumentsContract.getDocumentId(bUri) }.getOrNull()
        return aId != null && bId != null && aId == bId
    }

    private fun resolveInstallDirectoryDoc(registerIfEmpty: Boolean = false): DocumentFile? {
        val searchDirs = settingsRepository.getRomSearchDirectories()
        for (dirUri in searchDirs) {
            val doc = resolveDirectoryDocumentAccurately(dirUri)
            if (doc != null && doc.exists() && doc.canWrite()) return doc
        }
        val fallbackDir = File(Environment.getExternalStorageDirectory(), "STORM DS/roms").apply { mkdirs() }
        if (fallbackDir.isDirectory && fallbackDir.canWrite()) {
            if (registerIfEmpty && searchDirs.isEmpty()) {
                settingsRepository.addRomSearchDirectory(Uri.fromFile(fallbackDir))
            }
            return DocumentFile.fromFile(fallbackDir)
        }
        return null
    }

    private fun resolveParentDirectoryForRom(rom: Rom): DocumentFile? {
        rom.parentTreeUri?.let { treeUri ->
            val doc = resolveDirectoryDocumentAccurately(treeUri)
            return if (doc != null && doc.exists() && doc.canWrite()) doc else null
        }
        if (rom.uri.scheme == "file") {
            val parent = rom.uri.path?.let(::File)?.parentFile
            return if (parent != null && parent.isDirectory && parent.canWrite()) {
                DocumentFile.fromFile(parent)
            } else {
                null
            }
        }
        return resolveInstallDirectoryDoc(registerIfEmpty = true)
    }

    private fun resolveDirectoryDocumentAccurately(uri: Uri): DocumentFile? {
        if (uri.scheme == "file" || uri.scheme == null) {
            val dir = uri.path?.let(::File)
            return if (dir != null && dir.isDirectory) DocumentFile.fromFile(dir) else null
        }
        val directFile = FileUtils.resolveDirectFileFromExternalStorageUri(uri)
        if (directFile != null && directFile.isDirectory && directFile.canWrite()) {
            return DocumentFile.fromFile(directFile)
        }
        val treeRoot = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        val docId = if (DocumentsContract.isDocumentUri(context, uri)) {
            runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        } else {
            null
        }
        if (treeRoot != null && treeDocId != null && docId != null && docId != treeDocId && docId.startsWith(treeDocId)) {
            val rel = docId.removePrefix(treeDocId).trimStart('/', ':')
            var current: DocumentFile? = treeRoot
            for (segment in rel.split('/').filter { it.isNotEmpty() }) {
                current = current?.findFile(segment)?.takeIf { it.isDirectory }
                if (current == null) break
            }
            if (current != null && current.exists()) {
                return current
            }
        }
        return uriHandler.getUriTreeDocument(uri)
    }

    private fun writeFileIntoDocumentDirClean(dirDoc: DocumentFile, source: File, fileName: String): DocumentFile? {
        val ioBuf = ParallelRangeDownloader.IO_BUFFER_BYTES
        if (dirDoc.uri.scheme == "file" && !dirDoc.uri.path.isNullOrBlank()) {
            val dest = File(dirDoc.uri.path!!, fileName)
            if (dest.exists()) {
                dest.delete()
            }
            if (!source.renameTo(dest)) {
                BufferedInputStream(FileInputStream(source), ioBuf).use { input ->
                    BufferedOutputStream(FileOutputStream(dest, false), ioBuf).use { output ->
                        copyBuffered(input, output, ioBuf)
                        output.flush()
                    }
                }
            }
            return DocumentFile.fromFile(dest)
        }

        // Remove any lingering match before createFile so SAF never appends " (1)"
        findFileIgnoreCase(dirDoc, fileName)?.let { stale ->
            deleteDocumentSafely(stale.uri)
        }

        val created = dirDoc.createFile("application/octet-stream", fileName) ?: return null
        val outStream = runCatching { context.contentResolver.openOutputStream(created.uri, "wt") }.getOrNull()
            ?: runCatching { context.contentResolver.openOutputStream(created.uri, "rwt") }.getOrNull()
            ?: runCatching {
                val pfd = context.contentResolver.openFileDescriptor(created.uri, "rw") ?: return@runCatching null
                try {
                    Os.ftruncate(pfd.fileDescriptor, 0L)
                    ParcelFileDescriptor.AutoCloseOutputStream(pfd)
                } catch (t: Throwable) {
                    runCatching { pfd.close() }
                    throw t
                }
            }.getOrNull()
            ?: return null

        BufferedOutputStream(outStream, ioBuf).use { out ->
            BufferedInputStream(FileInputStream(source), ioBuf).use { input ->
                copyBuffered(input, out, ioBuf)
                out.flush()
            }
        }
        return created
    }

    private fun migrateSaveFilesAndOptions(oldRom: Rom, oldBase: String, newBase: String): Int {
        var count = 0
        val extensions = listOf("sav", "srm", "dsv", "opts")

        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val savesDir = extRoot?.let { File(it, "STORM DS/saves") }?.takeIf { it.isDirectory }
        if (savesDir != null) {
            for (ext in extensions) {
                val src = File(savesDir, "$oldBase.$ext")
                val dst = File(savesDir, "$newBase.$ext")
                if (src.isFile && src.length() > 0L) {
                    src.copyTo(dst, overwrite = true)
                    count++
                }
            }
        }

        val saveDirUri = runCatching { settingsRepository.getSaveFileDirectory(oldRom) }.getOrNull()
        val saveDirectDir = saveDirUri?.let { FileUtils.resolveDirectFileFromExternalStorageUri(it) }
        val isSameAsStormSaves = savesDir != null && saveDirectDir != null && runCatching {
            savesDir.canonicalPath == saveDirectDir.canonicalPath
        }.getOrDefault(false)

        if (!isSameAsStormSaves && saveDirUri != null) {
            val saveDirDoc = runCatching { resolveDirectoryDocumentAccurately(saveDirUri) }.getOrNull()
            if (saveDirDoc != null && saveDirDoc.isDirectory) {
                for (ext in extensions) {
                    val srcDoc = saveDirDoc.findFile("$oldBase.$ext") ?: saveDirDoc.findFile("$oldBase.$ext.bin")
                    if (srcDoc != null && srcDoc.length() > 0L) {
                        if (copyDocumentFile(srcDoc, saveDirDoc, "$newBase.$ext")) {
                            count++
                        }
                    }
                }
            }
        }
        return count
    }

    private fun migrateSaveStates(oldRom: Rom, oldBase: String, newBase: String): Int {
        var count = 0
        val stateDirUri = settingsRepository.getSaveStateDirectory(oldRom) ?: return 0
        val stateDirDoc = resolveDirectoryDocumentAccurately(stateDirUri) ?: return 0
        val suffixes = (0..8).map { "ml$it" } + "periodic_autosave.ml"

        for (suffix in suffixes) {
            val srcName = "$oldBase.$suffix"
            val dstName = "$newBase.$suffix"
            val srcDoc = stateDirDoc.findFile(srcName)
            if (srcDoc != null && srcDoc.length() > 0L) {
                if (copyDocumentFile(srcDoc, stateDirDoc, dstName)) {
                    count++
                }
            }
        }
        return count
    }

    private fun copyDocumentFile(srcDoc: DocumentFile, targetDir: DocumentFile, destName: String): Boolean {
        return runCatching {
            if (targetDir.uri.scheme == "file" && !targetDir.uri.path.isNullOrBlank()) {
                val destFile = File(targetDir.uri.path!!, destName)
                context.contentResolver.openInputStream(srcDoc.uri)?.use { input ->
                    FileOutputStream(destFile, false).use { out ->
                        input.copyTo(out)
                        out.flush()
                    }
                } ?: return false
                return destFile.isFile && destFile.length() > 0L
            }

            val dstDoc = targetDir.findFile(destName) ?: targetDir.createFile("*/*", destName) ?: return false
            val outStream = runCatching { context.contentResolver.openOutputStream(dstDoc.uri, "wt") }.getOrNull()
                ?: runCatching { context.contentResolver.openOutputStream(dstDoc.uri, "rwt") }.getOrNull()
                ?: runCatching {
                    val pfd = context.contentResolver.openFileDescriptor(dstDoc.uri, "rw") ?: return@runCatching null
                    try {
                        Os.ftruncate(pfd.fileDescriptor, 0L)
                        ParcelFileDescriptor.AutoCloseOutputStream(pfd)
                    } catch (t: Throwable) {
                        runCatching { pfd.close() }
                        throw t
                    }
                }.getOrNull()
                ?: return false

            context.contentResolver.openInputStream(srcDoc.uri)?.use { input ->
                outStream.use { out ->
                    input.copyTo(out)
                    out.flush()
                }
            } ?: run {
                runCatching { outStream.close() }
                return false
            }
            dstDoc.length() > 0L
        }.getOrDefault(false)
    }

    private fun migrateSaveStateScreenshots(oldUri: Uri, newUri: Uri) {
        val oldHash = oldUri.hashCode().toString()
        val newHash = newUri.hashCode().toString()
        if (oldHash == newHash) return

        val dirs = listOfNotNull(
            runCatching { File(Environment.getExternalStorageDirectory(), "STORM DS/screenshots/savestates") }.getOrNull(),
            File(context.filesDir, "ss_screenshots"),
        )
        for (root in dirs) {
            val oldDir = File(root, oldHash)
            if (oldDir.isDirectory) {
                val newDir = File(root, newHash).apply { mkdirs() }
                oldDir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        runCatching { file.copyTo(File(newDir, file.name), overwrite = true) }
                    }
                }
            }
        }
    }

    private fun migrateSaveStateCustomNames(oldUri: Uri, newUri: Uri) {
        val oldHash = oldUri.hashCode()
        val newHash = newUri.hashCode()
        if (oldHash == newHash) return
        val prefs = context.getSharedPreferences("save_state_names", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val slots = (-1..8).toList() + SaveStateSlot.PERIODIC_AUTO_SAVE_SLOT
        for (slot in slots) {
            val v = prefs.getString("${oldHash}_slot_$slot", null)
            if (!v.isNullOrBlank()) {
                editor.putString("${newHash}_slot_$slot", v)
            }
        }
        editor.apply()
    }

    private fun migrateQuickResumeKeys(oldRom: Rom, newUri: Uri, newFileName: String) {
        val oldUriStr = oldRom.uri.toString()
        val newUriStr = newUri.toString()
        if (oldUriStr == newUriStr) return

        runCatching {
            val quickTs = QuickResumeStore.getQuickSaveTimestamp(context, oldUriStr)
            if (quickTs != null && quickTs > 0L) {
                QuickResumeStore.markQuickSaveUpdated(context, newUriStr, quickTs)
                QuickResumeStore.clearQuickSave(context, oldUriStr)
            }
            val lastEntry = QuickResumeStore.getLastRomEntry(context)
            if (lastEntry != null && lastEntry.uriString == oldUriStr) {
                QuickResumeStore.rememberLastRom(
                    context,
                    oldRom.copy(uri = newUri, fileName = newFileName),
                )
            }
        }
    }

    private suspend fun migratePlayStats(oldUri: Uri, newUri: Uri, title: String) {
        val oldStr = oldUri.toString()
        val newStr = newUri.toString()
        if (oldStr == newStr) return

        runCatching {
            val dao = database.playStatsDao()
            dao.migrateRomStats(oldStr, newStr, title)
        }
        runCatching {
            val prefs = context.getSharedPreferences("storm_play_stats", Context.MODE_PRIVATE)
            val oldMeta = prefs.getString("rom_meta_$oldStr", null)
            if (oldMeta != null) {
                prefs.edit()
                    .putString("rom_meta_$newStr", oldMeta)
                    .remove("rom_meta_$oldStr")
                    .apply()
            }
        }
    }

    private fun deleteDocumentSafely(uri: Uri): Boolean {
        return runCatching {
            if (uri.scheme == "file") {
                val f = uri.path?.let(::File) ?: return false
                return !f.exists() || f.delete()
            }
            val docDeleted = uriHandler.getUriDocument(uri)?.delete() == true
            if (docDeleted) return true
            val directFile = FileUtils.resolveDirectFileFromExternalStorageUri(uri)
            if (directFile != null && directFile.exists()) {
                return directFile.delete()
            }
            uriHandler.getUriDocument(uri)?.exists() != true
        }.getOrDefault(false)
    }

    suspend fun streamToCacheForDirectPlay(
        entry: SgwGameEntry,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): File? = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "sgw_stream_cache").apply { mkdirs() }
        val ext = if (entry.platform == SgwPlatform.DSI || entry.platform == SgwPlatform.DSIWARE || entry.isDsiWare) "dsi" else "nds"
        val safeBase = (entry.fileName ?: entry.title)
            .replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_")
            .trim()
            .ifBlank { "game_${entry.id}" }
            .let { if (it.endsWith(".nds", true) || it.endsWith(".dsi", true) || it.endsWith(".srl", true)) it else "$it.$ext" }
        val cachedTarget = File(cacheDir, "sgw_${entry.id}_${entry.translationReleaseId ?: 0}_$safeBase")
        if (cachedTarget.isFile && cachedTarget.length() >= MIN_VALID_ROM_BYTES) {
            cachedTarget.setLastModified(System.currentTimeMillis())
            return@withContext cachedTarget
        }

        val partFile = File(cacheDir, "dl_${entry.id}_${System.currentTimeMillis()}.part")
        var extractedTemp: File? = null
        try {
            val outcome = apiClient.downloadWithResume(entry, partFile, onProgress) { !isActive }
            if (!outcome.success) return@withContext null
            val (romPayload, _) = prepareRomPayload(partFile, outcome.suggestedFileName, entry)
            extractedTemp = if (romPayload.absolutePath != partFile.absolutePath) romPayload else null
            verifyRomPayload(romPayload)
            if (cachedTarget.exists()) cachedTarget.delete()
            if (!romPayload.renameTo(cachedTarget)) {
                romPayload.copyTo(cachedTarget, overwrite = true)
            }
            cachedTarget.setLastModified(System.currentTimeMillis())
            evictStreamCacheLru(cacheDir, keepFile = cachedTarget)
            cachedTarget
        } catch (t: Throwable) {
            Log.w(TAG, "streamToCacheForDirectPlay failed for ${entry.title}", t)
            null
        } finally {
            runCatching { partFile.delete() }
            runCatching { extractedTemp?.takeIf { it.absolutePath != cachedTarget.absolutePath }?.delete() }
        }
    }

    private fun evictStreamCacheLru(cacheDir: File, keepFile: File) {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() } ?: return
        val maxBytes = 512L * 1024L * 1024L
        var runningBytes = 0L
        files.forEachIndexed { idx, file ->
            runningBytes += file.length()
            if (file.absolutePath != keepFile.absolutePath && (idx >= 6 || runningBytes > maxBytes)) {
                runCatching { file.delete() }
            }
        }
    }
}
