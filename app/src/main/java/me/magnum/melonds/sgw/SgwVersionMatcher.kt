package me.magnum.melonds.sgw

import me.magnum.melonds.domain.model.rom.Rom
import java.util.Locale

object SgwVersionMatcher {
    private val PAREN_OR_BRACKET = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val EXPLICIT_VERSION_REGEX = Regex("""(?i)(?:^|[\s._\-\[\(])(?:v|ver|rev|build)[\s._-]*\d+(?:\.\d+)*""")
    private val TRANSLATION_VERSION_REGEX = Regex(
        """(?i)(?:^|[\s._\-\[\(])(?:rus|ru|russian|rusub|перевод|русификатор|storm[\s._-]*team)(?:\s*[\]\)]\s*[\(\[]?)?[\s._-]*(?:v|ver|rev)?[\s._-]*(\d+\.\d+(?:\.\d+)*)(?:$|[\s._\-\]\)])"""
    )
    private val EXTRACT_EXPLICIT_VERSION_REGEX = Regex("""(?i)(?:^|[\s._\-\[\(])(?:v|ver|rev)[\s._-]*(\d+(?:\.\d+)*)""")
    private val PAREN_BRACKET_DOTTED_VERSION_REGEX = Regex("""[\(\[]\s*(\d+\.\d+(?:\.\d+)*)\s*[\)\]]""")
    private val EXTRACT_DOTTED_VERSION_REGEX = Regex("""(?:^|[\s._\-\[\(])(\d+\.\d+(?:\.\d+)*)(?:$|[\s._\-\]\)])""")
    private val TRANSLATION_TAG_REGEX = Regex(
        """(?i)(?:^|[\s._\-\[\(\{+,/])(?:rus|ru|russian|rusub|перевод|русификатор|storm[\s._-]*team)(?:$|[\s._\-\]\)\}+,/])"""
    )
    private val CYRILLIC_REGEX = Regex("""[\u0400-\u04FF]""")
    private val CODE_4CHAR_IN_LONG_CODE_REGEX = Regex("""(?:NTR|TWL|USG)-([A-Z0-9]{4})(?:-|$)""", RegexOption.IGNORE_CASE)

    fun normalizeTitle(rawTitle: String): String {
        val withoutExt = rawTitle.replace(Regex("""(?i)\.(nds|dsi|srl|zip|7z|rar)$"""), "")
        val strippedMeta = PAREN_OR_BRACKET.replace(withoutExt, " ")
        val withoutVer = EXPLICIT_VERSION_REGEX.replace(strippedMeta, " ")
        return withoutVer
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
    }

    fun extractVersion(rawNameOrTitle: String): String? {
        val m = TRANSLATION_VERSION_REGEX.find(rawNameOrTitle)
            ?: EXTRACT_EXPLICIT_VERSION_REGEX.find(rawNameOrTitle)
            ?: PAREN_BRACKET_DOTTED_VERSION_REGEX.find(rawNameOrTitle)
            ?: EXTRACT_DOTTED_VERSION_REGEX.find(rawNameOrTitle)
        return m?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    fun baseGameVersion(entry: SgwGameEntry): String {
        return SgwApiClient.stripVersionPrefix(
            entry.gameVersion?.takeIf { it.isNotBlank() } ?: entry.version,
        )
    }

    fun effectiveVersion(entry: SgwGameEntry): String {
        return entry.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
            ?: SgwApiClient.stripVersionPrefix(entry.version)
    }

    fun hasTranslationMarker(rawName: String): Boolean {
        return TRANSLATION_TAG_REGEX.containsMatchIn(rawName) || CYRILLIC_REGEX.containsMatchIn(rawName)
    }

    fun extractRegionsFromRom(gameCode: String, fileName: String, name: String): Set<String> {
        val out = LinkedHashSet<String>()
        for (source in listOf(fileName, name)) {
            if (source.isBlank()) continue
            for (match in PAREN_OR_BRACKET.findAll(source)) {
                val inner = match.value
                for (token in Regex("""[A-Za-z]+""").findAll(inner).map { it.value.uppercase(Locale.ROOT) }) {
                    when (token) {
                        "US", "USA", "U" -> out.add("US")
                        "EU", "EUR", "EUROPE", "E" -> out.add("EU")
                        "JP", "JPN", "JAPAN", "J" -> out.add("JP")
                        "WW", "WORLD", "W" -> out.add("WW")
                        "BR", "BRA", "BRAZIL" -> out.add("BR")
                        "KR", "KOR", "KOREA" -> out.add("KR")
                    }
                }
            }
        }
        val cleanCode = gameCode.trim().uppercase(Locale.ROOT)
        val fourChar = CODE_4CHAR_IN_LONG_CODE_REGEX.find(cleanCode)?.groupValues?.getOrNull(1)
            ?: cleanCode.takeIf { it.length == 4 }
        if (fourChar != null && fourChar.length >= 4) {
            when (fourChar[3]) {
                'E' -> out.add("US")
                'P', 'D', 'F', 'I', 'S', 'U', 'X', 'Y', 'H', 'V' -> out.add("EU")
                'J' -> out.add("JP")
                'W' -> out.add("WW")
                'K' -> out.add("KR")
            }
        }
        return out
    }

    fun normalizeRegionTag(raw: String): String? {
        val u = raw.trim().uppercase(Locale.ROOT)
        return when {
            u == "US" || u == "USA" || u == "U" || "USA" in u -> "US"
            u == "EU" || u == "EUR" || u == "EUROPE" || u == "E" || "EUROPE" in u -> "EU"
            u == "JP" || u == "JPN" || u == "JAPAN" || u == "J" || "JAPAN" in u -> "JP"
            u == "WW" || u == "WORLD" || u == "W" || u == "WLD" || "WORLD" in u -> "WW"
            u == "BR" || u == "BRA" || "BRAZIL" in u || "БРАЗИЛ" in u -> "BR"
            u == "KR" || u == "KOR" || "KOREA" in u || "КОРЕ" in u -> "KR"
            else -> null
        }
    }

    fun compareVersions(a: String?, b: String?): Int {
        val aParts = parseVersionParts(a)
        val bParts = parseVersionParts(b)
        if (aParts.isEmpty() && bParts.isEmpty()) return 0
        if (aParts.isEmpty()) return -1
        if (bParts.isEmpty()) return 1

        val len = maxOf(aParts.size, bParts.size)
        for (i in 0 until len) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    fun isRemoteNewer(localVer: String?, remoteVer: String?): Boolean {
        if (parseVersionParts(remoteVer).isEmpty()) return false
        if (localVer.isNullOrBlank()) {
            return compareVersions("1.0", remoteVer) < 0
        }
        return compareVersions(localVer, remoteVer) < 0
    }

    private fun parseVersionParts(ver: String?): List<Int> {
        if (ver.isNullOrBlank()) return emptyList()
        val clean = ver.trim().removePrefix("v").removePrefix("V")
        return Regex("""\d+""").findAll(clean).mapNotNull { it.value.toIntOrNull() }.toList()
    }

    data class LocalRomDescriptor(
        val id: String,
        val name: String,
        val fileName: String,
        val customName: String? = null,
        val isShortcut: Boolean = false,
        val platform: SgwPlatform = SgwPlatform.NDS,
        val uriString: String = "",
        val gameCode: String = "",
        val hash: String = "",
        val installedMeta: SgwInstalledMeta? = null,
    )

    fun fromRom(
        rom: Rom,
        keyId: String = rom.uri.toString(),
        installedMeta: SgwInstalledMeta? = null,
    ): LocalRomDescriptor {
        val localPlatform = when {
            rom.isDsiWareTitle ||
                rom.isInstalledDsiWareShortcut ||
                rom.fileName.endsWith(".dsi", ignoreCase = true) -> SgwPlatform.DSI
            rom.isDsiEnhanced -> SgwPlatform.DSI_ENHANCED
            else -> SgwPlatform.NDS
        }
        return LocalRomDescriptor(
            id = keyId,
            name = rom.name,
            fileName = rom.fileName,
            customName = rom.config.customName,
            isShortcut = rom.isInstalledDsiWareShortcut,
            platform = localPlatform,
            uriString = rom.uri.toString(),
            gameCode = rom.gameCode,
            hash = rom.retroAchievementsHash,
            installedMeta = installedMeta,
        )
    }

    fun romsToDescriptors(
        localRoms: List<Rom>,
        installedMetaByUri: Map<String, SgwInstalledMeta> = emptyMap(),
    ): List<LocalRomDescriptor> {
        if (localRoms.isEmpty()) return emptyList()
        val metaByFileName = HashMap<String, SgwInstalledMeta>(installedMetaByUri.size)
        for (meta in installedMetaByUri.values) {
            val key = meta.fileName.trim().lowercase(Locale.ROOT)
            if (key.isNotEmpty()) {
                metaByFileName[key] = meta
            }
        }
        return localRoms.mapIndexed { idx, rom ->
            val keyId = "$idx:${rom.fileName}"
            val uriStr = rom.uri.toString()
            val meta = installedMetaByUri[uriStr]
                ?: metaByFileName[rom.fileName.trim().lowercase(Locale.ROOT)]
            fromRom(rom, keyId, meta)
        }
    }

    fun findUpdates(
        localRoms: List<Rom>,
        mainEntries: List<SgwGameEntry>,
        translationEntries: List<SgwGameEntry>,
        installedMetaByUri: Map<String, SgwInstalledMeta> = emptyMap(),
    ): List<SgwUpdateCandidate> {
        if (localRoms.isEmpty()) return emptyList()
        val romById = HashMap<String, Rom>(localRoms.size)
        val descriptors = romsToDescriptors(localRoms, installedMetaByUri)
        descriptors.forEachIndexed { idx, desc ->
            romById[desc.id] = localRoms[idx]
        }
        return findUpdatesForDescriptors(descriptors, mainEntries, translationEntries)
            .mapNotNull { (desc, entry, reason, localVer) ->
                val rom = romById[desc.id] ?: return@mapNotNull null
                SgwUpdateCandidate(rom, localVer, entry, reason)
            }
    }

    data class DescriptorUpdateMatch(
        val descriptor: LocalRomDescriptor,
        val remoteEntry: SgwGameEntry,
        val reason: SgwUpdateReason,
        val localVersion: String?,
    )

    fun isTranslatedCatalogEntry(entry: SgwGameEntry): Boolean {
        return entry.hasTranslation ||
            entry.sourceKind == SgwSourceKind.TRANSLATION ||
            !entry.translationVersion.isNullOrBlank() ||
            !entry.translatorTeam.isNullOrBlank()
    }

    private data class RemoteTargetKey(
        val platformFamily: SgwPlatformFamily,
        val targetIdKey: String,
        val isTranslated: Boolean,
        val translationReleaseId: Int,
    )

    private data class UpdateObservation(
        val descriptor: LocalRomDescriptor,
        val remoteEntry: SgwGameEntry,
        val localVersion: String?,
        val isAlreadyUpToDate: Boolean,
        val candidate: DescriptorUpdateMatch?,
    )

    private fun remoteTargetKey(entry: SgwGameEntry): RemoteTargetKey {
        val translated = isTranslatedCatalogEntry(entry)
        val targetIdKey = if (entry.id > 0) {
            "id:${entry.id}"
        } else {
            "title:${entry.normalizedTitle.ifBlank { normalizeTitle(entry.title) }}"
        }
        return RemoteTargetKey(
            platformFamily = entry.platform.matchFamily,
            targetIdKey = targetIdKey,
            isTranslated = translated,
            translationReleaseId = if (translated) (entry.translationReleaseId ?: 0) else 0,
        )
    }

    private fun fileBaseName(fileName: String): String {
        return fileName.substringAfterLast('/').substringAfterLast('\\')
    }

    fun findUpdatesForDescriptors(
        descriptors: List<LocalRomDescriptor>,
        mainEntries: List<SgwGameEntry>,
        translationEntries: List<SgwGameEntry>,
    ): List<DescriptorUpdateMatch> {
        if (descriptors.isEmpty()) return emptyList()

        val mainByPlatformTitle = mainEntries.groupBy { it.platform.matchFamily to it.normalizedTitle }
        val transByPlatformTitle = translationEntries.groupBy { it.platform.matchFamily to it.normalizedTitle }
        val mainByPlatformId = mainEntries.groupBy { it.platform.matchFamily to it.id }
        val transByPlatformId = translationEntries.groupBy { it.platform.matchFamily to it.id }
        val observationsByTarget = LinkedHashMap<RemoteTargetKey, MutableList<UpdateObservation>>()

        for (desc in descriptors) {
            if (desc.isShortcut) continue
            val baseFileName = fileBaseName(desc.fileName)
            val localDisplay = desc.customName?.takeIf { it.isNotBlank() } ?: desc.name
            val key = normalizeTitle(baseFileName).ifBlank { normalizeTitle(localDisplay) }
            val meta = desc.installedMeta
            if (key.length < 2 && (meta == null || meta.gameId <= 0)) continue

            val localTranslated = (meta?.isTranslated == true) ||
                hasTranslationMarker(baseFileName) ||
                hasTranslationMarker(desc.name)

            val localVer = if (localTranslated) {
                meta?.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: meta?.version?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: extractVersion(baseFileName)
                    ?: extractVersion(desc.name)
            } else {
                meta?.version?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: extractVersion(baseFileName)
                    ?: extractVersion(desc.name)
            }

            val lookupKey = desc.platform.matchFamily to key
            val transCandidates = (if (meta != null && meta.gameId > 0) {
                (transByPlatformId[desc.platform.matchFamily to meta.gameId].orEmpty() +
                    transByPlatformTitle[lookupKey].orEmpty()).distinctBy { Triple(it.platform.matchFamily, it.id, it.translationReleaseId) }
            } else {
                transByPlatformTitle[lookupKey].orEmpty()
            }).filter { it.downloadUrl.isNotBlank() || it.fallbackDownloadUrls.isNotEmpty() }
            val rawMainCandidates = (if (meta != null && meta.gameId > 0) {
                (mainByPlatformId[desc.platform.matchFamily to meta.gameId].orEmpty() +
                    mainByPlatformTitle[lookupKey].orEmpty()).distinctBy { Triple(it.platform.matchFamily, it.id, it.translationReleaseId) }
            } else {
                mainByPlatformTitle[lookupKey].orEmpty()
            }).filter { it.downloadUrl.isNotBlank() || it.fallbackDownloadUrls.isNotEmpty() }
            val mainCandidates = if (localTranslated) {
                rawMainCandidates.filter(::isTranslatedCatalogEntry)
            } else {
                rawMainCandidates.filterNot(::isTranslatedCatalogEntry)
            }

            val transMatch = pickBestMatchingEntry(transCandidates, desc)
            val mainMatch = pickBestMatchingEntry(mainCandidates, desc)

            val observation = evaluateDescriptorObservation(desc, localVer, localTranslated, mainMatch, transMatch)
            if (observation != null) {
                val targetKey = remoteTargetKey(observation.remoteEntry)
                observationsByTarget.getOrPut(targetKey) { ArrayList(2) }.add(observation)
            }
        }

        val updates = ArrayList<DescriptorUpdateMatch>(observationsByTarget.size)
        for (group in observationsByTarget.values) {
            if (group.any { it.isAlreadyUpToDate }) continue
            pickBestUpdateObservation(group)?.let(updates::add)
        }
        return updates
    }

    private fun evaluateDescriptorObservation(
        desc: LocalRomDescriptor,
        localVer: String?,
        localTranslated: Boolean,
        mainMatch: SgwGameEntry?,
        transMatch: SgwGameEntry?,
    ): UpdateObservation? {
        if (localTranslated) {
            if (transMatch != null) {
                val upToDate = matchesLocalHashOrMeta(desc, transMatch) ||
                    !isRemoteNewer(localVer, effectiveVersion(transMatch))
                val cand = if (!upToDate) {
                    DescriptorUpdateMatch(desc, transMatch, SgwUpdateReason.TRANSLATION_UPDATE, localVer)
                } else {
                    null
                }
                return UpdateObservation(desc, transMatch, localVer, upToDate, cand)
            }
            if (mainMatch != null) {
                if (matchesLocalHashOrMeta(desc, mainMatch)) {
                    return UpdateObservation(desc, mainMatch, localVer, isAlreadyUpToDate = true, candidate = null)
                }
                val remoteTransVer = effectiveVersion(mainMatch)
                if (isRemoteNewer(localVer, remoteTransVer)) {
                    val cand = DescriptorUpdateMatch(desc, mainMatch, SgwUpdateReason.TRANSLATION_UPDATE, localVer)
                    return UpdateObservation(desc, mainMatch, localVer, isAlreadyUpToDate = false, candidate = cand)
                }
                val remoteBaseVer = baseGameVersion(mainMatch)
                if (isRemoteNewer(localVer, remoteBaseVer)) {
                    val cand = DescriptorUpdateMatch(desc, mainMatch, SgwUpdateReason.NEWER_VERSION, localVer)
                    return UpdateObservation(desc, mainMatch, localVer, isAlreadyUpToDate = false, candidate = cand)
                }
                return UpdateObservation(desc, mainMatch, localVer, isAlreadyUpToDate = true, candidate = null)
            }
            return null
        }

        // Untranslated ROMs must only receive base game version updates (never 1.0 -> 1.0 translated 1.4).
        if (mainMatch != null) {
            val remoteBaseVer = baseGameVersion(mainMatch)
            val upToDate = matchesLocalHashOrMeta(desc, mainMatch) || !isRemoteNewer(localVer, remoteBaseVer)
            val cand = if (!upToDate) {
                DescriptorUpdateMatch(desc, mainMatch, SgwUpdateReason.NEWER_VERSION, localVer)
            } else {
                null
            }
            return UpdateObservation(desc, mainMatch, localVer, upToDate, cand)
        }
        return null
    }

    private fun pickBestUpdateObservation(observations: List<UpdateObservation>): DescriptorUpdateMatch? {
        val candidates = observations.mapNotNull { obs -> obs.candidate?.let { obs to it } }
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates[0].second
        return candidates.maxWithOrNull { (obsA, candA), (obsB, candB) ->
            val metaIdA = if (obsA.descriptor.installedMeta?.gameId == candA.remoteEntry.id && candA.remoteEntry.id > 0) 1 else 0
            val metaIdB = if (obsB.descriptor.installedMeta?.gameId == candB.remoteEntry.id && candB.remoteEntry.id > 0) 1 else 0
            if (metaIdA != metaIdB) return@maxWithOrNull metaIdA.compareTo(metaIdB)

            val platA = if (obsA.descriptor.platform == candA.remoteEntry.platform) 1 else 0
            val platB = if (obsB.descriptor.platform == candB.remoteEntry.platform) 1 else 0
            if (platA != platB) return@maxWithOrNull platA.compareTo(platB)

            val verCmp = compareVersions(obsA.localVersion ?: "1.0", obsB.localVersion ?: "1.0")
            if (verCmp != 0) return@maxWithOrNull verCmp

            val hasMetaA = if (obsA.descriptor.installedMeta != null) 1 else 0
            val hasMetaB = if (obsB.descriptor.installedMeta != null) 1 else 0
            hasMetaA.compareTo(hasMetaB)
        }?.second
    }

    private fun pickBestMatchingEntry(
        candidates: List<SgwGameEntry>,
        desc: LocalRomDescriptor,
    ): SgwGameEntry? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates[0]

        val metaGameId = desc.installedMeta?.gameId ?: 0
        val localHash = desc.hash.trim()
        val localCode = desc.gameCode.trim().uppercase(Locale.ROOT)
        val baseFileName = fileBaseName(desc.fileName)
        val localDisplay = desc.customName?.takeIf { it.isNotBlank() } ?: desc.name
        val localRegions = (desc.installedMeta?.regions?.mapNotNull(::normalizeRegionTag)?.toSet().orEmpty())
            .ifEmpty { extractRegionsFromRom(desc.gameCode, baseFileName, localDisplay) }

        fun hasDirectFile(e: SgwGameEntry): Boolean =
            e.translationReleaseId != null ||
                e.downloadUrl.contains("/dl/") ||
                e.fallbackDownloadUrls.any { it.contains("/dl/") || !it.endsWith("/api/games/${e.id}/download") }

        return candidates.maxWithOrNull { a, b ->
            val aDl = if (hasDirectFile(a)) 1 else 0
            val bDl = if (hasDirectFile(b)) 1 else 0
            if (aDl != bDl) return@maxWithOrNull aDl.compareTo(bDl)

            val aMeta = if (metaGameId > 0 && a.id == metaGameId) 1 else 0
            val bMeta = if (metaGameId > 0 && b.id == metaGameId) 1 else 0
            if (aMeta != bMeta) return@maxWithOrNull aMeta.compareTo(bMeta)

            val aHash = if (matchesHash(localHash, a)) 1 else 0
            val bHash = if (matchesHash(localHash, b)) 1 else 0
            if (aHash != bHash) return@maxWithOrNull aHash.compareTo(bHash)

            val aCode = if (localCode.length >= 3 && a.codeName?.contains(localCode, ignoreCase = true) == true) 1 else 0
            val bCode = if (localCode.length >= 3 && b.codeName?.contains(localCode, ignoreCase = true) == true) 1 else 0
            if (aCode != bCode) return@maxWithOrNull aCode.compareTo(bCode)

            val aReg = if (localRegions.isNotEmpty() && a.regions.mapNotNull(::normalizeRegionTag).any { it in localRegions }) 1 else 0
            val bReg = if (localRegions.isNotEmpty() && b.regions.mapNotNull(::normalizeRegionTag).any { it in localRegions }) 1 else 0
            if (aReg != bReg) return@maxWithOrNull aReg.compareTo(bReg)

            compareVersions(effectiveVersion(a), effectiveVersion(b))
        }
    }

    private fun matchesHash(localHash: String, remote: SgwGameEntry): Boolean {
        if (localHash.isBlank()) return false
        val clean = localHash.trim()
        val md5 = remote.md5?.trim()
        if (!md5.isNullOrBlank() && clean.equals(md5, ignoreCase = true)) {
            return true
        }
        val crc = remote.crc?.trim()
        if (!crc.isNullOrBlank() && !crc.equals("00000000", ignoreCase = true)) {
            if (clean.equals(crc, ignoreCase = true) || clean.equals(crc.padStart(8, '0'), ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun matchesLocalHashOrMeta(desc: LocalRomDescriptor, remote: SgwGameEntry): Boolean {
        if (matchesHash(desc.hash, remote)) return true
        val meta = desc.installedMeta ?: return false
        if (meta.gameId == remote.id && meta.platform.matchFamily == remote.platform.matchFamily) {
            val remoteReleaseId = remote.translationReleaseId ?: 0
            val metaEffective = meta.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                ?: SgwApiClient.stripVersionPrefix(meta.version)
            val remoteEffective = effectiveVersion(remote)
            if (meta.releaseId > 0 && remoteReleaseId > 0 && meta.releaseId == remoteReleaseId) {
                return !isRemoteNewer(metaEffective, remoteEffective)
            }
            if (meta.isTranslated == remote.hasTranslation && !isRemoteNewer(metaEffective, remoteEffective)) {
                return true
            }
        }
        return false
    }

    fun evaluateEntryStatus(
        entry: SgwGameEntry,
        descriptors: List<LocalRomDescriptor>,
        updates: List<SgwUpdateCandidate>,
    ): Pair<SgwEntryInstallStatus, SgwUpdateCandidate?> {
        val matchingUpdate = updates.firstOrNull { cand ->
            matchesEntryForUpdate(entry, cand.remoteEntry)
        }
        if (matchingUpdate != null) {
            return SgwEntryInstallStatus.UPDATE_AVAILABLE to matchingUpdate
        }
        return if (isEntryInstalledInDescriptors(entry, descriptors)) {
            SgwEntryInstallStatus.INSTALLED to null
        } else {
            SgwEntryInstallStatus.NOT_INSTALLED to null
        }
    }

    fun evaluateEntryStatusForDescriptors(
        entry: SgwGameEntry,
        descriptors: List<LocalRomDescriptor>,
        updates: List<DescriptorUpdateMatch>,
    ): Pair<SgwEntryInstallStatus, DescriptorUpdateMatch?> {
        val matchingUpdate = updates.firstOrNull { cand ->
            matchesEntryForUpdate(entry, cand.remoteEntry)
        }
        if (matchingUpdate != null) {
            return SgwEntryInstallStatus.UPDATE_AVAILABLE to matchingUpdate
        }
        return if (isEntryInstalledInDescriptors(entry, descriptors)) {
            SgwEntryInstallStatus.INSTALLED to null
        } else {
            SgwEntryInstallStatus.NOT_INSTALLED to null
        }
    }

    private fun matchesEntryForUpdate(entry: SgwGameEntry, remoteEntry: SgwGameEntry): Boolean {
        if (remoteEntry.platform.matchFamily != entry.platform.matchFamily || remoteEntry.id != entry.id) return false
        val entryTranslated = isTranslatedCatalogEntry(entry)
        val remoteTranslated = isTranslatedCatalogEntry(remoteEntry)
        if (entryTranslated != remoteTranslated) return false
        if (entryTranslated &&
            entry.translationReleaseId != null &&
            remoteEntry.translationReleaseId != null &&
            remoteEntry.translationReleaseId != entry.translationReleaseId
        ) {
            return false
        }
        return true
    }

    private fun isEntryInstalledInDescriptors(
        entry: SgwGameEntry,
        descriptors: List<LocalRomDescriptor>,
    ): Boolean {
        val isTranslatedEntry = isTranslatedCatalogEntry(entry)
        val entryTargetVer = if (isTranslatedEntry) effectiveVersion(entry) else baseGameVersion(entry)
        val entryRegions = entry.regions.mapNotNull(::normalizeRegionTag).toSet()

        for (desc in descriptors) {
            if (desc.isShortcut || desc.platform.matchFamily != entry.platform.matchFamily) continue

            // Check A: recorded installedMeta
            val meta = desc.installedMeta
            if (meta != null && meta.gameId == entry.id && meta.isTranslated == isTranslatedEntry) {
                if (!isTranslatedEntry) {
                    val metaBaseVer = SgwApiClient.stripVersionPrefix(meta.version)
                    if (!isRemoteNewer(metaBaseVer, entryTargetVer)) {
                        return true
                    }
                } else if (meta.releaseId <= 0 || entry.translationReleaseId == null || entry.translationReleaseId <= 0 || meta.releaseId == entry.translationReleaseId) {
                    val metaEffectiveVer = meta.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                        ?: SgwApiClient.stripVersionPrefix(meta.version)
                    if (!isRemoteNewer(metaEffectiveVer, entryTargetVer)) {
                        return true
                    }
                }
            }

            // Check B: exact MD5 / CRC hash
            if (matchesHash(desc.hash, entry)) {
                return true
            }

            // Check C: exact normalizedTitle / codeName + translation + region + version
            val baseFileName = fileBaseName(desc.fileName)
            val localDisplay = desc.customName?.takeIf { it.isNotBlank() } ?: desc.name
            val localNorm = normalizeTitle(baseFileName).ifBlank { normalizeTitle(localDisplay) }
            val titleMatch = localNorm == entry.normalizedTitle ||
                (desc.gameCode.trim().length >= 3 && entry.codeName?.contains(desc.gameCode.trim(), ignoreCase = true) == true)
            if (!titleMatch) continue

            val localTranslated = (meta?.isTranslated == true) ||
                hasTranslationMarker(baseFileName) ||
                hasTranslationMarker(desc.name)
            // Untranslated original ROMs and translated mods are distinct files and must never cross-match.
            if (isTranslatedEntry != localTranslated) continue

            val localRegions = (meta?.regions?.mapNotNull(::normalizeRegionTag)?.toSet().orEmpty())
                .ifEmpty { extractRegionsFromRom(desc.gameCode, baseFileName, localDisplay) }
            if (localRegions.isNotEmpty() && entryRegions.isNotEmpty() && localRegions.none { it in entryRegions }) {
                continue
            }

            val localVer = if (isTranslatedEntry) {
                meta?.translationVersion?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: meta?.version?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: extractVersion(baseFileName)
                    ?: extractVersion(desc.name)
            } else {
                meta?.version?.let(SgwApiClient::stripVersionPrefix)?.takeIf { it.isNotBlank() }
                    ?: extractVersion(baseFileName)
                    ?: extractVersion(desc.name)
            }

            if (isRemoteNewer(localVer, entryTargetVer)) continue
            val versionMatches = if (localVer.isNullOrBlank()) {
                entryTargetVer.isBlank() || compareVersions("1.0", entryTargetVer) == 0
            } else {
                (entryTargetVer.isBlank() && compareVersions(localVer, "1.0") == 0) ||
                    (entryTargetVer.isNotBlank() && compareVersions(localVer, entryTargetVer) == 0)
            }
            if (versionMatches) {
                return true
            }
        }
        return false
    }
}
