package me.magnum.melonds.ui.settings.compose

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.magnum.melonds.R
import me.magnum.melonds.ui.settings.SettingsPage
import me.magnum.melonds.ui.settings.dialogs.showStormShaderGalleryDialog
import me.magnum.melonds.ui.settings.dialogs.showTvCalibrationDialog
import me.magnum.melonds.ui.settings.dialogs.showUnifiedSkinBezelDialog
import me.magnum.melonds.ui.settings.vulkandriver.VulkanDriverManagerActivity
import kotlin.math.roundToInt

@Composable
fun StormSettingsHomePage(
    prefs: SharedPreferences,
    isTabletTwoCol: Boolean,
    onNavigate: (SettingsPage) -> Unit,
) {
    val context = LocalContext.current
    val renderer = prefs.getString("video_renderer", "vulkan") ?: "vulkan"
    val resScale = prefs.getString("video_internal_resolution", "2") ?: "2"
    val volumePct = ((prefs.getInt("volume", 256).coerceIn(0, 512) / 256f) * 100f).roundToInt()
    val soundOn = prefs.getBoolean("sound_enabled", true)
    val compilerOn = prefs.getBoolean("enable_storm_compiler", true)
    val romDirs = prefs.getStringSet("rom_search_dirs", emptySet()).orEmpty().size
    val raUser = prefs.getString("ra_username", "").orEmpty()
    val appVer = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty().removePrefix("v").removePrefix("V")
    }

    val systemSummary = "STORM CORE (NDS/DSi) - Compiler: ${if (compilerOn) stringResource(R.string.on) else stringResource(R.string.off)}"
    val videoSummary = "${renderer.uppercase()} - ${resScale}x"
    val audioSummary = if (soundOn) "$volumePct%" else stringResource(R.string.off)
    val controlsSummary = "${stringResource(R.string.v793_summary_touch)}: ${prefs.getInt("input_opacity", 50)}%"
    val raSummary = if (raUser.isNotBlank()) raUser else stringResource(R.string.v793_ra_not_connected)
    val libSummary = context.resources.getQuantityString(R.plurals.v780_rom_folders_count, romDirs, romDirs)
    val aboutSummary = "STORM DS $appVer"

    val groups = listOf(
        stringResource(R.string.v794_cat_main_emulation_hardware) to listOf(
            HomeCardSpec(Icons.Filled.Memory, stringResource(R.string.category_system), systemSummary, stringResource(R.string.hint_settings_system), SettingsPage.SYSTEM),
            HomeCardSpec(Icons.Filled.Videocam, stringResource(R.string.category_video), videoSummary, stringResource(R.string.hint_settings_video), SettingsPage.VIDEO),
            HomeCardSpec(Icons.Filled.GraphicEq, stringResource(R.string.category_audio), audioSummary, stringResource(R.string.hint_settings_audio), SettingsPage.AUDIO),
            HomeCardSpec(Icons.Filled.Gamepad, stringResource(R.string.input), controlsSummary, stringResource(R.string.hint_settings_controls), SettingsPage.CONTROLS),
        ),
        stringResource(R.string.v794_cat_main_features_tools) to listOf(
            HomeCardSpec(Icons.Filled.EmojiEvents, stringResource(R.string.retroachievements), raSummary, stringResource(R.string.hint_settings_ra), SettingsPage.RETRO_ACHIEVEMENTS),
            HomeCardSpec(Icons.Filled.Cable, stringResource(R.string.settings_page_multiplayer_title), stringResource(R.string.mp_settings_open_hub_summary), stringResource(R.string.hint_settings_multiplayer), SettingsPage.MULTIPLAYER),
        ),
        stringResource(R.string.v794_cat_main_library_data) to listOf(
            HomeCardSpec(Icons.Filled.Folder, stringResource(R.string.category_roms), libSummary, stringResource(R.string.hint_settings_library), SettingsPage.LIBRARY),
            HomeCardSpec(Icons.Filled.Description, stringResource(R.string.category_save_files), stringResource(R.string.category_save_files_summary), stringResource(R.string.hint_settings_saves), SettingsPage.SAVE_FILES),
        ),
        stringResource(R.string.v794_cat_main_app_system) to listOf(
            HomeCardSpec(Icons.Filled.Settings, stringResource(R.string.category_general), stringResource(R.string.category_general_summary), stringResource(R.string.hint_settings_general), SettingsPage.GENERAL),
            HomeCardSpec(Icons.Filled.Info, stringResource(R.string.about_app_title), aboutSummary, stringResource(R.string.hint_settings_about), SettingsPage.ABOUT),
        ),
    )

    groups.forEach { (catTitle, cards) ->
        StormDsPreferenceCategory(catTitle)
        if (isTabletTwoCol) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                cards.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { card ->
                            Box(modifier = Modifier.weight(1f)) {
                                StormDsPreferenceCard(
                                    title = card.title,
                                    summary = card.summary,
                                    icon = card.icon,
                                    horizontalPadding = 0.dp,
                                    hintMessage = card.hint,
                                    onClick = { onNavigate(card.page) },
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            cards.forEach { card ->
                StormDsPreferenceCard(
                    title = card.title,
                    summary = card.summary,
                    icon = card.icon,
                    hintMessage = card.hint,
                    onClick = { onNavigate(card.page) },
                )
            }
        }
    }
}

private data class HomeCardSpec(
    val icon: ImageVector,
    val title: String,
    val summary: String,
    val hint: String,
    val page: SettingsPage,
)


internal fun readSingleDirSummary(prefs: SharedPreferences, key: String, fallback: String): String {
    val raw = runCatching { prefs.getStringSet(key, null)?.firstOrNull() }
        .getOrElse { runCatching { prefs.getString(key, null) }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
        ?: return fallback
    return runCatching { Uri.parse(raw).lastPathSegment?.takeIf { it.isNotBlank() } }.getOrNull() ?: raw
}

@Composable
fun StormSettingsSystemPage(
    prefs: SharedPreferences,
    onOpenMultiplayer: () -> Unit,
    onPickBiosDir: () -> Unit = {},
    onPickDsiBiosDir: () -> Unit = {},
) {
    val context = LocalContext.current
    val compilerOn = prefs.getBoolean("enable_storm_compiler", true)
    val useCustomBios = prefs.getBoolean("use_custom_bios", false)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_core_compiler))
    StormDsListPreferenceCard(prefs, "performance_mode", "auto", stringResource(R.string.performance_mode_title), R.array.performance_mode_options, R.array.performance_mode_values, icon = Icons.Filled.Speed)
    StormDsListPreferenceCard(prefs, "ds_optimization_profile", "balanced", stringResource(R.string.perf_mode_title), R.array.opt_profile_options, R.array.opt_profile_values, icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "enable_storm_compiler", true, stringResource(R.string.enable_storm_compiler), stringResource(R.string.enable_storm_compiler_summary), icon = Icons.Filled.Memory)
    StormDsListPreferenceCard(prefs, "storm_compiler_profile", "auto", stringResource(R.string.storm_compiler_profile_title), R.array.storm_compiler_profile_options, R.array.storm_compiler_profile_values, icon = Icons.Filled.Speed, enabled = compilerOn)
    StormDsListPreferenceCard(prefs, "arm9_overclock", "1", stringResource(R.string.arm9_overclock_title), R.array.arm9_overclock_options, R.array.arm9_overclock_values, icon = Icons.Filled.Memory)
    StormDsListPreferenceCard(prefs, "frameskip_mode", "off", stringResource(R.string.frameskip_mode), R.array.frameskip_mode_options, R.array.frameskip_mode_values, icon = Icons.Filled.Speed)
    if (prefs.getString("frameskip_mode", "off") == "manual") {
        StormDsListPreferenceCard(prefs, "frameskip_manual_value", "1", stringResource(R.string.frameskip_manual_value), R.array.frameskip_manual_value_options, R.array.frameskip_manual_value_values, icon = Icons.Filled.Tune)
    }

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_bios_firmware))
    StormDsEditTextPreferenceCard(prefs, "firmware_settings_nickname", "Player", stringResource(R.string.firmware_nickname), icon = Icons.Filled.Settings)
    StormDsEditTextPreferenceCard(prefs, "firmware_settings_message", "Hello!", stringResource(R.string.firmware_message), icon = Icons.Filled.Description)
    StormDsListPreferenceCard(prefs, "firmware_settings_language", "1", stringResource(R.string.firmware_language), R.array.firmware_settings_language_options, R.array.firmware_settings_language_values, icon = Icons.Filled.Settings)
    StormDsSwitchPreferenceCard(prefs, "internal_randomize_mac_address", false, stringResource(R.string.randomize_mac_address), stringResource(R.string.randomize_mac_address_summary), icon = Icons.Filled.Cable)
    StormDsSwitchPreferenceCard(prefs, "use_custom_bios", false, stringResource(R.string.use_custom_bios), icon = Icons.Filled.Memory)
    if (useCustomBios) {
        StormDsListPreferenceCard(prefs, "console_type", "ds", stringResource(R.string.console_type), R.array.console_type_options, R.array.console_type_values, icon = Icons.Filled.Memory)
        StormDsSwitchPreferenceCard(prefs, "show_bios", false, stringResource(R.string.show_boot_screen), icon = Icons.Filled.Tv)
        StormDsSwitchPreferenceCard(prefs, "custom_randomize_mac_address", false, stringResource(R.string.randomize_mac_address), stringResource(R.string.randomize_mac_address_summary), icon = Icons.Filled.Cable)
        StormDsSwitchPreferenceCard(prefs, "block_bios_download", false, stringResource(R.string.block_bios_download_title), stringResource(R.string.block_bios_download_summary), icon = Icons.Filled.Info)
        val notSetLabel = stringResource(R.string.not_set)
        StormDsPreferenceCard(
            title = stringResource(R.string.bios_directory),
            summary = readSingleDirSummary(prefs, "bios_dir", notSetLabel),
            icon = Icons.Filled.Folder,
            onClick = onPickBiosDir,
        )
        StormDsPreferenceCard(
            title = stringResource(R.string.dsi_bios_directory),
            summary = readSingleDirSummary(prefs, "dsi_bios_dir", notSetLabel),
            icon = Icons.Filled.Folder,
            onClick = onPickDsiBiosDir,
        )
    }

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_network_wfc))
    StormDsListPreferenceCard(prefs, "system_wfc_server", "none", stringResource(R.string.wfc_server_title), R.array.wfc_server_options, R.array.wfc_server_values, icon = Icons.Filled.Cable)
    if (prefs.getString("system_wfc_server", "none") == "custom") {
        StormDsEditTextPreferenceCard(prefs, "system_wfc_custom_dns", "178.62.43.212", stringResource(R.string.wfc_custom_dns_title), icon = Icons.Filled.Cable)
    }
    StormDsPreferenceCard(
        title = stringResource(R.string.mp_settings_open_hub_title),
        summary = stringResource(R.string.mp_settings_open_hub_summary),
        icon = Icons.Filled.Cable,
        onClick = { onOpenMultiplayer() },
    )

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_system_misc))
    StormDsSwitchPreferenceCard(prefs, "system_app_log_file_enabled", false, stringResource(R.string.system_app_log_file_enabled), stringResource(R.string.system_app_log_file_enabled_summary), icon = Icons.Filled.Description)
    StormDsSwitchPreferenceCard(prefs, "save_internal_config_as_file", false, stringResource(R.string.save_internal_config_as_file), stringResource(R.string.save_internal_config_as_file_summary), icon = Icons.Filled.Description)
    StormDsPreferenceCard(
        title = stringResource(R.string.system_share_log_title),
        summary = stringResource(R.string.system_share_log_summary),
        icon = Icons.Filled.Info,
        onClick = {
            Toast.makeText(context, context.getString(R.string.system_share_log_summary), Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
fun StormSettingsVideoPage(
    prefs: SharedPreferences,
    lockFiltering: Boolean,
) {
    val context = LocalContext.current
    val renderer = prefs.getString("video_renderer", "vulkan") ?: "vulkan"
    val filtering = prefs.getString("video_filtering", "quilez") ?: "quilez"
    var showDualPresets by remember { mutableStateOf(false) }

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_renderer_3d))
    StormDsListPreferenceCard(prefs, "video_renderer", "vulkan", stringResource(R.string.renderer), R.array.video_renderer_options, R.array.video_renderer_values, icon = Icons.Filled.Videocam)
    if (renderer != "software") {
        StormDsListPreferenceCard(prefs, "video_internal_resolution", "2", stringResource(R.string.internal_resolution), R.array.video_internal_resolution_options, R.array.video_internal_resolution_values, icon = Icons.Filled.AspectRatio)
    } else {
        StormDsSwitchPreferenceCard(prefs, "enable_threaded_rendering", true, stringResource(R.string.threaded_rendering), stringResource(R.string.threaded_rendering_summary), icon = Icons.Filled.Memory)
    }
    StormDsListPreferenceCard(prefs, "video_filtering", "quilez", stringResource(R.string.filter), R.array.video_filtering_options, R.array.video_filtering_values, icon = Icons.Filled.Tune, enabled = !lockFiltering)
    if (filtering == "fsr1" || filtering == "fsr3") {
        StormDsListPreferenceCard(prefs, "video_fsr_quality_mode", "super_quality", stringResource(R.string.video_fsr_quality_mode_title), R.array.video_fsr_quality_mode_options, R.array.video_fsr_quality_mode_values, icon = Icons.Filled.AspectRatio)
        StormDsSeekBarPreferenceCard(prefs, "video_fsr_sharpness", 50, stringResource(R.string.video_fsr_sharpness_title), 0, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune)
    }
    StormDsSwitchPreferenceCard(prefs, "video_frame_gen_enabled", false, stringResource(R.string.video_frame_gen_enabled_title), stringResource(R.string.video_frame_gen_enabled_summary), icon = Icons.Filled.Speed)
    StormDsSwitchPreferenceCard(prefs, "video_vulkan_fastpath_enabled", false, stringResource(R.string.video_vulkan_fastpath_enabled), stringResource(R.string.video_vulkan_fastpath_enabled_summary), icon = Icons.Filled.Speed)
    StormDsListPreferenceCard(prefs, "video_vulkan_compositor_mode", "precise", stringResource(R.string.video_vulkan_compositor_mode_title), R.array.video_vulkan_compositor_mode_options, R.array.video_vulkan_compositor_mode_values, icon = Icons.Filled.Videocam)
    StormDsSwitchPreferenceCard(prefs, "video_vulkan_compat_autoselect", true, stringResource(R.string.video_vulkan_compat_autoselect_title), stringResource(R.string.video_vulkan_compat_autoselect_summary), icon = Icons.Filled.Videocam)

    StormDsPreferenceCategory(stringResource(R.string.v794_cat_video_depth_color))
    StormDsListPreferenceCard(prefs, "video_vulkan_3d_depth_mode", "off", stringResource(R.string.video_vulkan_3d_depth_mode_title), R.array.video_vulkan_3d_depth_mode_options, R.array.video_vulkan_3d_depth_mode_values, icon = Icons.Filled.Tv)
    if (prefs.getString("video_vulkan_3d_depth_mode", "off") != "off") {
        StormDsListPreferenceCard(prefs, "video_vulkan_3d_depth_strength", "50", stringResource(R.string.video_vulkan_3d_depth_strength_title), R.array.video_vulkan_3d_depth_strength_options, R.array.video_vulkan_3d_depth_strength_values, icon = Icons.Filled.Tune)
    }
    StormDsSwitchPreferenceCard(prefs, "video_vulkan_ssao", false, stringResource(R.string.video_vulkan_ssao_title), stringResource(R.string.video_vulkan_ssao_summary), icon = Icons.Filled.Tv)
    StormDsSwitchPreferenceCard(prefs, "video_vulkan_thick_edges", false, stringResource(R.string.video_vulkan_thick_edges_title), stringResource(R.string.video_vulkan_thick_edges_summary), icon = Icons.Filled.Tv)
    StormDsListPreferenceCard(prefs, "video_ds_color_profile", "standard", stringResource(R.string.video_ds_color_profile_title), R.array.video_ds_color_profile_options, R.array.video_ds_color_profile_values, icon = Icons.Filled.Palette)
    StormDsListPreferenceCard(prefs, "video_ds_lcd_grid", "off", stringResource(R.string.video_ds_lcd_grid_title), R.array.video_ds_lcd_grid_options, R.array.video_ds_lcd_grid_values, icon = Icons.Filled.Tv)
    StormDsListPreferenceCard(prefs, "video_ds_hinge_gap", "0", stringResource(R.string.video_ds_hinge_gap_title), R.array.video_ds_hinge_gap_options, R.array.video_ds_hinge_gap_values, icon = Icons.Filled.AspectRatio)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_retroarch_shaders))
    StormDsPreferenceCard(
        title = stringResource(R.string.video_shader_catalog_title),
        summary = stringResource(R.string.video_shader_catalog_summary),
        icon = Icons.Filled.Palette,
        onClick = {
            showStormShaderGalleryDialog(
                context = context,
                initialFilteringValue = prefs.getString("video_filtering", "quilez") ?: "quilez",
                initialPresetPath = prefs.getString("video_retroarch_shader_preset", null),
                onApply = { item ->
                    val editor = prefs.edit().putString("video_filtering", item.filteringValue)
                    if (item.presetPath != null) {
                        editor.putString("video_retroarch_shader_preset", item.presetPath)
                    }
                    editor.apply()
                },
            )
        },
    )
    StormDsEditTextPreferenceCard(prefs, "video_retroarch_shader_parameters", "", stringResource(R.string.video_retroarch_shader_parameters_title), stringResource(R.string.video_retroarch_shader_parameters_summary), icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "video_retroarch_shader_clear_history", false, stringResource(R.string.video_retroarch_shader_clear_history_title), stringResource(R.string.video_retroarch_shader_clear_history_summary), icon = Icons.Filled.RestartAlt)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_enhancements))
    StormDsSwitchPreferenceCard(prefs, "video_widescreen_3d", false, stringResource(R.string.video_widescreen_3d_title), stringResource(R.string.video_widescreen_3d_summary), icon = Icons.Filled.AspectRatio)
    StormDsSwitchPreferenceCard(prefs, "video_ai_upscale_enabled", false, stringResource(R.string.video_ai_upscale_title), stringResource(R.string.video_ai_upscale_summary), icon = Icons.Filled.Videocam)
    StormDsSwitchPreferenceCard(prefs, "video_oled_battery_saver", false, stringResource(R.string.video_oled_battery_saver_title), stringResource(R.string.video_oled_battery_saver_summary), icon = Icons.Filled.Tv)
    StormDsSwitchPreferenceCard(prefs, "video_low_battery_saver", false, stringResource(R.string.video_low_battery_saver_title), stringResource(R.string.video_low_battery_saver_summary), icon = Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_display_layout))
    StormDsPreferenceCard(
        title = stringResource(R.string.skin_bezel_unified_title),
        summary = stringResource(R.string.skin_bezel_unified_desc),
        icon = Icons.Filled.Palette,
        onClick = { showUnifiedSkinBezelDialog(context) },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.tv_calibration_title),
        summary = stringResource(R.string.tv_calibration_desc),
        icon = Icons.Filled.Tv,
        onClick = { showTvCalibrationDialog(context) },
    )
    StormDsSwitchPreferenceCard(prefs, "tv_calibration_background", false, stringResource(R.string.tv_calibration_bg_toggle), stringResource(R.string.tv_calibration_bg_desc), icon = Icons.Filled.Tv)
    StormDsListPreferenceCard(prefs, "fps_counter_position", "hidden", stringResource(R.string.fps_counter_position), R.array.fps_counter_position_options, R.array.fps_counter_position_values, icon = Icons.Filled.Speed)
    StormDsListPreferenceCard(prefs, "resolution_hud_position", "hidden", stringResource(R.string.resolution_hud_position_title), R.array.fps_counter_position_options, R.array.fps_counter_position_values, icon = Icons.Filled.AspectRatio)
    StormDsSwitchPreferenceCard(prefs, "video_dual_screen_cast_enabled", false, stringResource(R.string.video_dual_screen_cast_title), stringResource(R.string.video_dual_screen_cast_summary), icon = Icons.Filled.Tv)
    StormDsPreferenceCard(
        title = stringResource(R.string.dual_screen_presets_settings_title),
        summary = prefs.getString("dual_screen_preset", "OFF") ?: "OFF",
        icon = Icons.Filled.AspectRatio,
        onClick = { showDualPresets = true },
    )
    StormDsListPreferenceCard(prefs, "external_display_mode", "melon_dual_ds", stringResource(R.string.external_display_mode), R.array.external_display_mode_options, R.array.external_display_mode_values, icon = Icons.Filled.Tv)
    StormDsListPreferenceCard(prefs, "dsi_camera_source", "physical_cameras", stringResource(R.string.dsi_camera_source), R.array.dsi_camera_source_options, R.array.dsi_camera_source_values, icon = Icons.Filled.Videocam)

    if (renderer == "vulkan") {
        StormDsPreferenceCategory(stringResource(R.string.video_vulkan_category))
        StormDsSwitchPreferenceCard(prefs, "video_low_latency", false, stringResource(R.string.video_low_latency), stringResource(R.string.video_low_latency_summary), icon = Icons.Filled.Speed)
        StormDsSwitchPreferenceCard(prefs, "video_vulkan_drs", false, stringResource(R.string.video_vulkan_drs), stringResource(R.string.video_vulkan_drs_summary), icon = Icons.Filled.Speed)
        StormDsListPreferenceCard(prefs, "rendered_ir_position", "hidden", stringResource(R.string.rendered_ir_position), R.array.fps_counter_position_options, R.array.fps_counter_position_values, icon = Icons.Filled.AspectRatio)

        StormDsPreferenceCategory(stringResource(R.string.video_vulkan_driver_category))
        StormDsPreferenceCard(
            title = stringResource(R.string.video_vulkan_driver_manager_title),
            summary = stringResource(R.string.video_vulkan_driver_manager_summary),
            icon = Icons.Filled.Memory,
            onClick = { context.startActivity(Intent(context, VulkanDriverManagerActivity::class.java)) },
        )
        StormDsListPreferenceCard(prefs, "video_vulkan_driver_mode", "system", stringResource(R.string.video_vulkan_driver_mode), R.array.video_vulkan_driver_mode_options, R.array.video_vulkan_driver_mode_values, icon = Icons.Filled.Memory)
        StormDsEditTextPreferenceCard(prefs, "video_freedreno_fd_dev_features", "", stringResource(R.string.freedreno_name_fd_dev_features), icon = Icons.Filled.Tune)
        StormDsEditTextPreferenceCard(prefs, "video_freedreno_tu_debug", "", stringResource(R.string.freedreno_name_tu_debug), icon = Icons.Filled.Tune)
        StormDsEditTextPreferenceCard(prefs, "video_freedreno_fd_mesa_debug", "", stringResource(R.string.freedreno_name_fd_mesa_debug), icon = Icons.Filled.Tune)
    }

    StormDsPreferenceCategory(stringResource(R.string.video_hacks))
    StormDsSwitchPreferenceCard(prefs, "video_renderer_debug_tools_enabled", false, stringResource(R.string.video_renderer_debug_tools_enabled), stringResource(R.string.video_renderer_debug_tools_enabled_summary), icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "video_conservative_coverage_enabled", false, stringResource(R.string.conservative_coverage_enabled), stringResource(R.string.conservative_coverage_enabled_summary), icon = Icons.Filled.Tune)
    if (prefs.getBoolean("video_conservative_coverage_enabled", false)) {
        StormDsSeekBarPreferenceCard(prefs, "video_conservative_coverage_px", 150, stringResource(R.string.conservative_coverage_px), 0, 200, icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "video_conservative_coverage_apply_repeat", true, stringResource(R.string.conservative_coverage_apply_repeat), stringResource(R.string.conservative_coverage_apply_repeat_summary), icon = Icons.Filled.Tune)
        StormDsSwitchPreferenceCard(prefs, "video_conservative_coverage_apply_clamp", false, stringResource(R.string.conservative_coverage_apply_clamp), stringResource(R.string.conservative_coverage_apply_clamp_summary), icon = Icons.Filled.Tune)
        StormDsSeekBarPreferenceCard(prefs, "video_conservative_coverage_depth_bias", 0, stringResource(R.string.conservative_coverage_depth_bias), 0, 2000, icon = Icons.Filled.Tune)
    }
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_video_reset_enhancements_title),
        summary = stringResource(R.string.v780_video_reset_enhancements_summary),
        icon = Icons.Filled.RestartAlt,
        onClick = {
            prefs.edit()
                .putString("video_internal_resolution", "2")
                .putString("video_filtering", "quilez")
                .putString("video_vulkan_3d_depth_mode", "off")
                .putBoolean("video_vulkan_ssao", false)
                .putBoolean("video_vulkan_thick_edges", false)
                .putBoolean("video_widescreen_3d", false)
                .apply()
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )

    if (showDualPresets) {
        val presets = me.magnum.melonds.domain.model.DualScreenPreset.entries
        val current = prefs.getString("dual_screen_preset", presets.first().name)
        val selIdx = presets.indexOfFirst { it.name == current }.coerceAtLeast(0)
        StormSimpleChoiceDialog(
            title = stringResource(R.string.dual_screen_presets_settings_title),
            options = presets.map { it.name.replace('_', ' ') },
            selectedIndex = selIdx,
            onSelect = { idx ->
                prefs.edit().putString("dual_screen_preset", presets[idx].name).apply()
                showDualPresets = false
            },
            onDismiss = { showDualPresets = false },
        )
    }
}

@Composable
fun StormSettingsAudioPage(prefs: SharedPreferences) {
    val soundOn = prefs.getBoolean("sound_enabled", true)
    val bassOn = prefs.getBoolean("audio_bass_boost_enabled", false)
    val gateOn = prefs.getBoolean("mic_agc_noise_gate_enabled", true)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_audio_output))
    StormDsSwitchPreferenceCard(prefs, "sound_enabled", true, stringResource(R.string.enable_sound), icon = Icons.Filled.VolumeUp)
    StormDsSwitchPreferenceCard(prefs, "audio_mute_on_fast_forward", true, stringResource(R.string.audio_mute_on_fast_forward_title), stringResource(R.string.audio_mute_on_fast_forward_summary), icon = Icons.Filled.VolumeUp, enabled = soundOn)
    StormDsSeekBarPreferenceCard(
        prefs = prefs,
        key = "volume",
        defaultValue = 256,
        title = stringResource(R.string.volume),
        minValue = 0,
        maxValue = 512,
        formatValue = { "${((it / 256f) * 100f).roundToInt()}%" },
        icon = Icons.Filled.VolumeUp,
        enabled = soundOn,
    )
    StormDsListPreferenceCard(prefs, "audio_interpolation", "none", stringResource(R.string.interpolation), R.array.audio_interpolation_options, R.array.audio_interpolation_values, icon = Icons.Filled.GraphicEq, enabled = soundOn)
    StormDsListPreferenceCard(prefs, "audio_bitrate", "auto", stringResource(R.string.bitrate), R.array.audio_bitrate_options, R.array.audio_bitrate_values, icon = Icons.Filled.GraphicEq, enabled = soundOn)
    StormDsListPreferenceCard(prefs, "audio_latency", "medium", stringResource(R.string.audio_latency), R.array.audio_latency_options, R.array.audio_latency_values, icon = Icons.Filled.Speed, enabled = soundOn)
    StormDsListPreferenceCard(prefs, "audio_stereo_panorama", "0", stringResource(R.string.audio_stereo_panorama_title), R.array.audio_stereo_panorama_options, R.array.audio_stereo_panorama_values, icon = Icons.Filled.GraphicEq, enabled = soundOn)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_dsp_effects))
    StormDsSwitchPreferenceCard(prefs, "audio_soft_limiter_enabled", true, stringResource(R.string.audio_soft_limiter_title), stringResource(R.string.audio_soft_limiter_summary), icon = Icons.Filled.Tune, enabled = soundOn)
    StormDsSwitchPreferenceCard(prefs, "audio_bass_boost_enabled", false, stringResource(R.string.audio_bass_boost_title), stringResource(R.string.audio_bass_boost_summary), icon = Icons.Filled.GraphicEq, enabled = soundOn)
    StormDsSeekBarPreferenceCard(prefs, "audio_bass_boost_strength", 5, stringResource(R.string.audio_bass_boost_strength_title), 1, 10, icon = Icons.Filled.GraphicEq, enabled = soundOn && bassOn)
    StormDsSwitchPreferenceCard(prefs, "audio_spatial_audio_enabled", false, stringResource(R.string.audio_spatial_audio_title), stringResource(R.string.audio_spatial_audio_summary), icon = Icons.Filled.VolumeUp, enabled = soundOn)
    StormDsSwitchPreferenceCard(prefs, "audio_reverb_enabled", false, stringResource(R.string.audio_reverb_title), stringResource(R.string.audio_reverb_summary), icon = Icons.Filled.GraphicEq, enabled = soundOn)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_microphone))
    StormDsListPreferenceCard(prefs, "mic_source", "blow", stringResource(R.string.microphone_source), R.array.mic_source_options, R.array.mic_source_values, icon = Icons.Filled.GraphicEq)
    StormDsSeekBarPreferenceCard(prefs, "mic_gain", 1, stringResource(R.string.device_microphone_gain), 1, 10, summary = stringResource(R.string.device_microphone_gain_summary), icon = Icons.Filled.Tune)
    StormDsSwitchPreferenceCard(prefs, "mic_agc_noise_gate_enabled", true, stringResource(R.string.mic_agc_noise_gate_title), stringResource(R.string.mic_agc_noise_gate_summary), icon = Icons.Filled.Tune)
    StormDsSeekBarPreferenceCard(prefs, "mic_noise_gate_threshold", 25, stringResource(R.string.mic_noise_gate_threshold_title), 0, 100, formatValue = { "$it%" }, icon = Icons.Filled.Tune, enabled = gateOn)
}
