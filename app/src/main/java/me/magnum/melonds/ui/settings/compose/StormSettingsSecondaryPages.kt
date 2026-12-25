package me.magnum.melonds.ui.settings.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.magnum.melonds.R
import me.magnum.melonds.ui.emulator.ui.DpadStyle
import me.magnum.melonds.ui.settings.ManualUpdateChecker
import me.magnum.melonds.ui.settings.dialogs.showButtonColorThemePickerDialog
import me.magnum.melonds.ui.settings.dialogs.showGamepadTesterDialog
import me.magnum.melonds.ui.settings.dialogs.showSettingsRewindDialog
import me.magnum.melonds.ui.theme.AppThemeManager

@Composable
fun StormSettingsControlsPage(
    prefs: SharedPreferences,
    lockInputMapping: Boolean,
    lockInputLayout: Boolean,
    onOpenInputSetup: () -> Unit,
    onOpenLayoutSelector: () -> Unit,
    onOpenGamepadPage: () -> Unit,
) {
    val context = LocalContext.current
    val hideOnPad = prefs.getBoolean("input_hide_touch_on_gamepad", true)
    val hapticOn = prefs.getBoolean("input_touch_haptic_feedback_enabled", true)
    val gyroOn = prefs.getBoolean("input_gyro_aiming_enabled", false)
    val pokewalkerOn = prefs.getBoolean("pokewalker_enabled", true)
    val dpadStyle = DpadStyle.read(prefs)
    var showDpadStyleDialog by remember { mutableStateOf(false) }

    val dpadStyleLabel = when (dpadStyle) {
        DpadStyle.CROSS -> stringResource(R.string.dpad_style_cross)
        DpadStyle.STICK -> stringResource(R.string.dpad_style_stick)
        DpadStyle.FLOATING -> stringResource(R.string.dpad_style_floating)
    }

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_input_layouts))
    StormDsPreferenceCard(
        title = stringResource(R.string.key_mapping),
        summary = stringResource(R.string.key_mapping_summary),
        icon = Icons.Filled.SportsEsports,
        enabled = !lockInputMapping,
        onClick = { onOpenInputSetup() },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.settings_page_gamepad_title),
        summary = stringResource(R.string.input_gamepad_tester_summary),
        icon = Icons.Filled.SportsEsports,
        onClick = { onOpenGamepadPage() },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.layouts),
        summary = stringResource(R.string.layouts_summary),
        icon = Icons.Filled.Gamepad,
        enabled = !lockInputLayout,
        onClick = { onOpenLayoutSelector() },
    )
    StormDsListPreferenceCard(prefs, "soft_input_behaviour", "hide_system_buttons_when_controller_connected", stringResource(R.string.soft_input_behaviour), R.array.soft_input_behaviour_options, R.array.soft_input_behaviour, icon = Icons.Filled.Gamepad)
    StormDsSwitchPreferenceCard(prefs, "input_disable_touch_controls", false, stringResource(R.string.input_disable_touch_controls_title), stringResource(R.string.input_disable_touch_controls_summary), icon = Icons.Filled.Gamepad)
    StormDsSwitchPreferenceCard(prefs, "input_hide_touch_on_gamepad", true, stringResource(R.string.input_hide_touch_on_gamepad_title), stringResource(R.string.input_hide_touch_on_gamepad_summary), icon = Icons.Filled.SportsEsports)
    StormDsSwitchPreferenceCard(prefs, "input_keep_hotkeys_on_gamepad", false, stringResource(R.string.input_keep_hotkeys_on_gamepad_title), stringResource(R.string.input_keep_hotkeys_on_gamepad_summary), icon = Icons.Filled.Tune, enabled = hideOnPad)
    StormDsListPreferenceCard(prefs, "input_fast_forward_mode", "toggle", stringResource(R.string.input_fast_forward_mode_title), R.array.input_fast_forward_mode_options, R.array.input_fast_forward_mode_values, icon = Icons.Filled.Speed)
    StormDsSwitchPreferenceCard(prefs, "system_disable_touch_gestures_on_touch_screen_area", false, stringResource(R.string.system_disable_touch_gestures_on_touch_screen_area), stringResource(R.string.system_disable_touch_gestures_on_touch_screen_area_summary), icon = Icons.Filled.Gamepad)
    StormDsSwitchPreferenceCard(prefs, "system_ignore_display_cutout_in_layouts", false, stringResource(R.string.system_ignore_display_cutout_in_layouts), stringResource(R.string.system_ignore_display_cutout_in_layouts_summary), icon = Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_touch_controls))
    StormDsPreferenceCard(
        title = stringResource(R.string.dpad_style_title),
        summary = dpadStyleLabel,
        icon = Icons.Filled.Gamepad,
        hintMessage = stringResource(R.string.dpad_style_summary),
        onClick = { showDpadStyleDialog = true },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.button_color_theme),
        summary = prefs.getString("button_color_theme", "cyber_cyan") ?: "cyber_cyan",
        icon = Icons.Filled.Palette,
        onClick = {
            showButtonColorThemePickerDialog(
                context = context,
                selectedValue = prefs.getString("button_color_theme", "cyber_cyan"),
                onSelect = { newVal ->
                    prefs.edit().putString("button_color_theme", newVal).apply()
                },
            )
        },
    )
    StormDsSwitchPreferenceCard(prefs, "swap_dpad_and_stick", false, stringResource(R.string.swap_dpad_and_stick_title), stringResource(R.string.swap_dpad_and_stick_summary), icon = Icons.Filled.Gamepad)
    StormDsSeekBarPreferenceCard(prefs, "input_opacity", 50, stringResource(R.string.soft_input_opacity), 0, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "input_touch_haptic_feedback_enabled", true, stringResource(R.string.vibrate_on_touch), icon = Icons.Filled.Tune)
    StormDsSeekBarPreferenceCard(prefs, "input_touch_haptic_feedback_strength", 30, stringResource(R.string.vibration_strength), 1, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune, enabled = hapticOn)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_gamepads_sensors))
    StormDsSwitchPreferenceCard(prefs, "input_gyro_aiming_enabled", false, stringResource(R.string.input_gyro_aiming_title), stringResource(R.string.input_gyro_aiming_summary), icon = Icons.Filled.Tune)
    if (gyroOn) {
        StormDsListPreferenceCard(prefs, "input_gyro_activation_mode", "always", stringResource(R.string.input_gyro_activation_mode_title), R.array.input_gyro_activation_mode_options, R.array.input_gyro_activation_mode_values, icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "input_gyro_sensitivity_x", 125, stringResource(R.string.input_gyro_sensitivity_x_title), 10, 300, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "input_gyro_sensitivity_y", 125, stringResource(R.string.input_gyro_sensitivity_y_title), 10, 300, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "input_gyro_invert_x", false, stringResource(R.string.input_gyro_invert_x_title), stringResource(R.string.input_gyro_invert_x_summary), icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "input_gyro_invert_y", false, stringResource(R.string.input_gyro_invert_y_title), stringResource(R.string.input_gyro_invert_y_summary), icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "input_gyro_deadzone_x", 15, stringResource(R.string.input_gyro_deadzone_x_title), 0, 50, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "input_gyro_deadzone_y", 15, stringResource(R.string.input_gyro_deadzone_y_title), 0, 50, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
    }
    StormDsSwitchPreferenceCard(prefs, "input_turbo_macros_enabled", false, stringResource(R.string.input_turbo_macros_title), stringResource(R.string.input_turbo_macros_summary), icon = Icons.Filled.Speed)
    StormDsSwitchPreferenceCard(prefs, "input_gyro_mic_enabled", false, stringResource(R.string.input_gyro_mic_title), stringResource(R.string.input_gyro_mic_summary), icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "input_chord_hotkeys_enabled", true, stringResource(R.string.pref_input_chord_hotkeys_title), stringResource(R.string.pref_input_chord_hotkeys_summary), icon = Icons.Filled.Tune)
    StormDsListPreferenceCard(prefs, "input_turbo_frequency_hz", "15", stringResource(R.string.pref_input_turbo_frequency_title), R.array.pref_input_turbo_frequency_entries, R.array.pref_input_turbo_frequency_values, icon = Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.pokewalker_pref_category))
    StormDsSwitchPreferenceCard(prefs, "pokewalker_enabled", true, stringResource(R.string.pokewalker_pref_enabled), stringResource(R.string.pokewalker_pref_enabled_summary), icon = Icons.Filled.Gamepad)
    StormDsListPreferenceCard(prefs, "pokewalker_skin_variant", "pokewalker_classic", stringResource(R.string.pokewalker_pref_skin_title), R.array.pokewalker_edition_entries, R.array.pokewalker_edition_values, icon = Icons.Filled.Palette, enabled = pokewalkerOn)

    if (showDpadStyleDialog) {
        val options = listOf(
            stringResource(R.string.dpad_style_cross),
            stringResource(R.string.dpad_style_stick),
            stringResource(R.string.dpad_style_floating),
        )
        StormSimpleChoiceDialog(
            title = stringResource(R.string.dpad_style_title),
            options = options,
            selectedIndex = DpadStyle.entries.indexOf(dpadStyle).coerceAtLeast(0),
            onSelect = { idx ->
                DpadStyle.write(prefs, DpadStyle.entries[idx])
                showDpadStyleDialog = false
            },
            onDismiss = { showDpadStyleDialog = false },
        )
    }
}

@Composable
fun StormSettingsGamepadPage(
    prefs: SharedPreferences,
    lockInputMapping: Boolean,
    onOpenInputSetup: () -> Unit,
) {
    val context = LocalContext.current
    StormDsPreferenceCategory(stringResource(R.string.settings_page_gamepad_title))
    StormDsPreferenceCard(
        title = stringResource(R.string.key_mapping),
        summary = stringResource(R.string.key_mapping_summary),
        icon = Icons.Filled.SportsEsports,
        enabled = !lockInputMapping,
        onClick = { onOpenInputSetup() },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.input_gamepad_tester_title),
        summary = stringResource(R.string.input_gamepad_tester_summary),
        icon = Icons.Filled.Gamepad,
        onClick = {
            showGamepadTesterDialog(context, prefs.getInt("input_gamepad_analog_deadzone", 15))
        },
    )
    StormDsSeekBarPreferenceCard(
        prefs = prefs,
        key = "input_gamepad_analog_deadzone",
        defaultValue = 15,
        title = stringResource(R.string.input_gamepad_analog_deadzone_title),
        minValue = 5,
        maxValue = 40,
        formatValue = { "$it%" },
        icon = Icons.Filled.Tune,
    )
    StormDsSwitchPreferenceCard(prefs, "input_hide_touch_on_gamepad", true, stringResource(R.string.input_hide_touch_on_gamepad_title), stringResource(R.string.input_hide_touch_on_gamepad_summary), icon = Icons.Filled.SportsEsports)
    StormDsSwitchPreferenceCard(prefs, "input_keep_hotkeys_on_gamepad", false, stringResource(R.string.input_keep_hotkeys_on_gamepad_title), stringResource(R.string.input_keep_hotkeys_on_gamepad_summary), icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "input_chord_hotkeys_enabled", true, stringResource(R.string.pref_input_chord_hotkeys_title), stringResource(R.string.pref_input_chord_hotkeys_summary), icon = Icons.Filled.Tune)
}

@Composable
fun StormSettingsSaveFilesPage(
    prefs: SharedPreferences,
    onPickSramDir: () -> Unit = {},
    onPickSaveStateCustomDir: () -> Unit = {},
) {
    val useRomDir = prefs.getBoolean("use_rom_dir", false)
    val stateLoc = prefs.getString("save_state_location", "internal_dir") ?: "internal_dir"
    val notSetLabel = stringResource(R.string.not_set)

    StormDsPreferenceCategory(stringResource(R.string.category_save_files))
    StormDsSwitchPreferenceCard(prefs, "use_rom_dir", false, stringResource(R.string.save_next_rom), icon = Icons.Filled.Folder)
    StormDsPreferenceCard(
        title = stringResource(R.string.save_file_directory),
        summary = readSingleDirSummary(prefs, "sram_dir", notSetLabel),
        icon = Icons.Filled.Folder,
        enabled = !useRomDir,
        onClick = onPickSramDir,
    )
    StormDsSwitchPreferenceCard(prefs, "save_file_use_srm_extension", false, stringResource(R.string.save_file_use_srm_extension), stringResource(R.string.save_file_use_srm_extension_summary), icon = Icons.Filled.Save)
    StormDsListPreferenceCard(prefs, "save_state_location", "internal_dir", stringResource(R.string.save_state_location), R.array.save_state_locations, R.array.save_state_location_values, icon = Icons.Filled.Folder)
    if (stateLoc == "custom_dir") {
        StormDsPreferenceCard(
            title = stringResource(R.string.save_state_custom_directory),
            summary = readSingleDirSummary(prefs, "save_state_custom_dir", notSetLabel),
            icon = Icons.Filled.Folder,
            onClick = onPickSaveStateCustomDir,
        )
    }
    StormDsSwitchPreferenceCard(prefs, "auto_save_state_on_exit", false, stringResource(R.string.auto_save_state_on_exit), stringResource(R.string.auto_save_state_on_exit_summary), icon = Icons.Filled.Save)
    StormDsSwitchPreferenceCard(prefs, "auto_load_state_on_launch", false, stringResource(R.string.auto_load_state_on_launch), stringResource(R.string.auto_load_state_on_launch_summary), icon = Icons.Filled.Save)
    StormDsListPreferenceCard(prefs, "periodic_auto_save_interval_minutes", "0", stringResource(R.string.periodic_auto_save_interval), R.array.periodic_auto_save_intervals, R.array.periodic_auto_save_interval_values, icon = Icons.Filled.Description)
}

@Composable
fun StormSettingsMultiplayerPage(
    prefs: SharedPreferences,
    onOpenMultiplayerHub: () -> Unit,
) {
    StormDsPreferenceCategory(stringResource(R.string.pref_cat_network_wfc))
    StormDsPreferenceCard(
        title = stringResource(R.string.mp_settings_open_hub_title),
        summary = stringResource(R.string.mp_settings_open_hub_summary),
        icon = Icons.Filled.Cable,
        onClick = { onOpenMultiplayerHub() },
    )
    StormDsListPreferenceCard(prefs, "system_wfc_server", "none", stringResource(R.string.wfc_server_title), R.array.wfc_server_options, R.array.wfc_server_values, icon = Icons.Filled.Cable)
    if (prefs.getString("system_wfc_server", "none") == "custom") {
        StormDsEditTextPreferenceCard(prefs, "system_wfc_custom_dns", "178.62.43.212", stringResource(R.string.wfc_custom_dns_title), icon = Icons.Filled.Cable)
    }
}

@Composable
fun StormSettingsRetroAchievementsPage(
    prefs: SharedPreferences,
    identityLocked: Boolean,
) {
    val raUser = prefs.getString("ra_username", "").orEmpty()
    val raEnabled = prefs.getBoolean("ra_enabled", true)

    StormDsPreferenceCategory(stringResource(R.string.retroachievements))
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_ra_profile_title),
        summary = if (raUser.isNotBlank()) raUser else stringResource(R.string.v793_ra_login_required),
        icon = Icons.Filled.EmojiEvents,
        enabled = !identityLocked,
    )
    StormDsSwitchPreferenceCard(prefs, "ra_enabled", true, stringResource(R.string.enable_retroachievements), stringResource(R.string.enable_retroachievements_summary), icon = Icons.Filled.EmojiEvents, enabled = !identityLocked)
    StormDsSwitchPreferenceCard(prefs, "ra_hardcore_enabled", false, stringResource(R.string.hardcore_mode), stringResource(R.string.hardcore_mode_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled && !identityLocked)
    StormDsSwitchPreferenceCard(prefs, "ra_rich_presence", true, stringResource(R.string.enable_rich_presence), stringResource(R.string.rich_presence_summary), icon = Icons.Filled.Info, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_unofficial_enabled", false, stringResource(R.string.show_unofficial_achievements), stringResource(R.string.show_unofficial_achievements_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_encore_enabled", false, stringResource(R.string.enable_encore_mode), stringResource(R.string.enable_encore_mode_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled)
    StormDsListPreferenceCard(prefs, "ra_offline_backend", "built_in", stringResource(R.string.ra_offline_backend_title), R.array.ra_offline_backend_options, R.array.ra_offline_backend_values, icon = Icons.Filled.Save, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_offline_softcore_enabled", true, stringResource(R.string.offline_ra_softcore_enabled), stringResource(R.string.offline_ra_softcore_enabled_summary), icon = Icons.Filled.Save, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_active_challenge_indicators", true, stringResource(R.string.show_active_challenge_indicators), stringResource(R.string.show_active_challenge_indicators_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_progress_indicators", true, stringResource(R.string.show_progress_indicators), stringResource(R.string.show_progress_indicators_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled)
    StormDsSwitchPreferenceCard(prefs, "ra_leaderboard_indicators", true, stringResource(R.string.show_leaderboard_indicators), stringResource(R.string.show_leaderboard_indicators_summary), icon = Icons.Filled.EmojiEvents, enabled = raEnabled)

    StormDsPreferenceCategory(stringResource(R.string.ra_cat_notifications))
    StormDsListPreferenceCard(prefs, "ra_notification_position", "top", stringResource(R.string.ra_notification_position_title), R.array.ra_notification_position_options, R.array.ra_notification_position_values, icon = Icons.Filled.Info)
    StormDsListPreferenceCard(prefs, "ra_notification_style", "detailed", stringResource(R.string.ra_notification_style_title), R.array.ra_notification_style_options, R.array.ra_notification_style_values, icon = Icons.Filled.Palette)
    StormDsListPreferenceCard(prefs, "ra_notification_sound", "chime", stringResource(R.string.ra_notification_sound_title), R.array.ra_notification_sound_options, R.array.ra_notification_sound_values, icon = Icons.Filled.Tune)
}

@Composable
fun StormSettingsLibraryPage(
    prefs: SharedPreferences,
    onPickRomSearchDir: () -> Unit = {},
) {
    val context = LocalContext.current
    val coversOn = prefs.getBoolean("rom_gametdb_covers_enabled", true)
    val romDirs = prefs.getStringSet("rom_search_dirs", emptySet()).orEmpty()
    val firstSeg = romDirs.firstOrNull()?.let { raw ->
        runCatching { Uri.parse(raw).lastPathSegment?.takeIf { s -> s.isNotBlank() } }.getOrNull() ?: raw
    }
    val dirCountText = context.resources.getQuantityString(R.plurals.v780_rom_folders_count, romDirs.size, romDirs.size)

    StormDsPreferenceCategory(stringResource(R.string.category_roms))
    StormDsPreferenceCard(
        title = stringResource(R.string.rom_search_directory),
        summary = if (firstSeg != null) "$dirCountText - $firstSeg" else dirCountText,
        icon = Icons.Filled.Folder,
        onClick = onPickRomSearchDir,
    )
    StormDsSwitchPreferenceCard(prefs, "sgw_direct_play_enabled", false, stringResource(R.string.sgw_direct_play_title), stringResource(R.string.sgw_direct_play_summary), icon = Icons.Filled.Gamepad)
    StormDsListPreferenceCard(prefs, "rom_icon_filtering", "none", stringResource(R.string.rom_icon_filtering), R.array.rom_icon_filtering_options, R.array.rom_icon_filtering_values, icon = Icons.Filled.Palette)
    StormDsListPreferenceCard(prefs, "rom_display_name_mode", "file_name", stringResource(R.string.rom_display_name_mode), R.array.rom_display_name_mode_options, R.array.rom_display_name_mode_values, icon = Icons.Filled.Description)
    StormDsListPreferenceCard(prefs, "rom_view_mode", "list", stringResource(R.string.rom_view_mode), R.array.rom_view_mode_options, R.array.rom_view_mode_values, icon = Icons.Filled.Folder)
    StormDsSwitchPreferenceCard(prefs, "rom_gametdb_covers_enabled", true, stringResource(R.string.enable_gametdb_covers_title), stringResource(R.string.enable_gametdb_covers_summary), icon = Icons.Filled.Palette)
    StormDsSwitchPreferenceCard(prefs, "rom_gametdb_2d_covers_enabled", true, stringResource(R.string.enable_gametdb_2d_covers_title), stringResource(R.string.enable_gametdb_2d_covers_summary), icon = Icons.Filled.Palette, enabled = coversOn)
    StormDsSwitchPreferenceCard(prefs, "rom_gametdb_3d_covers_enabled", false, stringResource(R.string.enable_gametdb_3d_covers_title), stringResource(R.string.enable_gametdb_3d_covers_summary), icon = Icons.Filled.Palette, enabled = coversOn)
    StormDsSwitchPreferenceCard(prefs, "rom_ra_covers_enabled", false, stringResource(R.string.rom_ra_cover_enabled), stringResource(R.string.rom_ra_cover_enabled_summary), icon = Icons.Filled.EmojiEvents)
    StormDsSeekBarPreferenceCard(prefs, "rom_cache_max_size", 3, stringResource(R.string.max_rom_cache_size), 0, 6, icon = Icons.Filled.Save)
}

@Composable
fun StormSettingsGeneralPage(prefs: SharedPreferences) {
    val context = LocalContext.current
    val translatorOn = prefs.getBoolean("translator_enabled", false)
    val ttsOn = prefs.getBoolean("translator_tts_enabled", false)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_appearance))
    StormDsListPreferenceCard(prefs, "app_language", "default", stringResource(R.string.app_language), R.array.app_language_options, R.array.app_language_values, icon = Icons.Filled.Language)
    StormDsListPreferenceCard(prefs, "theme", "dark", stringResource(R.string.theme), R.array.theme_options, R.array.theme_values, icon = Icons.Filled.Palette) { newTheme ->
        AppThemeManager.updateTheme(context, newTheme)
    }
    StormDsListPreferenceCard(prefs, "app_orientation", "auto", stringResource(R.string.app_orientation_title), R.array.app_orientation_options, R.array.app_orientation_values, icon = Icons.Filled.Settings)
    StormDsListPreferenceCard(prefs, "theme_accent_color", "theme_default", stringResource(R.string.theme_accent_color_title), R.array.theme_accent_color_options, R.array.theme_accent_color_values, icon = Icons.Filled.Palette)
    StormDsListPreferenceCard(prefs, "rom_card_style", "glassmorphism", stringResource(R.string.rom_card_style_title), R.array.rom_card_style_options, R.array.rom_card_style_values, icon = Icons.Filled.Palette)

    StormDsPreferenceCategory(stringResource(R.string.v794_cat_general_pause_menu))
    StormDsSwitchPreferenceCard(prefs, "extended_pause_menu_enabled", false, stringResource(R.string.pref_extended_pause_menu_title), stringResource(R.string.pref_extended_pause_menu_summary), icon = Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_emulation_speed))
    StormDsListPreferenceCard(prefs, "fast_forward_speed_multiplier", "-1", stringResource(R.string.fast_forward_max_speed), R.array.fast_forward_speed_multiplier_options, R.array.fast_forward_speed_multiplier_values, icon = Icons.Filled.Speed)
    StormDsListPreferenceCard(prefs, "frame_limit_speed_multiplier", "1", stringResource(R.string.frame_limit_speed), R.array.frame_limit_speed_multiplier_options, R.array.frame_limit_speed_multiplier_values, icon = Icons.Filled.Speed)
    StormDsPreferenceCard(
        title = stringResource(R.string.rewind),
        summary = stringResource(R.string.v780_rewind_summary_title),
        icon = Icons.Filled.RestartAlt,
        onClick = { showSettingsRewindDialog(context) },
    )
    StormDsSwitchPreferenceCard(prefs, "enable_sustained_performance", false, stringResource(R.string.sustained_performance_mode), stringResource(R.string.sustained_performance_mode_summary), icon = Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.cheats))
    StormDsSwitchPreferenceCard(prefs, "cheats_enabled", true, stringResource(R.string.enable_cheats), icon = Icons.Filled.Tune)
    StormDsListPreferenceCard(prefs, "cheats_download_mirror", "auto", stringResource(R.string.cheats_download_mirror_title), R.array.cheats_download_mirror_options, R.array.cheats_download_mirror_values, icon = Icons.Filled.Save)

    StormDsPreferenceCategory(stringResource(R.string.category_translator))
    StormDsSwitchPreferenceCard(prefs, "translator_enabled", false, stringResource(R.string.translator_enabled), stringResource(R.string.translator_enabled_summary), icon = Icons.Filled.Translate)
    if (translatorOn) {
        StormDsListPreferenceCard(prefs, "translator_engine", "google", stringResource(R.string.translator_engine), R.array.translator_engine_options, R.array.translator_engine_values, icon = Icons.Filled.Translate)
        StormDsListPreferenceCard(prefs, "translator_source_lang", "auto", stringResource(R.string.translator_source_lang), R.array.translator_source_lang_options, R.array.translator_source_lang_values, icon = Icons.Filled.Language)
        StormDsListPreferenceCard(prefs, "translator_target_lang", "ru", stringResource(R.string.translator_target_lang), R.array.translator_target_lang_options, R.array.translator_target_lang_values, icon = Icons.Filled.Language)
        StormDsListPreferenceCard(prefs, "translator_default_zone", "both", stringResource(R.string.translator_default_zone_title), R.array.translator_default_zone_options, R.array.translator_default_zone_values, icon = Icons.Filled.Tune)
        StormDsListPreferenceCard(prefs, "translator_trigger_mode", "on_demand", stringResource(R.string.translator_trigger_mode), R.array.translator_trigger_mode_options, R.array.translator_trigger_mode_values, icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "translator_pause_on_translate", true, stringResource(R.string.translator_pause_on_translate), stringResource(R.string.translator_pause_on_translate_summary), icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "translator_show_floating_button", false, stringResource(R.string.translator_show_floating_button), stringResource(R.string.translator_show_floating_button_summary), icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "translator_floating_button_opacity", 35, stringResource(R.string.translator_floating_button_opacity), 5, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "translator_tts_enabled", false, stringResource(R.string.translator_tts_enabled), stringResource(R.string.translator_tts_enabled_summary), icon = Icons.Filled.Translate)
        if (ttsOn) {
            StormDsListPreferenceCard(prefs, "translator_tts_voice_engine", "neural_edge", stringResource(R.string.translator_tts_voice_engine_title), R.array.translator_tts_voice_engine_options, R.array.translator_tts_voice_engine_values, icon = Icons.Filled.Tune)
            StormDsSeekBarPreferenceCard(prefs, "translator_tts_speed", 100, stringResource(R.string.translator_tts_speed_title), 50, 200, formatValue = { "$it%" }, icon = Icons.Filled.Speed)
        }
        StormDsListPreferenceCard(prefs, "translator_overlay_style", "smart_background_match", stringResource(R.string.translator_overlay_style), R.array.translator_overlay_style_options, R.array.translator_overlay_style_values, icon = Icons.Filled.Palette)
        StormDsSeekBarPreferenceCard(prefs, "translator_bubble_opacity", 90, stringResource(R.string.translator_bubble_opacity), 10, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "translator_font_size_scale", 100, stringResource(R.string.translator_font_size_scale), 50, 200, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
        StormDsEditTextPreferenceCard(prefs, "translator_deepl_key", "", stringResource(R.string.translator_deepl_key), icon = Icons.Filled.Settings, maskValue = true)
        StormDsEditTextPreferenceCard(prefs, "translator_custom_ai_key", "", stringResource(R.string.translator_custom_ai_key), icon = Icons.Filled.Settings, maskValue = true)
        StormDsEditTextPreferenceCard(prefs, "translator_custom_ai_endpoint", "https://api.openai.com/v1/chat/completions", stringResource(R.string.translator_custom_ai_endpoint), icon = Icons.Filled.Cable)
        StormDsEditTextPreferenceCard(prefs, "translator_custom_ai_model", "gpt-4o-mini", stringResource(R.string.translator_custom_ai_model), icon = Icons.Filled.Settings)
    }

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_backup_restore))
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_settings_reset_defaults_title),
        summary = stringResource(R.string.v780_settings_reset_defaults_summary),
        icon = Icons.Filled.RestartAlt,
        onClick = {
            prefs.edit().clear().apply()
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
fun StormSettingsAboutPage(prefs: SharedPreferences) {
    val context = LocalContext.current
    val appVer = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty().removePrefix("v").removePrefix("V")
    }
    val updatesOn = prefs.getBoolean("github_check_for_updates", true)

    StormDsPreferenceCategory(stringResource(R.string.about_app_title))
    StormDsPreferenceCard(
        title = "STORM DS",
        summary = stringResource(R.string.about_app_description),
        icon = Icons.Filled.Info,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.about_version_title),
        summary = appVer,
        icon = Icons.Filled.Info,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_about_copy_diagnostics_title),
        summary = stringResource(R.string.v780_about_copy_diagnostics_summary),
        icon = Icons.Filled.Description,
        onClick = {
            val diag = "STORM DS $appVer | Android ${Build.VERSION.RELEASE} | ${Build.MANUFACTURER} ${Build.MODEL} | ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("STORM DS Diagnostics", diag))
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.about_github_title),
        summary = stringResource(R.string.about_github_summary),
        icon = Icons.Filled.Info,
        onClick = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/STORM-TEAM/STORM-DS")))
            }
        },
    )

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_updates))
    StormDsPreferenceCard(
        title = stringResource(R.string.v800_check_updates_title),
        summary = stringResource(R.string.v800_check_updates_summary),
        icon = Icons.Filled.SystemUpdate,
        onClick = { ManualUpdateChecker.checkNow(context) },
    )
    StormDsSwitchPreferenceCard(prefs, "github_check_for_updates", true, stringResource(R.string.check_for_updates), stringResource(R.string.check_for_updates_summary), icon = Icons.Filled.SystemUpdate)
    StormDsListPreferenceCard(prefs, "github_update_channel", "stable", stringResource(R.string.update_channel_title), R.array.update_channel_options, R.array.update_channel_values, icon = Icons.Filled.SystemUpdate, enabled = updatesOn)
    StormDsListPreferenceCard(prefs, "github_update_download_source", "ask", stringResource(R.string.update_download_source_title), R.array.update_download_source_options, R.array.update_download_source_values, icon = Icons.Filled.SystemUpdate)
}
