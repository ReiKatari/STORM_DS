package me.magnum.melonds.ui.settings.compose
import androidx.compose.foundation.layout.systemBarsPadding

import android.content.SharedPreferences
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.StormHintTrigger
import me.magnum.melonds.ui.common.StormSettingsIconBadge
import me.magnum.melonds.ui.common.UnifiedBackButton
import me.magnum.melonds.ui.common.melonOutlinedTextFieldColors
import me.magnum.melonds.ui.common.settingsCategoryAccent
import me.magnum.melonds.ui.settings.SearchPreferenceItem
import me.magnum.melonds.ui.settings.SettingsPage
import me.magnum.melonds.ui.settings.SettingsSearchIndex
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import kotlin.math.roundToInt

/**
 * Emits a monotonically increasing integer whenever any preference key changes
 * so Compose settings cards stay in sync with live SharedPreferences.
 */
@Composable
fun rememberPrefsRevision(prefs: SharedPreferences): Int {
    var revision by remember(prefs) { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            revision++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return revision
}

@Composable
fun StormDsPreferenceCategory(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Text(
        text = title.uppercase(),
        color = colors.green,
        fontFamily = SpaceGrotesk,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.0.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun StormDsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.green.copy(alpha = 0.45f) else colors.switchOff,
        animationSpec = tween(180),
        label = "ds_compose_switch_track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.green else colors.text3,
        animationSpec = tween(180),
        label = "ds_compose_switch_thumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(180),
        label = "ds_compose_switch_offset",
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 22.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .let { base ->
                if (onCheckedChange != null && enabled) {
                    base.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onCheckedChange(!checked) }
                } else base
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(trackColor),
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
fun StormDsPreferenceCard(
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    hintTitle: String? = null,
    hintMessage: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(13.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val bgColor = if (isFocused || isPressed) colors.surface3 else colors.surface2
    val contentAlpha = if (enabled) 1f else 0.38f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(shape)
                .background(bgColor)
                .border(1.dp, colors.line, shape)
                .let { base ->
                    if (onClick != null) {
                        base.clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            enabled = enabled,
                            onClick = onClick,
                        )
                    } else base
                }
                .padding(start = 15.dp, end = 12.dp, top = 11.dp, bottom = 11.dp)
                .alpha(contentAlpha),
        ) {
            if (icon != null) {
                StormSettingsIconBadge(
                    icon = icon,
                    accent = iconTint ?: settingsCategoryAccent(icon),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        color = colors.text2,
                        fontFamily = Manrope,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            if (!hintMessage.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                StormHintTrigger(title = hintTitle ?: title, message = hintMessage)
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            } else if (onClick != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = colors.text2,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun StormDsSwitchPreferenceCard(
    prefs: SharedPreferences,
    key: String,
    defaultValue: Boolean,
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    hintMessage: String? = null,
    onChanged: ((Boolean) -> Unit)? = null,
) {
    val checked = prefs.getBoolean(key, defaultValue)
    StormDsPreferenceCard(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        hintMessage = hintMessage,
        onClick = {
            val next = !checked
            prefs.edit().putBoolean(key, next).apply()
            onChanged?.invoke(next)
        },
        trailing = {
            StormDsSwitch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = { next ->
                    prefs.edit().putBoolean(key, next).apply()
                    onChanged?.invoke(next)
                },
            )
        },
    )
}

@Composable
fun StormDsListPreferenceCard(
    prefs: SharedPreferences,
    key: String,
    defaultValue: String,
    title: String,
    optionsRes: Int,
    valuesRes: Int,
    summaryOverride: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    hintMessage: String? = null,
    onSelected: ((String) -> Unit)? = null,
) {
    val options = stringArrayResource(optionsRes)
    val values = stringArrayResource(valuesRes)
    val currentVal = prefs.getString(key, defaultValue) ?: defaultValue
    val currentIndex = values.indexOfFirst { it.equals(currentVal, ignoreCase = true) }.takeIf { it >= 0 } ?: 0
    val currentLabel = options.getOrElse(currentIndex) { currentVal }
    var showDialog by remember { mutableStateOf(false) }

    StormDsPreferenceCard(
        title = title,
        summary = summaryOverride ?: currentLabel,
        icon = icon,
        enabled = enabled,
        hintMessage = hintMessage,
        onClick = { showDialog = true },
    )

    if (showDialog) {
        StormSimpleChoiceDialog(
            title = title,
            options = options.toList(),
            selectedIndex = currentIndex,
            onSelect = { idx ->
                val chosen = values.getOrElse(idx) { defaultValue }
                prefs.edit().putString(key, chosen).apply()
                onSelected?.invoke(chosen)
                showDialog = false
            },
            onDismiss = { showDialog = false },
        )
    }
}

@Composable
fun StormDsSeekBarPreferenceCard(
    prefs: SharedPreferences,
    key: String,
    defaultValue: Int,
    title: String,
    minValue: Int,
    maxValue: Int,
    summary: String? = null,
    formatValue: (Int) -> String = { it.toString() },
    icon: ImageVector? = null,
    enabled: Boolean = true,
    hintMessage: String? = null,
) {
    val colors = watermelon
    val savedValue = prefs.getInt(key, defaultValue).coerceIn(minValue, maxValue)
    var sliderVal by remember(savedValue) { mutableFloatStateOf(savedValue.toFloat()) }
    val shape = RoundedCornerShape(13.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line, shape)
                .alpha(if (enabled) 1f else 0.38f)
                .padding(start = 15.dp, end = 12.dp, top = 11.dp, bottom = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    StormSettingsIconBadge(icon = icon, size = 30.dp, iconSize = 16.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!summary.isNullOrBlank()) {
                        Text(
                            text = summary,
                            color = colors.text2,
                            fontFamily = Manrope,
                            fontSize = 12.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!hintMessage.isNullOrBlank()) {
                    StormHintTrigger(title = title, message = hintMessage)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    onValueChangeFinished = {
                        if (enabled) {
                            prefs.edit().putInt(key, sliderVal.roundToInt().coerceIn(minValue, maxValue)).apply()
                        }
                    },
                    valueRange = minValue.toFloat()..maxValue.toFloat(),
                    enabled = enabled,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.green,
                        activeTrackColor = colors.green,
                        inactiveTrackColor = colors.switchOff,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatValue(sliderVal.roundToInt()),
                    color = colors.green,
                    fontFamily = WatermelonMono,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun StormDsEditTextPreferenceCard(
    prefs: SharedPreferences,
    key: String,
    defaultValue: String,
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    maskValue: Boolean = false,
) {
    val colors = watermelon
    val currentVal = prefs.getString(key, defaultValue) ?: defaultValue
    val displaySummary = when {
        maskValue && currentVal.isNotBlank() -> "********"
        !summary.isNullOrBlank() -> summary
        currentVal.isNotBlank() -> currentVal
        else -> stringResource(R.string.not_set)
    }
    var showDialog by remember { mutableStateOf(false) }

    StormDsPreferenceCard(
        title = title,
        summary = displaySummary,
        icon = icon,
        enabled = enabled,
        onClick = { showDialog = true },
    )

    if (showDialog) {
        var draft by remember { mutableStateOf(currentVal) }
        Dialog(onDismissRequest = { showDialog = false }) {
        me.magnum.melonds.extensions.ApplyImmersiveDialogWindow()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                    .padding(20.dp),
            ) {
                Text(title, color = colors.text, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    colors = melonOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showDialog = false }) {
                        Text(stringResource(R.string.cancel), color = colors.text2)
                    }
                    TextButton(onClick = {
                        prefs.edit().putString(key, draft.trim()).apply()
                        showDialog = false
                    }) {
                        Text(stringResource(R.string.ok), color = colors.green, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun StormSimpleChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        me.magnum.melonds.extensions.ApplyImmersiveDialogWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                    .clickable(enabled = false) {}
                    .padding(16.dp),
            ) {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEachIndexed { idx, label ->
                        val selected = idx == selectedIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) colors.greenDim else colors.surface2)
                                .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(11.dp))
                                .clickable { onSelect(idx) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        ) {
                            Text(
                                text = label,
                                color = colors.text,
                                fontFamily = Manrope,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    UnifiedBackButton(onClick = onDismiss, size = 38.dp, iconSize = 18.dp)
                }
            }
        }
    }
}

@Composable
fun StormDsHeaderBar(
    currentPage: SettingsPage,
    launchedInGame: Boolean,
    onReturnToGame: () -> Unit,
    onOpenSearch: () -> Unit,
    transparentBackground: Boolean = false,
) {
    val colors = watermelon
    val (title, subtitle, icon, hint) = pageHeaderMetadata(currentPage)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (transparentBackground) Color.Transparent else colors.bg)
            .statusBarsPadding()
            .displayCutoutPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = colors.green, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = colors.text2,
                    fontFamily = Manrope,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            StormHintTrigger(title = title, message = hint, tint = colors.text2)
            if (launchedInGame) {
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.greenDim)
                        .border(1.dp, colors.green, RoundedCornerShape(8.dp))
                        .clickable(onClick = onReturnToGame)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = colors.green, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.ok),
                        color = colors.green,
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (currentPage == SettingsPage.HOME) {
                IconButton(onClick = onOpenSearch, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.v780_search_settings_hint),
                        tint = colors.text2,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

private data class PageHeaderMeta(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val hint: String,
)

@Composable
private fun pageHeaderMetadata(page: SettingsPage): PageHeaderMeta = when (page) {
    SettingsPage.HOME -> PageHeaderMeta(
        stringResource(R.string.settings),
        stringResource(R.string.settings_sub_main),
        Icons.Filled.Settings,
        stringResource(R.string.hint_settings_home),
    )
    SettingsPage.SYSTEM -> PageHeaderMeta(
        stringResource(R.string.category_system),
        stringResource(R.string.settings_sub_firmware),
        Icons.Filled.Memory,
        stringResource(R.string.hint_settings_system),
    )
    SettingsPage.VIDEO -> PageHeaderMeta(
        stringResource(R.string.category_video),
        stringResource(R.string.settings_sub_video),
        Icons.Filled.Videocam,
        stringResource(R.string.hint_settings_video),
    )
    SettingsPage.AUDIO -> PageHeaderMeta(
        stringResource(R.string.category_audio),
        stringResource(R.string.settings_sub_audio),
        Icons.Filled.GraphicEq,
        stringResource(R.string.hint_settings_audio),
    )
    SettingsPage.CONTROLS -> PageHeaderMeta(
        stringResource(R.string.input),
        stringResource(R.string.settings_sub_input),
        Icons.Filled.Gamepad,
        stringResource(R.string.hint_settings_controls),
    )
    SettingsPage.GAMEPAD -> PageHeaderMeta(
        stringResource(R.string.settings_page_gamepad_title),
        stringResource(R.string.input_gamepad_tester_summary),
        Icons.Filled.SportsEsports,
        stringResource(R.string.hint_settings_gamepad),
    )
    SettingsPage.SAVE_FILES -> PageHeaderMeta(
        stringResource(R.string.category_save_files),
        stringResource(R.string.settings_sub_save),
        Icons.Filled.Description,
        stringResource(R.string.hint_settings_saves),
    )
    SettingsPage.MULTIPLAYER -> PageHeaderMeta(
        stringResource(R.string.settings_page_multiplayer_title),
        stringResource(R.string.mp_settings_open_hub_summary),
        Icons.Filled.Cable,
        stringResource(R.string.hint_settings_multiplayer),
    )
    SettingsPage.RETRO_ACHIEVEMENTS -> PageHeaderMeta(
        stringResource(R.string.retroachievements),
        stringResource(R.string.settings_sub_ra),
        Icons.Filled.EmojiEvents,
        stringResource(R.string.hint_settings_ra),
    )
    SettingsPage.LIBRARY -> PageHeaderMeta(
        stringResource(R.string.category_roms),
        stringResource(R.string.settings_sub_roms),
        Icons.Filled.Folder,
        stringResource(R.string.hint_settings_library),
    )
    SettingsPage.GENERAL -> PageHeaderMeta(
        stringResource(R.string.category_general),
        stringResource(R.string.settings_sub_general),
        Icons.Filled.Settings,
        stringResource(R.string.hint_settings_general),
    )
    SettingsPage.ABOUT -> PageHeaderMeta(
        stringResource(R.string.about_app_title),
        stringResource(R.string.settings_sub_about),
        Icons.Filled.Info,
        stringResource(R.string.hint_settings_about),
    )
}

@Composable
fun StormDsBottomBackBar(
    onBack: () -> Unit,
    backgroundColor: Color = watermelon.bg,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            UnifiedBackButton(onClick = onBack)
        }
    }
}

@Composable
fun StormSettingsSearchModal(
    onSelectItem: (SearchPreferenceItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = watermelon
    val searchIndex = remember(context) { SettingsSearchIndex(context) }
    var query by remember { mutableStateOf("") }
    val results = remember(query) { if (query.isBlank()) emptyList() else searchIndex.search(query) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        me.magnum.melonds.extensions.ApplyImmersiveDialogWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
                    .systemBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                        .clickable(enabled = false) {}
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.v780_search_settings_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                    }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.v780_search_settings_hint)) },
                    singleLine = true,
                    colors = melonOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (query.isNotBlank() && results.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.v780_search_no_results), color = colors.text2, fontFamily = Manrope)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(results) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectItem(item)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(item.sectionTitle, color = colors.green, fontFamily = WatermelonMono, fontSize = 10.5.sp)
                                Text(item.title, color = colors.text, fontFamily = SpaceGrotesk, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                if (!item.summary.isNullOrBlank()) {
                                    Text(item.summary, color = colors.text2, fontFamily = Manrope, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                }
                Spacer(Modifier.height(10.dp))
                UnifiedBackButton(onClick = onDismiss)
            }
        }
    }
}
