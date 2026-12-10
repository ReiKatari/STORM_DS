package me.magnum.melonds.multiplayer

import android.text.format.DateUtils
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.SharedFlow
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.ui.romlist.composables.DsBoxArtAspectRatio
import me.magnum.melonds.ui.romlist.composables.PlatformBadge
import me.magnum.melonds.ui.romlist.composables.romDisplayName
import me.magnum.melonds.ui.romlist.composables.romPlatformLabel
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon

@Composable
fun MultiplayerCreate(
    viewModel: MultiplayerViewModel,
    wide: Boolean,
    pad: SharedFlow<Int>,
    editing: Boolean,
    initialInternetTunnel: Boolean = false,
    onBios: () -> Unit,
    requestPermission: (() -> Unit) -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = watermelon
    val roms by viewModel.roms.collectAsState()
    val bios by viewModel.bios.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val failure by viewModel.failure.collectAsState()
    val current = viewModel.room.collectAsState().value?.info
    var play by rememberSaveable { mutableStateOf(current?.play ?: MultiplayerRoom.Play.ROM) }
    var useInternetTunnel by rememberSaveable(initialInternetTunnel) { mutableStateOf(initialInternetTunnel) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var showAll by rememberSaveable(play) { mutableStateOf(false) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val steps = if (play == MultiplayerRoom.Play.CHAT) listOf(0) else listOf(0, 1)
    val index = steps.indexOf(step).coerceAtLeast(0)
    var query by rememberSaveable { mutableStateOf("") }
    val catalog by produceState<MultiplayerCatalog?>(null, viewModel) { value = viewModel.gameCatalog() }
    val eligible = remember(roms, play, showAll, catalog) {
        if (showAll) roms else roms.filter { (catalog?.get(it)?.players(play) ?: 0) >= 2 }
    }
    val shown = remember(eligible, query, filter) {
        when {
            query.isNotBlank() -> eligible.filter {
                romDisplayName(it).contains(query.trim(), true) || it.fileName.contains(query.trim(), true)
            }
            filter == 1 -> eligible.filter { it.lastPlayed != null }.sortedByDescending { it.lastPlayed!!.time }.take(30)
            filter == 2 -> eligible.filter { it.isFavorite }
            else -> eligible
        }
    }
    val rom = shown.firstOrNull { it.uri.toString() == selected }
        ?: shown.firstOrNull { it.fileName == current?.game?.file && it.gameCode == current?.game?.code }
        ?: shown.firstOrNull()
    val canFinish = play == MultiplayerRoom.Play.CHAT || rom != null

    fun jump(direction: Int) {
        val currentLetter = rom?.let(::letterOf) ?: return
        val ordered = shown.sortedBy { romDisplayName(it).lowercase() }
        val letters = ordered.mapNotNull(::letterOf).distinct()
        val nextLetter = letters.getOrNull(letters.indexOf(currentLetter) + direction) ?: return
        selected = ordered.first { letterOf(it) == nextLetter }.uri.toString()
    }
    val last = index == steps.lastIndex

    fun finish() {
        if (!canFinish || busy) return
        if (editing) {
            viewModel.change(play, rom, showAll, onDone)
            return
        }
        val maximum = if (play == MultiplayerRoom.Play.CHAT) 16 else 8
        val open = { viewModel.host(play, rom, maximum, showAll, localOverInternet = useInternetTunnel) { ok -> if (ok) onDone() } }
        if (!useInternetTunnel && viewModel.directSupported && !viewModel.directPermitted()) {
            requestPermission { if (viewModel.directPermitted()) open() else viewModel.permissionDenied() }
        } else open()
    }

    fun next() {
        if (last) finish() else step = steps[index + 1]
    }

    fun back() {
        viewModel.dismissFailure()
        if (index == 0) onBack() else step = steps[index - 1]
    }

    val uriHandler = LocalUriHandler.current
    var searchFocused by remember(step) { mutableStateOf(false) }
    BackHandler { back() }
    val padAction by rememberUpdatedState<(Int) -> Unit> { key ->
        when (key) {
            KeyEvent.KEYCODE_BUTTON_START -> next()
            KeyEvent.KEYCODE_BUTTON_L1 -> if (step == 1) jump(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (step == 1) jump(1)
        }
    }
    LaunchedEffect(pad) { pad.collect { padAction(it) } }

    Column(Modifier.fillMaxSize()) {
        MultiplayerHeader(
            title = stringResource(if (step == 0) R.string.mp_create_title else if (play == MultiplayerRoom.Play.DOWNLOAD) R.string.mp_play_download else R.string.mp_play_rom),
            onBack = null,
        ) {
            if (step == 0) {
                Mono(
                    if (steps.size > 1) "${index + 1}/${steps.size} · ${stringResource(R.string.mp_step_mode)}" else stringResource(R.string.mp_step_mode),
                    size = 11.sp,
                    lines = 1,
                )
            } else {
                SearchField(
                    query,
                    { query = it },
                    eligible.size,
                    searchFocused,
                    Modifier.width(200.dp).onFocusChanged { searchFocused = it.isFocused },
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            when (step) {
                0 -> ModeStep(
                    play = play,
                    bios = bios,
                    editing = editing,
                    useInternetTunnel = useInternetTunnel,
                    onToggleInternetTunnel = { useInternetTunnel = it },
                    onBios = onBios,
                    onFocusMode = { mode, locked -> viewModel.focus.value = MultiplayerFocus.Mode(mode, locked) },
                ) {
                    if (it == play) next() else play = it
                }
                else -> GameStep(
                    shown,
                    rom,
                    filter,
                    wide,
                    query.isNotBlank(),
                    searchFocused,
                    catalog,
                    play,
                    showAll,
                    onShowAll = { showAll = !showAll; filter = 0; query = "" },
                    onFilter = { filter = it; query = "" },
                    onFocusGame = { viewModel.focus.value = MultiplayerFocus.Game(it, play) },
                ) {
                    if (it.uri == rom?.uri) next() else selected = it.uri.toString()
                }
            }
        }
        failure?.let { value ->
            if (value is MultiplayerViewModel.Failure.Message) {
                Text(
                    stringResource(value.text),
                    color = colors.goldText,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step == 1) {
                FilterChip("GameTDB", false) { uriHandler.openUri("https://www.gametdb.com/DS") }
            }
            PillButton(
                text = stringResource(if (!last) R.string.mp_next else if (editing) R.string.mp_save_game else R.string.mp_open_room),
                onClick = { next() },
                enabled = !busy && (step != 1 || rom != null),
                key = "START",
                modifier = Modifier.weight(1f),
            )
        }
        StormBottomBackBar(onBack = { back() })
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, total: Int, focused: Boolean, modifier: Modifier) {
    val colors = watermelon
    val focusManager = LocalFocusManager.current
    val inputMode = LocalInputModeManager.current
    fun leaveSearch() {
        if (!focusManager.moveFocus(FocusDirection.Down)) focusManager.clearFocus()
    }
    BackHandler(enabled = focused) { leaveSearch() }
    BasicTextField(
        value = query,
        onValueChange = { onQuery(it.take(40)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { leaveSearch() }),
        textStyle = TextStyle(color = colors.text, fontFamily = WatermelonMono, fontSize = 12.sp),
        cursorBrush = SolidColor(colors.green),
        modifier = modifier
            .focusProperties { canFocus = focused || inputMode.inputMode == InputMode.Touch }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) {
                    leaveSearch()
                    true
                } else false
            },
        decorationBox = { inner ->
            Row(
                Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(colors.surface2)
                    .border(if (focused) 2.dp else 1.dp, if (focused) colors.green else colors.line, RoundedCornerShape(19.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Search, null, tint = colors.text2, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Mono(stringResource(R.string.mp_search_games, total), color = colors.text3, size = 12.sp, spacing = 0.sp, lines = 1)
                    inner()
                }
            }
        },
    )
}

@Composable
private fun ModeStep(
    play: MultiplayerRoom.Play,
    bios: Boolean,
    editing: Boolean,
    useInternetTunnel: Boolean,
    onToggleInternetTunnel: (Boolean) -> Unit,
    onBios: () -> Unit,
    onFocusMode: (MultiplayerRoom.Play, Boolean) -> Unit,
    onPick: (MultiplayerRoom.Play) -> Unit,
) {
    val colors = watermelon
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val chatLocked = !bios
    val locked = play == MultiplayerRoom.Play.CHAT && chatLocked

    val modeSelector: @Composable (Modifier) -> Unit = { mod ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!editing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.mp_transport_direct), !useInternetTunnel) { onToggleInternetTunnel(false) }
                    FilterChip(stringResource(R.string.mp_transport_internet), useInternetTunnel) { onToggleInternetTunnel(true) }
                }
            }
            Mono(stringResource(R.string.mp_how_play).trimEnd('?', '¿').trimStart('¿').uppercase(), Modifier.padding(start = 2.dp, bottom = 2.dp))
            listOf(
                Triple(MultiplayerRoom.Play.ROM, Icons.Filled.SportsEsports, R.string.mp_play_rom),
                Triple(MultiplayerRoom.Play.DOWNLOAD, Icons.Filled.Wifi, R.string.mp_play_download),
                Triple(MultiplayerRoom.Play.CHAT, Icons.AutoMirrored.Filled.Chat, R.string.mp_play_chat),
            ).forEach { (mode, icon, title) ->
                val itemLocked = mode == MultiplayerRoom.Play.CHAT && chatLocked
                MenuTile(
                    onClick = { if (itemLocked) onBios() else onPick(mode) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .let { if (mode == play) it.focusRequester(focus) else it }
                        .onFocusChanged { if (it.isFocused) onFocusMode(mode, itemLocked) },
                    selected = mode == play && !itemLocked,
                    dim = itemLocked,
                ) {
                    Icon(icon, null, tint = colors.green, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    TileTitle(stringResource(title), Modifier.weight(1f))
                    Mono(
                        if (itemLocked) "BIOS" else stringResource(R.string.mp_max, if (mode == MultiplayerRoom.Play.CHAT) 16 else 8),
                        color = if (itemLocked) colors.goldText else colors.text3,
                        spacing = 0.5.sp,
                        lines = 1,
                    )
                }
            }
        }
    }

    val modePreview: @Composable (Modifier) -> Unit = { mod ->
        Column(
            mod.panel(colors, 16.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Mono(stringResource(R.string.mp_each_needs))
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            ) {
                (0 until 3).forEach { index -> ConsoleNeed(play, index) }
            }
            Text(
                stringResource(
                    when (play) {
                        MultiplayerRoom.Play.ROM -> R.string.mp_play_rom_desc
                        MultiplayerRoom.Play.DOWNLOAD -> R.string.mp_play_download_desc
                        MultiplayerRoom.Play.CHAT -> R.string.mp_play_chat_desc
                    },
                ),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
            )
            Mono(
                stringResource(
                    when {
                        locked -> R.string.mp_meta_chat_locked
                        play == MultiplayerRoom.Play.ROM -> R.string.mp_meta_rom
                        play == MultiplayerRoom.Play.DOWNLOAD -> R.string.mp_meta_download
                        else -> R.string.mp_meta_chat
                    },
                ).uppercase(),
                color = if (locked) colors.goldText else colors.text2,
                size = 11.sp,
                spacing = 0.5.sp,
                lines = 2,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) {
            Row(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                modeSelector(Modifier.width(300.dp))
                modePreview(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                modeSelector(Modifier.fillMaxWidth())
                modePreview(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun ConsoleNeed(play: MultiplayerRoom.Play, index: Int) {
    val colors = watermelon
    val receives = play == MultiplayerRoom.Play.DOWNLOAD && index > 0
    val transition = rememberInfiniteTransition(label = "receive")
    val wave by transition.animateFloat(0.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "wave")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(58.dp, 64.dp)) {
            val unit = size.width / 58f
            val body = colors.surface2
            val stroke = if (index == 0) colors.green else colors.text.copy(alpha = 0.22f)
            val screen = if (receives) colors.surface2 else Color(0xFF30BAF3)
            fun shell(y: Float, h: Float) {
                drawRoundRect(body, Offset(4 * unit, y * unit), Size(50 * unit, h * unit), CornerRadius(5 * unit))
                drawRoundRect(stroke, Offset(4 * unit, y * unit), Size(50 * unit, h * unit), CornerRadius(5 * unit), style = Stroke(2 * unit))
            }
            shell(2f, 28f)
            drawRoundRect(screen, Offset(10 * unit, 7 * unit), Size(38 * unit, 18 * unit), CornerRadius(2 * unit))
            shell(33f, 29f)
            drawRoundRect(screen, Offset(17 * unit, 37 * unit), Size(24 * unit, 18 * unit), CornerRadius(2 * unit))
            val dot = colors.text.copy(alpha = 0.25f)
            drawCircle(dot, 2.5f * unit, Offset(10 * unit, 47 * unit))
            drawCircle(dot, 2f * unit, Offset(48 * unit, 44 * unit))
            drawCircle(dot, 2f * unit, Offset(48 * unit, 50 * unit))
        }
        val (text, background, ink) = when {
            play == MultiplayerRoom.Play.CHAT -> Triple(stringResource(R.string.mp_need_menu), colors.surface3, colors.text)
            receives -> Triple(stringResource(R.string.mp_need_receives), colors.greenDim, colors.goodText)
            else -> Triple("ROM", colors.surface3, colors.text)
        }
        Box(
            Modifier
                .height(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(background)
                .alpha(if (receives) wave else 1f)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Mono(text, color = ink, size = 10.sp, spacing = 0.5.sp, lines = 1)
        }
    }
}

@Composable
private fun GameStep(
    shown: List<Rom>,
    rom: Rom?,
    filter: Int,
    wide: Boolean,
    searching: Boolean,
    searchFocused: Boolean,
    catalog: MultiplayerCatalog?,
    play: MultiplayerRoom.Play,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onFilter: (Int) -> Unit,
    onFocusGame: (Rom) -> Unit,
    onPick: (Rom) -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    val repeated = remember(shown) { shown.groupingBy { romDisplayName(it) }.eachCount().filterValues { it > 1 }.keys }
    val letters = remember(shown) { shown.mapNotNull { letterOf(it) }.distinct() }
    val current = rom?.let { letterOf(it) }
    LaunchedEffect(filter, rom?.uri, shown.size, searchFocused) {
        val index = shown.indexOfFirst { it.uri == rom?.uri }
        if (index >= 0) {
            grid.scrollToItem(index)
            if (!searchFocused) {
                withFrameNanos { }
                runCatching { focus.requestFocus() }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                listOf(
                    0 to R.string.mp_filter_library,
                    1 to R.string.mp_filter_recent,
                    2 to R.string.mp_filter_favorites,
                ).forEachIndexed { idx, (value, label) ->
                    if (idx > 0) Spacer(Modifier.width(7.dp))
                    FilterChip(stringResource(label).uppercase(), filter == value && !searching) { onFilter(value) }
                }
            }
            item {
                FilterChip(stringResource(R.string.mp_show_all).uppercase(), showAll, onShowAll)
            }
            item {
                Mono(
                    when {
                        searching -> pluralStringResource(R.plurals.mp_count_found, shown.size, shown.size)
                        filter == 1 -> pluralStringResource(R.plurals.mp_count_recent, shown.size, shown.size)
                        filter == 2 -> pluralStringResource(R.plurals.mp_count_favorites, shown.size, shown.size)
                        else -> pluralStringResource(R.plurals.mp_count_games, shown.size, shown.size)
                    }.uppercase(),
                    size = 11.sp,
                    spacing = 0.sp,
                    lines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        if (shown.isEmpty()) {
            val emptyText = when {
                catalog == null && !showAll -> R.string.mp_reading_headers
                searching -> R.string.mp_search_empty
                !showAll -> R.string.mp_no_games_for_mode
                else -> R.string.mp_no_games
            }
            Text(stringResource(emptyText), color = colors.text2, fontSize = 15.sp, modifier = Modifier.padding(16.dp))
        }
        Row(Modifier.weight(1f).padding(start = 16.dp, top = 8.dp)) {
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(if (wide) 5 else 3),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(shown, key = { it.uri.toString() }) { item ->
                    val on = item.uri == rom?.uri
                    val name = romDisplayName(item)
                    var focused by remember { mutableStateOf(false) }
                    val marquee = if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
                    val modes = catalog?.get(item)
                    val players = modes?.players(play) ?: 0
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Pressable(
                            onClick = { onPick(item) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(DsBoxArtAspectRatio)
                                .let { if (on) it.focusRequester(focus) else it }
                                .onFocusChanged {
                                    focused = it.isFocused
                                    if (it.isFocused) onFocusGame(item)
                                },
                            selected = on,
                            border = colors.line,
                            label = name,
                        ) {
                            GameArt(item, name, Modifier.fillMaxSize(), initials = 30.sp)
                            PlatformBadge(romPlatformLabel(item), Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 6.dp))
                            Column(
                                Modifier.align(Alignment.TopEnd).padding(6.dp),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (players >= 2) CapabilityBadge(players.toString(), people = true)
                                if ((modes?.singleCard ?: 0) >= 2) CapabilityBadge("DL", people = false)
                            }
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                                    .padding(start = 8.dp, end = if (on) 32.dp else 8.dp, top = 16.dp, bottom = 7.dp),
                            ) {
                                Text(
                                    name,
                                    marquee,
                                    color = Color.White,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    maxLines = 1,
                                    overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                                )
                            }
                            if (on) {
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(colors.green),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Check, null, tint = MaterialTheme.colors.onPrimary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        val detail = when {
                            name in repeated -> item.fileName
                            filter == 1 && item.lastPlayed != null -> context.getString(
                                R.string.rom_last_played_format,
                                DateUtils.getRelativeTimeSpanString(item.lastPlayed!!.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                            )
                            else -> null
                        }
                        detail?.let { Mono(it, marquee, color = if (on) colors.text else colors.text3, size = 10.sp, spacing = 0.sp, lines = 1) }
                    }
                }
            }
            Column(
                Modifier.width(26.dp).padding(top = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                letters.forEach { letter ->
                    val on = letter == current
                    Box(
                        Modifier
                            .size(20.dp, if (on) 18.dp else 14.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (on) colors.green else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            letter.toString(),
                            color = if (on) MaterialTheme.colors.onPrimary else colors.text3,
                            fontFamily = WatermelonMono,
                            fontSize = 10.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            lineHeight = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = watermelon
    Pressable(
        onClick = onClick,
        modifier = Modifier.height(30.dp),
        shape = RoundedCornerShape(14.dp),
        background = if (selected) colors.green else colors.surface2,
        border = if (selected) null else colors.line,
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colors.onPrimary else colors.text2,
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun CapabilityBadge(text: String, people: Boolean) {
    val colors = watermelon
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .height(20.dp)
            .clip(shape)
            .background(if (people) colors.surface.copy(alpha = 0.88f) else Color(0xFF30BAF3).copy(alpha = 0.9f))
            .let { if (people) it.border(1.dp, colors.line, shape) else it }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (people) Icon(Icons.Filled.Group, null, tint = colors.text, modifier = Modifier.size(12.dp))
        Text(
            text,
            color = if (people) colors.text else Color(0xFF0A090C),
            fontFamily = WatermelonMono,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            lineHeight = 10.sp,
        )
    }
}

private fun letterOf(rom: Rom): Char? = romDisplayName(rom).firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it else '#' }
