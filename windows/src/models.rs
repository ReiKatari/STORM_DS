use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

fn default_true() -> bool {
    true
}

fn default_false() -> bool {
    false
}

fn default_one_f64() -> f64 {
    1.0
}

fn default_one_f32() -> f32 {
    1.0
}

fn default_theme() -> String {
    "midnight".to_string()
}

fn default_accent() -> String {
    "#8b5cf6".to_string()
}

fn default_font() -> String {
    "Century Gothic".to_string()
}

fn default_language() -> String {
    "auto".to_string()
}

fn default_view_mode() -> String {
    "grid".to_string()
}

fn default_sort_by() -> String {
    "last_played_at".to_string()
}

fn default_sort_dir() -> String {
    "desc".to_string()
}

fn default_video_shader() -> String {
    "sharp_bilinear".to_string()
}

fn default_aspect_mode() -> String {
    crate::spec::SPEC.default_aspect.to_string()
}

fn default_upscale_factor() -> u32 {
    1
}

fn default_audio_latency_ms() -> u32 {
    40
}

fn default_stereo_panorama() -> u8 {
    6
}

fn default_compiler_mode() -> u32 {
    4 // STORM_COMPILER_AUTO
}

fn default_ff_mult() -> f32 {
    2.0
}

fn default_rewind_buffer_mb() -> u32 {
    32
}

fn default_dual_screen_layout() -> String {
    "vertical".to_string()
}

fn default_overlay_opacity() -> f32 {
    0.72
}

fn default_overlay_scale() -> f32 {
    1.0
}

fn default_dpad_style() -> String {
    "cross".to_string()
}

fn default_neural_mode() -> String {
    "off".to_string()
}

fn default_neural_sharpness() -> f32 {
    0.6
}

fn default_neural_denoise() -> f32 {
    0.25
}

fn default_neural_detail() -> f32 {
    0.5
}

fn default_depth3d_mode() -> String {
    "off".to_string()
}

fn default_depth3d_strength() -> f32 {
    0.5
}

fn default_depth3d_antighost() -> f32 {
    0.35
}

fn default_screenshot_format() -> String {
    "png".to_string()
}

fn default_screenshot_quality() -> u8 {
    92
}

fn default_screenshot_mode() -> String {
    "processed".to_string()
}

fn default_media_template() -> String {
    "{game}_{date}_{time}".to_string()
}

fn default_video_format() -> String {
    "webm_vp9".to_string()
}

fn default_video_fps() -> u32 {
    60
}

fn default_video_bitrate_mbps() -> u32 {
    12
}

fn default_video_resolution() -> String {
    "native".to_string()
}

fn default_region() -> String {
    "auto".to_string()
}

fn default_sample_rate() -> String {
    "48000".to_string()
}

fn default_netplay_nick() -> String {
    "STORM Player".to_string()
}

fn default_netplay_port() -> u16 {
    55435
}

fn default_netplay_rollback() -> u32 {
    2
}

fn default_turbo_hz() -> u32 {
    15
}

fn default_win_w() -> Option<u32> {
    Some(1360)
}

fn default_win_h() -> Option<u32> {
    Some(840)
}

fn default_sidebar_width() -> u32 {
    268
}

fn default_modal_w() -> Option<u32> {
    Some(880)
}

fn default_modal_h() -> Option<u32> {
    Some(620)
}

fn default_brightness() -> f32 {
    1.0
}

fn default_contrast() -> f32 {
    1.0
}

fn default_saturation() -> f32 {
    1.0
}

fn default_scanlines() -> f32 {
    0.28
}

pub fn default_hotkey_map() -> BTreeMap<String, String> {
    let mut m = BTreeMap::new();
    let pairs: &[(&str, &str)] = &[
        // Emulation (9)
        ("pause", "Escape"),
        ("reset", "Ctrl+R"),
        ("hard_reset", "Ctrl+Shift+R"),
        ("stop_game", "Ctrl+Q"),
        ("frame_advance", "Period"),
        ("fast_forward_hold", "Tab"),
        ("fast_forward_toggle", "Shift+Tab"),
        ("cycle_speed", "Ctrl+Tab"),
        ("slow_motion", "Backquote"),
        ("rewind", "Backspace"),
        // Saves (11)
        ("quick_save", "F5"),
        ("quick_load", "F8"),
        ("undo_load_state", "Ctrl+Z"),
        ("slot_prev", "F6"),
        ("slot_next", "F7"),
        ("slot_1", "Digit1"),
        ("slot_2", "Digit2"),
        ("slot_3", "Digit3"),
        ("slot_4", "Digit4"),
        ("slot_5", "Digit5"),
        ("open_saves_manager", "Ctrl+S"),
        // Media & Tools (7)
        ("screenshot", "F12"),
        ("screenshot_raw", "Shift+F12"),
        ("record_video_toggle", "F9"),
        ("open_notes", "F3"),
        ("open_cheats", "F4"),
        ("open_walkthrough", "F1"),
        ("open_ra", "Ctrl+A"),
        ("open_netplay", "Ctrl+N"),
        // Display, Audio & Hardware (16)
        ("fullscreen", "F11"),
        ("mute", "KeyM"),
        ("volume_up", "Equal"),
        ("volume_down", "Minus"),
        ("shader_next", "PageDown"),
        ("shader_prev", "PageUp"),
        ("bezel_toggle", "Ctrl+B"),
        ("skin3d_toggle", "Ctrl+Shift+S"),
        ("depth3d_toggle", "Ctrl+D"),
        ("neural_toggle", "Ctrl+U"),
        ("overlay_toggle", "Ctrl+O"),
        ("dual_layout_cycle", "F2"),
        ("dual_screen_swap", "Shift+F2"),
        ("vmu_toggle", "F10"),
        ("disc_swap_next", "Ctrl+Shift+D"),
        ("fds_flip_side", "Ctrl+F"),
        ("mic_hold", "KeyV"),
        ("lid_toggle", "KeyL"),
        ("turbo_toggle", "KeyT"),
    ];
    for (k, v) in pairs {
        m.insert((*k).to_string(), (*v).to_string());
    }
    m
}

pub fn merge_default_hotkeys(map: &mut BTreeMap<String, String>) {
    for (k, v) in default_hotkey_map() {
        map.entry(k).or_insert(v);
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct TvCalibration {
    #[serde(default = "default_brightness")]
    pub brightness: f32,
    #[serde(default = "default_contrast")]
    pub contrast: f32,
    #[serde(default = "default_saturation")]
    pub saturation: f32,
    pub hue: f32,
    #[serde(default = "default_scanlines")]
    pub scanlines: f32,
    pub curvature: f32,
    pub mask_strength: f32,
    pub bloom: f32,
}

impl Default for TvCalibration {
    fn default() -> Self {
        Self {
            brightness: 1.0,
            contrast: 1.0,
            saturation: 1.0,
            hue: 0.0,
            scanlines: 0.28,
            curvature: 0.0,
            mask_strength: 0.0,
            bloom: 0.0,
        }
    }
}

pub fn parse_compiler_mode_json(v: &serde_json::Value) -> Option<u32> {
    if let Some(n) = v.as_u64() {
        return Some((n as u32).min(5));
    }
    if let Some(s) = v.as_str() {
        let low = s.trim().to_ascii_lowercase();
        return match low.as_str() {
            "interpreter" | "compat" | "compatibility" | "off" | "0" => Some(0),
            "balanced" | "1" => Some(1),
            "performance" | "2" => Some(2),
            "jit" | "ultra" | "maximum" | "storm_compiler" | "3" => Some(3),
            "auto" | "accuracy" | "4" => Some(4),
            _ => low.parse::<u32>().ok().map(|n| n.min(5)),
        };
    }
    None
}

pub fn parse_stereo_panorama_json(v: &serde_json::Value) -> Option<u8> {
    if let Some(n) = v.as_u64() {
        return Some((n as u8).min(12));
    }
    if let Some(f) = v.as_f64() {
        if f <= 1.0 && f >= -1.0 {
            return Some(((f.clamp(-1.0, 1.0) + 1.0) * 6.0).round().clamp(0.0, 12.0) as u8);
        }
        return Some(f.round().clamp(0.0, 12.0) as u8);
    }
    if let Some(s) = v.as_str() {
        if let Ok(n) = s.trim().parse::<u64>() {
            return Some((n as u8).min(12));
        }
        if let Ok(f) = s.trim().parse::<f64>() {
            if f <= 1.0 && f >= -1.0 {
                return Some(((f.clamp(-1.0, 1.0) + 1.0) * 6.0).round().clamp(0.0, 12.0) as u8);
            }
            return Some(f.round().clamp(0.0, 12.0) as u8);
        }
    }
    None
}

fn de_compiler_mode<'de, D>(d: D) -> Result<u32, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let v = serde_json::Value::deserialize(d)?;
    Ok(parse_compiler_mode_json(&v).unwrap_or_else(default_compiler_mode))
}

fn de_opt_compiler_mode<'de, D>(d: D) -> Result<Option<u32>, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let v = Option::<serde_json::Value>::deserialize(d)?;
    Ok(v.and_then(|val| parse_compiler_mode_json(&val)))
}

fn de_stereo_panorama<'de, D>(d: D) -> Result<u8, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let v = serde_json::Value::deserialize(d)?;
    Ok(parse_stereo_panorama_json(&v).unwrap_or_else(default_stereo_panorama))
}

fn de_opt_stereo_panorama<'de, D>(d: D) -> Result<Option<u8>, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let v = Option::<serde_json::Value>::deserialize(d)?;
    Ok(v.and_then(|val| parse_stereo_panorama_json(&val)))
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct PerGameOverride {
    pub video_shader: Option<String>,
    pub aspect_mode: Option<String>,
    pub upscale_factor: Option<u32>,
    pub region: Option<String>,
    pub bezel_enabled: Option<bool>,
    pub bezel_id: Option<String>,
    pub skin3d_enabled: Option<bool>,
    pub skin3d_id: Option<String>,
    pub neural_mode: Option<String>,
    pub depth3d_mode: Option<String>,
    #[serde(default, deserialize_with = "de_opt_compiler_mode")]
    pub compiler_mode: Option<u32>,
    pub audio_latency_ms: Option<u32>,
    #[serde(default, deserialize_with = "de_opt_stereo_panorama")]
    pub audio_stereo_panorama: Option<u8>,
    pub dual_screen_layout: Option<String>,
    pub core_options: BTreeMap<String, String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct AppSettings {
    #[serde(default = "default_theme")]
    pub theme: String,
    #[serde(default = "default_accent")]
    pub accent: String,
    #[serde(default = "default_font")]
    pub font: String,
    #[serde(default = "default_language", alias = "lang")]
    pub language: String,
    #[serde(default = "default_one_f64")]
    pub ui_scale: f64,
    pub compact_mode: bool,
    pub sidebar_collapsed: bool,
    #[serde(default = "default_sidebar_width")]
    pub sidebar_width: u32,
    #[serde(default = "default_true", alias = "ecosystem_profile_sync")]
    pub ecosystem_sync: bool,
    #[serde(default = "default_false")]
    pub single_screen_mode: bool,
    // Item 14: Closing the emulator closes it completely (never traps to tray by default).
    #[serde(default = "default_false")]
    pub close_to_tray: bool,
    #[serde(default)]
    pub close_to_tray_e333_migrated: bool,
    #[serde(default)]
    pub font_default_v2_migrated: bool,
    #[serde(default = "default_region")]
    pub region: String,
    pub window_x: Option<i32>,
    pub window_y: Option<i32>,
    #[serde(default = "default_win_w")]
    pub window_w: Option<u32>,
    #[serde(default = "default_win_h")]
    pub window_h: Option<u32>,
    pub window_maximized: bool,
    #[serde(default = "default_modal_w")]
    pub settings_modal_w: Option<u32>,
    #[serde(default = "default_modal_h")]
    pub settings_modal_h: Option<u32>,
    pub rom_dirs: Vec<String>,
    pub roms_dir: String,
    pub saves_dir: String,
    pub states_dir: String,
    pub cheats_dir: String,
    pub bios_path: String,
    #[serde(default = "default_view_mode")]
    pub view_mode: String,
    #[serde(default = "default_sort_by")]
    pub sort_by: String,
    #[serde(default = "default_sort_dir")]
    pub sort_dir: String,
    #[serde(default = "default_video_shader")]
    pub video_shader: String,
    #[serde(default = "default_aspect_mode")]
    pub aspect_mode: String,
    pub integer_scale: bool,
    #[serde(default = "default_upscale_factor")]
    pub upscale_factor: u32,
    pub bezel_enabled: bool,
    pub bezel_id: String,
    pub skin3d_enabled: bool,
    pub skin3d_id: String,
    pub tv_calibration_background: bool,
    pub tv_calibration: TvCalibration,
    // Neural SR & 3D Depth (Item 15)
    #[serde(default = "default_neural_mode")]
    pub neural_mode: String,
    #[serde(default = "default_neural_sharpness")]
    pub neural_sharpness: f32,
    #[serde(default = "default_neural_denoise")]
    pub neural_denoise: f32,
    #[serde(default = "default_neural_detail")]
    pub neural_detail: f32,
    #[serde(default = "default_depth3d_mode")]
    pub depth3d_mode: String,
    #[serde(default = "default_depth3d_strength")]
    pub depth3d_strength: f32,
    pub depth3d_convergence: f32,
    #[serde(default = "default_depth3d_antighost")]
    pub depth3d_antighost: f32,
    pub depth3d_swap_eyes: bool,
    // Audio
    #[serde(default = "default_one_f32")]
    pub audio_volume: f32,
    pub audio_muted: bool,
    #[serde(default = "default_sample_rate")]
    pub sample_rate: String,
    #[serde(default = "default_audio_latency_ms")]
    pub audio_latency_ms: u32,
    #[serde(default = "default_stereo_panorama", deserialize_with = "de_stereo_panorama")]
    pub audio_stereo_panorama: u8,
    // Emulation
    #[serde(default = "default_compiler_mode", deserialize_with = "de_compiler_mode")]
    pub compiler_mode: u32,
    #[serde(default = "default_ff_mult")]
    pub fast_forward_mult: f32,
    #[serde(default = "default_true")]
    pub rewind_enabled: bool,
    #[serde(default = "default_rewind_buffer_mb")]
    pub rewind_buffer_mb: u32,
    pub run_ahead: u32,
    #[serde(default = "default_true")]
    pub auto_save_sram: bool,
    #[serde(default = "default_dual_screen_layout")]
    pub dual_screen_layout: String,
    pub vmu_visible: bool,
    pub vmu_x: i32,
    pub vmu_y: i32,
    // Overlay (Item 12)
    pub overlay_visible: bool,
    #[serde(default = "default_overlay_opacity")]
    pub overlay_opacity: f32,
    #[serde(default = "default_overlay_scale")]
    pub overlay_scale: f32,
    #[serde(default = "default_dpad_style")]
    pub dpad_style: String,
    #[serde(default = "default_true")]
    pub overlay_animations: bool,
    #[serde(default = "default_true")]
    pub rumble: bool,
    #[serde(default = "default_turbo_hz")]
    pub turbo_hz: u32,
    // Screenshots (Item 7, 8)
    pub screenshots_dir: String,
    #[serde(default = "default_screenshot_format")]
    pub screenshot_format: String,
    #[serde(default = "default_screenshot_quality")]
    pub screenshot_quality: u8,
    #[serde(default = "default_screenshot_mode")]
    pub screenshot_mode: String,
    #[serde(default = "default_true")]
    pub screenshot_auto_game_folder: bool,
    pub screenshot_include_osd: bool,
    #[serde(default = "default_media_template")]
    pub screenshot_template: String,
    // Video recording (Item 8)
    pub videos_dir: String,
    #[serde(default = "default_video_format")]
    pub video_format: String,
    #[serde(default = "default_video_fps")]
    pub video_fps: u32,
    #[serde(default = "default_video_bitrate_mbps")]
    pub video_bitrate_mbps: u32,
    #[serde(default = "default_video_resolution")]
    pub video_resolution: String,
    #[serde(default = "default_true")]
    pub video_record_audio: bool,
    #[serde(default = "default_true")]
    pub video_record_processed: bool,
    #[serde(default = "default_true")]
    pub video_auto_game_folder: bool,
    #[serde(default = "default_media_template")]
    pub video_template: String,
    // Hotkeys (Item 13)
    #[serde(default = "default_hotkey_map")]
    pub hotkey_map: BTreeMap<String, String>,
    // RetroAchievements (Item 4)
    pub ra_username: String,
    pub ra_hardcore: bool,
    #[serde(default = "default_true")]
    pub ra_presence: bool,
    #[serde(default = "default_true")]
    pub ra_notify: bool,
    // Netplay (Item 4)
    #[serde(default = "default_netplay_nick")]
    pub netplay_nick: String,
    #[serde(default = "default_netplay_port")]
    pub netplay_port: u16,
    #[serde(default = "default_netplay_rollback")]
    pub netplay_rollback: u32,
    pub netplay_relay: String,
    #[serde(default = "default_true")]
    pub netplay_upnp: bool,
    // Updates
    #[serde(default = "default_true")]
    pub auto_check_updates: bool,
    #[serde(default = "default_true")]
    pub auto_fetch_metadata: bool,
    pub per_game: BTreeMap<String, PerGameOverride>,
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            theme: default_theme(),
            accent: default_accent(),
            font: default_font(),
            language: default_language(),
            ui_scale: 1.0,
            compact_mode: false,
            sidebar_collapsed: false,
            sidebar_width: default_sidebar_width(),
            ecosystem_sync: true,
            single_screen_mode: false,
            close_to_tray: false,
            close_to_tray_e333_migrated: true,
            font_default_v2_migrated: true,
            region: default_region(),
            window_x: None,
            window_y: None,
            window_w: Some(1360),
            window_h: Some(840),
            window_maximized: false,
            settings_modal_w: Some(880),
            settings_modal_h: Some(620),
            rom_dirs: Vec::new(),
            roms_dir: String::new(),
            saves_dir: String::new(),
            states_dir: String::new(),
            cheats_dir: String::new(),
            bios_path: String::new(),
            view_mode: default_view_mode(),
            sort_by: default_sort_by(),
            sort_dir: default_sort_dir(),
            video_shader: default_video_shader(),
            aspect_mode: default_aspect_mode(),
            integer_scale: false,
            upscale_factor: 1,
            bezel_enabled: false,
            bezel_id: "none".to_string(),
            skin3d_enabled: false,
            skin3d_id: "none".to_string(),
            tv_calibration_background: false,
            tv_calibration: TvCalibration::default(),
            neural_mode: default_neural_mode(),
            neural_sharpness: default_neural_sharpness(),
            neural_denoise: default_neural_denoise(),
            neural_detail: default_neural_detail(),
            depth3d_mode: default_depth3d_mode(),
            depth3d_strength: default_depth3d_strength(),
            depth3d_convergence: 0.0,
            depth3d_antighost: default_depth3d_antighost(),
            depth3d_swap_eyes: false,
            audio_volume: 0.85,
            audio_muted: false,
            sample_rate: default_sample_rate(),
            audio_latency_ms: 40,
            audio_stereo_panorama: 6,
            compiler_mode: 4,
            fast_forward_mult: 2.0,
            rewind_enabled: true,
            rewind_buffer_mb: 32,
            run_ahead: 0,
            auto_save_sram: true,
            dual_screen_layout: default_dual_screen_layout(),
            vmu_visible: crate::spec::SPEC.has_vmu,
            vmu_x: 24,
            vmu_y: 24,
            overlay_visible: false,
            overlay_opacity: 0.72,
            overlay_scale: 1.0,
            dpad_style: default_dpad_style(),
            overlay_animations: true,
            rumble: true,
            turbo_hz: 15,
            screenshots_dir: String::new(),
            screenshot_format: default_screenshot_format(),
            screenshot_quality: 92,
            screenshot_mode: default_screenshot_mode(),
            screenshot_auto_game_folder: true,
            screenshot_include_osd: false,
            screenshot_template: default_media_template(),
            videos_dir: String::new(),
            video_format: default_video_format(),
            video_fps: 60,
            video_bitrate_mbps: 12,
            video_resolution: default_video_resolution(),
            video_record_audio: true,
            video_record_processed: true,
            video_auto_game_folder: true,
            video_template: default_media_template(),
            hotkey_map: default_hotkey_map(),
            ra_username: String::new(),
            ra_hardcore: false,
            ra_presence: true,
            ra_notify: true,
            netplay_nick: default_netplay_nick(),
            netplay_port: 55435,
            netplay_rollback: 2,
            netplay_relay: "https://stormgamesworld.ru/api/emulator/netplay".to_string(),
            netplay_upnp: true,
            auto_check_updates: true,
            auto_fetch_metadata: true,
            per_game: BTreeMap::new(),
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RomRecord {
    pub id: String,
    pub path: String,
    pub file_name: String,
    pub title: String,
    pub platform: String,
    pub ext: String,
    pub size_bytes: u64,
    pub crc32: String,
    pub md5: String,
    pub region: String,
    pub edition: String,
    pub version: String,
    pub year: String,
    pub developer: String,
    pub publisher: String,
    pub genre: String,
    pub description: String,
    pub franchise: String,
    pub players: String,
    pub serial_id: String,
    pub code_name: String,
    pub snap_url: Option<String>,
    pub sgw_id: Option<String>,
    pub ra_game_id: u32,
    pub metadata_fetched: bool,
    pub is_mod: bool,
    pub is_translated: bool,
    pub favorite: bool,
    pub play_count: u32,
    pub playtime_secs: u64,
    pub added_at: String,
    pub last_played_at: Option<String>,
    pub cover_url: Option<String>,
    pub companion_files: Vec<String>,
    pub archive_note: Option<String>,
    pub missing: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct SgwGame {
    pub id: String,
    pub release_id: Option<String>,
    pub title: String,
    pub original_title: String,
    pub platform_id: String,
    pub platform_name: String,
    pub year: Option<String>,
    pub release_date: String,
    pub developer: String,
    pub publisher: String,
    pub franchise: String,
    pub players_count: String,
    pub genre: String,
    pub genres: Vec<String>,
    pub regions: Vec<String>,
    pub editions: Vec<String>,
    pub text_langs: Vec<String>,
    pub voice_langs: Vec<String>,
    pub version: String,
    pub code_name: String,
    pub serial_id: String,
    pub description: String,
    pub cover_url: String,
    pub download_url: String,
    pub size_bytes: u64,
    pub file_name: String,
    pub file_exists: bool,
    pub has_ra: bool,
    pub ra_url: String,
    pub downloads: u64,
    pub is_translated: bool,
    pub translation_author: String,
    pub translation_version: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RaAchievement {
    pub id: u32,
    pub title: String,
    pub description: String,
    pub points: u32,
    pub badge_name: String,
    pub badge_url: String,
    pub flags: u32,
    pub ach_type: String,
    pub is_unofficial: bool,
    pub unlocked: bool,
    pub unlocked_hardcore: bool,
    pub unlocked_at: Option<String>,
    pub mem_addr: String,
    pub progress_val: u32,
    pub progress_target: u32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RaLeaderboardEntry {
    pub rank: u32,
    pub user: String,
    pub score_formatted: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RaLeaderboard {
    pub id: u32,
    pub title: String,
    pub description: String,
    pub mem: String,
    pub format: String,
    pub lower_is_better: bool,
    pub hidden: bool,
    pub entries: Vec<RaLeaderboardEntry>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RaPendingItem {
    pub kind: String,
    pub id: u32,
    pub hardcore: bool,
    pub score: i32,
    pub game_hash: String,
    pub timestamp_ms: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct GameCollection {
    pub id: String,
    pub name: String,
    pub description: String,
    pub icon_id: String,
    pub color: String,
    pub game_ids: Vec<String>,
    pub created_at: String,
    pub sort_order: u32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct NoteEntry {
    pub id: String,
    pub game_id: Option<String>,
    pub game_title: String,
    pub title: String,
    pub content: String,
    pub color: String,
    pub pinned: bool,
    pub tags: Vec<String>,
    pub attachment: Option<String>,
    pub created_at: String,
    pub updated_at: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct SaveSlotMeta {
    pub id: String,
    pub game_id: String,
    pub game_title: String,
    pub kind: String, // "quick" | "manual" | "auto" | "sram" | "undo"
    pub slot: Option<u32>,
    pub label: String,
    pub file_name: String,
    pub thumb_file: Option<String>,
    pub size_bytes: u64,
    pub playtime_secs: u64,
    pub created_at: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct MediaItemMeta {
    pub rel_path: String,
    pub tags: Vec<String>,
    pub note: String,
    pub favorite: bool,
    pub game_id: String,
    pub game_title: String,
    pub width: u32,
    pub height: u32,
    pub duration_secs: f32,
    pub captured_at: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct CheatEntry {
    pub id: String,
    pub name: String,
    pub code: String,
    pub enabled: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct TelemetrySnapshot {
    pub running: bool,
    pub paused: bool,
    pub core_loaded: bool,
    pub core_name: String,
    pub core_abi: String,
    pub active_platform: String,
    pub screen_count: u8,
    pub game_title: String,
    pub game_id: String,
    pub fps: f32,
    pub frame_time_ms: f32,
    pub frame_seq: u64,
    pub width: u32,
    pub height: u32,
    pub aspect: f32,
    pub rewind_frames: u32,
    pub fast_forward: f32,
    pub speed_multiplier: f32,
    pub speed_label: String,
    pub audio_underruns: u64,
    pub audio_fill_ratio: f32,
    pub xinput_connected: u8,
    pub rumble_strength: f32,
    pub ra_hardcore: bool,
    pub ra_game_id: u32,
    pub disc_index: u32,
    pub disc_count: u32,
    pub last_error: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UpdateInfo {
    pub current_version: String,
    pub latest_version: String,
    pub has_update: bool,
    pub title: String,
    pub notes: String,
    pub download_url: String,
    pub source: String,
    pub asset_name: String,
    pub checked_at: String,
    #[serde(default)]
    pub published_at: String,
    #[serde(default)]
    pub asset_size: u64,
    #[serde(default)]
    pub release_url: String,
    #[serde(default)]
    pub sgw_download_url: String,
    #[serde(default)]
    pub sgw_asset_name: String,
    #[serde(default)]
    pub sgw_asset_size: u64,
    #[serde(default)]
    pub sgw_release_url: String,
    #[serde(default)]
    pub github_download_url: String,
    #[serde(default)]
    pub github_asset_name: String,
    #[serde(default)]
    pub github_asset_size: u64,
    #[serde(default)]
    pub github_release_url: String,
    #[serde(default)]
    pub error: String,
}

#[derive(Debug, Clone)]
pub struct TrayThemeColors {
    pub bg: u32,
    pub hover_bg: u32,
    pub border: u32,
    pub separator: u32,
    pub text: u32,
    pub text_hover: u32,
}

#[derive(Debug)]
#[allow(dead_code)]
pub enum UserEvent {
    UiReady,
    ShowWindow,
    HideToTray,
    MinimizeWindow,
    ToggleMaximizeWindow,
    SetFullscreen(bool),
    ToggleCompact,
    DragWindow,
    #[cfg(target_os = "windows")]
    DragResizeWindow(tao::window::ResizeDirection),
    UpdateTheme {
        theme: String,
        accent: String,
        language: String,
    },
    UpdateTooltip(String),
    TriggerOpenRomFromTray,
    TriggerUpdateCheckFromTray,
    UpdateCheckDone(UpdateInfo),
    UpdateDownloadProgress {
        downloaded: u64,
        total: u64,
        percent: u8,
        status: String,
    },
    TaskbarProgress {
        done: u64,
        total: u64,
    },
    OpenFileFromExternal(String),
    DropFilesFromNative(Vec<std::path::PathBuf>),
    LaunchInstaller(std::path::PathBuf),
    EvalJs(String),
    Toast {
        kind: String,
        text: String,
    },
    ExitApp,
}

fn parse_hex_rgb(hex: &str) -> (u8, u8, u8) {
    let s = hex.trim().trim_start_matches('#');
    if s.is_ascii() && s.len() >= 6 {
        let r = u8::from_str_radix(&s[0..2], 16).unwrap_or(139);
        let g = u8::from_str_radix(&s[2..4], 16).unwrap_or(92);
        let b = u8::from_str_radix(&s[4..6], 16).unwrap_or(246);
        return (r, g, b);
    }
    (139, 92, 246)
}

fn rgb_to_colorref(r: u8, g: u8, b: u8) -> u32 {
    (r as u32) | ((g as u32) << 8) | ((b as u32) << 16)
}

pub fn theme_bg_rgba(theme: &str) -> (u8, u8, u8, u8) {
    match theme {
        "night" => (15, 19, 29, 255),
        "dark" => (20, 20, 22, 255),
        "day" => (245, 247, 251, 255),
        "fantasy" => (27, 18, 36, 255),
        "cyberpunk" => (14, 10, 26, 255),
        "warhammer" => (21, 20, 20, 255),
        "elemental" => (13, 24, 28, 255),
        "storm" => (15, 22, 41, 255),
        _ => (20, 16, 38, 255),
    }
}

pub fn theme_tray_colors(theme: &str, accent_hex: &str) -> TrayThemeColors {
    let (ar, ag, ab) = parse_hex_rgb(accent_hex);
    let accent = rgb_to_colorref(ar, ag, ab);
    match theme {
        "day" => TrayThemeColors {
            bg: rgb_to_colorref(255, 255, 255),
            hover_bg: rgb_to_colorref(230, 235, 245),
            border: accent,
            separator: rgb_to_colorref(203, 213, 225),
            text: rgb_to_colorref(26, 30, 43),
            text_hover: rgb_to_colorref(15, 23, 42),
        },
        "night" => TrayThemeColors {
            bg: rgb_to_colorref(15, 19, 29),
            hover_bg: rgb_to_colorref(37, 48, 74),
            border: accent,
            separator: rgb_to_colorref(42, 54, 82),
            text: rgb_to_colorref(238, 242, 250),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
        "dark" => TrayThemeColors {
            bg: rgb_to_colorref(24, 24, 28),
            hover_bg: rgb_to_colorref(45, 45, 52),
            border: accent,
            separator: rgb_to_colorref(58, 58, 66),
            text: rgb_to_colorref(244, 244, 246),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
        "fantasy" => TrayThemeColors {
            bg: rgb_to_colorref(27, 18, 36),
            hover_bg: rgb_to_colorref(61, 40, 83),
            border: accent,
            separator: rgb_to_colorref(72, 48, 96),
            text: rgb_to_colorref(253, 244, 255),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
        "cyberpunk" => TrayThemeColors {
            bg: rgb_to_colorref(14, 10, 26),
            hover_bg: rgb_to_colorref(42, 24, 71),
            border: accent,
            separator: rgb_to_colorref(62, 34, 102),
            text: rgb_to_colorref(248, 250, 252),
            text_hover: rgb_to_colorref(252, 238, 9),
        },
        "warhammer" => TrayThemeColors {
            bg: rgb_to_colorref(21, 20, 20),
            hover_bg: rgb_to_colorref(54, 47, 44),
            border: accent,
            separator: rgb_to_colorref(72, 62, 56),
            text: rgb_to_colorref(243, 234, 219),
            text_hover: rgb_to_colorref(254, 240, 138),
        },
        "elemental" => TrayThemeColors {
            bg: rgb_to_colorref(13, 24, 28),
            hover_bg: rgb_to_colorref(29, 57, 68),
            border: accent,
            separator: rgb_to_colorref(38, 72, 86),
            text: rgb_to_colorref(239, 250, 253),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
        "storm" => TrayThemeColors {
            bg: rgb_to_colorref(15, 22, 41),
            hover_bg: rgb_to_colorref(34, 51, 94),
            border: accent,
            separator: rgb_to_colorref(48, 72, 128),
            text: rgb_to_colorref(241, 245, 255),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
        _ => TrayThemeColors {
            bg: rgb_to_colorref(20, 16, 38),
            hover_bg: rgb_to_colorref(46, 38, 82),
            border: accent,
            separator: rgb_to_colorref(50, 45, 80),
            text: rgb_to_colorref(240, 240, 245),
            text_hover: rgb_to_colorref(255, 255, 255),
        },
    }
}
