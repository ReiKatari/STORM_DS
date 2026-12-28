package me.magnum.melonds.ui.emulator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import me.magnum.melonds.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Floating translucent in-game Walkthrough overlay ("Прохождение") modeled on STORM GAMES WORLD.
 * NEVER pauses the running emulator. Isolated Compose state so opening/scrolling causes zero
 * recomposition of the game viewport or touch gamepad.
 * Strictly ASCII hyphen '-'.
 */
@Composable
fun StormWalkthroughHudHost(
    gameTitle: String,
    platformName: String,
    sgwPlatformId: Int? = null,
    isRaHardcore: Boolean = false,
    onApplyCheat: ((title: String, code: String) -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(gameTitle) { mutableStateOf(false) }
    var pillOffsetX by remember { mutableFloatStateOf(0f) }
    var pillOffsetY by remember { mutableFloatStateOf(0f) }
    Box(modifier = modifier.fillMaxSize().zIndex(50f)) {
        if (!expanded && gameTitle.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 6.dp)
                    .offset { IntOffset(pillOffsetX.roundToInt(), pillOffsetY.roundToInt()) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            pillOffsetX = (pillOffsetX + drag.x).coerceIn(-400f, 400f)
                            pillOffsetY = (pillOffsetY + drag.y).coerceIn(0f, 900f)
                        }
                    }
                    .clickable { expanded = true },
                shape = RoundedCornerShape(999.dp),
                color = Color(0x990E101E),
                elevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier
                        .border(1.dp, Color(0xAA8B5CF6), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.List, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(13.dp))
                    Text(
                        text = stringResource(R.string.storm_walkthrough_title),
                        color = Color(0xFFF1F5F9),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        StormWalkthroughOverlay(
            visible = expanded,
            gameTitle = gameTitle,
            platformName = platformName,
            sgwPlatformId = sgwPlatformId,
            isRaHardcore = isRaHardcore,
            onApplyCheat = onApplyCheat,
            onDismiss = { expanded = false },
        )
    }
}

@Composable
fun StormWalkthroughOverlay(
    visible: Boolean,
    gameTitle: String,
    platformName: String,
    sgwPlatformId: Int? = null,
    isRaHardcore: Boolean = false,
    onApplyCheat: ((title: String, code: String) -> Boolean)? = null,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val accent = Color(0xFF8B5CF6)

    var prefs by remember(gameTitle) { mutableStateOf(StormWalkthroughRepository.loadPrefs(context, gameTitle)) }
    var data by remember(gameTitle) { mutableStateOf<WalkthroughData?>(null) }
    var loading by remember(gameTitle) { mutableStateOf(false) }
    var loadingBatch by remember { mutableStateOf(false) }
    var errorMsg by remember(gameTitle) { mutableStateOf("") }
    var search by remember(gameTitle) { mutableStateOf("") }
    var minimized by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var sizePreset by remember { mutableStateOf(1) } // 0=Compact, 1=Medium, 2=Large
    var expandedIds by remember(gameTitle) { mutableStateOf<Set<String>>(emptySet()) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    fun triggerFetch(force: Boolean) {
        if (gameTitle.isBlank()) return
        loading = true
        errorMsg = ""
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                StormWalkthroughRepository.fetchWalkthrough(context, gameTitle, platformName, sgwPlatformId, force)
            }
            res.onSuccess { d ->
                data = d
                if (d.chapters.isNotEmpty() && expandedIds.isEmpty()) {
                    expandedIds = setOf(d.chapters.first().id)
                }
                if (!d.success && d.error.isNotBlank()) errorMsg = d.error
            }.onFailure { err ->
                errorMsg = err.message ?: "Network error"
            }
            loading = false
        }
    }

    LaunchedEffect(visible, gameTitle, platformName) {
        if (visible && data == null && gameTitle.isNotBlank()) {
            triggerFetch(false)
        }
    }

    fun updatePrefs(next: WalkthroughPrefs) {
        prefs = next
        StormWalkthroughRepository.savePrefs(context, gameTitle, next)
    }

    fun loadSingleChapter(wikiPage: String) {
        val cur = data ?: return
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                StormWalkthroughRepository.fetchChapter(context, gameTitle, platformName, wikiPage)
            }
            res.onSuccess { content ->
                val updatedChs = cur.chapters.map { ch ->
                    if (ch.wikiPage == wikiPage) {
                        ch.copy(content = content.ifBlank { ch.content }, loaded = true)
                    } else ch
                }
                data = cur.copy(chapters = updatedChs)
                cur.chapters.firstOrNull { it.wikiPage == wikiPage }?.let {
                    expandedIds = expandedIds + it.id
                }
            }
        }
    }

    fun loadBatchChapters(count: Int) {
        val cur = data ?: return
        if (loadingBatch) return
        val pending = cur.chapters.filter { !it.loaded && it.wikiPage.isNotBlank() }.take(count)
        if (pending.isEmpty()) return
        loadingBatch = true
        scope.launch {
            var latest = cur
            for (ch in pending) {
                val content = withContext(Dispatchers.IO) {
                    StormWalkthroughRepository.fetchChapter(context, gameTitle, platformName, ch.wikiPage).getOrNull().orEmpty()
                }
                if (content.isNotBlank()) {
                    latest = latest.copy(
                        chapters = latest.chapters.map { item ->
                            if (item.wikiPage == ch.wikiPage) item.copy(content = content, loaded = true) else item
                        }
                    )
                    data = latest
                }
            }
            loadingBatch = false
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }

        if (minimized) {
            val totalCh = data?.chapters?.size ?: 0
            val doneCh = prefs.completedChapters.size
            val suffix = if (totalCh > 0) " $doneCh/$totalCh" else ""
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            offsetX = (offsetX + drag.x).coerceIn(-maxWpx * 0.7f, 0f)
                            offsetY = (offsetY + drag.y).coerceIn(-maxHpx * 0.75f, 0f)
                        }
                    }
                    .clickable { minimized = false },
                shape = RoundedCornerShape(999.dp),
                color = Color(0xEB0E101E),
                elevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .border(1.5.dp, accent, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.List, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.storm_walkthrough_title) + suffix,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            return@BoxWithConstraints
        }

        val targetWidthDp = when (sizePreset) {
            0 -> (maxWidth * 0.42f).coerceIn(270.dp, 340.dp)
            2 -> (maxWidth * 0.88f).coerceIn(320.dp, 560.dp)
            else -> (maxWidth * 0.62f).coerceIn(300.dp, 420.dp)
        }
        val targetHeightDp = when (sizePreset) {
            0 -> (maxHeight * 0.56f).coerceIn(260.dp, 420.dp)
            2 -> (maxHeight * 0.86f).coerceIn(340.dp, 680.dp)
            else -> (maxHeight * 0.72f).coerceIn(300.dp, 540.dp)
        }
        val cardBg = Color(0xFF0E101E).copy(alpha = prefs.opacity)
        val txtColor = Color(0xFFF1F5F9)
        val mutedColor = Color(0xFFCBD5E1)
        val q = search.trim().lowercase()

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .width(targetWidthDp)
                .height(targetHeightDp)
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.5.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(14.dp)),
        ) {
            // Draggable Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.34f))
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val limX = ((maxWpx - with(density) { targetWidthDp.toPx() }) * 0.5f - 12f).coerceAtLeast(0f)
                            val limY = (maxHpx - with(density) { targetHeightDp.toPx() } - 24f).coerceAtLeast(0f)
                            offsetX = (offsetX + drag.x).coerceIn(-limX, limX)
                            offsetY = (offsetY + drag.y).coerceIn(0f, limY)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Default.List, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.storm_walkthrough_title),
                        color = txtColor,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (gameTitle.isNotBlank()) {
                        Text(
                            text = StormWalkthroughRepository.cleanRomTitle(gameTitle),
                            color = mutedColor.copy(alpha = 0.8f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Refresh",
                    tint = txtColor,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { triggerFetch(true) }
                        .padding(2.dp),
                )
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = if (settingsOpen) accent else txtColor,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { settingsOpen = !settingsOpen }
                        .padding(2.dp),
                )
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = txtColor,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { minimized = true; settingsOpen = false }
                        .padding(2.dp),
                )
            }

            // Settings Popover
            if (settingsOpen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.42f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${stringResource(R.string.storm_walkthrough_opacity)}: ${(prefs.opacity * 100).roundToInt()}%", color = txtColor, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(0.45f, 0.75f, 0.95f).forEach { op ->
                                Text(
                                    text = "${(op * 100).roundToInt()}%",
                                    color = txtColor,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (kotlin.math.abs(prefs.opacity - op) < 0.04f) accent else Color.White.copy(alpha = 0.14f))
                                        .clickable { updatePrefs(prefs.copy(opacity = op)) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Slider(
                        value = prefs.opacity,
                        onValueChange = { updatePrefs(prefs.copy(opacity = it)) },
                        valueRange = 0.30f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.height(20.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "A-",
                                color = txtColor,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable { updatePrefs(prefs.copy(fontSizeSp = (prefs.fontSizeSp - 1f).coerceAtLeast(11f))) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                            Text(
                                "A+",
                                color = txtColor,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable { updatePrefs(prefs.copy(fontSizeSp = (prefs.fontSizeSp + 1f).coerceAtMost(18f))) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("S", "M", "L").forEachIndexed { idx, lbl ->
                                Text(
                                    lbl,
                                    color = txtColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (sizePreset == idx) accent else Color.White.copy(alpha = 0.14f))
                                        .clickable { sizePreset = idx }
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Search Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 6.dp),
            ) {
                if (search.isEmpty()) {
                    Text(stringResource(R.string.storm_walkthrough_search), color = mutedColor.copy(alpha = 0.6f), fontSize = 11.5.sp)
                }
                BasicTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    textStyle = TextStyle(color = txtColor, fontSize = 11.5.sp),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 5 Tabs
            val d = data
            val tabs = listOf(
                Triple("guide", stringResource(R.string.storm_walkthrough_tab_guide), d?.chapters?.size ?: 0),
                Triple("bosses", stringResource(R.string.storm_walkthrough_tab_bosses), d?.bosses?.size ?: 0),
                Triple("secrets", stringResource(R.string.storm_walkthrough_tab_secrets), d?.secrets?.size ?: 0),
                Triple("codes", stringResource(R.string.storm_walkthrough_tab_codes), d?.codes?.size ?: 0),
                Triple("mods", stringResource(R.string.storm_walkthrough_tab_mods), (d?.mods?.size ?: 0) + (d?.manuals?.size ?: 0)),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabs.chunked(3).forEach { rowTabs ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowTabs.forEach { (id, label, count) ->
                            val active = prefs.lastTab == id
                            Text(
                                text = if (count > 0) "$label $count" else label,
                                color = if (active) Color.White else mutedColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (active) accent else Color.White.copy(alpha = 0.08f))
                                    .clickable { updatePrefs(prefs.copy(lastTab = id)) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Scrollable Content
            StormWalkthroughTabContent(
                modifier = Modifier.weight(1f),
                context = context,
                d = d,
                loading = loading,
                loadingBatch = loadingBatch,
                errorMsg = errorMsg,
                prefs = prefs,
                q = q,
                expandedIds = expandedIds,
                accent = accent,
                txtColor = txtColor,
                mutedColor = mutedColor,
                isRaHardcore = isRaHardcore,
                onRetry = { triggerFetch(true) },
                onToggleExpand = { id -> expandedIds = if (expandedIds.contains(id)) expandedIds - id else expandedIds + id },
                onUpdatePrefs = { next -> updatePrefs(next) },
                onLoadChapter = { wp -> loadSingleChapter(wp) },
                onLoadBatch = { cnt -> loadBatchChapters(cnt) },
                onApplyCheat = onApplyCheat,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                me.magnum.melonds.ui.common.UnifiedBackButton(onClick = onDismiss)
            }
        }
    }
}