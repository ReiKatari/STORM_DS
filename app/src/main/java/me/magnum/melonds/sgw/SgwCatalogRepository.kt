package me.magnum.melonds.sgw

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.magnum.melonds.domain.model.rom.Rom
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
            val hasCachedCatalog = current.ndsGames.isNotEmpty() ||
                current.dsiGames.isNotEmpty() ||
                current.translations.isNotEmpty()
            if (!forceRefresh && current.fetchedAtEpochMs > 0L && hasCachedCatalog && now - current.fetchedAtEpochMs < 15 * 60_000L) {
                val installedMeta = installedMetaStore.getAll()
                val updates = withContext(Dispatchers.Default) {
                    SgwVersionMatcher.findUpdates(
                        localRoms = localRoms,
                        mainEntries = current.ndsGames + current.dsiGames,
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
                        val ndsDeferred = async { apiClient.fetchGames(SgwPlatform.NDS) }
                        val dsiDeferred = async { apiClient.fetchGames(SgwPlatform.DSI) }
                        val ndsTransDeferred = async { apiClient.fetchTranslatedGames(SgwPlatform.NDS) }
                        val dsiTransDeferred = async { apiClient.fetchTranslatedGames(SgwPlatform.DSI) }

                        val ndsRes = ndsDeferred.await()
                        val dsiRes = dsiDeferred.await()
                        val ndsTransRes = ndsTransDeferred.await()
                        val dsiTransRes = dsiTransDeferred.await()

                        val rawNds = ndsRes.getOrDefault(emptyList())
                            .distinctBy { it.platform to it.id }
                        val rawDsi = dsiRes.getOrDefault(emptyList())
                            .distinctBy { it.platform to it.id }
                        val rawTranslations = (ndsTransRes.getOrDefault(emptyList()) + dsiTransRes.getOrDefault(emptyList()))
                            .distinctBy { it.platform to it.id }

                        val transByPlatformId = rawTranslations.associateBy { it.platform to it.id }
                        val transById = rawTranslations.associateBy { it.id }
                        val mainByPlatformId = (rawNds + rawDsi).associateBy { it.platform to it.id }
                        val mainById = (rawNds + rawDsi).associateBy { it.id }

                        val nds = rawNds.map { main ->
                            val trans = transByPlatformId[main.platform to main.id] ?: transById[main.id]
                            enrichMainWithTranslation(main, trans)
                        }
                        val dsi = rawDsi.map { main ->
                            val trans = transByPlatformId[main.platform to main.id] ?: transById[main.id]
                            enrichMainWithTranslation(main, trans)
                        }
                        val translations = rawTranslations.map { trans ->
                            val main = mainByPlatformId[trans.platform to trans.id] ?: mainById[trans.id]
                            enrichTranslationWithMain(trans, main)
                        }

                        val errors = listOfNotNull(
                            ndsRes.exceptionOrNull()?.message,
                            dsiRes.exceptionOrNull()?.message,
                            ndsTransRes.exceptionOrNull()?.message,
                            dsiTransRes.exceptionOrNull()?.message,
                        )
                        val err = errors.takeIf { nds.isEmpty() && dsi.isEmpty() && translations.isEmpty() }?.firstOrNull()

                        val installedMeta = installedMetaStore.getAll()
                        val updates = withContext(Dispatchers.Default) {
                            SgwVersionMatcher.findUpdates(
                                localRoms = localRoms,
                                mainEntries = nds + dsi,
                                translationEntries = translations,
                                installedMetaByUri = installedMeta,
                            )
                        }
                        SgwCatalogSnapshot(
                            ndsGames = nds,
                            dsiGames = dsi,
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
        if (current.ndsGames.isEmpty() && current.dsiGames.isEmpty() && current.translations.isEmpty()) {
            return
        }
        val installedMeta = installedMetaStore.getAll()
        val updates = withContext(Dispatchers.Default) {
            SgwVersionMatcher.findUpdates(
                localRoms = localRoms,
                mainEntries = current.ndsGames + current.dsiGames,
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
            fileName = trans.fileName?.takeIf { it.isNotBlank() } ?: main.fileName,
        )
    }

    private fun enrichTranslationWithMain(trans: SgwGameEntry, main: SgwGameEntry?): SgwGameEntry {
        if (main == null) return trans
        val combinedUrls = (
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
        return trans.copy(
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
            fileName = trans.fileName?.takeIf { it.isNotBlank() } ?: main.fileName,
        )
    }
}
