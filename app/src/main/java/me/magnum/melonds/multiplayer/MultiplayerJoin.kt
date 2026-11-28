package me.magnum.melonds.multiplayer

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.SharedFlow
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.WatermelonRowSeparator
import me.magnum.melonds.ui.common.WatermelonSwitch
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon

@Composable
fun MultiplayerJoin(
    viewModel: MultiplayerViewModel,
    wide: Boolean,
    pad: SharedFlow<Int>,
    onJoin: (MultiplayerViewModel.Nearby) -> Unit,
    onBack: () -> Unit,
) {
    val colors = watermelon
    val nearby by viewModel.nearby.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    val found = nearby.firstOrNull { code.length == 4 && it.code == code }
    LaunchedEffect(code) { viewModel.focus.value = MultiplayerFocus.Code(code) }
    val keyFocus = remember { FocusRequester() }
    val foundFocus = remember { FocusRequester() }
    fun enter() { found?.let(onJoin) }

    BackHandler { onBack() }
    LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
    LaunchedEffect(pad, found) {
        pad.collect {
            when (it) {
                KeyEvent.KEYCODE_BUTTON_X -> code = code.dropLast(1)
                KeyEvent.KEYCODE_BUTTON_START -> enter()
            }
        }
    }
    val library by viewModel.roms.collectAsState()
    Column(Modifier.fillMaxSize()) {
        MultiplayerHeader(stringResource(R.string.mp_join_title), onBack = null)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 500.dp
                val slotsRow: @Composable () -> Unit = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0 until 4).forEach { index ->
                            val char = code.getOrNull(index)
                            val active = index == code.length
                            Box(
                                Modifier
                                    .size(width = 52.dp, height = 66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            active -> colors.greenDim
                                            char != null -> colors.surface2
                                            else -> colors.surface
                                        },
                                    )
                                    .border(
                                        if (active) 2.dp else 1.dp,
                                        if (active) colors.green else colors.line,
                                        RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    char?.toString().orEmpty(),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 32.sp,
                                )
                            }
                        }
                    }
                }
                val resultBox: @Composable (Modifier) -> Unit = { boxMod ->
                    if (found != null) {
                        LaunchedEffect(found.key) {
                            withFrameNanos { }
                            runCatching { foundFocus.requestFocus() }
                        }
                        val (meta, tint) = roomMeta(found)
                        Pressable(
                            onClick = { onJoin(found) },
                            modifier = boxMod.heightIn(min = 66.dp).focusRequester(foundFocus),
                            background = colors.greenDim,
                            selected = true,
                            border = null,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GameArt(
                                    matchRom(library.asSequence(), found.game),
                                    roomTitle(found),
                                    Modifier.size(56.dp, 50.dp).clip(RoundedCornerShape(6.dp)),
                                    initials = 18.sp,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            stringResource(R.string.mp_room_of, found.host.nickname),
                                            color = colors.text,
                                            fontFamily = SpaceGrotesk,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        AppBadge(found.app)
                                    }
                                    Mono(
                                        listOfNotNull(
                                            meta.substringBefore(" · "),
                                            roomTitle(found).takeIf { it.isNotEmpty() }?.uppercase(),
                                            meta.substringAfter(" · "),
                                        ).joinToString(" · "),
                                        color = tint,
                                        size = 10.sp,
                                        spacing = 0.5.sp,
                                    )
                                }
                                Row(
                                    Modifier
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.green)
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(R.string.mp_enter),
                                        color = MaterialTheme.colors.onPrimary,
                                        fontFamily = SpaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                    } else {
                        val complete = code.length == 4
                        Box(
                            boxMod
                                .heightIn(min = 66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .drawBehind {
                                    drawRoundRect(
                                        colors.line,
                                        cornerRadius = CornerRadius(10.dp.toPx()),
                                        style = Stroke(
                                            1.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                                        ),
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = stringResource(if (complete) R.string.mp_code_missing else R.string.mp_code_hint),
                                color = if (complete) colors.goldText else colors.text2,
                                fontFamily = WatermelonMono,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                softWrap = true,
                            )
                        }
                    }
                }
                if (stacked) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { slotsRow() }
                        resultBox(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(66.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        slotsRow()
                        resultBox(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }

            LazyVerticalGrid(
                GridCells.Fixed(if (wide) 11 else 8),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(MultiplayerRoom.CODE_ALPHABET.toList()) { char ->
                    Pressable(
                        onClick = { code = if (code.length < 4) code + char else char.toString() },
                        modifier = Modifier.height(46.dp).let { if (char == '2') it.focusRequester(keyFocus) else it },
                        shape = RoundedCornerShape(10.dp),
                        background = colors.surface2,
                        border = colors.line,
                    ) {
                        Text(
                            char.toString(),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pressable(
                    onClick = { code = code.dropLast(1) },
                    enabled = code.isNotEmpty(),
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    background = colors.surface2,
                    border = colors.line,
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = null,
                            tint = if (code.isNotEmpty()) colors.text else colors.text3,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            stringResource(R.string.mp_hint_erase),
                            color = if (code.isNotEmpty()) colors.text else colors.text3,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                    }
                }
                PillButton(
                    text = stringResource(R.string.mp_enter),
                    onClick = { enter() },
                    enabled = found != null,
                    key = "START",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        StormBottomBackBar(onBack = onBack)
    }
}

@Composable
fun WatermelonField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    type: KeyboardType = KeyboardType.Text,
    fontSize: Int = 18,
    onDone: () -> Unit = {},
) {
    val colors = watermelon
    val focusManager = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            focusManager.clearFocus()
            onDone()
        }),
        textStyle = TextStyle(color = colors.text, fontSize = fontSize.sp, fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(colors.green),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(2.dp, colors.green, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { inner() }
        },
    )
}

private enum class ProfileOverlay { NONE, EDIT_NAME, EDIT_MESSAGE, PICK_MONTH, PICK_DAY, PICK_LANGUAGE }

@Composable
fun MultiplayerProfileScreen(viewModel: MultiplayerViewModel, pad: SharedFlow<Int>, onBack: () -> Unit) {
    val colors = watermelon
    val stored by viewModel.profile.collectAsState()
    val room by viewModel.room.collectAsState()
    var draft by remember(stored) { mutableStateOf(stored) }
    var overlay by remember { mutableStateOf(ProfileOverlay.NONE) }
    var textDraft by remember { mutableStateOf("") }
    val colourNames = stringArrayResource(R.array.mp_colour_names)
    val symbolNames = stringArrayResource(R.array.mp_symbol_names)
    val months = stringArrayResource(R.array.mp_months)
    val dsLangOptions = stringArrayResource(R.array.firmware_settings_language_options)
    val dsLangValues = stringArrayResource(R.array.firmware_settings_language_values)
    val focus = remember { FocusRequester() }

    val dsLangLabel = remember(draft.firmwareLanguage, dsLangOptions, dsLangValues) {
        val idx = dsLangValues.indexOfFirst { it.toIntOrNull() == draft.firmwareLanguage }
        if (idx in dsLangOptions.indices) dsLangOptions[idx] else dsLangOptions.firstOrNull().orEmpty()
    }

    fun save() {
        viewModel.saveProfile(draft) { if (it) onBack() }
    }

    BackHandler(enabled = overlay == ProfileOverlay.NONE) { onBack() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(pad, draft) {
        pad.collect {
            when (it) {
                KeyEvent.KEYCODE_BUTTON_START -> save()
                KeyEvent.KEYCODE_BUTTON_L1 -> draft = draft.copy(colour = (draft.colour + 15) % 16)
                KeyEvent.KEYCODE_BUTTON_R1 -> draft = draft.copy(colour = (draft.colour + 1) % 16)
                KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> {
                    val symbols = MultiplayerProfile.SYMBOLS
                    val step = if (it == KeyEvent.KEYCODE_BUTTON_R2) 1 else symbols.size - 1
                    draft = draft.copy(symbol = symbols[(symbols.indexOf(draft.symbol).coerceAtLeast(0) + step) % symbols.size])
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalMultiplayerInteractive provides (overlay == ProfileOverlay.NONE)) {
            Column(Modifier.fillMaxSize()) {
                MultiplayerHeader(
                    title = stringResource(R.string.mp_profile_title),
                    onBack = null,
                    subtitle = stringResource(R.string.mp_profile_sub_full),
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                ) {
                    val isTwoColumn = maxWidth >= 600.dp

                    val liveCard: @Composable () -> Unit = {
                        Box(Modifier.fillMaxWidth().panel(colors, 16.dp)) {
                            Box(Modifier.fillMaxWidth().height(48.dp).background(DsPalette[draft.colour]))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(colors.surface)
                                        .border(2.dp, colors.surface, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MultiplayerAvatar(draft, 64.dp)
                                }
                                Column(
                                    modifier = Modifier.weight(1f).padding(top = 30.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = draft.nickname.ifBlank { "Player" },
                                        color = colors.text,
                                        fontFamily = SpaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (draft.message.isNotEmpty()) {
                                        Text(
                                            text = "«${draft.message}»",
                                            color = colors.text2,
                                            fontFamily = WatermelonMono,
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp,
                                            softWrap = true,
                                            maxLines = 2,
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.mp_birthday_value, draft.birthdayDay, months[draft.birthdayMonth - 1]),
                                            color = colors.text3,
                                            fontFamily = WatermelonMono,
                                            fontSize = 11.sp,
                                        )
                                        Text(
                                            text = dsLangLabel,
                                            color = colors.green,
                                            fontFamily = WatermelonMono,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val identityFirmwareCard: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier.fillMaxWidth().panel(colors, 16.dp),
                        ) {
                            ProfileRow(
                                label = stringResource(R.string.mp_name),
                                value = draft.nickname,
                                onClick = {
                                    textDraft = draft.nickname
                                    overlay = ProfileOverlay.EDIT_NAME
                                },
                            )
                            WatermelonRowSeparator()
                            ProfileRow(
                                label = stringResource(R.string.mp_message),
                                value = draft.message.ifBlank { "-" },
                                onClick = {
                                    textDraft = draft.message
                                    overlay = ProfileOverlay.EDIT_MESSAGE
                                },
                            )
                            WatermelonRowSeparator()
                            ProfileRow(
                                label = stringResource(R.string.mp_birthday),
                                value = stringResource(R.string.mp_birthday_value, draft.birthdayDay, months[draft.birthdayMonth - 1]),
                                onClick = { overlay = ProfileOverlay.PICK_MONTH },
                            )
                            WatermelonRowSeparator()
                            ProfileRow(
                                label = stringResource(R.string.mp_ds_firmware_language),
                                value = dsLangLabel,
                                onClick = { overlay = ProfileOverlay.PICK_LANGUAGE },
                            )
                            WatermelonRowSeparator()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { draft = draft.copy(randomizeMacAddress = !draft.randomizeMacAddress) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.randomize_mac_address),
                                        color = colors.text,
                                        fontFamily = SpaceGrotesk,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                    )
                                    Text(
                                        text = stringResource(R.string.randomize_mac_address_summary),
                                        color = colors.text2,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        softWrap = true,
                                    )
                                }
                                WatermelonSwitch(
                                    checked = draft.randomizeMacAddress,
                                    onCheckedChange = { draft = draft.copy(randomizeMacAddress = it) },
                                )
                            }
                            WatermelonRowSeparator()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (draft.randomizeMacAddress) 0.55f else 1f)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.mp_ds_mac_address),
                                        color = colors.text2,
                                        fontSize = 12.5.sp,
                                    )
                                    Text(
                                        text = draft.macAddress,
                                        color = colors.text,
                                        fontFamily = WatermelonMono,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Pressable(
                                    onClick = { draft = draft.copy(macAddress = MultiplayerProfile.generateRandomDsMac()) },
                                    enabled = !draft.randomizeMacAddress,
                                    shape = RoundedCornerShape(10.dp),
                                    background = colors.surface2,
                                    border = colors.line,
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = colors.green, modifier = Modifier.size(15.dp))
                                        Text(
                                            text = stringResource(R.string.mp_generate_mac),
                                            color = colors.text,
                                            fontFamily = SpaceGrotesk,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val colourCard: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier.fillMaxWidth().panel(colors, 16.dp).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.mp_colour),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    text = colourNames[draft.colour],
                                    color = colors.green,
                                    fontFamily = WatermelonMono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            (0 until 2).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    (row * 8 until row * 8 + 8).forEach { index ->
                                        val isSelected = index == draft.colour
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Pressable(
                                                onClick = { draft = draft.copy(colour = index) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .widthIn(max = 42.dp)
                                                    .aspectRatio(1f)
                                                    .let { if (index == stored.colour) it.focusRequester(focus) else it },
                                                shape = CircleShape,
                                                background = DsPalette[index],
                                                selected = isSelected,
                                                border = if (isSelected) Color.White else colors.line,
                                                label = colourNames[index],
                                            ) {
                                                if (isSelected) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxSize()
                                                            .padding(3.dp)
                                                            .border(2.dp, Color.White, CircleShape),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val symbolCard: @Composable () -> Unit = {
                        val symbolIdx = MultiplayerProfile.SYMBOLS.indexOf(draft.symbol).coerceAtLeast(0)
                        Column(
                            modifier = Modifier.fillMaxWidth().panel(colors, 16.dp).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.mp_avatar_symbol),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    text = symbolNames[symbolIdx],
                                    color = colors.green,
                                    fontFamily = WatermelonMono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            (0 until 2).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    (row * 6 until row * 6 + 6).forEach { index ->
                                        val symbol = MultiplayerProfile.SYMBOLS[index]
                                        val isSelected = symbol == draft.symbol
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Pressable(
                                                onClick = { draft = draft.copy(symbol = symbol) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .widthIn(max = 52.dp)
                                                    .aspectRatio(1f),
                                                shape = CircleShape,
                                                background = if (isSelected) colors.greenDim else colors.surface2,
                                                selected = isSelected,
                                                border = if (isSelected) colors.green else colors.line,
                                                label = symbolNames[index],
                                            ) {
                                                MultiplayerAvatar(draft, 34.dp, Modifier.align(Alignment.Center), symbol = symbol)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val noteText: @Composable () -> Unit = {
                        Text(
                            text = stringResource(if (room != null) R.string.mp_profile_room_note else R.string.mp_profile_firmware_note),
                            color = colors.text2,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            softWrap = true,
                        )
                    }

                    if (isTwoColumn) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                liveCard()
                                identityFirmwareCard()
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                colourCard()
                                symbolCard()
                                noteText()
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            liveCard()
                            identityFirmwareCard()
                            colourCard()
                            symbolCard()
                            noteText()
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bg)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    val saveEnabled = draft.nickname.trim().isNotEmpty()
                    Pressable(
                        onClick = { save() },
                        enabled = saveEnabled,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        background = if (saveEnabled) colors.green else colors.surface2,
                        border = if (saveEnabled) null else colors.line,
                    ) {
                        Text(
                            text = stringResource(R.string.mp_save),
                            color = if (saveEnabled) MaterialTheme.colors.onPrimary else colors.text3,
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                StormBottomBackBar(onBack = onBack)
            }
        }

        when (overlay) {
            ProfileOverlay.EDIT_NAME -> TextEditOverlay(
                title = stringResource(R.string.mp_name),
                value = textDraft,
                maxLength = MultiplayerProfile.NICKNAME_LENGTH,
                onValueChange = { textDraft = it.take(MultiplayerProfile.NICKNAME_LENGTH) },
                onConfirm = {
                    val cleaned = textDraft.trim().take(MultiplayerProfile.NICKNAME_LENGTH)
                    if (cleaned.isNotEmpty()) {
                        draft = draft.copy(nickname = cleaned)
                    }
                    overlay = ProfileOverlay.NONE
                },
                onDismiss = { overlay = ProfileOverlay.NONE },
            )
            ProfileOverlay.EDIT_MESSAGE -> TextEditOverlay(
                title = stringResource(R.string.mp_message),
                value = textDraft,
                maxLength = MultiplayerProfile.MESSAGE_LENGTH,
                onValueChange = { textDraft = it.take(MultiplayerProfile.MESSAGE_LENGTH) },
                onConfirm = {
                    draft = draft.copy(message = textDraft.take(MultiplayerProfile.MESSAGE_LENGTH))
                    overlay = ProfileOverlay.NONE
                },
                onDismiss = { overlay = ProfileOverlay.NONE },
            )
            ProfileOverlay.PICK_MONTH -> PickerOverlay(
                title = stringResource(R.string.mp_birthday),
                options = months.toList(),
                selected = draft.birthdayMonth - 1,
                columns = 3,
                onPick = { idx ->
                    val newMonth = idx + 1
                    draft = draft.copy(birthdayMonth = newMonth, birthdayDay = draft.birthdayDay.coerceAtMost(daysIn(newMonth)))
                    overlay = ProfileOverlay.PICK_DAY
                },
                onDismiss = { overlay = ProfileOverlay.NONE },
            )
            ProfileOverlay.PICK_DAY -> PickerOverlay(
                title = stringResource(R.string.mp_birthday),
                options = (1..daysIn(draft.birthdayMonth)).map { it.toString() },
                selected = draft.birthdayDay - 1,
                columns = 7,
                onPick = { idx ->
                    draft = draft.copy(birthdayDay = idx + 1)
                    overlay = ProfileOverlay.NONE
                },
                onDismiss = { overlay = ProfileOverlay.NONE },
            )
            ProfileOverlay.PICK_LANGUAGE -> PickerOverlay(
                title = stringResource(R.string.mp_ds_firmware_language),
                options = dsLangOptions.toList(),
                selected = dsLangValues.indexOfFirst { it.toIntOrNull() == draft.firmwareLanguage }.coerceAtLeast(0),
                columns = 2,
                onPick = { idx ->
                    val langId = dsLangValues.getOrNull(idx)?.toIntOrNull()?.takeIf { it in 0..5 } ?: 1
                    draft = draft.copy(firmwareLanguage = langId)
                    overlay = ProfileOverlay.NONE
                },
                onDismiss = { overlay = ProfileOverlay.NONE },
            )
            ProfileOverlay.NONE -> Unit
        }
    }
}

@Composable
private fun ProfileRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            color = colors.text2,
            fontSize = 13.5.sp,
            softWrap = true,
            modifier = Modifier.weight(0.95f),
        )
        Text(
            text = value,
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.05f),
        )
        Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = null,
            tint = colors.green,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun TextEditOverlay(
    title: String,
    value: String,
    maxLength: Int,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
    }
    MultiplayerSheet(onDismiss, Modifier.widthIn(max = 440.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Text("${value.length}/$maxLength", color = colors.text3, fontFamily = WatermelonMono, fontSize = 11.5.sp)
        }
        WatermelonField(
            value = value,
            onChange = onValueChange,
            modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
            fontSize = 16,
            onDone = onConfirm,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pressable(
                onClick = onDismiss,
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
                onClick = onConfirm,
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

@Composable
private fun PickerOverlay(
    title: String,
    options: List<String>,
    selected: Int,
    columns: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    val focus = remember { FocusRequester() }
    LaunchedEffect(options) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    MultiplayerSheet(onDismiss, Modifier.widthIn(max = 480.dp)) {
        Text(title, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.3).sp)
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.chunked(columns).forEachIndexed { row, chunk ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chunk.forEachIndexed { column, label ->
                        val index = row * columns + column
                        val isSelected = index == selected
                        Pressable(
                            onClick = { onPick(index) },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .let { if (isSelected) it.focusRequester(focus) else it },
                            shape = RoundedCornerShape(10.dp),
                            background = if (isSelected) colors.green else colors.surface2,
                            selected = isSelected,
                            border = if (isSelected) null else colors.line,
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) MaterialTheme.colors.onPrimary else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 6.dp),
                            )
                        }
                    }
                    repeat(columns - chunk.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun daysIn(month: Int): Int = when (month) {
    2 -> 29
    4, 6, 9, 11 -> 30
    else -> 31
}
