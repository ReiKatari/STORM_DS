use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

fn default_true() -> bool {
    true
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
    "inter".to_string()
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
    "stacked".to_string()
}

fn default_overlay_opacity() -> f32 {
    0.72
}

fn default_dpad_style() -> String {
    "cross".to_string()
}

fn default_win_w() -> Option<u32> {
    Some(1360)
}

fn default_win_h() -> Option<u32> {
    Some(840)
}

fn default_modal_w() -> Option<u32> {
    Some(780)
}

fn default_modal_h() -> Option<u32> {
    Some(560)
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct TvCalibration {
    pub brightness: f32,
    pub contrast: f32,
    pub saturation: f32,
    pub hue: f32,
    pub scanlines: f32,
    pub curvature: f32,
    pub mask_strength: f32,
    pub bloom: f32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct PerGameOverride {
    pub video_shader: Option<String>,
    pub aspect_mode: Option<String>,
    pub upscale_factor: Option<u32>,
    pub bezel_enabled: Option<bool>,
    pub bezel_id: Option<String>,
    pub skin3d_enabled: Option<bool>,
    pub skin3d_id: Option<String>,
    pub compiler_mode: Option<u32>,
    pub audio_latency_ms: Option<u32>,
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
    pub language: String,
    #[serde(default = "default_one_f64")]
    pub ui_scale: f64,
    pub compact_mode: bool,
    pub sidebar_collapsed: bool,
    #[serde(default = "default_true")]
    pub close_to_tray: bool,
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
    #[serde(default = "default_upscale_factor")]
    pub upscale_factor: u32,
    pub bezel_enabled: bool,
    pub bezel_id: String,
    pub skin3d_enabled: bool,
    pub skin3d_id: String,
    pub tv_calibration: TvCalibration,
    #[serde(default = "default_one_f32")]
    pub audio_volume: f32,
    pub audio_muted: bool,
    #[serde(default = "default_audio_latency_ms")]
    pub audio_latency_ms: u32,
    #[serde(default = "default_stereo_panorama")]
    pub audio_stereo_panorama: u8,
    #[serde(default = "default_compiler_mode")]
    pub compiler_mode: u32,
    #[serde(default = "default_ff_mult")]
    pub fast_forward_mult: f32,
    pub rewind_enabled: bool,
    #[serde(default = "default_rewind_buffer_mb")]
    pub rewind_buffer_mb: u32,
    #[serde(default = "default_dual_screen_layout")]
    pub dual_screen_layout: String,
    pub vmu_visible: bool,
    pub vmu_x: i32,
    pub vmu_y: i32,
    pub overlay_visible: bool,
    #[serde(default = "default_overlay_opacity")]
    pub overlay_opacity: f32,
    #[serde(default = "default_dpad_style")]
    pub dpad_style: String,
    pub hotkey_map: BTreeMap<String, String>,
    pub ra_username: String,
    pub ra_hardcore: bool,
    #[serde(default = "default_true")]
    pub auto_check_updates: bool,
    pub per_game: BTreeMap<String, PerGameOverride>,
}

impl Default for AppSettings {
    fn default() -> Self {
        let mut hotkey_map = BTreeMap::new();
        hotkey_map.insert("pause".to_string(), "P".to_string());
        hotkey_map.insert("reset".to_string(), "Ctrl+R".to_string());
        hotkey_map.insert("save_state".to_string(), "F5".to_string());
        hotkey_map.insert("load_state".to_string(), "F8".to_string());
        hotkey_map.insert("fast_forward".to_string(), "Space".to_string());
        hotkey_map.insert("rewind".to_string(), "Backspace".to_string());
        hotkey_map.insert("fullscreen".to_string(), "F11".to_string());
        hotkey_map.insert("mute".to_string(), "M".to_string());
        hotkey_map.insert("screenshot".to_string(), "F12".to_string());

        Self {
            theme: default_theme(),
            accent: default_accent(),
            font: default_font(),
            language: crate::storage::detect_os_language(),
            ui_scale: 1.0,
            compact_mode: false,
            sidebar_collapsed: false,
            close_to_tray: true,
            window_x: None,
            window_y: None,
            window_w: Some(1360),
            window_h: Some(840),
            window_maximized: false,
            settings_modal_w: Some(780),
            settings_modal_h: Some(560),
            rom_dirs: Vec::new(),
            view_mode: default_view_mode(),
            sort_by: default_sort_by(),
            sort_dir: default_sort_dir(),
            video_shader: default_video_shader(),
            aspect_mode: default_aspect_mode(),
            upscale_factor: 1,
            bezel_enabled: false,
            bezel_id: String::new(),
            skin3d_enabled: false,
            skin3d_id: String::new(),
            tv_calibration: TvCalibration {
                brightness: 1.0,
                contrast: 1.0,
                saturation: 1.0,
                hue: 0.0,
                scanlines: 0.0,
                curvature: 0.0,
                mask_strength: 0.0,
                bloom: 0.0,
            },
            audio_volume: 1.0,
            audio_muted: false,
            audio_latency_ms: 40,
            audio_stereo_panorama: 6,
            compiler_mode: 4,
            fast_forward_mult: 2.0,
            rewind_enabled: true,
            rewind_buffer_mb: 32,
            dual_screen_layout: default_dual_screen_layout(),
            vmu_visible: crate::spec::SPEC.has_vmu,
            vmu_x: 24,
            vmu_y: 24,
            overlay_visible: false,
            overlay_opacity: 0.72,
            dpad_style: default_dpad_style(),
            hotkey_map,
            ra_username: String::new(),
            ra_hardcore: false,
            auto_check_updates: true,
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
    pub developer: String,
    pub genre: String,
    pub description: String,
    pub cover_url: String,
    pub download_url: String,
    pub size_bytes: u64,
    pub file_name: String,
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
    pub unlocked: bool,
    pub unlocked_hardcore: bool,
    pub unlocked_at: Option<String>,
    pub mem_addr: String,
    pub progress_val: u32,
    pub progress_target: u32,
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
