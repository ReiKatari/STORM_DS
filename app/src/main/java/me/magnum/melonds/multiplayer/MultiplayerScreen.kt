package me.magnum.melonds.multiplayer

import android.content.SharedPreferences
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.ui.common.WatermelonMark
import me.magnum.melonds.ui.common.WatermelonRowSeparator
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon

private const val PENDING_JOIN_MS = 15_000L

enum class MultiplayerPage { PERMISSION, HUB, CREATE, EDIT, LOBBY, JOIN, CONNECTING, DIRECT_FAIL, PROFILE }

class MultiplayerActions(
    val exit: () -> Unit,
    val launchRom: (Rom) -> Unit,
    val launchFirmware: () -> Unit,
    val openBiosSettings: () -> Unit,
    val openWifiSettings: () -> Unit,
    val requestPermission: (() -> Unit) -> Unit,
    val permissionPrompted: () -> Boolean,
    val markPermissionPrompted: () -> Unit,
)

@Composable
fun MultiplayerScreen(viewModel: MultiplayerViewModel, pad: SharedFlow<Int>, actions: MultiplayerActions, pendingJoin: String? = null) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val room by viewModel.room.collectAsState()
    val status by viewModel.status.collectAsState()
    val initial = remember {
        val mode = status.optInt("mode")
        when {
            room != null || MultiplayerSession.active || mode == 1 || mode == 2 -> MultiplayerPage.LOBBY
            pendingJoin == null && viewModel.directSupported && !viewModel.directPermitted() && !actions.permissionPrompted() -> MultiplayerPage.PERMISSION
            else -> MultiplayerPage.HUB
        }
    }
    var page by rememberSaveable { mutableStateOf(initial) }
    var previous by rememberSaveable { mutableStateOf(MultiplayerPage.HUB) }
    var createInternetTunnel by rememberSaveable { mutableStateOf(false) }
    fun go(next: MultiplayerPage) {
        previous = page
        page = next
    }

    fun join(nearby: MultiplayerViewModel.Nearby, fallback: MultiplayerPage) {
        go(MultiplayerPage.CONNECTING)
        viewModel.join(nearby) { ok ->
            page = when {
                ok -> MultiplayerPage.LOBBY
                viewModel.failure.value is MultiplayerViewModel.Failure.Direct -> MultiplayerPage.DIRECT_FAIL
                else -> fallback
            }
        }
    }

    var waiting by rememberSaveable { mutableStateOf(pendingJoin) }
    val nearby by viewModel.nearby.collectAsState()
    LaunchedEffect(nearby, waiting, page) {
        val key = waiting ?: return@LaunchedEffect
        if (page != MultiplayerPage.HUB) return@LaunchedEffect
        nearby.firstOrNull { it.key == key }?.let {
            waiting = null
            join(it, MultiplayerPage.HUB)
        }
    }
    LaunchedEffect(waiting) {
        if (waiting != null) {
            delay(PENDING_JOIN_MS)
            waiting = null
        }
    }
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.refresh()
            while (true) {
                viewModel.poll()
                delay(1000)
            }
        }
    }
    val searching = page == MultiplayerPage.HUB || page == MultiplayerPage.JOIN
    DisposableEffect(searching, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && searching && room == null) viewModel.search()
            if (event == Lifecycle.Event.ON_STOP) viewModel.stopSearch()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (searching && room == null && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) viewModel.search()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (searching) viewModel.stopSearch()
        }
    }

    LaunchedEffect(page) { viewModel.page.value = page }
    val covers by viewModel.covers.collectAsState()
    CompositionLocalProvider(LocalGameCovers provides GameCovers(covers, viewModel::requestCover)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(watermelon.bg)) {
            val wide = maxWidth >= 800.dp && maxWidth / maxHeight > 1.5f
            when (page) {
                MultiplayerPage.PERMISSION -> MultiplayerPermission(
                    onContinue = {
                        actions.markPermissionPrompted()
                        actions.requestPermission { go(MultiplayerPage.HUB) }
                    },
                    onSkip = {
                        actions.markPermissionPrompted()
                        go(MultiplayerPage.HUB)
                    },
                    onBack = actions.exit,
                )
                MultiplayerPage.HUB -> MultiplayerHub(
                    viewModel = viewModel,
                    pad = pad,
                    onCreate = {
                        createInternetTunnel = false
                        go(MultiplayerPage.CREATE)
                    },
                    onCreateInternetTunnel = {
                        createInternetTunnel = true
                        go(MultiplayerPage.CREATE)
                    },
                    onJoinInternetTunnel = { code, hostPeer ->
                        go(MultiplayerPage.CONNECTING)
                        viewModel.joinLocalOverInternet(code, hostPeer) { ok ->
                            page = if (ok) MultiplayerPage.LOBBY else MultiplayerPage.HUB
                        }
                    },
                    onCode = { go(MultiplayerPage.JOIN) },
                    onProfile = { go(MultiplayerPage.PROFILE) },
                    onOpenBios = actions.openBiosSettings,
                    onJoin = { join(it, MultiplayerPage.HUB) },
                    onBack = actions.exit,
                )
                MultiplayerPage.CREATE, MultiplayerPage.EDIT -> MultiplayerCreate(
                    viewModel = viewModel,
                    wide = wide,
                    pad = pad,
                    editing = page == MultiplayerPage.EDIT,
                    initialInternetTunnel = if (page == MultiplayerPage.EDIT) false else createInternetTunnel,
                    onBios = actions.openBiosSettings,
                    requestPermission = actions.requestPermission,
                    onDone = { go(MultiplayerPage.LOBBY) },
                    onBack = { page = if (page == MultiplayerPage.EDIT) MultiplayerPage.LOBBY else MultiplayerPage.HUB },
                )
                MultiplayerPage.LOBBY -> MultiplayerLobby(
                    viewModel = viewModel,
                    wide = wide,
                    pad = pad,
                    actions = actions,
                    onEdit = { go(MultiplayerPage.EDIT) },
                    onProfile = { go(MultiplayerPage.PROFILE) },
                    onClosed = { page = MultiplayerPage.HUB },
                )
                MultiplayerPage.JOIN -> MultiplayerJoin(
                    viewModel = viewModel,
                    wide = wide,
                    pad = pad,
                    onJoin = { join(it, MultiplayerPage.JOIN) },
                    onBack = { page = MultiplayerPage.HUB },
                )
                MultiplayerPage.CONNECTING -> MultiplayerConnecting(viewModel = viewModel, onCancel = { page = MultiplayerPage.HUB })
                MultiplayerPage.DIRECT_FAIL -> MultiplayerDirectFail(
                    viewModel = viewModel,
                    pad = pad,
                    onRetry = {
                        viewModel.dismissFailure()
                        join(it, MultiplayerPage.HUB)
                    },
                    onOpenWifi = actions.openWifiSettings,
                    onBack = {
                        viewModel.dismissFailure()
                        page = MultiplayerPage.HUB
                    },
                )
                MultiplayerPage.PROFILE -> MultiplayerProfileScreen(
                    viewModel = viewModel,
                    pad = pad,
                    onBack = { page = previous.takeIf { it != MultiplayerPage.PROFILE } ?: MultiplayerPage.HUB },
                )
            }
        }
    }
}

@Composable
fun MultiplayerPermission(onContinue: () -> Unit, onSkip: () -> Unit, onBack: () -> Unit) {
    val colors = watermelon
    val focus = remember { FocusRequester() }
    BackHandler { onSkip() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize()) {
        MultiplayerHeader(
            title = stringResource(R.string.mp_perm_title),
            onBack = null,
            subtitle = stringResource(R.string.mp_first_time),
        )
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            val sideBySide = maxWidth >= 600.dp
            val ask = stringResource(if (Build.VERSION.SDK_INT >= 33) R.string.mp_perm_nearby else R.string.mp_perm_location)
            val bodyText = buildAnnotatedString {
                val text = stringResource(R.string.mp_perm_body, ask)
                val start = text.indexOf(ask)
                append(text)
                if (start >= 0) addStyle(SpanStyle(color = colors.goodText), start, start + ask.length)
            }
            if (sideBySide) {
                Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.width(236.dp).fillMaxHeight().panel(colors, 14.dp), contentAlignment = Alignment.Center) {
                        Waves(Modifier.size(220.dp))
                        Mono(stringResource(R.string.mp_perm_radar), Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), size = 10.sp)
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(bodyText, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
                        PermissionPoint(true, stringResource(R.string.mp_perm_find), stringResource(R.string.mp_perm_find_sub))
                        PermissionPoint(true, stringResource(R.string.mp_perm_direct), stringResource(R.string.mp_perm_direct_sub))
                        PermissionPoint(false, stringResource(R.string.mp_perm_private), stringResource(R.string.mp_perm_private_sub))
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MenuTile(onContinue, Modifier.weight(1.5f).height(50.dp).focusRequester(focus)) { TileTitle(stringResource(R.string.mp_continue), size = 15.sp) }
                            MenuTile(onSkip, Modifier.weight(1f).height(50.dp)) { TileTitle(stringResource(R.string.mp_not_now), size = 15.sp) }
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(168.dp).panel(colors, 14.dp), contentAlignment = Alignment.Center) {
                        Waves(Modifier.size(160.dp))
                        Mono(stringResource(R.string.mp_perm_radar), Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), size = 10.sp)
                    }
                    Text(bodyText, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp)
                    PermissionPoint(true, stringResource(R.string.mp_perm_find), stringResource(R.string.mp_perm_find_sub))
                    PermissionPoint(true, stringResource(R.string.mp_perm_direct), stringResource(R.string.mp_perm_direct_sub))
                    PermissionPoint(false, stringResource(R.string.mp_perm_private), stringResource(R.string.mp_perm_private_sub))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MenuTile(onContinue, Modifier.weight(1.4f).height(50.dp).focusRequester(focus)) { TileTitle(stringResource(R.string.mp_continue), size = 15.sp) }
                        MenuTile(onSkip, Modifier.weight(1f).height(50.dp)) { TileTitle(stringResource(R.string.mp_not_now), size = 15.sp) }
                    }
                }
            }
        }
        StormBottomBackBar(onBack = onBack)
    }
}

@Composable
private fun PermissionPoint(yes: Boolean, title: String, detail: String) {
    val colors = watermelon
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surface).border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Mono(if (yes) "✓" else "✕", Modifier.width(18.dp).padding(top = 2.dp), color = if (yes) colors.goodText else colors.text2, size = 11.sp, lines = 1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TileTitle(title, size = 14.sp)
            Text(detail, color = colors.text2, fontFamily = WatermelonMono, fontSize = 11.sp, lineHeight = 15.sp, softWrap = true)
        }
    }
}

@Composable
private fun Waves(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "waves")
    val first by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Restart), label = "first")
    val samples = listOf(
        MultiplayerProfile("Mara", "", 8, "diamond", 1, 1),
        MultiplayerProfile("Leo", "", 11, "bolt", 1, 1),
        MultiplayerProfile("Sofi", "", 5, "flower", 1, 1),
        MultiplayerProfile("", "", 2, "star", 1, 1),
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        listOf(first, (first + 0.5f) % 1f).forEach { phase ->
            Box(
                Modifier.size(220.dp).scale(0.35f + phase * 0.65f).alpha(1f - phase).clip(CircleShape)
                    .border(2.dp, watermelon.green.copy(alpha = 0.55f), CircleShape),
            )
        }
        Box(Modifier.size(150.dp).border(1.dp, watermelon.text.copy(alpha = 0.12f), CircleShape))
        MultiplayerAvatar(samples[3], 64.dp)
        MultiplayerAvatar(samples[0], 36.dp, Modifier.align(Alignment.TopStart).padding(start = 22.dp, top = 30.dp))
        MultiplayerAvatar(samples[1], 32.dp, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp, bottom = 40.dp))
        MultiplayerAvatar(samples[2], 30.dp, Modifier.align(Alignment.BottomStart).padding(start = 40.dp, bottom = 44.dp))
    }
}

@Composable
fun multiplayerTitle(): AnnotatedString {
    val title = stringResource(R.string.multiplayer_title)
    val green = watermelon.green
    return buildAnnotatedString {
        if (title.startsWith("Multi") && title.length > 5) {
            append("Multi")
            withStyle(SpanStyle(color = green)) { append(title.substring(5)) }
        } else append(title)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiplayerHub(
    viewModel: MultiplayerViewModel,
    pad: SharedFlow<Int>,
    onCreate: () -> Unit,
    onCreateInternetTunnel: () -> Unit,
    onJoinInternetTunnel: (String, String) -> Unit,
    onCode: () -> Unit,
    onProfile: () -> Unit,
    onOpenBios: () -> Unit,
    onJoin: (MultiplayerViewModel.Nearby) -> Unit,
    onBack: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context.applicationContext) }
    val profile by viewModel.profile.collectAsState()
    val nearby by viewModel.nearby.collectAsState()
    val internetRooms by viewModel.internetRooms.collectAsState()
    val failure by viewModel.failure.collectAsState()
    val library by viewModel.roms.collectAsState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var internetCodeDraft by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshInternetRooms()
    }

    var wfcServer by remember { mutableStateOf(prefs.getString("system_wfc_server", "none") ?: "none") }
    var customDns by remember { mutableStateOf(prefs.getString("system_wfc_custom_dns", "178.62.43.212") ?: "178.62.43.212") }
    var randomizeMac by remember { mutableStateOf(prefs.getBoolean("internal_randomize_mac_address", false)) }
    var macAddress by remember { mutableStateOf(prefs.getString("internal_mac_address", "") ?: profile.macAddress) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "system_wfc_server" -> wfcServer = sp.getString(key, "none") ?: "none"
                "system_wfc_custom_dns" -> customDns = sp.getString(key, "178.62.43.212") ?: "178.62.43.212"
                "internal_randomize_mac_address" -> randomizeMac = sp.getBoolean(key, false)
                "internal_mac_address" -> macAddress = sp.getString(key, "") ?: ""
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var showDnsDialog by remember { mutableStateOf(false) }
    var dnsDraft by remember { mutableStateOf(customDns) }
    var dnsInvalid by remember { mutableStateOf(false) }
    var isTestingWfc by remember { mutableStateOf(false) }
    var wfcTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val activeWfcIp = when (wfcServer) {
        "wiimmfi" -> "167.235.229.36"
        "kaeru" -> "178.62.43.212"
        "altwfc" -> "172.104.88.237"
        "custom" -> customDns.trim()
        else -> ""
    }
    val activeWfcLabel = when (wfcServer) {
        "wiimmfi" -> stringResource(R.string.mp_wfc_preset_wiimmfi)
        "kaeru" -> stringResource(R.string.mp_wfc_preset_kaeru)
        "altwfc" -> stringResource(R.string.mp_wfc_preset_altwfc)
        "custom" -> stringResource(R.string.mp_wfc_preset_custom)
        else -> stringResource(R.string.mp_wfc_preset_disabled)
    }

    BackHandler(enabled = !showDnsDialog) { onBack() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(pad) {
        pad.collect {
            when (it) {
                KeyEvent.KEYCODE_BUTTON_X -> onCreate()
                KeyEvent.KEYCODE_BUTTON_Y -> onCode()
                KeyEvent.KEYCODE_BUTTON_SELECT -> onProfile()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            MultiplayerHeader(multiplayerTitle(), onBack = null, leading = { WatermelonMark(height = 24.dp) }) {
                Pressable(
                    onClick = onProfile,
                    shape = RoundedCornerShape(21.dp),
                    background = colors.surface2,
                    border = colors.line,
                    label = stringResource(R.string.mp_profile_cd, profile.nickname),
                ) {
                    Row(
                        Modifier.height(40.dp).padding(start = 5.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MultiplayerAvatar(profile, 30.dp)
                        Text(
                            text = profile.nickname,
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val sideBySide = maxWidth >= 310.dp
                    if (sideBySide) {
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HubActionCard(
                                title = stringResource(R.string.mp_create_title),
                                icon = Icons.Filled.Add,
                                onClick = {
                                    viewModel.focus.value = null
                                    onCreate()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .focusRequester(focus)
                                    .onFocusChanged { if (it.isFocused) viewModel.focus.value = null },
                            )
                            HubActionCard(
                                title = stringResource(R.string.mp_enter_code),
                                icon = Icons.Filled.Keyboard,
                                onClick = {
                                    viewModel.focus.value = null
                                    onCode()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onFocusChanged { if (it.isFocused) viewModel.focus.value = null },
                            )
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HubActionCard(
                                title = stringResource(R.string.mp_create_title),
                                icon = Icons.Filled.Add,
                                onClick = onCreate,
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                            HubActionCard(
                                title = stringResource(R.string.mp_enter_code),
                                icon = Icons.Filled.Keyboard,
                                onClick = onCode,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Nearby rooms card
                Column(
                    modifier = Modifier.fillMaxWidth().panel(colors, 16.dp).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.mp_nearby),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                        )
                        Pulse()
                        Text(
                            text = stringResource(R.string.mp_searching_rooms),
                            color = colors.text2,
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                            softWrap = true,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = pluralStringResource(R.plurals.mp_rooms, nearby.size, nearby.size),
                            color = colors.text2,
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                        )
                    }
                    failure?.let { value ->
                        if (value is MultiplayerViewModel.Failure.Message) {
                            Text(
                                text = stringResource(value.text),
                                color = colors.goldText,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                    if (nearby.isEmpty()) {
                        Text(
                            text = stringResource(R.string.mp_nearby_empty),
                            color = colors.text2,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            nearby.forEach { room ->
                                RoomCard(room, matchRom(library.asSequence(), room.game), onJoin) {
                                    viewModel.focus.value = MultiplayerFocus.Room(room)
                                }
                            }
                        }
                    }
                }

                // Local over Internet (SGW Relay Tunnel)
                Column(
                    modifier = Modifier.fillMaxWidth().panel(colors, 16.dp).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null, tint = colors.green, modifier = Modifier.size(19.dp))
                        Text(
                            text = stringResource(R.string.mp_local_over_internet_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Tag(stringResource(R.string.mp_tag_internet_tunnel), TagKind.GOOD)
                    }
                    Text(
                        text = stringResource(R.string.mp_local_over_internet_desc),
                        color = colors.text2,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Pressable(
                            onClick = onCreateInternetTunnel,
                            shape = RoundedCornerShape(10.dp),
                            background = colors.green,
                            border = null,
                        ) {
                            Text(
                                text = stringResource(R.string.mp_local_over_internet_host_btn),
                                color = MaterialTheme.colors.onPrimary,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                        Pressable(
                            onClick = { viewModel.refreshInternetRooms() },
                            shape = RoundedCornerShape(10.dp),
                            background = colors.surface2,
                            border = colors.line,
                        ) {
                            Text(
                                text = stringResource(R.string.mp_local_over_internet_refresh),
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WatermelonField(
                            value = internetCodeDraft,
                            onChange = { internetCodeDraft = it.uppercase().take(8) },
                            modifier = Modifier.weight(1f),
                            type = KeyboardType.Ascii,
                            fontSize = 15,
                            onDone = {
                                if (internetCodeDraft.trim().length >= 4) {
                                    onJoinInternetTunnel(internetCodeDraft.trim(), "")
                                }
                            },
                        )
                        Pressable(
                            onClick = { onJoinInternetTunnel(internetCodeDraft.trim(), "") },
                            enabled = internetCodeDraft.trim().length >= 4,
                            shape = RoundedCornerShape(12.dp),
                            background = if (internetCodeDraft.trim().length >= 4) colors.green else colors.surface2,
                            border = if (internetCodeDraft.trim().length >= 4) null else colors.line,
                        ) {
                            Text(
                                text = stringResource(R.string.mp_local_over_internet_join_btn),
                                color = if (internetCodeDraft.trim().length >= 4) MaterialTheme.colors.onPrimary else colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            )
                        }
                    }
                    if (internetRooms.isEmpty()) {
                        Text(
                            text = stringResource(R.string.mp_local_over_internet_rooms_empty),
                            color = colors.text2,
                            fontSize = 13.sp,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            internetRooms.forEach { iRoom ->
                                Pressable(
                                    onClick = { onJoinInternetTunnel(iRoom.roomCode, iRoom.hostPeerId) },
                                    shape = RoundedCornerShape(12.dp),
                                    background = colors.surface2,
                                    border = colors.line,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = iRoom.roomCode,
                                            color = colors.green,
                                            fontFamily = WatermelonMono,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                        )
                                        Text(
                                            text = iRoom.gameTitle.ifBlank { "Nintendo DS" },
                                            color = colors.text,
                                            fontFamily = SpaceGrotesk,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Mono(
                                            "${iRoom.playerCount}/${iRoom.maxPlayers} · SGW",
                                            color = colors.text2,
                                            size = 10.sp,
                                            lines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Network and Nintendo WFC unified panel
                Column(
                    modifier = Modifier.fillMaxWidth().panel(colors, 16.dp).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null, tint = colors.green, modifier = Modifier.size(19.dp))
                        Text(
                            text = stringResource(R.string.mp_wfc_section_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Tag(
                            text = stringResource(if (wfcServer == "none") R.string.mp_wfc_status_disabled else R.string.mp_wfc_status_active).uppercase(),
                            kind = if (wfcServer == "none") TagKind.NEUTRAL else TagKind.GOOD,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WfcInfoRow(
                            label = stringResource(R.string.mp_wfc_server_label),
                            value = activeWfcLabel,
                        )
                        WatermelonRowSeparator()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.mp_wfc_dns_label),
                                color = colors.text2,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (activeWfcIp.isNotEmpty()) activeWfcIp else stringResource(R.string.mp_wfc_status_disabled),
                                color = if (activeWfcIp.isNotEmpty()) colors.text else colors.text3,
                                fontFamily = WatermelonMono,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (wfcServer == "custom") {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.greenDim)
                                        .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            dnsDraft = customDns
                                            dnsInvalid = false
                                            showDnsDialog = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.mp_wfc_edit_dns),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                    )
                                }
                            }
                        }
                        WatermelonRowSeparator()
                        WfcInfoRow(
                            label = stringResource(R.string.mp_wfc_mac_label),
                            value = if (randomizeMac) {
                                stringResource(R.string.mp_wfc_mac_random_value)
                            } else {
                                macAddress.ifBlank { profile.macAddress }
                            },
                            mono = !randomizeMac,
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val presets = listOf(
                            "none" to stringResource(R.string.mp_wfc_preset_disabled),
                            "wiimmfi" to stringResource(R.string.mp_wfc_preset_wiimmfi),
                            "kaeru" to stringResource(R.string.mp_wfc_preset_kaeru),
                            "altwfc" to stringResource(R.string.mp_wfc_preset_altwfc),
                            "custom" to stringResource(R.string.mp_wfc_preset_custom),
                        )
                        presets.forEach { (key, label) ->
                            val selected = wfcServer == key
                            Pressable(
                                onClick = {
                                    wfcServer = key
                                    wfcTestResult = null
                                    prefs.edit().putString("system_wfc_server", key).apply()
                                    if (key == "custom") {
                                        dnsDraft = customDns
                                        dnsInvalid = false
                                        showDnsDialog = true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                background = if (selected) colors.green else colors.surface2,
                                selected = selected,
                                border = if (selected) null else colors.line,
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) MaterialTheme.colors.onPrimary else colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    if (isTestingWfc || wfcTestResult != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isTestingWfc -> colors.surface2
                                        wfcTestResult?.first == true -> colors.greenDim
                                        else -> colors.red.copy(alpha = 0.14f)
                                    },
                                )
                                .border(
                                    1.dp,
                                    when {
                                        isTestingWfc -> colors.line
                                        wfcTestResult?.first == true -> colors.green.copy(alpha = 0.55f)
                                        else -> colors.red.copy(alpha = 0.55f)
                                    },
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isTestingWfc) {
                                CircularProgressIndicator(
                                    color = colors.green,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = if (isTestingWfc) {
                                    stringResource(R.string.mp_wfc_testing, activeWfcIp)
                                } else {
                                    wfcTestResult?.second.orEmpty()
                                },
                                color = when {
                                    isTestingWfc -> colors.text2
                                    wfcTestResult?.first == true -> colors.green
                                    else -> colors.red
                                },
                                fontFamily = WatermelonMono,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }

                    val canTest = wfcServer != "none" && isValidIpv4(activeWfcIp) && !isTestingWfc
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Pressable(
                            onClick = {
                                if (!canTest) return@Pressable
                                isTestingWfc = true
                                wfcTestResult = null
                                val target = activeWfcIp
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { probeWfcDnsServer(target) }
                                    isTestingWfc = false
                                    wfcTestResult = if (result.first) {
                                        true to context.getString(R.string.mp_wfc_test_ok, result.second)
                                    } else {
                                        false to context.getString(R.string.mp_wfc_test_fail, result.third ?: "Timeout")
                                    }
                                }
                            },
                            enabled = canTest,
                            shape = RoundedCornerShape(12.dp),
                            background = if (canTest) colors.green else colors.surface2,
                            border = if (canTest) null else colors.line,
                        ) {
                            Text(
                                text = stringResource(R.string.mp_wfc_test_button),
                                color = if (canTest) MaterialTheme.colors.onPrimary else colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }

                        Pressable(
                            onClick = onProfile,
                            shape = RoundedCornerShape(12.dp),
                            background = colors.surface2,
                            border = colors.line,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Filled.Person, contentDescription = null, tint = colors.green, modifier = Modifier.size(16.dp))
                                Text(
                                    text = stringResource(R.string.mp_wfc_open_profile),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                )
                            }
                        }

                        Pressable(
                            onClick = onOpenBios,
                            shape = RoundedCornerShape(12.dp),
                            background = colors.surface2,
                            border = colors.line,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Filled.Memory, contentDescription = null, tint = colors.green, modifier = Modifier.size(16.dp))
                                Text(
                                    text = stringResource(R.string.mp_wfc_open_bios),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                )
                            }
                        }
                    }
                }
            }

            StormBottomBackBar(onBack = onBack)
        }

        if (showDnsDialog) {
            MultiplayerSheet(
                onDismiss = { showDnsDialog = false },
                modifier = Modifier.widthIn(max = 440.dp),
            ) {
                Text(
                    text = stringResource(R.string.wfc_custom_dns_title),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                )
                Text(
                    text = stringResource(R.string.wfc_custom_dns_summary),
                    color = colors.text2,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                WatermelonField(
                    value = dnsDraft,
                    onChange = {
                        dnsDraft = it.take(15)
                        dnsInvalid = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    type = KeyboardType.Ascii,
                    fontSize = 16,
                    onDone = {
                        val cleaned = dnsDraft.trim()
                        if (isValidIpv4(cleaned)) {
                            customDns = cleaned
                            prefs.edit().putString("system_wfc_custom_dns", cleaned).apply()
                            showDnsDialog = false
                        } else {
                            dnsInvalid = true
                        }
                    },
                )
                if (dnsInvalid) {
                    Text(
                        text = stringResource(R.string.wfc_custom_dns_invalid),
                        color = colors.red,
                        fontSize = 12.5.sp,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pressable(
                        onClick = { showDnsDialog = false },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        background = colors.surface2,
                        border = colors.line,
                    ) {
                        Text(
                            text = stringResource(R.string.mp_cancel),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    Pressable(
                        onClick = {
                            val cleaned = dnsDraft.trim()
                            if (isValidIpv4(cleaned)) {
                                customDns = cleaned
                                prefs.edit().putString("system_wfc_custom_dns", cleaned).apply()
                                showDnsDialog = false
                            } else {
                                dnsInvalid = true
                            }
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        background = colors.green,
                        border = null,
                    ) {
                        Text(
                            text = stringResource(R.string.mp_dialog_apply),
                            color = MaterialTheme.colors.onPrimary,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubActionCard(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Pressable(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp),
        shape = RoundedCornerShape(14.dp),
        background = colors.surface,
        border = colors.line,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.greenDim),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = colors.green, modifier = Modifier.size(20.dp))
            }
            Text(
                text = title,
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                softWrap = true,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WfcInfoRow(label: String, value: String, mono: Boolean = false) {
    val colors = watermelon
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = colors.text2,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            color = colors.text,
            fontFamily = if (mono) WatermelonMono else SpaceGrotesk,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun isValidIpv4(value: String): Boolean {
    val parts = value.split(".")
    if (parts.size != 4) return false
    return parts.all { part ->
        part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } && (part.toIntOrNull() in 0..255)
    }
}

private fun probeWfcDnsServer(ip: String): Triple<Boolean, Long, String?> {
    val startNs = System.nanoTime()
    val udpAttempt = runCatching {
        val query = byteArrayOf(
            0x13, 0x37,
            0x01, 0x00,
            0x00, 0x01,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            8, 'c'.code.toByte(), 'o'.code.toByte(), 'n'.code.toByte(), 'n'.code.toByte(),
            't'.code.toByte(), 'e'.code.toByte(), 's'.code.toByte(), 't'.code.toByte(),
            12, 'n'.code.toByte(), 'i'.code.toByte(), 'n'.code.toByte(), 't'.code.toByte(),
            'e'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 'o'.code.toByte(),
            'w'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 'i'.code.toByte(),
            3, 'n'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(),
            0x00,
            0x00, 0x01,
            0x00, 0x01,
        )
        java.net.DatagramSocket().use { socket ->
            socket.soTimeout = 3000
            val address = java.net.InetAddress.getByName(ip)
            socket.send(java.net.DatagramPacket(query, query.size, address, 53))
            val respBuf = ByteArray(512)
            val respPacket = java.net.DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)
            respPacket.length >= 12
        }
    }
    if (udpAttempt.getOrDefault(false)) {
        val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return Triple(true, ms, null)
    }
    val fallbackStart = System.nanoTime()
    val tcpOk = runCatching {
        java.net.Socket().use { sock ->
            sock.connect(java.net.InetSocketAddress(ip, 80), 2500)
            true
        }
    }.getOrDefault(false) || runCatching {
        java.net.InetAddress.getByName(ip).isReachable(2500)
    }.getOrDefault(false)

    if (tcpOk) {
        val ms = ((System.nanoTime() - fallbackStart) / 1_000_000L).coerceAtLeast(1L)
        return Triple(true, ms, null)
    }
    val errMsg = udpAttempt.exceptionOrNull()?.localizedMessage ?: "Timeout"
    return Triple(false, 0L, errMsg)
}

@Composable
fun Pulse() {
    val transition = rememberInfiniteTransition(label = "pulse")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "phase")
    Box(Modifier.size(8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(8.dp).scale(1f + phase * 1.6f).alpha(0.75f * (1f - phase)).clip(CircleShape).background(watermelon.green))
        Box(Modifier.size(8.dp).clip(CircleShape).background(watermelon.green))
    }
}

@Composable
fun roomTitle(room: MultiplayerViewModel.Nearby): String =
    if (room.play == MultiplayerRoom.Play.CHAT) stringResource(R.string.mp_play_chat) else room.game

@Composable
fun roomMeta(room: MultiplayerViewModel.Nearby): Pair<String, Color> {
    val colors = watermelon
    val other = room.app.isNotEmpty() && room.app != MultiplayerNearby.OWN_APP
    val kind = when {
        other -> room.app.uppercase()
        room.play == MultiplayerRoom.Play.DOWNLOAD -> stringResource(R.string.mp_tag_download)
        room.direct -> stringResource(R.string.mp_tag_direct)
        else -> stringResource(R.string.mp_tag_wifi)
    }
    val color = when {
        other -> colors.appText
        room.direct -> colors.goodText
        else -> colors.text2
    }
    return "${room.players}/${room.maximum} · $kind" to color
}

@Composable
private fun RoomCard(room: MultiplayerViewModel.Nearby, rom: Rom?, onJoin: (MultiplayerViewModel.Nearby) -> Unit, onFocused: () -> Unit) {
    val colors = watermelon
    val (meta, tint) = roomMeta(room)
    val name = stringResource(R.string.mp_room_of, room.host.nickname)
    Column(Modifier.widthIn(min = 136.dp, max = 180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pressable(
            onClick = { onJoin(room) },
            modifier = Modifier.size(136.dp, 122.dp).onFocusChanged { if (it.isFocused) onFocused() },
            border = colors.line,
            label = name,
        ) {
            GameArt(rom, roomTitle(room), Modifier.fillMaxSize(), initials = 40.sp)
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(38.dp).clip(CircleShape).background(colors.bg),
                contentAlignment = Alignment.Center,
            ) {
                MultiplayerAvatar(room.host, 34.dp)
            }
        }
        Text(
            text = name,
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Mono(meta, color = tint, spacing = 0.5.sp, lines = 1)
    }
}

@Composable
fun MultiplayerSheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = watermelon
    BackHandler { onDismiss() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier
                .padding(16.dp)
                .shadow(18.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
fun ConfirmOverlay(title: String, body: String, actions: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    val colors = watermelon
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    MultiplayerSheet(onDismiss, Modifier.widthIn(max = 460.dp)) {
        Text(title, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.3).sp)
        Text(body, color = colors.text2, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 4.dp))
        actions.forEachIndexed { index, (label, action) ->
            MenuTile(action, Modifier.fillMaxWidth().height(48.dp).let { if (index == 0) it.focusRequester(focus) else it }) {
                TileTitle(label, Modifier.weight(1f))
            }
        }
    }
}
