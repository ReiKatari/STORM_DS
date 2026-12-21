package me.magnum.melonds.ui.sgw

import me.magnum.melonds.ui.common.StormModalDialog

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.StormDropdownOption
import me.magnum.melonds.ui.common.StormIconDropdown
import me.magnum.melonds.ui.common.sgwPlatformIconRes
import me.magnum.melonds.ui.common.sgwRegionIconRes
import me.magnum.melonds.ui.common.sgwSourceTeamIconRes
import me.magnum.melonds.ui.common.sgwStoreTabIconRes
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.sgw.SgwApiClient
import me.magnum.melonds.sgw.SgwCatalogSnapshot
import me.magnum.melonds.sgw.SgwDownloadProgress
import me.magnum.melonds.sgw.SgwEntryInstallStatus
import me.magnum.melonds.sgw.SgwGameEntry
import me.magnum.melonds.sgw.SgwInstalledMeta
import me.magnum.melonds.sgw.SgwPlatform
import me.magnum.melonds.sgw.SgwReplaceResult
import me.magnum.melonds.sgw.SgwUpdateCandidate
import me.magnum.melonds.sgw.SgwUpdateReason
import me.magnum.melonds.sgw.SgwVersionMatcher
import me.magnum.melonds.ui.common.StormColorPill
import me.magnum.melonds.ui.common.StormPillPalette
import me.magnum.melonds.ui.common.UnifiedBackButton
import me.magnum.melonds.ui.common.WatermelonRowSeparator
import me.magnum.melonds.ui.common.bouncingClickable
import me.magnum.melonds.ui.common.rememberStormPillPalette
import me.magnum.melonds.ui.romlist.composables.DsBoxArtAspectRatio
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import okhttp3.OkHttpClient
import java.util.Locale

private sealed interface SgwSourceFilter {
    data object All : SgwSourceFilter
    data object StormTeam : SgwSourceFilter
    data object Translations : SgwSourceFilter
    data object Installed : SgwSourceFilter
    data class Team(val teamName: String) : SgwSourceFilter
}

private enum class SgwRegionFilter(val tag: String?, val labelRes: Int?) {
    ALL(null, R.string.sgw_filter_all_regions),
    US("US", null),
    EU("EU", null),
    JP("JP", null),
    WW("WW", null),
    BRA("BR", null),
    KOR("KR", null),
}

private enum class SgwSortMode(val labelRes: Int) {
    TITLE_ASC(R.string.sgw_sort_title_asc),
    TITLE_DESC(R.string.sgw_sort_title_desc),
    TRANSLATIONS_FIRST(R.string.sgw_sort_translations_first),
    INSTALLED_FIRST(R.string.sgw_sort_installed_first),
    SIZE_DESC(R.string.sgw_sort_size_desc),
    SIZE_ASC(R.string.sgw_sort_size_asc),
}

private sealed interface SgwSelectedItem {
    val key: String
    val entry: SgwGameEntry
    val updateCandidate: SgwUpdateCandidate?
    val installStatus: SgwEntryInstallStatus

    data class Catalog(
        override val key: String,
        override val entry: SgwGameEntry,
        override val installStatus: SgwEntryInstallStatus,
        override val updateCandidate: SgwUpdateCandidate?,
    ) : SgwSelectedItem

    data class Update(
        override val key: String,
        val candidate: SgwUpdateCandidate,
    ) : SgwSelectedItem {
        override val entry: SgwGameEntry get() = candidate.remoteEntry
        override val updateCandidate: SgwUpdateCandidate get() = candidate
        override val installStatus: SgwEntryInstallStatus get() = SgwEntryInstallStatus.UPDATE_AVAILABLE
    }
}

private fun entryStableKey(entry: SgwGameEntry): String {
    return "${entry.sourceKind}_${entry.platform.name}_${entry.id}_${entry.translationReleaseId ?: 0}"
}

private fun sgwPlatformPillColors(platform: SgwPlatform, pills: StormPillPalette): Pair<Color, Color> {
    return when (platform) {
        SgwPlatform.NDS -> pills.cyanBg to pills.cyanText
        SgwPlatform.DSI, SgwPlatform.DSIWARE -> pills.purpleBg to pills.purpleText
        SgwPlatform.DSI_ENHANCED -> pills.amberBg to pills.amberText
    }
}

@Composable
fun StormGamesWorldScreen(
    snapshot: SgwCatalogSnapshot,
    isLoading: Boolean,
    selectedTab: SgwStoreTab,
    searchQuery: String,
    downloadProgress: SgwDownloadProgress?,
    isBusy: Boolean = downloadProgress != null,
    highlightedRomUri: String? = null,
    lastReplaceResult: SgwReplaceResult?,
    installedRoms: List<Rom> = emptyList(),
    installedMetaByUri: Map<String, SgwInstalledMeta> = emptyMap(),
    boxArtIndexReady: Boolean = false,
    imageHttpClient: OkHttpClient? = null,
    resolveCoverUrl: suspend (SgwGameEntry) -> String? = { it.coverUrl },
    resolveCoverCandidates: suspend (SgwGameEntry) -> List<String> = { entry ->
        listOfNotNull(resolveCoverUrl(entry)?.takeIf { it.isNotBlank() })
    },
    onCoverLoadSuccess: (SgwGameEntry, String) -> Unit = { _, _ -> },
    onCoverLoadError: (SgwGameEntry, String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onSelectTab: (SgwStoreTab) -> Unit,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onDownloadEntry: (SgwGameEntry) -> Unit,
    onUpdateRom: (SgwUpdateCandidate) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissResult: () -> Unit,
) {
    val colors = watermelon
    val pills = rememberStormPillPalette()
    val context = LocalContext.current

    val sgwImageLoader = remember(context, imageHttpClient) {
        Coil.imageLoader(context).newBuilder()
            .apply {
                if (imageHttpClient != null) {
                    okHttpClient(imageHttpClient)
                }
            }
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    val localDescriptors by produceState(
        initialValue = emptyList<SgwVersionMatcher.LocalRomDescriptor>(),
        installedRoms,
        installedMetaByUri,
    ) {
        value = withContext(Dispatchers.Default) {
            SgwVersionMatcher.romsToDescriptors(installedRoms, installedMetaByUri)
        }
    }

    var statusFilter by remember { mutableStateOf<SgwSourceFilter>(SgwSourceFilter.All) }
    var regionFilter by remember { mutableStateOf(SgwRegionFilter.ALL) }
    var sortMode by remember { mutableStateOf(SgwSortMode.TITLE_ASC) }
    var showSortDialog by remember { mutableStateOf(false) }
    var selectedItemKey by remember { mutableStateOf<String?>(null) }

    val totalCatalogCount = if (snapshot.allCatalogGames.isNotEmpty()) {
        snapshot.allCatalogGames.size
    } else {
        (snapshot.ndsGames + snapshot.dsiGames + snapshot.dsiEnhancedGames)
            .distinctBy { it.platform to it.id }
            .size
    }
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    val hasActiveFilter = statusFilter != SgwSourceFilter.All ||
        regionFilter != SgwRegionFilter.ALL ||
        q.isNotBlank()

    // Filter + evaluate status + sort off the main thread so rapid badge/ROM matching never drops frames
    val evaluatedCatalogItems by produceState(
        initialValue = emptyList<SgwSelectedItem.Catalog>(),
        snapshot,
        selectedTab,
        q,
        statusFilter,
        regionFilter,
        sortMode,
        localDescriptors,
    ) {
        value = withContext(Dispatchers.Default) {
            if (selectedTab == SgwStoreTab.UPDATES) {
                emptyList()
            } else {
                val allCatalog = snapshot.allCatalogGames.ifEmpty {
                    (snapshot.ndsGames + snapshot.dsiGames + snapshot.dsiEnhancedGames)
                        .distinctBy { it.platform to it.id }
                }
                val raw = when (selectedTab) {
                    SgwStoreTab.ALL -> allCatalog
                    SgwStoreTab.NDS -> snapshot.ndsGames
                    SgwStoreTab.DSI -> snapshot.dsiGames
                    SgwStoreTab.DSI_ENHANCED -> snapshot.dsiEnhancedGames
                    SgwStoreTab.TRANSLATIONS -> snapshot.translations
                    SgwStoreTab.UPDATES -> emptyList()
                }
                val mapped = raw
                    .distinctBy { entryStableKey(it) }
                    .mapNotNull { entry ->
                    if (q.isNotBlank() && !entry.matchesQuery(q)) return@mapNotNull null
                    if (!entry.matchesRegionFilter(regionFilter)) return@mapNotNull null
                    val (status, updCandidate) = SgwVersionMatcher.evaluateEntryStatus(
                        entry = entry,
                        descriptors = localDescriptors,
                        updates = snapshot.updates,
                    )
                    val statusOk = when (val flt = statusFilter) {
                        SgwSourceFilter.All -> true
                        SgwSourceFilter.StormTeam -> entry.isStormTeam
                        SgwSourceFilter.Translations -> entry.hasTranslation
                        SgwSourceFilter.Installed ->
                            status == SgwEntryInstallStatus.INSTALLED ||
                                status == SgwEntryInstallStatus.UPDATE_AVAILABLE
                        is SgwSourceFilter.Team ->
                            entry.translatorTeam?.trim().equals(flt.teamName, ignoreCase = true)
                    }
                    if (!statusOk) return@mapNotNull null
                    SgwSelectedItem.Catalog(
                        key = entryStableKey(entry),
                        entry = entry,
                        installStatus = status,
                        updateCandidate = updCandidate,
                    )
                }
                when (sortMode) {
                    SgwSortMode.TITLE_ASC -> mapped.sortedBy { it.entry.title.lowercase(Locale.ROOT) }
                    SgwSortMode.TITLE_DESC -> mapped.sortedByDescending { it.entry.title.lowercase(Locale.ROOT) }
                    SgwSortMode.TRANSLATIONS_FIRST -> mapped.sortedWith(
                        compareByDescending<SgwSelectedItem.Catalog> { it.entry.isStormTeam }
                            .thenByDescending { it.entry.hasTranslation }
                            .thenBy { it.entry.title.lowercase(Locale.ROOT) },
                    )
                    SgwSortMode.INSTALLED_FIRST -> mapped.sortedWith(
                        compareBy<SgwSelectedItem.Catalog> {
                            when (it.installStatus) {
                                SgwEntryInstallStatus.UPDATE_AVAILABLE -> 0
                                SgwEntryInstallStatus.INSTALLED -> 1
                                SgwEntryInstallStatus.NOT_INSTALLED -> 2
                            }
                        }.thenBy { it.entry.title.lowercase(Locale.ROOT) },
                    )
                    SgwSortMode.SIZE_DESC -> mapped.sortedWith(
                        compareByDescending<SgwSelectedItem.Catalog> { it.entry.fileSizeBytes }
                            .thenBy { it.entry.title.lowercase(Locale.ROOT) },
                    )
                    SgwSortMode.SIZE_ASC -> mapped.sortedWith(
                        compareBy<SgwSelectedItem.Catalog> {
                            if (it.entry.fileSizeBytes > 0L) it.entry.fileSizeBytes else Long.MAX_VALUE
                        }.thenBy { it.entry.title.lowercase(Locale.ROOT) },
                    )
                }
            }
        }
    }

    LaunchedEffect(evaluatedCatalogItems, boxArtIndexReady) {
        val topItems = evaluatedCatalogItems.take(24)
        if (topItems.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val gate = Semaphore(6)
            coroutineScope {
                for (item in topItems) {
                    launch {
                        gate.withPermit {
                            val topUrl = resolveCoverCandidates(item.entry).firstOrNull() ?: return@withPermit
                            sgwImageLoader.enqueue(
                                ImageRequest.Builder(context)
                                    .data(topUrl)
                                    .size(160, 160)
                                    .precision(Precision.INEXACT)
                                    .allowRgb565(true)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED)
                                    .crossfade(false)
                                    .build(),
                            )
                        }
                    }
                }
            }
        }
    }

    val filteredUpdates = remember(snapshot.updates, q, statusFilter, regionFilter, sortMode) {
        val list = snapshot.updates.filter { cand ->
            val queryOk = q.isBlank() ||
                cand.localRom.name.lowercase(Locale.ROOT).contains(q) ||
                cand.localRom.fileName.lowercase(Locale.ROOT).contains(q) ||
                cand.remoteEntry.matchesQuery(q)
            if (!queryOk) return@filter false
            if (!cand.remoteEntry.matchesRegionFilter(regionFilter)) return@filter false
            when (val flt = statusFilter) {
                SgwSourceFilter.All, SgwSourceFilter.Installed -> true
                SgwSourceFilter.StormTeam -> cand.remoteEntry.isStormTeam
                SgwSourceFilter.Translations -> cand.remoteEntry.hasTranslation
                is SgwSourceFilter.Team ->
                    cand.remoteEntry.translatorTeam?.trim().equals(flt.teamName, ignoreCase = true)
            }
        }
            .distinctBy { cand ->
                val remote = cand.remoteEntry
                val translated = SgwVersionMatcher.isTranslatedCatalogEntry(remote)
                val targetIdKey = if (remote.id > 0) "id:${remote.id}" else "title:${remote.normalizedTitle}"
                "${remote.platform.matchFamily.name}|$targetIdKey|$translated|${if (translated) remote.translationReleaseId ?: 0 else 0}"
            }
            .map { cand ->
                val remote = cand.remoteEntry
                SgwSelectedItem.Update(
                    key = "upd_${remote.platform.name}_${remote.id}_${remote.translationReleaseId ?: 0}",
                    candidate = cand,
                )
            }
        when (sortMode) {
            SgwSortMode.TITLE_DESC -> list.sortedByDescending { it.entry.title.lowercase(Locale.ROOT) }
            SgwSortMode.SIZE_DESC -> list.sortedByDescending { it.entry.fileSizeBytes }
            SgwSortMode.SIZE_ASC -> list.sortedBy {
                if (it.entry.fileSizeBytes > 0L) it.entry.fileSizeBytes else Long.MAX_VALUE
            }
            SgwSortMode.TRANSLATIONS_FIRST -> list.sortedWith(
                compareByDescending<SgwSelectedItem.Update> { it.entry.isStormTeam }
                    .thenBy { it.entry.title.lowercase(Locale.ROOT) },
            )
            else -> list.sortedBy { it.entry.title.lowercase(Locale.ROOT) }
        }
    }

    val rawTotalForTab = when (selectedTab) {
        SgwStoreTab.ALL -> totalCatalogCount
        SgwStoreTab.NDS -> snapshot.ndsGames.size
        SgwStoreTab.DSI -> snapshot.dsiGames.size
        SgwStoreTab.DSI_ENHANCED -> snapshot.dsiEnhancedGames.size
        SgwStoreTab.TRANSLATIONS -> snapshot.translations.size
        SgwStoreTab.UPDATES -> snapshot.updates.size
    }
    val visibleCount = if (selectedTab == SgwStoreTab.UPDATES) {
        filteredUpdates.size
    } else {
        evaluatedCatalogItems.size
    }

    val selectedItem: SgwSelectedItem? = remember(
        selectedItemKey,
        selectedTab,
        evaluatedCatalogItems,
        filteredUpdates,
    ) {
        if (selectedItemKey == null) {
            null
        } else if (selectedTab == SgwStoreTab.UPDATES) {
            filteredUpdates.firstOrNull { it.key == selectedItemKey }
        } else {
            evaluatedCatalogItems.firstOrNull { it.key == selectedItemKey }
        }
    }

    LaunchedEffect(highlightedRomUri, filteredUpdates) {
        val targetUri = highlightedRomUri ?: return@LaunchedEffect
        val match = filteredUpdates.firstOrNull { it.candidate.localRom.uri.toString() == targetUri }
        if (match != null) {
            selectedItemKey = match.key
        }
    }

    val refreshRotation by if (isLoading) {
        rememberInfiniteTransition(label = "sgw_refresh").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sgw_refresh_deg",
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        // 1. Top Header Bar (STORM SWITCH layout + STORM DS UnifiedBackButton convention)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sgw_store_title),
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleText = when {
                        downloadProgress != null -> {
                            val pct = if (downloadProgress.totalBytes > 0L) {
                                ((downloadProgress.downloadedBytes * 100L) / downloadProgress.totalBytes)
                                    .toInt().coerceIn(0, 100)
                            } else null
                            if (pct != null) {
                                "${downloadProgress.statusText}: $pct% (${downloadProgress.title})"
                            } else {
                                "${downloadProgress.statusText}: ${downloadProgress.title}"
                            }
                        }
                        totalCatalogCount > 0 -> {
                            val uniqueCatalog = snapshot.allCatalogGames.ifEmpty {
                                (snapshot.ndsGames + snapshot.dsiGames + snapshot.dsiEnhancedGames)
                                    .distinctBy { it.platform to it.id }
                            }
                            val countsByPlatform = uniqueCatalog.groupingBy { it.platform }.eachCount()
                            val parts = SgwPlatform.entries.mapNotNull { plat ->
                                val c = countsByPlatform[plat] ?: 0
                                if (c > 0) "${plat.label}: $c" else null
                            }.joinToString(", ")
                            if (parts.isNotEmpty()) {
                                "${stringResource(R.string.sgw_filter_all)}: $totalCatalogCount ($parts)"
                            } else {
                                stringResource(R.string.sgw_store_subtitle)
                            }
                        }
                        else -> stringResource(R.string.sgw_store_subtitle)
                    }
                    Text(
                        text = subtitleText,
                        color = if (downloadProgress != null) colors.green else colors.text2,
                        fontFamily = Manrope,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .bouncingClickable(enabled = !isLoading, onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.retry),
                        tint = if (isLoading) colors.green else colors.text,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = refreshRotation },
                    )
                }
            }
            WatermelonRowSeparator()
        }

        // 2. Main Interactive Area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            // Search Box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = colors.green,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.sgw_search_hint),
                            color = colors.text3,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontSize = 13.sp),
                        cursorBrush = SolidColor(colors.green),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchChange("") },
                    )
                }
            }

            // Platform, Source/Team & Region Dropdown Selectors with Bespoke Nano Banana 3 Icons
            val tabs = listOf(
                SgwStoreTab.ALL to "${stringResource(R.string.sgw_filter_all)} ($totalCatalogCount)",
                SgwStoreTab.NDS to "Nintendo DS (${snapshot.ndsGames.size})",
                SgwStoreTab.DSI to "Nintendo DSi (${snapshot.dsiGames.size})",
                SgwStoreTab.DSI_ENHANCED to "Nintendo DSi Enhanced (${snapshot.dsiEnhancedGames.size})",
                SgwStoreTab.TRANSLATIONS to "${stringResource(R.string.sgw_tab_translations)} (${snapshot.translations.size})",
                SgwStoreTab.UPDATES to stringResource(R.string.sgw_tab_updates, snapshot.updates.size),
            )
            val tabDropdownOptions = tabs.map { (tab, label) ->
                StormDropdownOption(
                    value = tab,
                    label = label,
                    iconRes = sgwStoreTabIconRes(tab),
                )
            }
            val otherTeamNames = remember(snapshot) {
                (snapshot.allCatalogGames + snapshot.translations)
                    .mapNotNull { entry ->
                        val team = entry.translatorTeam?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        if (entry.isStormTeam || team.contains("STORM", ignoreCase = true)) null else team
                    }
                    .distinctBy { it.lowercase(Locale.ROOT) }
                    .sortedBy { it.lowercase(Locale.ROOT) }
            }
            val sourceDropdownOptions = buildList {
                add(StormDropdownOption<SgwSourceFilter>(SgwSourceFilter.All, stringResource(R.string.sgw_filter_all), sgwSourceTeamIconRes("ALL")))
                add(StormDropdownOption<SgwSourceFilter>(SgwSourceFilter.StormTeam, "STORM TEAM", sgwSourceTeamIconRes("STORM_TEAM")))
                add(StormDropdownOption<SgwSourceFilter>(SgwSourceFilter.Translations, stringResource(R.string.sgw_filter_translations), sgwSourceTeamIconRes("TRANSLATIONS")))
                add(StormDropdownOption<SgwSourceFilter>(SgwSourceFilter.Installed, stringResource(R.string.sgw_filter_installed), sgwSourceTeamIconRes("INSTALLED")))
                otherTeamNames.forEach { team ->
                    add(StormDropdownOption<SgwSourceFilter>(SgwSourceFilter.Team(team), team, sgwSourceTeamIconRes(team)))
                }
            }
            val regionDropdownOptions = SgwRegionFilter.entries.map { reg ->
                val label = when (reg) {
                    SgwRegionFilter.ALL -> stringResource(R.string.sgw_filter_all_regions)
                    SgwRegionFilter.US -> "USA"
                    SgwRegionFilter.EU -> "EUR"
                    SgwRegionFilter.JP -> "JPN"
                    SgwRegionFilter.WW -> "WW"
                    SgwRegionFilter.BRA -> "BRA"
                    SgwRegionFilter.KOR -> "KOR"
                }
                StormDropdownOption(
                    value = reg,
                    label = label,
                    iconRes = sgwRegionIconRes(reg.tag ?: "ALL"),
                )
            }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StormIconDropdown(
                    options = tabDropdownOptions,
                    selected = selectedTab,
                    onSelected = { tab ->
                        selectedItemKey = null
                        onSelectTab(tab)
                    },
                    accentColor = colors.green,
                )
                StormIconDropdown(
                    options = sourceDropdownOptions,
                    selected = statusFilter,
                    onSelected = { flt ->
                        selectedItemKey = null
                        statusFilter = flt
                    },
                    accentColor = colors.green,
                )
                StormIconDropdown(
                    options = regionDropdownOptions,
                    selected = regionFilter,
                    onSelected = { reg ->
                        selectedItemKey = null
                        regionFilter = reg
                    },
                    accentColor = colors.green,
                )
            }

            // Active Download Strip when details panel is closed or showing another game
            if (downloadProgress != null && selectedItem?.entry?.id != downloadProgress.entryId) {
                SgwGlobalDownloadBar(
                    downloadProgress = downloadProgress,
                    onCancelDownload = onCancelDownload,
                )
            }

            // Operation Result Feedback Banner
            if (lastReplaceResult != null) {
                val bgColor = if (lastReplaceResult.success) colors.greenDim else colors.surface2
                val borderColor = if (lastReplaceResult.success) colors.green else colors.red
                val msg = if (lastReplaceResult.success) {
                    stringResource(
                        R.string.sgw_operation_success,
                        lastReplaceResult.newFileName ?: "",
                        lastReplaceResult.migratedSavesCount,
                        lastReplaceResult.migratedStatesCount,
                    )
                } else {
                    val detail = lastReplaceResult.httpStatusCode?.let { code ->
                        if (code == 404) stringResource(R.string.sgw_err_file_missing_on_server) else "HTTP $code"
                    } ?: (lastReplaceResult.errorMessage ?: "Error")
                    stringResource(R.string.sgw_operation_failed, detail)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, color = colors.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text2,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onDismissResult() },
                    )
                }
            }

            // Responsive Split Container (Portrait: collapsible details card above list; Landscape: 2-pane split)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val isSplitLandscape = maxWidth >= 680.dp

                val listPane: @Composable (Modifier) -> Unit = { listMod ->
                    SgwListPane(
                        modifier = listMod,
                        selectedTab = selectedTab,
                        isLoading = isLoading,
                        snapshot = snapshot,
                        q = q,
                        hasActiveFilter = hasActiveFilter,
                        catalogItems = evaluatedCatalogItems,
                        updateItems = filteredUpdates,
                        selectedKey = selectedItem?.key,
                        downloadProgress = downloadProgress,
                        highlightedRomUri = highlightedRomUri,
                        pills = pills,
                        imageLoader = sgwImageLoader,
                        boxArtIndexReady = boxArtIndexReady,
                        resolveCoverCandidates = resolveCoverCandidates,
                        onCoverLoadSuccess = onCoverLoadSuccess,
                        onCoverLoadError = onCoverLoadError,
                        onSelectItem = { key ->
                            selectedItemKey = if (selectedItemKey == key && !isSplitLandscape) null else key
                        },
                        onDownloadEntry = onDownloadEntry,
                        onUpdateRom = onUpdateRom,
                        onRefresh = onRefresh,
                        onResetFilters = {
                            statusFilter = SgwSourceFilter.All
                            regionFilter = SgwRegionFilter.ALL
                            onSearchChange("")
                        },
                    )
                }

                if (isSplitLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listPane(Modifier.weight(0.56f).fillMaxHeight())
                        Box(modifier = Modifier.weight(0.44f).fillMaxHeight()) {
                            if (selectedItem != null) {
                                SgwSelectedDetailsCard(
                                    item = selectedItem,
                                    isBusy = isBusy,
                                    downloadProgress = downloadProgress,
                                    pills = pills,
                                    imageLoader = sgwImageLoader,
                                    boxArtIndexReady = boxArtIndexReady,
                                    resolveCoverCandidates = resolveCoverCandidates,
                                    onCoverLoadSuccess = onCoverLoadSuccess,
                                    onCoverLoadError = onCoverLoadError,
                                    showCloseButton = false,
                                    onClose = { selectedItemKey = null },
                                    onDownloadEntry = onDownloadEntry,
                                    onUpdateRom = onUpdateRom,
                                    onCancelDownload = onCancelDownload,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                SgwDetailsPlaceholderCard(modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(visible = selectedItem != null) {
                            selectedItem?.let { item ->
                                SgwSelectedDetailsCard(
                                    item = item,
                                    isBusy = isBusy,
                                    downloadProgress = downloadProgress,
                                    pills = pills,
                                    imageLoader = sgwImageLoader,
                                    boxArtIndexReady = boxArtIndexReady,
                                    resolveCoverCandidates = resolveCoverCandidates,
                                    onCoverLoadSuccess = onCoverLoadSuccess,
                                    onCoverLoadError = onCoverLoadError,
                                    showCloseButton = true,
                                    onClose = { selectedItemKey = null },
                                    onDownloadEntry = onDownloadEntry,
                                    onUpdateRom = onUpdateRom,
                                    onCancelDownload = onCancelDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .heightIn(max = 290.dp),
                                )
                            }
                        }
                        listPane(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }

        // 3. Bottom Sort & Count Bar + UnifiedBackButton Bar (STORM SWITCH layout_pagination_bar + STORM DS Back)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WatermelonRowSeparator()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                        .clickable { showSortDialog = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FilterList,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(sortMode.labelRes),
                        color = colors.green,
                        fontFamily = Manrope,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }

                if (hasActiveFilter) {
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                            .clickable {
                                statusFilter = SgwSourceFilter.All
                                regionFilter = SgwRegionFilter.ALL
                                onSearchChange("")
                            }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_filter_reset),
                            color = colors.text2,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Text(
                    text = stringResource(R.string.sgw_shown_count_fmt, visibleCount, rawTotalForTab),
                    color = colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            WatermelonRowSeparator()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg)
                    .padding(top = 10.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                UnifiedBackButton(onClick = onBack)
            }
        }
    }

    if (showSortDialog) {
        StormModalDialog(
            onDismissRequest = { showSortDialog = false },
            backgroundColor = colors.surface,
            contentColor = colors.text,
            title = {
                Text(
                    text = stringResource(R.string.sgw_sort_dialog_title),
                    color = colors.text,
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SgwSortMode.entries.forEach { mode ->
                        val selected = mode == sortMode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.greenDim else Color.Transparent)
                                .clickable {
                                    sortMode = mode
                                    showSortDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(mode.labelRes),
                                color = if (selected) colors.green else colors.text,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = colors.green,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface2)
                        .clickable { showSortDialog = false }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    )
                }
            },
        )
    }
}

@Composable
private fun SgwListPane(
    modifier: Modifier,
    selectedTab: SgwStoreTab,
    isLoading: Boolean,
    snapshot: SgwCatalogSnapshot,
    q: String,
    hasActiveFilter: Boolean,
    catalogItems: List<SgwSelectedItem.Catalog>,
    updateItems: List<SgwSelectedItem.Update>,
    selectedKey: String?,
    downloadProgress: SgwDownloadProgress?,
    highlightedRomUri: String?,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwGameEntry) -> List<String>,
    onCoverLoadSuccess: (SgwGameEntry, String) -> Unit,
    onCoverLoadError: (SgwGameEntry, String) -> Unit,
    onSelectItem: (String) -> Unit,
    onDownloadEntry: (SgwGameEntry) -> Unit,
    onUpdateRom: (SgwUpdateCandidate) -> Unit,
    onRefresh: () -> Unit,
    onResetFilters: () -> Unit,
) {
    val colors = watermelon
    val initialEmpty = isLoading &&
        snapshot.allCatalogGames.isEmpty() &&
        snapshot.ndsGames.isEmpty() &&
        snapshot.dsiGames.isEmpty() &&
        snapshot.dsiEnhancedGames.isEmpty() &&
        snapshot.translations.isEmpty()

    when {
        initialEmpty -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.green)
            }
        }
        selectedTab == SgwStoreTab.UPDATES -> {
            if (updateItems.isEmpty()) {
                val hasCatalogError = snapshot.updates.isEmpty() && snapshot.errorMessage != null
                val message = when {
                    hasActiveFilter -> stringResource(R.string.no_roms_found)
                    hasCatalogError -> snapshot.errorMessage.orEmpty()
                    else -> stringResource(R.string.sgw_no_updates_found)
                }
                SgwEmptyState(
                    modifier = modifier,
                    message = message,
                    actionLabel = when {
                        hasActiveFilter -> stringResource(R.string.sgw_filter_reset)
                        hasCatalogError -> stringResource(R.string.retry)
                        else -> null
                    },
                    isLoading = isLoading,
                    onAction = {
                        if (hasActiveFilter) onResetFilters() else onRefresh()
                    },
                )
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(highlightedRomUri, updateItems) {
                    val targetUri = highlightedRomUri ?: return@LaunchedEffect
                    val idx = updateItems.indexOfFirst { it.candidate.localRom.uri.toString() == targetUri }
                    if (idx >= 0) {
                        listState.animateScrollToItem(idx)
                    }
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = modifier,
                ) {
                    items(updateItems, key = { it.key }) { item ->
                        SgwGameCard(
                            entry = item.candidate.remoteEntry,
                            installStatus = SgwEntryInstallStatus.UPDATE_AVAILABLE,
                            updateCandidate = item.candidate,
                            isSelected = selectedKey == item.key,
                            highlighted = highlightedRomUri != null &&
                                item.candidate.localRom.uri.toString() == highlightedRomUri,
                            downloadingThis = downloadProgress?.entryId == item.candidate.remoteEntry.id,
                            busy = downloadProgress != null,
                            pills = pills,
                            imageLoader = imageLoader,
                            boxArtIndexReady = boxArtIndexReady,
                            resolveCoverCandidates = resolveCoverCandidates,
                            onCoverLoadSuccess = onCoverLoadSuccess,
                            onCoverLoadError = onCoverLoadError,
                            onSelect = { onSelectItem(item.key) },
                            onActionClick = { onUpdateRom(item.candidate) },
                        )
                    }
                }
            }
        }
        else -> {
            if (catalogItems.isEmpty()) {
                val rawListEmpty = when (selectedTab) {
                    SgwStoreTab.ALL -> snapshot.allCatalogGames.isEmpty() &&
                        snapshot.ndsGames.isEmpty() &&
                        snapshot.dsiGames.isEmpty() &&
                        snapshot.dsiEnhancedGames.isEmpty()
                    SgwStoreTab.NDS -> snapshot.ndsGames.isEmpty()
                    SgwStoreTab.DSI -> snapshot.dsiGames.isEmpty()
                    SgwStoreTab.DSI_ENHANCED -> snapshot.dsiEnhancedGames.isEmpty()
                    SgwStoreTab.TRANSLATIONS -> snapshot.translations.isEmpty()
                    SgwStoreTab.UPDATES -> true
                }
                val hasCatalogError = rawListEmpty && snapshot.errorMessage != null
                val message = when {
                    hasActiveFilter || q.isNotBlank() -> stringResource(R.string.no_roms_found)
                    hasCatalogError -> snapshot.errorMessage.orEmpty()
                    else -> stringResource(R.string.sgw_empty_catalog)
                }
                SgwEmptyState(
                    modifier = modifier,
                    message = message,
                    actionLabel = when {
                        hasActiveFilter -> stringResource(R.string.sgw_filter_reset)
                        rawListEmpty -> stringResource(R.string.retry)
                        else -> null
                    },
                    isLoading = isLoading,
                    onAction = {
                        if (hasActiveFilter) onResetFilters() else onRefresh()
                    },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = modifier,
                ) {
                    items(catalogItems, key = { it.key }) { item ->
                        SgwGameCard(
                            entry = item.entry,
                            installStatus = item.installStatus,
                            updateCandidate = item.updateCandidate,
                            isSelected = selectedKey == item.key,
                            highlighted = false,
                            downloadingThis = downloadProgress?.entryId == item.entry.id,
                            busy = downloadProgress != null,
                            pills = pills,
                            imageLoader = imageLoader,
                            boxArtIndexReady = boxArtIndexReady,
                            resolveCoverCandidates = resolveCoverCandidates,
                            onCoverLoadSuccess = onCoverLoadSuccess,
                            onCoverLoadError = onCoverLoadError,
                            onSelect = { onSelectItem(item.key) },
                            onActionClick = {
                                if (item.installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE) {
                                    item.updateCandidate?.let(onUpdateRom)
                                } else if (item.installStatus == SgwEntryInstallStatus.NOT_INSTALLED) {
                                    onDownloadEntry(item.entry)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SgwGameCard(
    entry: SgwGameEntry,
    installStatus: SgwEntryInstallStatus,
    updateCandidate: SgwUpdateCandidate?,
    isSelected: Boolean,
    highlighted: Boolean,
    downloadingThis: Boolean,
    busy: Boolean,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwGameEntry) -> List<String>,
    onCoverLoadSuccess: (SgwGameEntry, String) -> Unit,
    onCoverLoadError: (SgwGameEntry, String) -> Unit,
    onSelect: () -> Unit,
    onActionClick: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current

    val cleanVersion = (entry.gameVersion ?: entry.version)
        .let(SgwApiClient::stripVersionPrefix)
        .ifBlank { "1.0" }
    val isTranslatedEntry = SgwVersionMatcher.isTranslatedCatalogEntry(entry)
    val cleanTransVer = entry.translationVersion
        ?.let(SgwApiClient::stripVersionPrefix)
        ?.takeIf { it.isNotBlank() }
        ?: if (isTranslatedEntry) "1.0" else ""
    val localVerClean = updateCandidate?.localVersion?.let(SgwApiClient::stripVersionPrefix)?.ifBlank { null }
    val remoteVerClean = SgwVersionMatcher.effectiveVersion(entry).ifBlank { "1.0" }

    val borderWidth = if (isSelected || highlighted) 1.7.dp else 1.dp
    val borderColor = when {
        isSelected || highlighted -> colors.green
        installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE -> colors.green.copy(alpha = 0.65f)
        else -> colors.line
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) colors.greenDim else colors.surface)
            .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Box Art (STORM SWITCH / STORM 3DS full-name card style)
        Box(
            modifier = Modifier
                .width(64.dp)
                .aspectRatio(DsBoxArtAspectRatio),
        ) {
            SgwEntryCoverBox(
                entry = entry,
                imageLoader = imageLoader,
                boxArtIndexReady = boxArtIndexReady,
                resolveCoverCandidates = resolveCoverCandidates,
                onCoverLoadSuccess = onCoverLoadSuccess,
                onCoverLoadError = onCoverLoadError,
                isUpdate = installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.width(11.dp))

        // Middle: Title + Row 1 Color Pills + Row 2 Color Pills + Monospace Title ID
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = entry.title,
                color = colors.text,
                fontFamily = Manrope,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                lineHeight = 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Row 1: Full Platform Name(s), Version, Translation Version / CodeName, Size
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val (platBg, platText) = sgwPlatformPillColors(entry.platform, pills)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Image(
                        painter = painterResource(sgwPlatformIconRes(entry.platform)),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(15.dp),
                    )
                    StormColorPill(
                        text = entry.platform.label,
                        bg = platBg,
                        textColor = platText,
                        fontSize = 9.5.sp,
                    )
                }
                val versionBadgeText = if (updateCandidate != null && !localVerClean.isNullOrBlank()) {
                    "$localVerClean -> $remoteVerClean"
                } else {
                    cleanVersion
                }
                StormColorPill(
                    text = versionBadgeText,
                    bg = pills.cyanBg,
                    textColor = pills.cyanText,
                    fontSize = 9.5.sp,
                    mono = true,
                )

                if (cleanTransVer.isNotBlank()) {
                    StormColorPill(
                        text = stringResource(R.string.sgw_translation_ver_short, cleanTransVer),
                        bg = pills.purpleBg,
                        textColor = pills.purpleText,
                        fontSize = 9.5.sp,
                    )
                } else if (!entry.codeName.isNullOrBlank()) {
                    StormColorPill(
                        text = entry.codeName,
                        bg = pills.purpleBg,
                        textColor = pills.purpleText,
                        fontSize = 9.5.sp,
                        mono = true,
                    )
                }

                if (entry.fileSizeBytes > 0L) {
                    StormColorPill(
                        text = Formatter.formatShortFileSize(context, entry.fileSizeBytes),
                        bg = pills.amberBg,
                        textColor = pills.amberText,
                        fontSize = 9.5.sp,
                    )
                }
            }

            // Row 2: Region, Translator, Translation Type & Progress
            val hasRow2 = entry.regions.isNotEmpty() ||
                !entry.translatorTeam.isNullOrBlank() ||
                !entry.translationType.isNullOrBlank() ||
                entry.translationProgress != null

            if (hasRow2) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val formattedRegions = formatCanonicalRegions(entry.regions)
                    if (formattedRegions.isNotEmpty()) {
                        StormColorPill(
                            text = formattedRegions,
                            bg = pills.blueBg,
                            textColor = pills.blueText,
                            fontSize = 9.5.sp,
                        )
                    }
                    if (!entry.translatorTeam.isNullOrBlank()) {
                        StormColorPill(
                            text = entry.translatorTeam,
                            bg = pills.emeraldBg,
                            textColor = if (entry.isStormTeam) pills.stormTeamText else pills.emeraldText,
                            fontSize = 9.5.sp,
                        )
                    }
                    val typePart = entry.translationType?.takeIf { it.isNotBlank() }?.let { formatTranslationType(it) }
                    val progPart = entry.translationProgress?.let { "$it%" }
                    val typeProgText = listOfNotNull(typePart, progPart).joinToString(" ")
                    if (typeProgText.isNotBlank()) {
                        StormColorPill(
                            text = typeProgText,
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 9.5.sp,
                        )
                    }
                }
            }

            if (updateCandidate != null) {
                val reasonText = when (updateCandidate.updateReason) {
                    SgwUpdateReason.RUSSIAN_TRANSLATION_AVAILABLE -> stringResource(R.string.sgw_reason_rus_available)
                    SgwUpdateReason.TRANSLATION_UPDATE -> stringResource(R.string.sgw_reason_trans_update)
                    SgwUpdateReason.NEWER_VERSION -> stringResource(R.string.sgw_reason_new_version)
                }
                Text(
                    text = reasonText,
                    color = pills.emeraldText,
                    fontFamily = Manrope,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val serialLine = listOfNotNull(
                entry.serialId?.takeIf { it.isNotBlank() },
                entry.codeName?.takeIf { it.isNotBlank() && it != entry.serialId },
            ).distinct().joinToString(" · ")
            if (serialLine.isNotBlank()) {
                Text(
                    text = serialLine,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // Right: Compact Action Pill (matching btn_game_action in STORM SWITCH)
        when {
            downloadingThis -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pills.amberBg)
                        .border(1.dp, pills.amberText.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_downloading_short),
                        color = pills.amberText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (busy) colors.surface3 else colors.green)
                        .bouncingClickable(enabled = !busy, onClick = onActionClick)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_update_replace_action),
                        color = MaterialTheme.colors.onPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            installStatus == SgwEntryInstallStatus.INSTALLED -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pills.emeraldBg)
                        .border(1.dp, pills.emeraldText.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_status_installed),
                        color = pills.emeraldText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (busy) colors.surface3 else colors.red)
                        .bouncingClickable(enabled = !busy, onClick = onActionClick)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_download_action),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SgwSelectedDetailsCard(
    item: SgwSelectedItem,
    isBusy: Boolean,
    downloadProgress: SgwDownloadProgress?,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwGameEntry) -> List<String>,
    onCoverLoadSuccess: (SgwGameEntry, String) -> Unit,
    onCoverLoadError: (SgwGameEntry, String) -> Unit,
    showCloseButton: Boolean,
    onClose: () -> Unit,
    onDownloadEntry: (SgwGameEntry) -> Unit,
    onUpdateRom: (SgwUpdateCandidate) -> Unit,
    onCancelDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val entry = item.entry
    val scrollState = rememberScrollState()

    var copiedId by remember(entry.id, entry.serialId) { mutableStateOf(false) }
    LaunchedEffect(copiedId) {
        if (copiedId) {
            delay(1600L)
            copiedId = false
        }
    }

    val cleanVersion = (entry.gameVersion ?: entry.version)
        .let(SgwApiClient::stripVersionPrefix)
        .ifBlank { "1.0" }
    val isTranslatedEntry = SgwVersionMatcher.isTranslatedCatalogEntry(entry)
    val cleanTransVer = entry.translationVersion
        ?.let(SgwApiClient::stripVersionPrefix)
        ?.takeIf { it.isNotBlank() }
        ?: if (isTranslatedEntry) "1.0" else ""
    val copyTarget = entry.serialId?.takeIf { it.isNotBlank() }
        ?: entry.codeName?.takeIf { it.isNotBlank() }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(1.5.dp, colors.green, RoundedCornerShape(12.dp))
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header Row: Cover + Title + Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(DsBoxArtAspectRatio),
            ) {
                SgwEntryCoverBox(
                    entry = entry,
                    imageLoader = imageLoader,
                    boxArtIndexReady = boxArtIndexReady,
                    resolveCoverCandidates = resolveCoverCandidates,
                    onCoverLoadSuccess = onCoverLoadSuccess,
                    onCoverLoadError = onCoverLoadError,
                    isUpdate = item.installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = entry.title,
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (showCloseButton) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = colors.text3,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onClose() },
                        )
                    }
                }

                // Badges Row 1
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StormColorPill(
                        text = "${stringResource(R.string.sgw_meta_version)}: $cleanVersion",
                        bg = pills.cyanBg,
                        textColor = pills.cyanText,
                        fontSize = 10.sp,
                    )
                    if (!entry.codeName.isNullOrBlank()) {
                        StormColorPill(
                            text = entry.codeName,
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 10.sp,
                            mono = true,
                        )
                    }
                    if (entry.fileSizeBytes > 0L) {
                        StormColorPill(
                            text = Formatter.formatShortFileSize(context, entry.fileSizeBytes),
                            bg = pills.amberBg,
                            textColor = pills.amberText,
                            fontSize = 10.sp,
                        )
                    }
                }

                // Badges Row 2
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val formattedRegions = formatCanonicalRegions(entry.regions)
                    if (formattedRegions.isNotEmpty()) {
                        StormColorPill(
                            text = formattedRegions,
                            bg = pills.blueBg,
                            textColor = pills.blueText,
                            fontSize = 10.sp,
                        )
                    }
                    if (!entry.translatorTeam.isNullOrBlank()) {
                        val trProgress = entry.translationProgress?.let { " · $it%" }.orEmpty()
                        StormColorPill(
                            text = "${entry.translatorTeam}$trProgress",
                            bg = pills.emeraldBg,
                            textColor = if (entry.isStormTeam) pills.stormTeamText else pills.emeraldText,
                            fontSize = 10.sp,
                        )
                    }
                    if (cleanTransVer.isNotBlank() || !entry.translationType.isNullOrBlank()) {
                        val typeStr = entry.translationType?.takeIf { it.isNotBlank() }?.let { formatTranslationType(it) }
                        val label = listOfNotNull(
                            cleanTransVer.takeIf { it.isNotBlank() }?.let { stringResource(R.string.sgw_translation_ver_short, it) },
                            typeStr,
                        ).joinToString(" · ")
                        if (label.isNotBlank()) {
                            StormColorPill(
                                text = label,
                                bg = pills.purpleBg,
                                textColor = pills.purpleText,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }

                // Platform + Copyable Title ID
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val (platBg, platText) = sgwPlatformPillColors(entry.platform, pills)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Image(
                            painter = painterResource(sgwPlatformIconRes(entry.platform)),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(16.dp),
                        )
                        StormColorPill(
                            text = entry.platform.label,
                            bg = platBg,
                            textColor = platText,
                            fontSize = 9.5.sp,
                        )
                    }
                    if (copyTarget != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.surface2)
                                .border(0.8.dp, colors.line, RoundedCornerShape(5.dp))
                                .clickable {
                                    clipboard.setText(AnnotatedString(copyTarget))
                                    copiedId = true
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "ID: $copyTarget",
                                color = pills.blueText,
                                fontFamily = WatermelonMono,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                imageVector = if (copiedId) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.sgw_copy_id),
                                tint = if (copiedId) pills.emeraldText else colors.text3,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = stringResource(if (copiedId) R.string.sgw_copied else R.string.sgw_copy_id),
                                color = if (copiedId) pills.emeraldText else colors.text2,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Update Diff / Save Migration Hint
        item.updateCandidate?.let { upd ->
            val localVer = upd.localVersion?.let(SgwApiClient::stripVersionPrefix)?.ifBlank { null } ?: "1.0"
            val remoteVer = SgwVersionMatcher.effectiveVersion(entry).ifBlank { "1.0" }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(pills.emeraldBg)
                    .border(0.8.dp, pills.emeraldText.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "$localVer -> $remoteVer",
                    color = pills.emeraldText,
                    fontFamily = WatermelonMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
                Text(
                    text = stringResource(R.string.sgw_save_preserve_hint),
                    color = colors.text2,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                )
            }
        }

        // Description / Changelog
        val notes = entry.translationNotes?.trim().orEmpty()
        if (notes.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.sgw_details_description_title),
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                )
                Text(
                    text = notes,
                    color = colors.text2,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }

        // Action Button or Live Progress Bar for Selected Entry
        val isDownloadingThis = downloadProgress != null && downloadProgress.entryId == entry.id
        if (isDownloadingThis && downloadProgress != null) {
            SgwInlineDownloadProgress(
                downloadProgress = downloadProgress,
                onCancelDownload = onCancelDownload,
            )
        } else {
            when (item.installStatus) {
                SgwEntryInstallStatus.UPDATE_AVAILABLE -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isBusy) colors.surface3 else colors.green)
                            .bouncingClickable(enabled = !isBusy) {
                                item.updateCandidate?.let(onUpdateRom)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_update_replace_action),
                            color = MaterialTheme.colors.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
                SgwEntryInstallStatus.INSTALLED -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(pills.emeraldBg)
                            .border(1.dp, pills.emeraldText.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_status_installed),
                            color = pills.emeraldText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
                SgwEntryInstallStatus.NOT_INSTALLED -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isBusy) colors.surface3 else colors.red)
                            .bouncingClickable(enabled = !isBusy) {
                                onDownloadEntry(entry)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_download_action),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SgwDetailsPlaceholderCard(modifier: Modifier = Modifier) {
    val colors = watermelon
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.CloudDownload,
            contentDescription = null,
            tint = colors.green.copy(alpha = 0.7f),
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.sgw_select_game_hint),
            color = colors.text2,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SgwInlineDownloadProgress(
    downloadProgress: SgwDownloadProgress,
    onCancelDownload: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val dlStr = Formatter.formatShortFileSize(context, downloadProgress.downloadedBytes)
    val totStr = if (downloadProgress.totalBytes > 0L) {
        " / ${Formatter.formatShortFileSize(context, downloadProgress.totalBytes)}"
    } else {
        ""
    }
    val frac = if (downloadProgress.totalBytes > 0L) {
        (downloadProgress.downloadedBytes.toFloat() / downloadProgress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface2)
            .border(1.dp, colors.green, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (frac != null) {
            LinearProgressIndicator(
                progress = frac,
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${downloadProgress.statusText}: $dlStr$totStr",
                color = colors.text2,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface3)
                    .clickable { onCancelDownload() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = colors.red,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun SgwGlobalDownloadBar(
    downloadProgress: SgwDownloadProgress,
    onCancelDownload: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface2)
            .border(1.dp, colors.green, RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = downloadProgress.title,
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val dlStr = Formatter.formatShortFileSize(context, downloadProgress.downloadedBytes)
                val totStr = if (downloadProgress.totalBytes > 0L) {
                    " / ${Formatter.formatShortFileSize(context, downloadProgress.totalBytes)}"
                } else {
                    ""
                }
                Text(
                    text = "${downloadProgress.statusText}: $dlStr$totStr",
                    color = colors.text2,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(R.string.cancel),
                color = colors.red,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                modifier = Modifier
                    .clickable { onCancelDownload() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        val frac = if (downloadProgress.totalBytes > 0L) {
            (downloadProgress.downloadedBytes.toFloat() / downloadProgress.totalBytes.toFloat()).coerceIn(0f, 1f)
        } else null
        if (frac != null) {
            LinearProgressIndicator(
                progress = frac,
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SgwFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.greenDim else colors.surface)
            .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) colors.green else colors.text2,
            fontFamily = Manrope,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SgwEmptyState(
    modifier: Modifier,
    message: String,
    actionLabel: String?,
    isLoading: Boolean,
    onAction: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                color = colors.text2,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
            )
            if (!actionLabel.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLoading) colors.surface3 else colors.red)
                        .clickable(enabled = !isLoading, onClick = onAction)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = actionLabel,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SgwEntryCoverBox(
    entry: SgwGameEntry,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwGameEntry) -> List<String>,
    onCoverLoadSuccess: (SgwGameEntry, String) -> Unit,
    onCoverLoadError: (SgwGameEntry, String) -> Unit,
    isUpdate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    var candidateUrls by remember(entry.id, entry.platform, entry.coverUrl, entry.codeName, entry.regions) {
        mutableStateOf(listOfNotNull(entry.coverUrl?.takeIf { it.isNotBlank() }))
    }
    var candidateIndex by remember(entry.id, entry.platform, entry.coverUrl, entry.codeName, entry.regions) {
        mutableStateOf(0)
    }
    var fallbackProbeKey by remember(entry.id, entry.platform, entry.coverUrl, entry.codeName, entry.regions) {
        mutableStateOf(0)
    }
    LaunchedEffect(entry.id, entry.platform, entry.coverUrl, entry.codeName, entry.regions, boxArtIndexReady, fallbackProbeKey) {
        val resolved = resolveCoverCandidates(entry)
        if (resolved.isNotEmpty() && resolved != candidateUrls) {
            val prevSize = candidateUrls.size
            val samePrefix = prevSize > 0 && resolved.size >= prevSize &&
                candidateUrls.indices.all { resolved[it] == candidateUrls[it] }
            candidateUrls = resolved
            candidateIndex = if (samePrefix && candidateIndex < resolved.size) {
                candidateIndex
            } else {
                0
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = when {
                isUpdate -> Icons.Filled.SystemUpdateAlt
                entry.hasTranslation -> Icons.Filled.Translate
                else -> Icons.Filled.CloudDownload
            },
            contentDescription = null,
            tint = when {
                isUpdate || entry.hasTranslation -> colors.green
                else -> colors.red
            },
            modifier = Modifier.size(24.dp),
        )
        val currentUrl = candidateUrls.getOrNull(candidateIndex)
        if (!currentUrl.isNullOrBlank()) {
            val latestEntry by rememberUpdatedState(entry)
            val latestOnSuccess by rememberUpdatedState(onCoverLoadSuccess)
            val latestOnError by rememberUpdatedState(onCoverLoadError)
            val latestCandidateCount by rememberUpdatedState(candidateUrls.size)
            val request = remember(context, currentUrl) {
                ImageRequest.Builder(context)
                    .data(currentUrl)
                    .size(160, 160)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .crossfade(false)
                    .listener(
                        onSuccess = { _, _ ->
                            latestOnSuccess(latestEntry, currentUrl)
                        },
                        onError = { _, _ ->
                            latestOnError(latestEntry, currentUrl)
                            if (candidateIndex + 1 < latestCandidateCount) {
                                candidateIndex++
                            } else {
                                candidateIndex = latestCandidateCount
                                if (fallbackProbeKey < 2) {
                                    fallbackProbeKey++
                                }
                            }
                        },
                    )
                    .build()
            }
            AsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun SgwGameEntry.matchesQuery(lowerQuery: String): Boolean {
    return title.lowercase(Locale.ROOT).contains(lowerQuery) ||
        platform.label.lowercase(Locale.ROOT).contains(lowerQuery) ||
        editions.any { it.lowercase(Locale.ROOT).contains(lowerQuery) } ||
        codeName?.lowercase(Locale.ROOT)?.contains(lowerQuery) == true ||
        serialId?.lowercase(Locale.ROOT)?.contains(lowerQuery) == true ||
        translatorTeam?.lowercase(Locale.ROOT)?.contains(lowerQuery) == true ||
        regions.any { it.lowercase(Locale.ROOT).contains(lowerQuery) } ||
        formatCanonicalRegions(regions).lowercase(Locale.ROOT).contains(lowerQuery)
}

private fun formatCanonicalRegions(regions: List<String>): String {
    return regions.mapNotNull { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val u = trimmed.uppercase(Locale.ROOT)
        when (SgwVersionMatcher.normalizeRegionTag(u)) {
            "US" -> "USA"
            "EU" -> "EUR"
            "JP" -> "JPN"
            "WW" -> "WW"
            "BR" -> "BRA"
            "KR" -> "KOR"
            else -> when {
                u == "RU" || u == "RUS" || u == "RUSSIA" || u == "РОССИЯ" -> "RUS"
                u == "BR" || u == "BRA" || u == "BRAZIL" || u == "БРАЗИЛИЯ" -> "BRA"
                u == "KR" || u == "KOR" || u == "KOREA" -> "KOR"
                u == "CN" || u == "CHN" || u == "CHINA" -> "CHN"
                u == "DE" || u == "GER" || u == "GERMANY" -> "GER"
                u == "FR" || u == "FRA" || u == "FRANCE" -> "FRA"
                u == "IT" || u == "ITA" || u == "ITALY" -> "ITA"
                u == "ES" || u == "SPA" || u == "SPAIN" -> "SPA"
                u == "AU" || u == "AUS" || u == "AUSTRALIA" -> "AUS"
                u == "TW" || u == "TWN" || u == "TAIWAN" -> "TWN"
                u == "WLD" || u == "МИР" -> "WW"
                u == "США" -> "USA"
                u == "ЕВРОПА" -> "EUR"
                u == "ЯПОНИЯ" -> "JPN"
                else -> u
            }
        }
    }.distinct().joinToString(", ")
}

private fun SgwGameEntry.matchesRegionFilter(regionFilter: SgwRegionFilter): Boolean {
    val targetTag = regionFilter.tag ?: return true
    return regions.any { SgwVersionMatcher.normalizeRegionTag(it) == targetTag }
}

@Composable
private fun formatTranslationType(raw: String): String {
    val normalized = raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
    return when (normalized) {
        "TEXT_AND_TEXTURES" -> stringResource(R.string.sgw_trans_type_text_and_textures)
        "TEXT_ONLY", "TEXT" -> stringResource(R.string.sgw_trans_type_text_only)
        "TEXT_AND_VOICE" -> stringResource(R.string.sgw_trans_type_text_and_voice)
        "FULL", "TEXT_TEXTURES_VOICE" -> stringResource(R.string.sgw_trans_type_full)
        "VOICE", "VOICE_ONLY" -> stringResource(R.string.sgw_trans_type_voice)
        "SUBTITLES" -> stringResource(R.string.sgw_trans_type_subtitles)
        else -> {
            val locale = Locale.getDefault()
            raw.trim()
                .replace('_', ' ')
                .lowercase(locale)
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    word.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
                    }
                }
        }
    }
}
