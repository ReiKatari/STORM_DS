package me.magnum.melonds.sgw

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.magnum.melonds.domain.model.rom.Rom
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SgwCatalogRepository @Inject constructor(
    private val apiClient: SgwApiClient,
    private val replacementManager: RomFileReplacementManager,
    private val installedMetaStore: SgwInstalledMetaStore,
) {
    private val _snapshot = MutableStateFlow(SgwCatalogSnapshot())
    val snapshot: StateFlow<SgwCatalogSnapshot> = _snapshot.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val refreshMutex = Mutex()

    suspend fun refreshCatalog(localRoms: List<Rom>, forceRefresh: Boolean = false): SgwCatalogSnapshot {
        return refreshMutex.withLock {
            val current = _snapshot.value
            val now = System.currentTimeMillis()
            val hasCachedCatalog = current.allCatalogGames.isNotEmpty() ||
                current.ndsGames.isNotEmpty() ||
                current.dsiGames.isNotEmpty() ||
                current.dsiEnhancedGames.isNotEmpty() ||
                current.translations.isNotEmpty()
            if (!forceRefresh && current.fetchedAtEpochMs > 0L && hasCachedCatalog && now - current.fetchedAtEpochMs < 15 * 60_000L) {
                val installedMeta = installedMetaStore.getAll()
                val mainEntries = current.allCatalogGames.ifEmpty {
                    mergeByPlatformAndId(current.ndsGames + current.dsiGames + current.dsiEnhancedGames)
                }
                val updates = withContext(Dispatchers.Default) {
                    SgwVersionMatcher.findUpdates(
                        localRoms = localRoms,
                        mainEntries = mainEntries,
                        translationEntries = current.translations,
                        installedMetaByUri = installedMeta,
                    )
                }
                val updated = current.copy(updates = updates)
                _snapshot.value = updated
                return@withLock updated
            }

            _isLoading.value = true
            try {
                val fetched = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val platformIds = apiClient.resolveDynamicPlatformIds()
                        val idToPlatform = platformIds.entries.associate { (plat, pid) -> pid to plat }
                        val activePlatforms = platformIds.entries.filter { it.value > 0 }

                        val mainDeferreds = activePlatforms.map { (plat, pid) ->
                            async { apiClient.fetchGames(plat, pid) }
                        }
                        val transDeferreds = activePlatforms.map { (plat, pid) ->
                            async { apiClient.fetchTranslatedGames(plat, pid, idToPlatform) }
                        }

                        val mainResults = mainDeferreds.awaitAll()
                        val transResults = transDeferreds.awaitAll()

                        val rawMain = mergeByPlatformAndId(
                            mainResults.flatMap { it.getOrDefault(emptyList()) },
                        )
                        val rawTranslations = mergeByPlatformAndId(
                            transResults.flatMap { it.getOrDefault(emptyList()) },
                        )

                        val transByPlatformId = rawTranslations.associateBy { it.platform to it.id }
                        val transById = rawTranslations.associateBy { it.id }
                        val mainByPlatformId = rawMain.associateBy { it.platform to it.id }
                        val mainById = rawMain.associateBy { it.id }

                        val allCatalog = deduplicateCatalogEntries(
                            rawMain.map { main ->
                                val trans = transByPlatformId[main.platform to main.id] ?: transById[main.id]
                                enrichMainWithTranslation(main, trans)
                            },
                        )
                        val translations = deduplicateCatalogEntries(
                            rawTranslations.map { trans ->
                                val main = mainByPlatformId[trans.platform to trans.id] ?: mainById[trans.id]
                                enrichTranslationWithMain(trans, main)
                            },
                        )

                        val nds = allCatalog.filter { it.platform == SgwPlatform.NDS }
                        val dsi = allCatalog.filter { it.platform == SgwPlatform.DSI }
                        val dsiEnhanced = allCatalog.filter { it.platform == SgwPlatform.DSI_ENHANCED || it.isDsiEnhanced }

                        val errors = (mainResults + transResults).mapNotNull { it.exceptionOrNull()?.message }
                        val err = errors.takeIf { allCatalog.isEmpty() && translations.isEmpty() }?.firstOrNull()

                        val installedMeta = installedMetaStore.getAll()
                        val updates = withContext(Dispatchers.Default) {
                            SgwVersionMatcher.findUpdates(
                                localRoms = localRoms,
                                mainEntries = allCatalog,
                                translationEntries = translations,
                                installedMetaByUri = installedMeta,
                            )
                        }
                        SgwCatalogSnapshot(
                            ndsGames = nds,
                            dsiGames = dsi,
                            dsiEnhancedGames = dsiEnhanced,
                            allCatalogGames = allCatalog,
                            translations = translations,
                            updates = updates,
                            fetchedAtEpochMs = if (errors.isEmpty()) System.currentTimeMillis() else 0L,
                            errorMessage = err,
                        )
                    }
                }
                _snapshot.value = fetched
                fetched
            } finally {
                _isLoading.value = false
            }
        }
    }

    suspend fun recomputeUpdates(localRoms: List<Rom>) {
        val current = _snapshot.value
        val hasAny = current.allCatalogGames.isNotEmpty() ||
            current.ndsGames.isNotEmpty() ||
            current.dsiGames.isNotEmpty() ||
            current.dsiEnhancedGames.isNotEmpty() ||
            current.translations.isNotEmpty()
        if (!hasAny) {
            return
        }
        val installedMeta = installedMetaStore.getAll()
        val mainEntries = current.allCatalogGames.ifEmpty {
            mergeByPlatformAndId(current.ndsGames + current.dsiGames + current.dsiEnhancedGames)
        }
        val updates = withContext(Dispatchers.Default) {
            SgwVersionMatcher.findUpdates(
                localRoms = localRoms,
                mainEntries = mainEntries,
                translationEntries = current.translations,
                installedMetaByUri = installedMeta,
            )
        }
        _snapshot.value = current.copy(updates = updates)
    }

    suspend fun downloadEntry(
        entry: SgwGameEntry,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): SgwReplaceResult {
        return replacementManager.downloadNewRom(entry, onProgress, isCancelled)
    }

    suspend fun updateLocalRom(
        candidate: SgwUpdateCandidate,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): SgwReplaceResult {
        return replacementManager.downloadAndReplaceRom(
            oldRom = candidate.localRom,
            entry = candidate.remoteEntry,
            onProgress = onProgress,
            isCancelled = isCancelled,
        )
    }

    private fun enrichMainWithTranslation(main: SgwGameEntry, trans: SgwGameEntry?): SgwGameEntry {
        if (trans == null) return main
        val combinedUrls = (
            listOfNotNull(trans.translationReleaseId?.takeIf { it > 0 }?.let { "${SgwApiClient.BASE_URL}/dl/$it" }) +
                listOf(trans.downloadUrl) +
                trans.fallbackDownloadUrls +
                listOfNotNull(trans.fallbackDownloadUrl) +
                listOf(main.downloadUrl) +
                main.fallbackDownloadUrls +
                listOfNotNull(main.fallbackDownloadUrl) +
                listOfNotNull(
                    trans.translationReleaseId?.takeIf { it > 0 }?.let { "${SgwApiClient.BASE_URL}/dl/$it" },
                    "${SgwApiClient.BASE_URL}/dl/game/${main.id}",
                    "${SgwApiClient.BASE_URL}/api/games/${main.id}/download",
                )
            )
            .filter { it.isNotBlank() }
            .distinct()
        val primaryUrl = combinedUrls.firstOrNull() ?: main.downloadUrl
        val fallbacks = combinedUrls.drop(1)
        val preservedGameVersion = main.gameVersion?.takeIf { it.isNotBlank() }
            ?: main.version.takeIf { it.isNotBlank() }
            ?: trans.gameVersion?.takeIf { it.isNotBlank() }
        return main.copy(
            version = preservedGameVersion ?: main.version,
            gameVersion = preservedGameVersion,
            coverUrl = main.coverUrl?.takeIf { it.isNotBlank() } ?: trans.coverUrl?.takeIf { it.isNotBlank() },
            downloadUrl = primaryUrl,
            fallbackDownloadUrl = fallbacks.firstOrNull(),
            fallbackDownloadUrls = fallbacks,
            hasTranslation = true,
            translationReleaseId = trans.translationReleaseId ?: main.translationReleaseId,
            translatorTeam = trans.translatorTeam?.takeIf { it.isNotBlank() } ?: main.translatorTeam,
            translationVersion = trans.translationVersion?.takeIf { it.isNotBlank() } ?: main.translationVersion,
            translationType = trans.translationType?.takeIf { it.isNotBlank() } ?: main.translationType,
            translationProgress = trans.translationProgress ?: main.translationProgress,
            translationNotes = trans.translationNotes?.takeIf { it.isNotBlank() } ?: main.translationNotes,
            isStormTeam = trans.isStormTeam || main.isStormTeam,
            fileSizeBytes = if (main.fileSizeBytes > 0L) main.fileSizeBytes else trans.fileSizeBytes,
            regions = main.regions.ifEmpty { trans.regions },
            codeName = main.codeName ?: trans.codeName,
            serialId = main.serialId ?: trans.serialId,
            md5 = trans.md5 ?: main.md5,
            crc = trans.crc ?: main.crc,
            chdSha1 = trans.chdSha1 ?: main.chdSha1,
            fileName = trans.fileName?.takeIf { it.isNotBlank() } ?: main.fileName,
            isDsiEnhanced = main.isDsiEnhanced || trans.isDsiEnhanced,
            isDsiWare = main.isDsiWare || trans.isDsiWare,
            isPokewalker = main.isPokewalker || trans.isPokewalker,
            editions = main.editions.ifEmpty { trans.editions },
        )
    }

    private fun enrichTranslationWithMain(trans: SgwGameEntry, main: SgwGameEntry?): SgwGameEntry {
        if (main == null) return trans
        val combinedUrls = (
            listOfNotNull(trans.translationReleaseId?.takeIf { it > 0 }?.let { "${SgwApiClient.BASE_URL}/dl/$it" }) +
                listOf(trans.downloadUrl) +
                trans.fallbackDownloadUrls +
                listOfNotNull(trans.fallbackDownloadUrl) +
                listOf(main.downloadUrl) +
                main.fallbackDownloadUrls +
                listOfNotNull(main.fallbackDownloadUrl)
            )
            .filter { it.isNotBlank() }
            .distinct()
        val primaryUrl = combinedUrls.firstOrNull() ?: trans.downloadUrl
        val fallbacks = combinedUrls.drop(1)
        val resolvedGameVersion = trans.gameVersion?.takeIf { it.isNotBlank() }
            ?: main.gameVersion?.takeIf { it.isNotBlank() }
            ?: main.version.takeIf { it.isNotBlank() }
            ?: trans.version
        val resolvedPlatform = main.platform
        return trans.copy(
            coverUrl = trans.coverUrl?.takeIf { it.isNotBlank() } ?: main.coverUrl?.takeIf { it.isNotBlank() },
            platform = resolvedPlatform,
            codeName = trans.codeName ?: main.codeName,
            serialId = trans.serialId ?: main.serialId,
            regions = trans.regions.ifEmpty { main.regions },
            version = resolvedGameVersion,
            gameVersion = resolvedGameVersion.takeIf { it.isNotBlank() },
            translationVersion = trans.translationVersion?.takeIf { it.isNotBlank() } ?: main.translationVersion,
            fileSizeBytes = if (trans.fileSizeBytes > 0L) trans.fileSizeBytes else main.fileSizeBytes,
            downloadUrl = primaryUrl,
            fallbackDownloadUrl = fallbacks.firstOrNull(),
            fallbackDownloadUrls = fallbacks,
            md5 = trans.md5 ?: main.md5,
            crc = trans.crc ?: main.crc,
            chdSha1 = trans.chdSha1 ?: main.chdSha1,
            fileName = trans.fileName?.takeIf { it.isNotBlank() } ?: main.fileName,
            isDsiEnhanced = trans.isDsiEnhanced || main.isDsiEnhanced,
            isDsiWare = trans.isDsiWare || main.isDsiWare,
            isPokewalker = trans.isPokewalker || main.isPokewalker,
            editions = trans.editions.ifEmpty { main.editions },
        )
    }

    private data class BaseGroupKey(
        val platform: SgwPlatform,
        val normalizedTitle: String,
        val regionKey: String,
        val baseVersion: String,
    )

    private data class TranslationVariantKey(
        val translatorKey: String,
        val translationVersion: String,
    )

    companion object {
        private fun mergeByPlatformAndId(entries: List<SgwGameEntry>): List<SgwGameEntry> {
            if (entries.size <= 1) return entries
            val grouped = LinkedHashMap<Pair<SgwPlatform, Int>, MutableList<SgwGameEntry>>(entries.size)
            for (entry in entries) {
                grouped.getOrPut(entry.platform to entry.id) { ArrayList() }.add(entry)
            }
            return grouped.values.map(::mergeDuplicates)
        }

        internal fun deduplicateCatalogEntries(entries: List<SgwGameEntry>): List<SgwGameEntry> {
            if (entries.size <= 1) {
                return entries.map(::normalizeTranslatedVersion)
            }

            val byBaseGroup = LinkedHashMap<BaseGroupKey, MutableList<SgwGameEntry>>()
            for (entry in entries) {
                val regionKey = entry.regions
                    .mapNotNull(SgwVersionMatcher::normalizeRegionTag)
                    .distinct()
                    .sorted()
                    .joinToString(",")
                val baseVer = SgwVersionMatcher.baseGameVersion(entry).ifBlank { "1.0" }
                val key = BaseGroupKey(
                    platform = entry.platform,
                    normalizedTitle = entry.normalizedTitle,
                    regionKey = regionKey,
                    baseVersion = baseVer,
                )
                byBaseGroup.getOrPut(key) { ArrayList() }.add(entry)
            }

            val out = ArrayList<SgwGameEntry>(entries.size)
            for (group in byBaseGroup.values) {
                val untranslated = ArrayList<SgwGameEntry>()
                val translated = ArrayList<SgwGameEntry>()
                for (item in group) {
                    if (SgwVersionMatcher.isTranslatedCatalogEntry(item)) {
                        translated.add(item)
                    } else {
                        untranslated.add(item)
                    }
                }

                if (untranslated.isNotEmpty()) {
                    out.add(mergeDuplicates(untranslated))
                }

                if (translated.isNotEmpty()) {
                    val rich = translated.filterNot(::isBareLegacyStub)
                    val activeTranslated = if (rich.isNotEmpty()) rich else translated
                    val byVariant = LinkedHashMap<TranslationVariantKey, MutableList<SgwGameEntry>>()
                    for (item in activeTranslated) {
                        val tKey = item.translatorTeam?.trim()?.lowercase(Locale.ROOT).orEmpty()
                        val vKey = item.translationVersion
                            ?.let(SgwApiClient::stripVersionPrefix)
                            ?.takeIf { it.isNotBlank() }
                            ?: "1.0"
                        byVariant.getOrPut(TranslationVariantKey(tKey, vKey)) { ArrayList() }.add(item)
                    }
                    for (variantGroup in byVariant.values) {
                        out.add(normalizeTranslatedVersion(mergeDuplicates(variantGroup)))
                    }
                }
            }
            return out
        }

        private fun isBareLegacyStub(entry: SgwGameEntry): Boolean {
            return entry.hasTranslation &&
                entry.translatorTeam.isNullOrBlank() &&
                entry.translationVersion.isNullOrBlank() &&
                entry.translationReleaseId == null
        }

        private fun normalizeTranslatedVersion(entry: SgwGameEntry): SgwGameEntry {
            if (!SgwVersionMatcher.isTranslatedCatalogEntry(entry)) return entry
            val clean = entry.translationVersion
                ?.let(SgwApiClient::stripVersionPrefix)
                ?.takeIf { it.isNotBlank() }
                ?: "1.0"
            return if (clean == entry.translationVersion) entry else entry.copy(translationVersion = clean)
        }

        private fun mergeDuplicates(group: List<SgwGameEntry>): SgwGameEntry {
            if (group.size == 1) return group[0]
            val best = group.maxWithOrNull(compareBy<SgwGameEntry> { entryRichnessScore(it) }.thenBy { -it.id })
                ?: group[0]

            val mergedUrls = group
                .flatMap { listOf(it.downloadUrl) + it.fallbackDownloadUrls + listOfNotNull(it.fallbackDownloadUrl) }
                .filter { it.isNotBlank() }
                .distinct()
            val primaryUrl = best.downloadUrl.takeIf { it.isNotBlank() } ?: mergedUrls.firstOrNull().orEmpty()
            val fallbackUrls = mergedUrls.filter { it != primaryUrl }

            return best.copy(
                downloadUrl = primaryUrl,
                fallbackDownloadUrl = fallbackUrls.firstOrNull(),
                fallbackDownloadUrls = fallbackUrls,
                codeName = best.codeName ?: group.firstNotNullOfOrNull { it.codeName?.takeIf(String::isNotBlank) },
                serialId = best.serialId ?: group.firstNotNullOfOrNull { it.serialId?.takeIf(String::isNotBlank) },
                coverUrl = best.coverUrl ?: group.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) },
                fileSizeBytes = if (best.fileSizeBytes > 0L) best.fileSizeBytes else group.maxOf { it.fileSizeBytes },
                md5 = best.md5 ?: group.firstNotNullOfOrNull { it.md5?.takeIf(String::isNotBlank) },
                crc = best.crc ?: group.firstNotNullOfOrNull { it.crc?.takeIf(String::isNotBlank) },
                chdSha1 = best.chdSha1 ?: group.firstNotNullOfOrNull { it.chdSha1?.takeIf(String::isNotBlank) },
                fileName = best.fileName ?: group.firstNotNullOfOrNull { it.fileName?.takeIf(String::isNotBlank) },
                regions = best.regions.ifEmpty { group.firstOrNull { it.regions.isNotEmpty() }?.regions.orEmpty() },
                releaseYear = best.releaseYear ?: group.firstNotNullOfOrNull { it.releaseYear },
                translationReleaseId = best.translationReleaseId ?: group.firstNotNullOfOrNull { it.translationReleaseId },
                translationType = best.translationType ?: group.firstNotNullOfOrNull { it.translationType?.takeIf(String::isNotBlank) },
                translationProgress = best.progressOrDefault(group),
                translationNotes = best.translationNotes ?: group.firstNotNullOfOrNull { it.translationNotes?.takeIf(String::isNotBlank) },
                isDsiEnhanced = group.any { it.isDsiEnhanced },
                isDsiWare = group.any { it.isDsiWare },
                isPokewalker = group.any { it.isPokewalker },
                editions = best.editions.ifEmpty { group.firstOrNull { it.editions.isNotEmpty() }?.editions.orEmpty() },
            )
        }

        private fun SgwGameEntry.progressOrDefault(group: List<SgwGameEntry>): Int? {
            return translationProgress ?: group.firstNotNullOfOrNull { it.translationProgress }
        }

        private fun entryRichnessScore(entry: SgwGameEntry): Int {
            var score = 0
            if (entry.isStormTeam) score += 16
            if (!entry.translatorTeam.isNullOrBlank()) score += 8
            if (!entry.translationVersion.isNullOrBlank()) score += 4
            if (entry.translationReleaseId != null) score += 8
            if (!entry.codeName.isNullOrBlank()) score += 4
            if (!entry.serialId.isNullOrBlank()) score += 2
            if (!entry.coverUrl.isNullOrBlank()) score += 2
            if (entry.fileSizeBytes > 0L) score += 2
            if (!entry.md5.isNullOrBlank() || !entry.crc.isNullOrBlank() || !entry.chdSha1.isNullOrBlank()) score += 2
            if (!entry.fileName.isNullOrBlank()) score += 1
            return score
        }
    }
}
