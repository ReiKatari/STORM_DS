package me.magnum.melonds.ui.emulator.ui

import androidx.compose.foundation.layout.FlowRow

import androidx.compose.foundation.layout.ExperimentalLayoutApi

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import me.magnum.melonds.ui.common.bouncingClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.GamepadHint
import me.magnum.melonds.ui.common.GamepadHintsFooter
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.watermelon

private val SubmenuScrim = Color(0xF208070A)

enum class ConsoleSubmenuCategory(@StringRes val titleRes: Int) {
    ALL(R.string.v870_submenu_cat_all),
    SYSTEM(R.string.v870_submenu_cat_system),
    GRAPHICS(R.string.v870_submenu_cat_graphics),
    SCREENS(R.string.v870_submenu_cat_screens),
    CONTROLS(R.string.v870_submenu_cat_controls);
}

data class ConsoleSubmenuEntry(
    val originalIndex: Int = 0,
    val title: String,
    val value: String? = null,
    val description: String? = null,
    val icon: ImageVector? = null,
    val category: ConsoleSubmenuCategory = ConsoleSubmenuCategory.SYSTEM,
)

private fun getCategoryForSetting(title: String, context: android.content.Context): ConsoleSubmenuCategory {
    val lower = title.lowercase()
    fun matches(vararg resIds: Int): Boolean = resIds.any { id ->
        val s = context.getString(id).trim().lowercase()
        s.isNotEmpty() && (lower.contains(s) || s.contains(lower))
    }
    return when {
        matches(
            R.string.input,
            R.string.layouts,
            R.string.input_microphone,
            R.string.category_audio,
            R.string.key_mapping,
        ) ||
        lower.contains("mapping") || lower.contains("назнач") || lower.contains("клавиш") ||
        lower.contains("layout") || lower.contains("макет") || lower.contains("расклад") ||
        lower.contains("mic") || lower.contains("микрофон") || lower.contains("звук") || lower.contains("audio") ||
        lower.contains("input") || lower.contains("управлен") ->
            ConsoleSubmenuCategory.CONTROLS

        matches(
            R.string.dual_screen_presets,
            R.string.video_console_skin_type_title,
            R.string.video_bezel_title,
            R.string.video_ds_color_profile_title,
            R.string.video_ds_hinge_gap_title,
        ) ||
        lower.contains("dual") || lower.contains("двух") || lower.contains("экран") || lower.contains("screen") ||
        lower.contains("skin") || lower.contains("корпус") || lower.contains("color profile") || lower.contains("цвета ds") ||
        lower.contains("bezel") || lower.contains("безел") ||
        lower.contains("hinge") || lower.contains("стык") || lower.contains("зазор") ->
            ConsoleSubmenuCategory.SCREENS

        matches(
            R.string.video_internal_resolution,
            R.string.video_filtering,
            R.string.video_renderer,
            R.string.video_vulkan_3d_depth_mode_title,
        ) ||
        lower.contains("resolution") || lower.contains("разрешен") ||
        lower.contains("filter") || lower.contains("фильтр") ||
        lower.contains("preset") || lower.contains("пресет") ||
        lower.contains("parameter") || lower.contains("параметр") ||
        lower.contains("vulkan") || lower.contains("3d") || lower.contains("depth") || lower.contains("глубин") ||
        lower.contains("ssao") || lower.contains("renderer") || lower.contains("рендерер") || lower.contains("шейдер") ->
            ConsoleSubmenuCategory.GRAPHICS

        else ->
            ConsoleSubmenuCategory.SYSTEM
    }
}

@Composable
fun ConsoleSubmenuOverlay(
    title: String,
    entries: List<String>,
    onEntrySelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val items = remember(entries, context) {
        entries.mapIndexed { index, entry ->
            val parts = entry.split(": ", limit = 2)
            val itemTitle = parts[0]
            val itemValue = if (parts.size == 2) parts[1] else null
            val (icon, descRes) = getMetadataForSetting(itemTitle, context)
            val category = getCategoryForSetting(itemTitle, context)
            ConsoleSubmenuEntry(
                originalIndex = index,
                title = itemTitle,
                value = itemValue,
                description = context.getString(descRes),
                icon = icon,
                category = category,
            )
        }
    }
    ConsoleSubmenuOverlayDetailed(
        title = title,
        items = items,
        onEntrySelected = onEntrySelected,
        onDismiss = onDismiss,
        onResumeGame = onResumeGame,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConsoleSubmenuOverlayDetailed(
    title: String,
    items: List<ConsoleSubmenuEntry>,
    onEntrySelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
) {
    val colors = watermelon
    val firstFocusRequester = remember { FocusRequester() }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(50)
        try {
            firstFocusRequester.requestFocus()
        } catch (_: Throwable) {}
    }

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && (event.key == Key.ButtonB || event.key == Key.Back)) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .then(if (isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .navigationBarsPadding()
                .padding(top = if (isLandscape) 4.dp else 0.dp, bottom = 6.dp)
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { /* consume clicks inside panel */ },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Main Panel Card (Header + Items List)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = isLandscape)
                    .fillMaxHeight(if (isLandscape) 1f else 0.85f)
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    var selectedCategory by remember { mutableStateOf(ConsoleSubmenuCategory.ALL) }
                    val submenuCtx = LocalContext.current
                    val (headerIcon, headerSubtitleRes) = getHeaderMetadata(title, submenuCtx)

                    // Header Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    ) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = title,
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.green.copy(alpha = 0.15f))
                                        .border(0.5.dp, colors.green.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.v870_submenu_items_count, items.size),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = stringResource(headerSubtitleRes),
                                color = colors.text3,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onResumeGame != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResumeGame)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.pause_resume),
                                        tint = colors.green,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.v870_overlay_resume_game),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    // Quick Category Filter Bar
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ConsoleSubmenuCategory.values().forEach { cat ->
                            val catCount = if (cat == ConsoleSubmenuCategory.ALL) items.size else items.count { it.category == cat }
                            if (catCount > 0 || cat == ConsoleSubmenuCategory.ALL) {
                                val isCatSelected = (selectedCategory == cat)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isCatSelected) colors.green.copy(alpha = 0.22f) else colors.surface2)
                                        .border(
                                            width = if (isCatSelected) 1.dp else 0.5.dp,
                                            color = if (isCatSelected) colors.green else colors.line,
                                            shape = RoundedCornerShape(8.dp),
                                        )
                                        .clickable { selectedCategory = cat }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${stringResource(cat.titleRes)} ($catCount)",
                                        color = if (isCatSelected) colors.green else colors.text2,
                                        fontSize = 11.sp,
                                        fontFamily = SpaceGrotesk,
                                        fontWeight = if (isCatSelected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.line)
                    )

                    // Options List
                    val sectionsToRender = remember(items, selectedCategory) {
                        if (selectedCategory == ConsoleSubmenuCategory.ALL) {
                            listOf(
                                ConsoleSubmenuCategory.SYSTEM,
                                ConsoleSubmenuCategory.GRAPHICS,
                                ConsoleSubmenuCategory.SCREENS,
                                ConsoleSubmenuCategory.CONTROLS,
                            ).mapNotNull { cat ->
                                val catItems = items.filter { it.category == cat }
                                if (catItems.isNotEmpty()) cat to catItems else null
                            }
                        } else {
                            val catItems = items.filter { it.category == selectedCategory }
                            if (catItems.isNotEmpty()) listOf(selectedCategory to catItems) else emptyList()
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        sectionsToRender.forEach { (cat, catItems) ->
                            if (selectedCategory == ConsoleSubmenuCategory.ALL) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 4.dp, start = 2.dp, end = 2.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(11.dp)
                                            .clip(RoundedCornerShape(1.5.dp))
                                            .background(colors.green),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(cat.titleRes).uppercase(),
                                        color = colors.text2,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(1.dp)
                                            .background(colors.line.copy(alpha = 0.6f)),
                                    )
                                }
                            }

                            catItems.forEach { item ->
                                val interactionSource = remember { MutableInteractionSource() }
                                val isFocused by interactionSource.collectIsFocusedAsState()
                                val shape = RoundedCornerShape(12.dp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(if (isFocused) colors.surface2.copy(alpha = 0.8f) else colors.surface2)
                                        .border(
                                            width = if (isFocused) 1.5.dp else 1.dp,
                                            color = if (isFocused) colors.green else colors.line,
                                            shape = shape,
                                        )
                                        .let { if (item.originalIndex == 0) it.focusRequester(firstFocusRequester) else it }
                                        .bouncingClickable(interactionSource = interactionSource) { onEntrySelected(item.originalIndex) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    if (item.icon != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isFocused) colors.green.copy(alpha = 0.22f) else colors.surface),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = null,
                                                tint = if (isFocused) colors.green else colors.text,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            color = colors.text,
                                            fontSize = 13.5.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )

                                        if (item.value != null) {
                                            Spacer(Modifier.height(3.dp))
                                            val valLower = item.value.trim().lowercase()
                                            val locOn = submenuCtx.getString(R.string.on).trim().lowercase()
                                            val locOff = submenuCtx.getString(R.string.off).trim().lowercase()
                                            val locToggleOn = submenuCtx.getString(R.string.v870_toggle_on).trim().lowercase()
                                            val locToggleOff = submenuCtx.getString(R.string.v870_toggle_off).trim().lowercase()
                                            val isToggleOn = valLower == locOn || valLower == locToggleOn || valLower == "вкл" || valLower == "on" || valLower == "true" || valLower == "да" || valLower == "yes" || valLower == "включено" || valLower == "enabled"
                                            val isToggleOff = valLower == locOff || valLower == locToggleOff || valLower == "выкл" || valLower == "off" || valLower == "false" || valLower == "нет" || valLower == "no" || valLower == "выключено" || valLower == "disabled"

                                            if (isToggleOn) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(colors.green.copy(alpha = 0.22f))
                                                        .border(1.dp, colors.green.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.v870_toggle_on),
                                                        color = colors.green,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            } else if (isToggleOff) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(colors.surface3)
                                                        .border(0.5.dp, colors.line, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.v870_toggle_off),
                                                        color = colors.text3,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(colors.green.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                                                        .border(0.5.dp, colors.green.copy(alpha = if (colors.isDark) 0.45f else 0.38f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = item.value,
                                                        color = colors.green,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        lineHeight = 13.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }

                                        if (item.description != null) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.description,
                                                color = colors.text2,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    Spacer(Modifier.width(10.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.text3,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Unified Bottom Center Back Arrow
            me.magnum.melonds.ui.common.UnifiedBackButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }

        me.magnum.melonds.ui.common.RequestInitialFocus(firstFocusRequester)
    }
}

private fun getHeaderMetadata(title: String, context: android.content.Context): Pair<ImageVector, Int> {
    val lower = title.lowercase()
    fun matches(vararg resIds: Int): Boolean = resIds.any { id ->
        val s = context.getString(id).trim().lowercase()
        s.isNotEmpty() && (lower.contains(s) || s.contains(lower))
    }
    return when {
        matches(R.string.rom_settings) || lower.contains("настройки игры") || lower.contains("rom settings") || lower.contains("game settings") ->
            Icons.Filled.Tune to R.string.v870_submenu_desc_rom
        matches(R.string.category_video) || lower.contains("видео") || lower.contains("video") || lower.contains("фильтр") ->
            Icons.Filled.AutoAwesome to R.string.v870_submenu_desc_video
        matches(R.string.category_audio, R.string.input_microphone) || lower.contains("звук") || lower.contains("audio") || lower.contains("микрофон") ->
            Icons.Filled.Mic to R.string.v870_submenu_desc_audio
        matches(R.string.input) || lower.contains("управлен") || lower.contains("input") || lower.contains("клавиш") ->
            Icons.Filled.SportsEsports to R.string.v870_submenu_desc_input
        matches(R.string.layouts, R.string.dual_screen_presets) || lower.contains("экран") || lower.contains("расклад") || lower.contains("preset") || lower.contains("пресет") ->
            Icons.Filled.Tv to R.string.v870_submenu_desc_screens
        else ->
            Icons.Filled.Tune to R.string.v870_submenu_desc_default
    }
}

private fun getMetadataForSetting(title: String, context: android.content.Context): Pair<ImageVector, Int> {
    val lower = title.lowercase()
    fun matches(vararg resIds: Int): Boolean = resIds.any { id ->
        val s = context.getString(id).trim().lowercase()
        s.isNotEmpty() && (lower.contains(s) || s.contains(lower))
    }
    return when {
        matches(R.string.key_mapping) || lower.contains("mapping") || lower.contains("назнач") || lower.contains("клавиш") ->
            Icons.Filled.SportsEsports to R.string.v870_submenu_item_mapping
        matches(R.string.layouts) || lower.contains("layout") || lower.contains("макет") || lower.contains("расклад") ->
            Icons.Filled.TouchApp to R.string.v870_submenu_item_layout
        matches(R.string.dual_screen_presets) || lower.contains("dual") || lower.contains("двух") || lower.contains("экран") ->
            Icons.Filled.Tv to R.string.v870_submenu_item_dual
        matches(R.string.video_filtering) || lower.contains("filter") || lower.contains("фильтр") ->
            Icons.Filled.Filter to R.string.v870_submenu_item_filter
        lower.contains("preset") || lower.contains("пресет") ->
            Icons.Filled.AutoAwesome to R.string.v870_submenu_item_preset
        lower.contains("parameter") || lower.contains("параметр") ->
            Icons.Filled.Tune to R.string.v870_submenu_item_param
        matches(R.string.input_microphone) || lower.contains("mic") || lower.contains("микрофон") ->
            Icons.Filled.Mic to R.string.v870_submenu_item_mic
        else ->
            Icons.Filled.Tune to R.string.v870_submenu_item_rom
    }
}

