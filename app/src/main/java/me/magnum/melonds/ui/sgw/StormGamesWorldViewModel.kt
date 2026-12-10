package me.magnum.melonds.ui.sgw

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.repositories.RomsRepository
import me.magnum.melonds.sgw.SgwApiClient
import me.magnum.melonds.sgw.SgwCatalogRepository
import me.magnum.melonds.sgw.SgwCatalogSnapshot
import me.magnum.melonds.sgw.SgwDownloadProgress
import me.magnum.melonds.sgw.SgwGameEntry
import me.magnum.melonds.sgw.SgwInstalledMeta
import me.magnum.melonds.sgw.SgwInstalledMetaStore
import me.magnum.melonds.sgw.SgwReplaceResult
import me.magnum.melonds.sgw.SgwUpdateCandidate
import me.magnum.melonds.ui.romlist.boxart.BoxArtRepository
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

enum class SgwStoreTab {
    ALL,
    NDS,
    DSI,
    DSI_ENHANCED,
    TRANSLATIONS,
    UPDATES,
}

@HiltViewModel
class StormGamesWorldViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sgwCatalogRepository: SgwCatalogRepository,
    private val romsRepository: RomsRepository,
    private val boxArtRepository: BoxArtRepository,
    private val installedMetaStore: SgwInstalledMetaStore,
    sgwApiClient: SgwApiClient,
) : ViewModel() {

    val snapshot: StateFlow<SgwCatalogSnapshot> = sgwCatalogRepository.snapshot
    val isLoading: StateFlow<Boolean> = sgwCatalogRepository.isLoading
    val imageHttpClient: OkHttpClient = sgwApiClient.imageHttpClient
    val boxArtIndexReady: StateFlow<Boolean> = boxArtRepository.indexReady

    val installedRoms: StateFlow<List<Rom>> = romsRepository.getRoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val installedMetaByUri: StateFlow<Map<String, SgwInstalledMeta>> = installedMetaStore.metaFlow

    private val _selectedTab = MutableStateFlow(SgwStoreTab.ALL)
    val selectedTab: StateFlow<SgwStoreTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _downloadProgress = MutableStateFlow<SgwDownloadProgress?>(null)
    val downloadProgress: StateFlow<SgwDownloadProgress?> = _downloadProgress.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _highlightedRomUri = MutableStateFlow<String?>(null)
    val highlightedRomUri: StateFlow<String?> = _highlightedRomUri.asStateFlow()

    private val _lastReplaceResult = MutableStateFlow<SgwReplaceResult?>(null)
    val lastReplaceResult: StateFlow<SgwReplaceResult?> = _lastReplaceResult.asStateFlow()

    private var activeJob: Job? = null
    private val operationMutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)

    init {
        boxArtRepository.ensureIndexLoaded()
        refreshCatalog(force = false)
        viewModelScope.launch {
            combine(
                installedRoms,
                romsRepository.observeScanCompletionSequence(),
                installedMetaStore.metaFlow,
            ) { romList, scanSeq, metaMap ->
                Triple(romList, scanSeq, metaMap)
            }
                .drop(1)
                .distinctUntilChanged()
                .collect { (romList, _, _) ->
                    sgwCatalogRepository.recomputeUpdates(romList)
                }
        }
    }

    suspend fun resolveCoverUrl(entry: SgwGameEntry): String? {
        return resolveCoverCandidates(entry).firstOrNull()
    }

    private fun coverEntryKey(entry: SgwGameEntry): String {
        return "${entry.platform.name}_${entry.id}_${entry.codeName.orEmpty()}"
    }

    suspend fun resolveCoverCandidates(entry: SgwGameEntry): List<String> {
        boxArtRepository.awaitSgwCachesReady()
        val entryKey = coverEntryKey(entry)
        val explicitCover = entry.coverUrl?.trim()?.takeIf { it.isNotBlank() }
        if (explicitCover != null) {
            boxArtRepository.markExplicitSgwCoverUrl(explicitCover)
        }
        boxArtRepository.getCachedSgwCoverWinner(entryKey)?.let { cachedWinner ->
            if (explicitCover != null && cachedWinner != explicitCover) {
                return listOf(explicitCover, cachedWinner)
            }
            return listOf(cachedWinner)
        }

        val candidates = LinkedHashSet<String>()
        // Never drop explicit SGW covers.
        if (explicitCover != null) {
            candidates.add(explicitCover)
        }
        val tdb = boxArtRepository.buildGameTdbCoverCandidates(
            codeName = entry.codeName,
            serialId = entry.serialId,
            regions = entry.regions,
            preferThumbnail = true,
        ).filterNot(boxArtRepository::isCoverUrlFailed)
        candidates.addAll(tdb)
        val fastLibretro = boxArtRepository.resolveExactLibretroCoverCandidatesFast(
            entry.title,
            entry.platform,
            entry.regions,
        ).filterNot(boxArtRepository::isCoverUrlFailed)
        if (fastLibretro.isNotEmpty()) {
            candidates.addAll(fastLibretro)
        } else {
            val fullLibretro = boxArtRepository.resolveCoverCandidatesForSgw(
                entry.title,
                entry.platform,
                entry.regions,
            ).filterNot(boxArtRepository::isCoverUrlFailed)
            candidates.addAll(fullLibretro)
        }
        return candidates.toList()
    }

    fun onCoverLoadSuccess(entry: SgwGameEntry, url: String) {
        boxArtRepository.recordSgwCoverWinner(coverEntryKey(entry), url)
    }

    fun onCoverLoadError(entry: SgwGameEntry, url: String) {
        boxArtRepository.recordFailedCoverUrl(url)
    }

    fun selectTab(tab: SgwStoreTab) {
        _selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setHighlightedRomUri(uri: String?) {
        _highlightedRomUri.value = uri
    }

    fun clearLastResult() {
        _lastReplaceResult.value = null
    }

    fun onResume() {
        romsRepository.scanForChanges()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                installedMetaStore.pruneMissingEntries()
            }
            val localRoms = romsRepository.getRoms().firstOrNull().orEmpty()
            sgwCatalogRepository.recomputeUpdates(localRoms)
        }
    }

    fun refreshCatalog(force: Boolean = true) {
        if (force) {
            romsRepository.scanForChanges()
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                installedMetaStore.pruneMissingEntries()
            }
            val localRoms = romsRepository.getRoms().firstOrNull().orEmpty()
            sgwCatalogRepository.refreshCatalog(localRoms, forceRefresh = force)
        }
    }

    fun downloadGame(entry: SgwGameEntry) {
        if (_isBusy.value || operationMutex.isLocked || activeJob?.isActive == true) return
        cancelRequested.set(false)
        activeJob = viewModelScope.launch {
            operationMutex.withLock {
                _isBusy.value = true
                try {
                    val statusText = context.getString(R.string.sgw_downloading_status)
                    _downloadProgress.value = SgwDownloadProgress(
                        entryId = entry.id,
                        title = entry.title,
                        downloadedBytes = 0L,
                        totalBytes = entry.fileSizeBytes,
                        statusText = statusText,
                    )
                    val scanSeqBefore = romsRepository.observeScanCompletionSequence().value
                    var lastProgressMs = 0L
                    val result = sgwCatalogRepository.downloadEntry(
                        entry = entry,
                        onProgress = { dl, total ->
                            val now = SystemClock.elapsedRealtime()
                            if ((total > 0L && dl >= total) || now - lastProgressMs >= 100L) {
                                lastProgressMs = now
                                _downloadProgress.value = SgwDownloadProgress(
                                    entryId = entry.id,
                                    title = entry.title,
                                    downloadedBytes = dl,
                                    totalBytes = total,
                                    statusText = statusText,
                                )
                            }
                        },
                        isCancelled = { cancelRequested.get() },
                    )
                    _downloadProgress.value = null
                    _lastReplaceResult.value = result
                    if (result.success) {
                        val localRoms = awaitRefreshedRomList(result.newRomUri, scanSeqBefore)
                        sgwCatalogRepository.recomputeUpdates(localRoms)
                    }
                } finally {
                    _downloadProgress.value = null
                    _isBusy.value = false
                }
            }
        }
    }

    fun updateInstalledRom(candidate: SgwUpdateCandidate) {
        if (_isBusy.value || operationMutex.isLocked || activeJob?.isActive == true) return
        cancelRequested.set(false)
        activeJob = viewModelScope.launch {
            operationMutex.withLock {
                _isBusy.value = true
                try {
                    val statusText = context.getString(R.string.sgw_updating_migrating_status)
                    _downloadProgress.value = SgwDownloadProgress(
                        entryId = candidate.remoteEntry.id,
                        title = candidate.remoteEntry.title,
                        downloadedBytes = 0L,
                        totalBytes = candidate.remoteEntry.fileSizeBytes,
                        statusText = statusText,
                    )
                    val scanSeqBefore = romsRepository.observeScanCompletionSequence().value
                    var lastProgressMs = 0L
                    val result = sgwCatalogRepository.updateLocalRom(
                        candidate = candidate,
                        onProgress = { dl, total ->
                            val now = SystemClock.elapsedRealtime()
                            if ((total > 0L && dl >= total) || now - lastProgressMs >= 100L) {
                                lastProgressMs = now
                                _downloadProgress.value = SgwDownloadProgress(
                                    entryId = candidate.remoteEntry.id,
                                    title = candidate.remoteEntry.title,
                                    downloadedBytes = dl,
                                    totalBytes = total,
                                    statusText = statusText,
                                )
                            }
                        },
                        isCancelled = { cancelRequested.get() },
                    )
                    _downloadProgress.value = null
                    _lastReplaceResult.value = result
                    if (result.success) {
                        val localRoms = awaitRefreshedRomList(result.newRomUri, scanSeqBefore)
                        sgwCatalogRepository.recomputeUpdates(localRoms)
                    }
                } finally {
                    _downloadProgress.value = null
                    _isBusy.value = false
                }
            }
        }
    }

    internal suspend fun awaitRefreshedRomList(
        expectedUri: android.net.Uri?,
        scanSeqBefore: Long,
    ): List<Rom> {
        withTimeoutOrNull(6_000L) {
            romsRepository.observeScanCompletionSequence().first { it > scanSeqBefore }
        }
        if (expectedUri != null) {
            val matched = withTimeoutOrNull(1_500L) {
                romsRepository.getRoms().first { list ->
                    list.any { it.uri == expectedUri }
                }
            }
            if (matched != null) return matched
        }
        return romsRepository.getRoms().firstOrNull().orEmpty()
    }

    fun cancelDownload() {
        cancelRequested.set(true)
        activeJob?.cancel()
        _downloadProgress.value = null
    }

    override fun onCleared() {
        cancelRequested.set(true)
        activeJob?.cancel()
        super.onCleared()
    }
}
