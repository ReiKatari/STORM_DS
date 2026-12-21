package me.magnum.melonds.sgw

import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SgwApiClient @Inject constructor() {
    companion object {
        const val BASE_URL = "https://stormgamesworld.ru"
        private const val USER_AGENT = "STORM-DS/9.8.5 (Android)"

        private val REGION_TAG_REGEX = Regex(
            """\[(US|USA|EU|EUR|JP|JPN|WW|WLD|RU|RUS|KOR|CHN|GER|FRA|ITA|SPA|AUS|TWN)\]""",
            RegexOption.IGNORE_CASE,
        )
        private val FULL_PAREN_META_REGEX = Regex(
            """\([^()]*?\s-\s((?:NTR|TWL|USG)-[A-Za-z0-9]{3,5}(?:-[A-Za-z0-9]{2,4})?)\s-\s([0-9A-Fa-f]{4,16})\)""",
            RegexOption.IGNORE_CASE,
        )
        private val CODE_NAME_REGEX = Regex(
            """\b((?:NTR|TWL|USG)-[A-Za-z0-9]{3,5}(?:-[A-Za-z0-9]{2,4})?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val PAREN_SERIAL_HEX_REGEX = Regex(
            """\([^()]*-\s*([0-9A-Fa-f]{6,16})\s*\)""",
            RegexOption.IGNORE_CASE,
        )
        private val LEADING_PEREVOD_REGEX = Regex("""^\s*(?:Перевод|Озвучка)\s*:\s*""", RegexOption.IGNORE_CASE)
        private val DATE_DD_MM_YYYY_REGEX = Regex("""\b\d{2}\.\d{2}\.\d{4}\b""")
        private val HTML_LINE_BREAK_REGEX = Regex("""(?i)<\s*(?:br\s*/?|/p|/div|/li)\s*>""")
        private val HTML_LIST_ITEM_REGEX = Regex("""(?i)<\s*li(?:\s[^>]*)?>""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val NUMERIC_ENTITY_DEC_REGEX = Regex("""&#(\d+);""")
        private val NUMERIC_ENTITY_HEX_REGEX = Regex("""&#[xX]([0-9A-Fa-f]+);""")

        internal data class ParsedModTranslation(
            val translator: String?,
            val version: String?,
            val rawInfo: String?,
        )

        internal data class ModEntryRaw(
            val name: String = "",
            val description: String = "",
            val type: String = "",
            val lang: String = "",
        )

        internal fun stripVersionPrefix(raw: String): String {
            return raw.trim().replaceFirst(Regex("""^[vV]+\s*"""), "").trim()
        }

        internal fun stripHtmlTagsAndEntities(raw: String): String {
            if (raw.isBlank()) return ""
            var text = HTML_LINE_BREAK_REGEX.replace(raw, "\n")
            text = HTML_LIST_ITEM_REGEX.replace(text, "- ")
            text = HTML_TAG_REGEX.replace(text, "")
            text = text
                .replace("&nbsp;", " ", ignoreCase = true)
                .replace("&amp;", "&", ignoreCase = true)
                .replace("&lt;", "<", ignoreCase = true)
                .replace("&gt;", ">", ignoreCase = true)
                .replace("&quot;", "\"", ignoreCase = true)
                .replace("&apos;", "'", ignoreCase = true)
                .replace("&#39;", "'")
                .replace("&ndash;", "-", ignoreCase = true)
                .replace("&mdash;", "-", ignoreCase = true)
            text = NUMERIC_ENTITY_DEC_REGEX.replace(text) { match ->
                val code = match.groupValues[1].toIntOrNull()
                if (code != null && code in 1..0x10FFFF) {
                    if (code in 0x2012..0x2015) "-" else String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            text = NUMERIC_ENTITY_HEX_REGEX.replace(text) { match ->
                val code = match.groupValues[1].toIntOrNull(16)
                if (code != null && code in 1..0x10FFFF) {
                    if (code in 0x2012..0x2015) "-" else String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            return text
                .replace(Regex("""[\u2012\u2013\u2014\u2015]"""), "-")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
        }

        internal fun extractCodeNameAndSerialId(finalTitle: String): Pair<String?, String?> {
            if (finalTitle.isBlank()) return null to null
            val fullMatch = FULL_PAREN_META_REGEX.find(finalTitle)
            if (fullMatch != null) {
                val code = fullMatch.groupValues[1].trim().uppercase()
                val hex = fullMatch.groupValues[2].trim().uppercase()
                return code to hex
            }
            val code = CODE_NAME_REGEX.find(finalTitle)?.groupValues?.getOrNull(1)?.trim()?.uppercase()
            val serial = PAREN_SERIAL_HEX_REGEX.find(finalTitle)?.groupValues?.getOrNull(1)?.trim()?.uppercase()
            return code to serial
        }

        internal fun parseModsTranslationInfo(modsArray: JSONArray?): ParsedModTranslation {
            if (modsArray == null || modsArray.length() == 0) {
                return ParsedModTranslation(null, null, null)
            }
            val entries = ArrayList<ModEntryRaw>(modsArray.length())
            for (i in 0 until modsArray.length()) {
                val modObj = modsArray.optJSONObject(i) ?: continue
                entries.add(
                    ModEntryRaw(
                        name = optCleanStringStatic(modObj, "name"),
                        description = optCleanStringStatic(modObj, "description"),
                        type = optCleanStringStatic(modObj, "type"),
                        lang = optCleanStringStatic(modObj, "lang"),
                    )
                )
            }
            return parseModsTranslationInfo(entries)
        }

        internal fun parseModsTranslationInfo(modsJson: String?): ParsedModTranslation {
            if (modsJson.isNullOrBlank()) return ParsedModTranslation(null, null, null)
            val root = runCatching { JsonParser.parseString(modsJson) }.getOrNull() ?: return ParsedModTranslation(null, null, null)
            if (!root.isJsonArray) return ParsedModTranslation(null, null, null)
            val arr = root.asJsonArray
            val entries = ArrayList<ModEntryRaw>(arr.size())
            for (el in arr) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                fun str(key: String): String {
                    val v = obj.get(key) ?: return ""
                    if (v.isJsonNull) return ""
                    val s = runCatching { v.asString.trim() }.getOrDefault("")
                    return if (s.equals("null", ignoreCase = true)) "" else s
                }
                entries.add(
                    ModEntryRaw(
                        name = str("name"),
                        description = str("description"),
                        type = str("type"),
                        lang = str("lang"),
                    )
                )
            }
            return parseModsTranslationInfo(entries)
        }

        internal fun parseModsTranslationInfo(entries: List<ModEntryRaw>): ParsedModTranslation {
            if (entries.isEmpty()) {
                return ParsedModTranslation(null, null, null)
            }

            var legacyStubInfo: String? = null

            for (entry in entries) {
                val name = entry.name.trim()
                val desc = entry.description.trim()
                val type = entry.type.trim()
                val lang = entry.lang.trim()

                val nameRelevant = name.contains("RUS", ignoreCase = true) ||
                    name.contains("MOD", ignoreCase = true) ||
                    name.contains("Перевод", ignoreCase = true) ||
                    name.contains("Озвучка", ignoreCase = true)
                val isLegacyRusStub = lang.equals("RUS", ignoreCase = true) ||
                    lang.equals("RU", ignoreCase = true)

                if (!nameRelevant && desc.isBlank() && !isLegacyRusStub) {
                    continue
                }

                if (desc.isBlank()) {
                    if (isLegacyRusStub || nameRelevant) {
                        val stubLabel = name.ifBlank {
                            listOf(type, lang).filter { it.isNotBlank() }.joinToString(" ")
                        }
                        if (legacyStubInfo == null && stubLabel.isNotBlank()) {
                            legacyStubInfo = stubLabel
                        }
                    }
                    continue
                }

                val cleaned = LEADING_PEREVOD_REGEX.replace(desc, "").trim()
                if (cleaned.isBlank()) continue

                val sep = when {
                    cleaned.contains(" - ") -> " - "
                    cleaned.contains("-") -> "-"
                    else -> null
                }

                if (sep != null) {
                    val sepIdx = cleaned.indexOf(sep)
                    val translator = cleaned.substring(0, sepIdx).trim().takeIf { it.isNotBlank() }
                    val afterSep = cleaned.substring(sepIdx + sep.length).trim()
                    val openParenIdx = afterSep.indexOf('(')
                    val middleText = (if (openParenIdx >= 0) afterSep.substring(0, openParenIdx) else afterSep).trim()
                    val parenText = if (openParenIdx >= 0) {
                        afterSep.substring(openParenIdx + 1).substringBefore(')').trim()
                    } else {
                        ""
                    }

                    val version = when {
                        DATE_DD_MM_YYYY_REGEX.containsMatchIn(middleText) -> {
                            stripVersionPrefix(parenText).takeIf { it.isNotBlank() }
                        }
                        middleText.isNotBlank() -> {
                            stripVersionPrefix(middleText).takeIf { it.isNotBlank() }
                        }
                        else -> {
                            stripVersionPrefix(parenText).takeIf { it.isNotBlank() }
                        }
                    }
                    return ParsedModTranslation(
                        translator = translator,
                        version = version,
                        rawInfo = desc,
                    )
                }

                val openParenIdx = cleaned.indexOf('(')
                if (openParenIdx >= 0) {
                    val translator = cleaned.substring(0, openParenIdx).trim().takeIf { it.isNotBlank() }
                    val parenText = cleaned.substring(openParenIdx + 1).substringBefore(')').trim()
                    val version = stripVersionPrefix(parenText).takeIf { it.isNotBlank() }
                    return ParsedModTranslation(
                        translator = translator,
                        version = version,
                        rawInfo = desc,
                    )
                }

                return ParsedModTranslation(
                    translator = cleaned,
                    version = null,
                    rawInfo = desc,
                )
            }

            if (legacyStubInfo != null) {
                return ParsedModTranslation(
                    translator = null,
                    version = null,
                    rawInfo = legacyStubInfo,
                )
            }

            return ParsedModTranslation(null, null, null)
        }

        internal data class ResolvedTranslationMeta(
            val hasTranslation: Boolean,
            val translator: String?,
            val translationVersion: String?,
        )

        internal fun resolveParsedTranslation(
            apiTranslator: String?,
            apiTranslationVersion: String?,
            explicitHasTranslation: Boolean,
            modTranslation: ParsedModTranslation,
            sourceKind: SgwSourceKind,
        ): ResolvedTranslationMeta {
            val translator = apiTranslator?.takeIf { it.isNotBlank() } ?: modTranslation.translator
            val explicitVersion = apiTranslationVersion?.let(::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                ?: modTranslation.version
            val hasModTranslation = modTranslation.translator != null ||
                modTranslation.version != null ||
                !modTranslation.rawInfo.isNullOrBlank()
            val hasTrans = explicitHasTranslation ||
                sourceKind == SgwSourceKind.TRANSLATION ||
                translator != null ||
                hasModTranslation
            // Default translated entries with an identified translator/source (e.g. Aliens: Infestation) to 1.0,
            // while keeping bare legacy mod stubs (translator=null, version=null) null until deduplication.
            val translationVersion = explicitVersion
                ?: if (translator != null || sourceKind == SgwSourceKind.TRANSLATION) "1.0" else null
            return ResolvedTranslationMeta(
                hasTranslation = hasTrans,
                translator = translator,
                translationVersion = translationVersion,
            )
        }

        private val DSI_ENHANCED_REGEX = Regex("""(?i)\bdsi[\s\-_]*en[hc]?h?anced\b""")
        private val DSI_WARE_REGEX = Regex("""(?i)\bdsi[\s\-_]*ware\b""")
        private val DSI_EXCLUSIVE_TAG_REGEX = Regex("""(?i)\bdsi[\s\-_]*exclusive\b""")
        private val POKEWALKER_TAG_REGEX = Regex("""(?i)pok[eé]walker""")
        private val TWL_ENHANCED_CODE_REGEX = Regex("""(?i)^TWL-(?![KH])[A-Z0-9]{4}(?:-[A-Z0-9]{2,4})?$""")
        private val TWL_DSIWARE_CODE_REGEX = Regex("""(?i)^TWL-[KH][A-Z0-9]{3}(?:-[A-Z0-9]{2,4})?$""")
        private val HUMAN_SIZE_REGEX = Regex("""^\s*([0-9]+(?:[.,][0-9]+)?)\s*([A-Za-zА-Яа-яЁё]+)\s*$""")
        private val DSI_EXCLUSIVE_CARTRIDGE_TITLES = setOf(
            "system flaw",
            "picture perfect hair salon",
            "foto showdown",
            "face training",
            "hidden photo",
        )

        internal data class ClassifiedPlatform(
            val platform: SgwPlatform,
            val isDsiEnhanced: Boolean,
            val isDsiWare: Boolean,
            val isPokewalker: Boolean,
        )

        internal fun classifyPlatform(
            sourcePlatform: SgwPlatform,
            editions: List<String>,
            finalTitle: String,
            title: String,
            fileName: String?,
            codeName: String?,
            adminComment: String?,
        ): ClassifiedPlatform {
            val hints = buildList {
                addAll(editions)
                if (finalTitle.isNotBlank()) add(finalTitle)
                if (title.isNotBlank()) add(title)
                if (!fileName.isNullOrBlank()) add(fileName)
                if (!adminComment.isNullOrBlank()) add(adminComment)
            }
            val normalizedTitle = SgwVersionMatcher.normalizeTitle(title)
            val cleanCode = codeName?.trim().orEmpty()
            val cleanFile = fileName?.trim()?.lowercase().orEmpty()

            val hasEnhancedTag = hints.any { DSI_ENHANCED_REGEX.containsMatchIn(it) } ||
                (sourcePlatform == SgwPlatform.NDS && TWL_ENHANCED_CODE_REGEX.matches(cleanCode))
            val isDsiEnhanced = sourcePlatform == SgwPlatform.DSI_ENHANCED || hasEnhancedTag

            val hasDsiWareHint = hints.any { DSI_WARE_REGEX.containsMatchIn(it) } ||
                cleanFile.endsWith(".dsi") ||
                cleanFile.endsWith(".app") ||
                cleanFile.endsWith(".tmd") ||
                TWL_DSIWARE_CODE_REGEX.matches(cleanCode)
            val isDsiExclusiveCartridge = hints.any { DSI_EXCLUSIVE_TAG_REGEX.containsMatchIn(it) } ||
                normalizedTitle in DSI_EXCLUSIVE_CARTRIDGE_TITLES
            val isDsiWare = hasDsiWareHint ||
                (sourcePlatform == SgwPlatform.DSI && !isDsiEnhanced && !isDsiExclusiveCartridge)

            val resolvedPlatform = when {
                isDsiEnhanced -> SgwPlatform.DSI_ENHANCED
                isDsiWare || sourcePlatform == SgwPlatform.DSI -> SgwPlatform.DSI
                else -> sourcePlatform
            }

            return ClassifiedPlatform(
                platform = resolvedPlatform,
                isDsiEnhanced = isDsiEnhanced,
                isDsiWare = isDsiWare,
                isPokewalker = false,
            )
        }

        internal fun parseHumanSizeBytes(raw: String): Long {
            val m = HUMAN_SIZE_REGEX.matchEntire(raw) ?: return 0L
            val num = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0L
            if (num <= 0.0) return 0L
            val unit = m.groupValues[2].uppercase()
            val mult = when (unit) {
                "B", "Б" -> 1.0
                "KB", "KIB", "КБ" -> 1024.0
                "MB", "MIB", "МБ" -> 1024.0 * 1024.0
                "GB", "GIB", "ГБ" -> 1024.0 * 1024.0 * 1024.0
                else -> return 0L
            }
            return (num * mult).toLong().coerceAtLeast(0L)
        }

        internal fun readChdV5Sha1(file: File): String? {
            if (!file.isFile || file.length() < 124L) return null
            return runCatching {
                java.io.RandomAccessFile(file, "r").use { raf ->
                    val hdr = ByteArray(124)
                    raf.readFully(hdr)
                    val magic = String(hdr, 0, 8, Charsets.US_ASCII)
                    if (magic != "MComprHD") return@use null
                    val buf = java.nio.ByteBuffer.wrap(hdr).order(java.nio.ByteOrder.BIG_ENDIAN)
                    val headerLen = buf.getInt(8)
                    val version = buf.getInt(12)
                    if (version != 5 || headerLen < 124) return@use null
                    val sb = StringBuilder(40)
                    for (i in 84 until 104) {
                        sb.append(String.format("%02x", hdr[i].toInt() and 0xFF))
                    }
                    sb.toString()
                }
            }.getOrNull()
        }

        internal fun defaultPlatformIdMap(): Map<Int, SgwPlatform> = linkedMapOf(
            SgwPlatform.NDS.platformId to SgwPlatform.NDS,
            SgwPlatform.DSI.platformId to SgwPlatform.DSI,
        )

        private fun optCleanStringStatic(obj: JSONObject, key: String, fallback: String = ""): String {
            if (!obj.has(key) || obj.isNull(key)) return fallback
            val value = obj.optString(key, "").trim()
            return if (value.isEmpty() || value.equals("null", ignoreCase = true)) fallback else value
        }
    }

    private val jsonClient: OkHttpClient by lazy {
        SgwSmartDns.createHttpClient()
            .newBuilder()
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy { SgwSmartDns.createHttpClient() }

    private val imageRequestSemaphore = Semaphore(6)

    val imageHttpClient: OkHttpClient by lazy {
        SgwSmartDns.createFastHttpClient(
            connectTimeoutSec = 5L,
            readTimeoutSec = 8L,
            writeTimeoutSec = 8L,
            callTimeoutSec = 15L,
            maxRequestsPerHost = 12,
        ).newBuilder()
            .addInterceptor(TransientCoverRetryInterceptor(imageRequestSemaphore))
            .build()
    }

    private class TransientCoverRetryInterceptor(
        private val semaphore: Semaphore,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            semaphore.acquire()
            try {
                var lastIo: IOException? = null
                val backoffsMs = longArrayOf(0L, 200L, 450L)
                for (attempt in backoffsMs.indices) {
                    if (chain.call().isCanceled()) {
                        throw IOException("Canceled")
                    }
                    if (backoffsMs[attempt] > 0L) {
                        try {
                            Thread.sleep(backoffsMs[attempt])
                        } catch (ie: InterruptedException) {
                            Thread.currentThread().interrupt()
                            throw IOException("Interrupted", ie)
                        }
                    }
                    try {
                        val response = chain.proceed(request)
                        val transientStatus = response.code == 408 ||
                            response.code == 429 ||
                            response.code in 500..599
                        if (transientStatus && attempt < backoffsMs.lastIndex && !chain.call().isCanceled()) {
                            response.close()
                            continue
                        }
                        return response
                    } catch (e: IOException) {
                        lastIo = e
                        if (chain.call().isCanceled() || attempt == backoffsMs.lastIndex) {
                            throw e
                        }
                    }
                }
                throw lastIo ?: IOException("Cover request failed")
            } finally {
                semaphore.release()
            }
        }
    }

    private data class ParsedTranslationRelease(
        val release: SgwTranslationRelease,
        val isCurrent: Boolean,
        val internalBuild: Int,
    )

    suspend fun resolveDynamicPlatformIds(): Map<SgwPlatform, Int> = withContext(Dispatchers.IO) {
        val resolved = linkedMapOf<SgwPlatform, Int>()
        for (p in SgwPlatform.entries.filter { it.queryApi && it.platformId > 0 }) {
            if (p.platformId > 0) {
                resolved[p] = p.platformId
            }
        }
        runCatching {
            val body = executeGetString("$BASE_URL/api/platforms?all=true")
            val arr = extractArray(body, "platforms", "data", "items")
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optInt("id", 0)
                val name = item.optCleanString("name")
                if (id > 0 && name.isNotBlank()) {
                    val matched = SgwPlatform.fromPlatformIdOrName(id, name)
                    if (matched != null && resolved[matched] == null) {
                        resolved[matched] = id
                    }
                }
            }
        }
        resolved
    }

    suspend fun fetchGames(
        platform: SgwPlatform,
        platformIdOverride: Int = platform.platformId,
    ): Result<List<SgwGameEntry>> = withContext(Dispatchers.IO) {
        if (platformIdOverride <= 0) return@withContext Result.success(emptyList())
        runCatching {
            val url = "$BASE_URL/api/games?platformId=$platformIdOverride"
            val body = executeGetString(url)
            parseGamesResponse(body, platform, SgwSourceKind.MAIN_CATALOG)
        }
    }

    suspend fun fetchTranslatedGames(
        platform: SgwPlatform,
        platformIdOverride: Int = platform.platformId,
        knownPlatformIds: Map<Int, SgwPlatform> = defaultPlatformIdMap(),
    ): Result<List<SgwGameEntry>> = withContext(Dispatchers.IO) {
        if (platformIdOverride <= 0) return@withContext Result.success(emptyList())
        runCatching {
            val url = "$BASE_URL/api/translations?mode=games&platformId=$platformIdOverride&onlyTranslated=true"
            val body = executeGetString(url)
            val arr = extractArray(body, "games", "items", "data")
            val parsed = parseTranslatedArray(arr, forcedPlatform = platform, knownPlatformIds = knownPlatformIds)
            val overviewParsed = runCatching {
                val overviewBody = executeGetString("$BASE_URL/api/translations?mode=overview")
                val overviewArr = extractArray(overviewBody, "translatedGames", "games", "items", "data")
                parseTranslatedArray(overviewArr, forcedPlatform = null, knownPlatformIds = knownPlatformIds)
                    .filter { it.platform == platform || it.platform.matchFamily == platform.matchFamily }
            }.getOrDefault(emptyList())
            if (overviewParsed.isEmpty()) {
                parsed
            } else if (parsed.isEmpty()) {
                overviewParsed
            } else {
                val overviewById = overviewParsed.associateBy { it.id }
                val merged = parsed.map { item ->
                    val ov = overviewById[item.id] ?: return@map item
                    val mergedUrls = (
                        listOfNotNull(
                            (item.translationReleaseId ?: ov.translationReleaseId)?.takeIf { it > 0 }?.let { "$BASE_URL/dl/$it" },
                        ) + listOf(item.downloadUrl) + item.fallbackDownloadUrls + listOf(ov.downloadUrl) + ov.fallbackDownloadUrls
                        ).filter { it.isNotBlank() }.distinct()
                    val primaryDl = mergedUrls.firstOrNull() ?: item.downloadUrl
                    val fallbacks = mergedUrls.drop(1)
                    item.copy(
                        downloadUrl = primaryDl,
                        fallbackDownloadUrl = fallbacks.firstOrNull(),
                        fallbackDownloadUrls = fallbacks,
                        md5 = item.md5?.takeIf { it.isNotBlank() } ?: ov.md5,
                        crc = item.crc?.takeIf { it.isNotBlank() } ?: ov.crc,
                        chdSha1 = item.chdSha1?.takeIf { it.isNotBlank() } ?: ov.chdSha1,
                        fileSizeBytes = if (item.fileSizeBytes > 0L) item.fileSizeBytes else ov.fileSizeBytes,
                        translationReleaseId = item.translationReleaseId ?: ov.translationReleaseId,
                        translationVersion = item.translationVersion?.takeIf { it.isNotBlank() } ?: ov.translationVersion,
                        translatorTeam = item.translatorTeam?.takeIf { it.isNotBlank() } ?: ov.translatorTeam,
                        fileName = item.fileName?.takeIf { it.isNotBlank() } ?: ov.fileName,
                    )
                }
                val seenIds = merged.mapTo(HashSet()) { it.id }
                merged + overviewParsed.filter { it.id !in seenIds }
            }
        }
    }

    private fun parseTranslatedArray(
        arr: JSONArray,
        forcedPlatform: SgwPlatform?,
        knownPlatformIds: Map<Int, SgwPlatform> = defaultPlatformIdMap(),
    ): List<SgwGameEntry> {
        val out = ArrayList<SgwGameEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val platformId = o.optInt("platformId", 0)
            val platformName = o.optCleanString("platformName")
            val resolvedPlatform = forcedPlatform
                ?: knownPlatformIds[platformId]
                ?: SgwPlatform.fromPlatformIdOrName(platformId, platformName)
                ?: continue
            val baseGame = parseGameObject(o, resolvedPlatform, SgwSourceKind.TRANSLATION) ?: continue
            val best = pickBestTranslationRelease(o.optJSONArray("translationReleases"), baseGame.id)
            val resolvedEntry = if (best != null) {
                val orderedUrls = listOfNotNull(
                    best.id.takeIf { it > 0 }?.let { "$BASE_URL/dl/$it" },
                    best.fileUrl.takeIf { it.isNotBlank() }?.let(::resolveUrl),
                    "$BASE_URL/dl/game/${baseGame.id}",
                    "$BASE_URL/api/games/${baseGame.id}/download",
                ).distinct()
                val primaryDl = orderedUrls.first()
                val combinedFallbacks = (orderedUrls.drop(1) + baseGame.fallbackDownloadUrls)
                    .filter { it.isNotBlank() && it != primaryDl }
                    .distinct()
                val bestVersion = stripVersionPrefix(best.version)
                val resolvedTranslator = best.translatorTeam.ifBlank { baseGame.translatorTeam.orEmpty() }
                    .takeIf { it.isNotBlank() }
                val preservedGameVersion = baseGame.gameVersion?.takeIf { it.isNotBlank() }
                    ?: baseGame.version.takeIf { it.isNotBlank() }
                baseGame.copy(
                    version = preservedGameVersion ?: baseGame.version,
                    gameVersion = preservedGameVersion,
                    fileSizeBytes = if (best.fileSizeBytes > 0L) best.fileSizeBytes else baseGame.fileSizeBytes,
                    downloadUrl = primaryDl,
                    fallbackDownloadUrl = combinedFallbacks.firstOrNull(),
                    fallbackDownloadUrls = combinedFallbacks,
                    hasTranslation = true,
                    translatorTeam = resolvedTranslator,
                    translationReleaseId = best.id.takeIf { it > 0 } ?: baseGame.translationReleaseId,
                    isStormTeam = (resolvedTranslator?.contains("STORM", ignoreCase = true) == true) || baseGame.isStormTeam,
                    translationVersion = bestVersion.ifBlank { baseGame.translationVersion.orEmpty() }
                        .takeIf { it.isNotBlank() },
                    translationType = best.translationType?.takeIf { it.isNotBlank() } ?: baseGame.translationType,
                    translationProgress = best.progress ?: baseGame.translationProgress,
                    translationNotes = best.notes.takeIf { it.isNotBlank() } ?: baseGame.translationNotes,
                    fileName = best.fileName?.takeIf { it.isNotBlank() } ?: baseGame.fileName,
                    md5 = best.md5?.takeIf { it.isNotBlank() } ?: baseGame.md5,
                    crc = best.crc?.takeIf { it.isNotBlank() } ?: baseGame.crc,
                    chdSha1 = best.chdSha1?.takeIf { it.isNotBlank() } ?: baseGame.chdSha1,
                )
            } else {
                baseGame
            }
            out.add(resolvedEntry)
        }
        return out
    }

    private fun pickBestTranslationRelease(arr: JSONArray?, gameId: Int): SgwTranslationRelease? {
        if (arr == null || arr.length() == 0) return null
        val candidates = ArrayList<ParsedTranslationRelease>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("isDeleted", false) || o.optCleanString("deletedAt").isNotBlank()) {
                continue
            }
            val id = o.optInt("id", 0)
            val fileUrl = o.optCleanString("fileUrl").ifBlank { o.optCleanString("url") }
            if (fileUrl.isBlank() && id <= 0) continue

            val version = stripVersionPrefix(o.optCleanString("version"))
            val author = o.optCleanString("author")
                .ifBlank { o.optCleanString("translator") }
                .ifBlank { o.optCleanString("team") }
            val translationType = o.optCleanString("translationType")
                .ifBlank { o.optCleanString("type") }
                .takeIf { it.isNotBlank() }
            val progress = parseProgressPercent(o)
            val fileName = o.optCleanString("fileName")
                .ifBlank { o.optCleanString("filename") }
                .ifBlank { o.optCleanString("romFileName") }
                .takeIf { it.isNotBlank() }
            val md5 = o.optCleanString("md5").ifBlank { o.optCleanString("romMd5") }.takeIf { it.isNotBlank() }
            val crc = o.optCleanString("crc").ifBlank { o.optCleanString("crc32") }.takeIf { it.isNotBlank() }
            val chdSha1 = o.optCleanString("chdSha1").ifBlank { o.optCleanString("chd_sha1") }.takeIf { it.isNotBlank() }

            val changelog = stripHtmlTagsAndEntities(o.optCleanString("changelog"))
            val fixes = stripHtmlTagsAndEntities(o.optCleanString("fixes"))
            val combinedChangelogAndFixes = listOf(changelog, fixes)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n")
            val notes = combinedChangelogAndFixes.ifBlank {
                listOf(
                    stripHtmlTagsAndEntities(o.optCleanString("notes")),
                    stripHtmlTagsAndEntities(o.optCleanString("description")),
                ).firstOrNull { it.isNotBlank() }.orEmpty()
            }

            val sizeBytes = o.optLong("fileSizeBytes", 0L).takeIf { it > 0L }
                ?: o.optLong("fileSize", 0L).takeIf { it > 0L }
                ?: o.optLong("sizeBytes", 0L)
            val updatedAt = o.optCleanString("updatedAt").ifBlank { o.optCleanString("createdAt") }
            val isCurrent = o.optBoolean("isCurrent", false)
            val internalBuild = o.optInt("internalBuild", 0)

            candidates.add(
                ParsedTranslationRelease(
                    release = SgwTranslationRelease(
                        id = id,
                        gameId = o.optInt("gameId", gameId),
                        version = version,
                        translatorTeam = author,
                        notes = notes,
                        fileUrl = fileUrl,
                        fileSizeBytes = sizeBytes,
                        updatedAt = updatedAt,
                        translationType = translationType,
                        progress = progress,
                        fileName = fileName,
                        md5 = md5,
                        crc = crc,
                        chdSha1 = chdSha1,
                    ),
                    isCurrent = isCurrent,
                    internalBuild = internalBuild,
                )
            )
        }
        return candidates.maxWithOrNull { a, b ->
            val currentCmp = a.isCurrent.compareTo(b.isCurrent)
            if (currentCmp != 0) return@maxWithOrNull currentCmp
            val verCmp = SgwVersionMatcher.compareVersions(a.release.version, b.release.version)
            if (verCmp != 0) return@maxWithOrNull verCmp
            val buildCmp = a.internalBuild.compareTo(b.internalBuild)
            if (buildCmp != 0) return@maxWithOrNull buildCmp
            a.release.id.compareTo(b.release.id)
        }?.release
    }

    private fun parseProgressPercent(o: JSONObject): Int? {
        if (!o.has("progress") || o.isNull("progress")) return null
        val raw = o.opt("progress")
        return when (raw) {
            is Number -> raw.toInt().takeIf { it in 0..100 }
            is String -> raw.trim().removeSuffix("%").trim().toIntOrNull()?.takeIf { it in 0..100 }
            else -> null
        }
    }

    data class DownloadOutcome(
        val success: Boolean,
        val file: File? = null,
        val suggestedFileName: String? = null,
        val httpStatusCode: Int? = null,
        val errorMessage: String? = null,
    )

    suspend fun downloadWithResume(
        entry: SgwGameEntry,
        partFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        val urls = (
            listOf(entry.downloadUrl) +
                entry.fallbackDownloadUrls +
                listOfNotNull(entry.fallbackDownloadUrl)
            )
            .filter { it.isNotBlank() }
            .distinct()
        if (urls.isEmpty()) {
            return@withContext DownloadOutcome(success = false, errorMessage = "No download URL available")
        }

        var lastError = "Download failed"
        var lastStatus: Int? = null
        var all404 = true
        val activeCall = AtomicReference<Call?>(null)
        val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            activeCall.get()?.cancel()
        }

        val releaseTag = "${entry.translationReleaseId ?: 0}:${entry.translationVersion ?: entry.version}:${entry.fileSizeBytes}"
        val partMetaFile = File(partFile.parentFile, "${partFile.name}.rid")
        if (partFile.exists()) {
            val prevTag = runCatching { partMetaFile.readText().trim() }.getOrDefault("")
            if (prevTag != releaseTag) {
                partFile.delete()
            }
        }
        runCatching {
            partFile.parentFile?.mkdirs()
            partMetaFile.writeText(releaseTag)
        }

        try {
            for ((urlIndex, targetUrl) in urls.withIndex()) {
                if (urlIndex > 0) {
                    partFile.delete()
                }
                if (isCancelled() || !currentCoroutineContext().isActive) {
                    return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                }

                // Fresh download: probe Range support and race 4 concurrent slices when >= 4 MB.
                if (!partFile.exists() || partFile.length() == 0L) {
                    val probe = ParallelRangeDownloader.probeUrl(downloadClient, targetUrl, USER_AGENT)
                    if (probe.httpCode == 404 || probe.httpCode == 403 || probe.httpCode == 410) {
                        lastStatus = probe.httpCode
                        lastError = "HTTP ${probe.httpCode}"
                        continue
                    }
                    if (probe.ok) {
                        all404 = false
                    }
                    if (probe.ok &&
                        probe.supportsRange &&
                        probe.totalBytes >= ParallelRangeDownloader.DEFAULT_PARALLEL_THRESHOLD_BYTES
                    ) {
                        val parallelOk = ParallelRangeDownloader.downloadParallelToFile(
                            client = downloadClient,
                            url = targetUrl,
                            targetFile = partFile,
                            totalBytes = probe.totalBytes,
                            maxChunks = ParallelRangeDownloader.DEFAULT_MAX_CHUNKS,
                            userAgent = USER_AGENT,
                            onProgress = onProgress,
                            isCancelled = isCancelled,
                        )
                        if (isCancelled() || !currentCoroutineContext().isActive) {
                            return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                        }
                        if (parallelOk && partFile.isFile && partFile.length() > 0L && (entry.fileSizeBytes <= 0L || partFile.length() == entry.fileSizeBytes)) {
                            partMetaFile.delete()
                            val suggested = probe.suggestedFileName
                                ?: entry.fileName?.trim()?.takeIf { it.isNotBlank() }
                                ?: inferFilenameFromUrl(targetUrl, entry)
                            return@withContext DownloadOutcome(
                                success = true,
                                file = partFile,
                                suggestedFileName = suggested,
                                httpStatusCode = probe.httpCode ?: 206,
                            )
                        }
                    }
                }

                var useRange = true
                for (attempt in 0..1) {
                    if (isCancelled() || !currentCoroutineContext().isActive) {
                        activeCall.get()?.cancel()
                        return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                    }

                    var existingBytes = if (useRange && partFile.exists()) partFile.length() else 0L
                    val reqBuilder = Request.Builder()
                        .url(targetUrl)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "*/*")
                        .header("Accept-Encoding", "identity")
                    if (existingBytes > 0L) {
                        reqBuilder.header("Range", "bytes=$existingBytes-")
                    }

                    val call = downloadClient.newCall(reqBuilder.build())
                    activeCall.set(call)
                    if (isCancelled() || !currentCoroutineContext().isActive) {
                        call.cancel()
                        return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                    }

                    var retryWithoutRange = false
                    try {
                        call.execute().use { response ->
                            lastStatus = response.code
                            if (response.code != 404) {
                                all404 = false
                            }
                            if (response.code == 416) {
                                partFile.delete()
                                existingBytes = 0L
                                if (useRange) {
                                    useRange = false
                                    retryWithoutRange = true
                                    return@use
                                }
                                lastError = "HTTP 416"
                                return@use
                            }
                            if (!response.isSuccessful && response.code != 206) {
                                if ((response.code == 404 || response.code == 403 || response.code == 410) && partFile.exists()) {
                                    partFile.delete()
                                }
                                lastError = "HTTP ${response.code}"
                                return@use
                            }

                            val body = response.body ?: run {
                                lastError = "Empty response body"
                                return@use
                            }

                            val contentType = (response.header("Content-Type") ?: body.contentType()?.toString())
                                .orEmpty()
                                .lowercase()
                            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                                partFile.delete()
                                lastError = "Unexpected response type: $contentType"
                                return@use
                            }

                            val appendMode = response.code == 206 && existingBytes > 0L
                            if (!appendMode && existingBytes > 0L) {
                                partFile.delete()
                                existingBytes = 0L
                            }

                            val contentLength = body.contentLength()
                            val totalBytes = if (contentLength > 0L) existingBytes + contentLength else entry.fileSizeBytes
                            val dispName = parseFileNameFromHeaders(
                                xFilename = response.header("X-Filename"),
                                contentDisposition = response.header("Content-Disposition"),
                            )
                                ?: entry.fileName?.trim()?.takeIf { it.isNotBlank() }
                                ?: inferFilenameFromUrl(response.request.url.toString(), entry)

                            partFile.parentFile?.mkdirs()
                            body.byteStream().use { input ->
                                BufferedOutputStream(
                                    FileOutputStream(partFile, appendMode),
                                    ParallelRangeDownloader.IO_BUFFER_BYTES,
                                ).use { output ->
                                    val buf = ByteArray(ParallelRangeDownloader.IO_BUFFER_BYTES)
                                    var copied = existingBytes
                                    var lastEmitMs = 0L
                                    onProgress(copied, totalBytes)
                                    while (true) {
                                        if (isCancelled() || !currentCoroutineContext().isActive) {
                                            call.cancel()
                                            throw CancellationException("Cancelled by user")
                                        }
                                        val read = input.read(buf)
                                        if (read < 0) break
                                        output.write(buf, 0, read)
                                        copied += read
                                        val nowMs = System.nanoTime() / 1_000_000L
                                        if (nowMs - lastEmitMs >= ParallelRangeDownloader.PROGRESS_THROTTLE_MS ||
                                            (totalBytes > 0L && copied >= totalBytes)
                                        ) {
                                            lastEmitMs = nowMs
                                            onProgress(copied, totalBytes)
                                        }
                                    }
                                    output.flush()
                                    onProgress(copied, totalBytes)
                                }
                            }

                            if (partFile.length() <= 0L) {
                                lastError = "Downloaded file is empty"
                                return@use
                            }
                            if (entry.fileSizeBytes > 0L && partFile.length() != entry.fileSizeBytes) {
                                partFile.delete()
                                lastError = "Size mismatch (${partFile.length()} != ${entry.fileSizeBytes})"
                                return@use
                            }
                            partMetaFile.delete()

                            return@withContext DownloadOutcome(
                                success = true,
                                file = partFile,
                                suggestedFileName = dispName,
                                httpStatusCode = response.code,
                            )
                        }
                    } catch (e: CancellationException) {
                        call.cancel()
                        return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                    } catch (t: Throwable) {
                        all404 = false
                        lastError = t.message ?: t::class.java.simpleName
                        if (isCancelled() || !currentCoroutineContext().isActive) {
                            call.cancel()
                            return@withContext DownloadOutcome(success = false, errorMessage = "Cancelled by user")
                        }
                    } finally {
                        activeCall.compareAndSet(call, null)
                    }

                    if (!retryWithoutRange) {
                        break
                    }
                }
            }
        } finally {
            completionHandle?.dispose()
        }

        if (all404) {
            return@withContext DownloadOutcome(
                success = false,
                httpStatusCode = 404,
                errorMessage = "File is missing on server (HTTP 404)",
            )
        }

        DownloadOutcome(
            success = false,
            httpStatusCode = lastStatus,
            errorMessage = lastError,
        )
    }

    private suspend fun executeGetString(url: String): String {
        val backoffs = longArrayOf(0L, 250L, 600L)
        var lastError: IOException? = null
        for (attempt in backoffs.indices) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("Cancelled")
            }
            if (backoffs[attempt] > 0L) {
                delay(backoffs[attempt])
            }
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            val call = jsonClient.newCall(request)
            val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
                call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (response.isSuccessful) {
                        return response.body?.string().orEmpty()
                    }
                    val transient = response.code == 408 || response.code == 429 || response.code in 500..599
                    val err = IOException("HTTP ${response.code} for $url")
                    if (!transient || attempt == backoffs.lastIndex) {
                        throw err
                    }
                    lastError = err
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt == backoffs.lastIndex || !currentCoroutineContext().isActive) {
                    throw e
                }
            } finally {
                completionHandle?.dispose()
            }
        }
        throw lastError ?: IOException("HTTP request failed for $url")
    }

    internal fun parseGamesResponse(raw: String, platform: SgwPlatform, sourceKind: SgwSourceKind): List<SgwGameEntry> {
        val arr = extractArray(raw, "games", "items", "data")
        val out = ArrayList<SgwGameEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseGameObject(o, platform, sourceKind)?.let(out::add)
        }
        return out
    }

    private fun parseGameObject(o: JSONObject, platform: SgwPlatform, sourceKind: SgwSourceKind): SgwGameEntry? {
        if (o.has("fileExists") && !o.optBoolean("fileExists", true) && !o.optBoolean("hasFile", false)) {
            return null
        }
        val variantsArr = o.optJSONArray("variants")
        val variantsExplicitlyEmpty = o.has("variants") && (variantsArr == null || variantsArr.length() == 0)
        val variantUrls = buildList {
            if (variantsArr != null) {
                for (vIdx in 0 until variantsArr.length()) {
                    val vObj = variantsArr.optJSONObject(vIdx) ?: continue
                    val u = vObj.optCleanString("downloadUrl").ifBlank { vObj.optCleanString("url") }
                    if (u.isNotBlank()) add(resolveUrl(u))
                }
            }
        }
        val id = o.optInt("id", 0)
        val title = o.optCleanString("title")
            .ifBlank { o.optCleanString("correctTitle") }
            .ifBlank { o.optCleanString("correctTitle2") }
            .ifBlank { o.optCleanString("name") }
            .ifBlank { o.optCleanString("finalTitle") }
        if (id <= 0 || title.isBlank()) return null

        val finalTitle = o.optCleanString("finalTitle").ifBlank { title }
        val regions = extractRegions(o, finalTitle)
        val (parsedCodeName, parsedSerialId) = extractCodeNameAndSerialId(finalTitle)
        val codeName = o.optCleanString("codeName").ifBlank { parsedCodeName.orEmpty() }.takeIf { it.isNotBlank() }
        val serialId = o.optCleanString("serialId").ifBlank { parsedSerialId.orEmpty() }.takeIf { it.isNotBlank() }

        val rawCover = o.optCleanString("cover")
            .ifBlank { o.optCleanString("coverUrl") }
            .ifBlank { o.optCleanString("boxArtUrl") }
        val coverUrl = rawCover.takeIf { it.isNotBlank() }?.let(::resolveUrl)

        val rawGameVersion = stripVersionPrefix(
            o.optCleanString("gameVersion").ifBlank { o.optCleanString("version") }
        )
        val version = rawGameVersion

        val size = o.optLong("fileSize", 0L).takeIf { it > 0L }
            ?: o.optLong("sizeBytes", 0L).takeIf { it > 0L }
            ?: o.optLong("fileSizeBytes", 0L).takeIf { it > 0L }
            ?: parseHumanSizeBytes(o.optCleanString("size"))

        val editionsArr = o.optJSONArray("editions")
        val editions = if (editionsArr != null && editionsArr.length() > 0) {
            buildList(editionsArr.length()) {
                for (i in 0 until editionsArr.length()) {
                    val ed = editionsArr.optString(i, "").trim()
                    if (ed.isNotEmpty() && !ed.equals("null", ignoreCase = true)) {
                        add(ed)
                    }
                }
            }.distinct()
        } else {
            emptyList()
        }
        val adminComment = o.optCleanString("adminComment").takeIf { it.isNotBlank() }

        val modsArray = o.optJSONArray("mods")
        val hasMods = modsArray != null && modsArray.length() > 0
        val modTranslation = parseModsTranslationInfo(modsArray)

        val apiTranslator = o.optCleanString("translator")
            .ifBlank { o.optCleanString("team") }
            .ifBlank { o.optCleanString("author") }
            .takeIf { it.isNotBlank() }
        val apiTransVersion = o.optCleanString("translationVersion")
            .ifBlank { o.optCleanString("rusVersion") }
            .takeIf { it.isNotBlank() }

        val md5 = o.optCleanString("md5").ifBlank { o.optCleanString("romMd5") }.takeIf { it.isNotBlank() }
        val crc = o.optCleanString("crc").ifBlank { o.optCleanString("crc32") }.takeIf { it.isNotBlank() }
        val chdSha1 = o.optCleanString("chdSha1").ifBlank { o.optCleanString("chd_sha1") }.takeIf { it.isNotBlank() }
        val fileName = o.optCleanString("fileName")
            .ifBlank { o.optCleanString("filename") }
            .ifBlank { o.optCleanString("romFileName") }
            .takeIf { it.isNotBlank() }

        val resolvedTrans = resolveParsedTranslation(
            apiTranslator = apiTranslator,
            apiTranslationVersion = apiTransVersion,
            explicitHasTranslation = o.optBoolean("hasTranslation", false),
            modTranslation = modTranslation,
            sourceKind = sourceKind,
        )
        val translator = resolvedTrans.translator
        val hasTrans = resolvedTrans.hasTranslation
        val translationVersion = resolvedTrans.translationVersion

        val releaseId = o.optInt("latestReleaseId", o.optInt("releaseId", 0)).takeIf { it > 0 }
        val fallbackStatic = o.optCleanString("fileUrl")
            .ifBlank { o.optCleanString("url") }
            .takeIf { it.isNotBlank() }
            ?.let(::resolveUrl)
        if (sourceKind == SgwSourceKind.MAIN_CATALOG && variantsExplicitlyEmpty && releaseId == null && fallbackStatic.isNullOrBlank()) {
            return null
        }

        val orderedUrls = LinkedHashSet<String>()
        if (releaseId != null) orderedUrls.add("$BASE_URL/dl/$releaseId")
        if (!fallbackStatic.isNullOrBlank()) orderedUrls.add(fallbackStatic)
        if (sourceKind == SgwSourceKind.MAIN_CATALOG) {
            if (hasTrans || hasMods) orderedUrls.add("$BASE_URL/dl/game/$id")
            variantUrls.forEach { orderedUrls.add(it) }
            orderedUrls.add("$BASE_URL/api/games/$id/download")
            orderedUrls.add("$BASE_URL/dl/game/$id")
        } else {
            orderedUrls.add("$BASE_URL/dl/game/$id")
            variantUrls.forEach { orderedUrls.add(it) }
            orderedUrls.add("$BASE_URL/api/games/$id/download")
        }
        val primaryDl = orderedUrls.firstOrNull() ?: "$BASE_URL/api/games/$id/download"
        val fallbackUrls = orderedUrls.drop(1).filter { it.isNotBlank() && it != primaryDl }.distinct()

        val classified = classifyPlatform(
            sourcePlatform = platform,
            editions = editions,
            finalTitle = finalTitle,
            title = title,
            fileName = fileName,
            codeName = codeName,
            adminComment = adminComment,
        )

        return SgwGameEntry(
            id = id,
            title = title,
            normalizedTitle = SgwVersionMatcher.normalizeTitle(title),
            platform = classified.platform,
            version = version,
            releaseYear = o.optInt("year", 0).takeIf { it > 1990 },
            fileSizeBytes = size,
            coverUrl = coverUrl,
            downloadUrl = primaryDl,
            fallbackDownloadUrl = fallbackUrls.firstOrNull(),
            sourceKind = sourceKind,
            hasTranslation = hasTrans,
            translatorTeam = translator,
            translationReleaseId = releaseId,
            isStormTeam = translator?.contains("STORM", ignoreCase = true) == true,
            regions = regions,
            codeName = codeName,
            serialId = serialId,
            translationVersion = translationVersion,
            fallbackDownloadUrls = fallbackUrls,
            md5 = md5,
            crc = crc,
            chdSha1 = chdSha1,
            fileName = fileName,
            gameVersion = rawGameVersion.takeIf { it.isNotBlank() },
            isDsiEnhanced = classified.isDsiEnhanced,
            isDsiWare = classified.isDsiWare,
            isPokewalker = classified.isPokewalker,
            editions = editions,
        )
    }

    private fun extractRegions(o: JSONObject, finalTitle: String): List<String> {
        val arr = o.optJSONArray("regions")
        if (arr != null && arr.length() > 0) {
            val fromArray = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty() && !item.equals("null", ignoreCase = true)) {
                    fromArray.add(item)
                }
            }
            if (fromArray.isNotEmpty()) return fromArray.distinct()
        }
        val regionLabel = o.optCleanString("regionLabel")
        if (regionLabel.isNotBlank()) {
            val split = regionLabel.split(Regex("""[,/|]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (split.isNotEmpty()) return split
        }
        if (finalTitle.isNotBlank()) {
            val tags = REGION_TAG_REGEX.findAll(finalTitle)
                .map { it.groupValues[1].uppercase() }
                .distinct()
                .toList()
            if (tags.isNotEmpty()) return tags
        }
        return emptyList()
    }

    private fun JSONObject.optCleanString(key: String, fallback: String = ""): String {
        return optCleanStringStatic(this, key, fallback)
    }

    private fun resolveUrl(raw: String): String {
        val trimmed = raw.trim().let { u ->
            val qIdx = u.indexOf('?')
            val pathPart = if (qIdx >= 0) u.substring(0, qIdx) else u
            val queryPart = if (qIdx >= 0) u.substring(qIdx) else ""
            pathPart.replace(" ", "%20").replace("[", "%5B").replace("]", "%5D").replace("#", "%23") + queryPart.replace(" ", "%20")
        }
        return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "$BASE_URL${if (trimmed.startsWith("/")) trimmed else "/$trimmed"}"
        }
    }

    private fun extractArray(raw: String, vararg keys: String): JSONArray {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) return JSONArray(trimmed)
        if (trimmed.startsWith("{")) {
            val obj = JSONObject(trimmed)
            for (k in keys) {
                val arr = obj.optJSONArray(k)
                if (arr != null) return arr
            }
            return JSONArray()
        }
        throw IOException("Unexpected non-JSON SGW response")
    }

    private fun parseFileNameFromHeaders(xFilename: String?, contentDisposition: String?): String? {
        xFilename?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            val decoded = decodeHeaderFilename(raw)
            if (decoded.isNotBlank()) return decoded
        }
        return parseContentDispositionFilename(contentDisposition)
    }

    private fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val extMatch = Regex("""filename\*\s*=\s*(?:[A-Za-z0-9_-]+)?''([^;\r\n]+)""", RegexOption.IGNORE_CASE).find(header)
        if (extMatch != null) {
            val decoded = decodeHeaderFilename(extMatch.groupValues[1])
            if (decoded.isNotBlank()) return decoded
        }
        val quotedMatch = Regex("""filename\s*=\s*"([^"\r\n]+)"""", RegexOption.IGNORE_CASE).find(header)
        if (quotedMatch != null) {
            val decoded = decodeHeaderFilename(quotedMatch.groupValues[1])
            if (decoded.isNotBlank()) return decoded
        }
        val plainMatch = Regex("""filename\s*=\s*([^;\r\n"]+)""", RegexOption.IGNORE_CASE).find(header)
        if (plainMatch != null) {
            val decoded = decodeHeaderFilename(plainMatch.groupValues[1])
            if (decoded.isNotBlank()) return decoded
        }
        return null
    }

    private fun decodeHeaderFilename(raw: String): String {
        val trimmed = raw.trim().trim('"')
        val decoded = if ('%' in trimmed) {
            runCatching { URLDecoder.decode(trimmed.replace("+", "%2B"), "UTF-8") }.getOrDefault(trimmed)
        } else {
            trimmed
        }
        return decoded.substringAfterLast('/').substringAfterLast('\\').trim()
    }

    private fun inferFilenameFromUrl(url: String, entry: SgwGameEntry): String {
        val tail = url.substringBefore('?').substringAfterLast('/').trim()
        if (
            tail.endsWith(".nds", true) ||
            tail.endsWith(".dsi", true) ||
            tail.endsWith(".srl", true) ||
            tail.endsWith(".zip", true) ||
            tail.endsWith(".7z", true) ||
            tail.endsWith(".rar", true)
        ) {
            return tail
        }
        val safeBase = entry.title.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "game_${entry.id}" }
        val ext = if (entry.platform.isDsiFamily) "dsi" else "nds"
        return "$safeBase.$ext"
    }
}
