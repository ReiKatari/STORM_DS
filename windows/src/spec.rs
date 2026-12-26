// Generated per emulator by the STORM Rust migration generator.
// Do not put secrets or personal tokens in this file.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[allow(dead_code)]
pub enum AbiKind {
    Standard,
    Saturn,
    Spectrum,
    Windos,
    StormDs,
    Libretro3ds,
}

#[derive(Debug, Clone, Copy)]
#[allow(dead_code)]
pub struct EmulatorSpec {
    pub abi_kind: AbiKind,
    pub app_name: &'static str,
    pub slug: &'static str,
    pub gh_repo: &'static str,
    pub sgw_slug: &'static str,
    pub dll_name: &'static str,
    pub companion_dlls: &'static [&'static str],
    pub symbol_prefix: &'static str,
    pub platforms: &'static [&'static str],
    pub sgw_platform_ids: &'static [u32],
    pub libretro_systems: &'static [&'static str],
    pub rom_extensions: &'static [&'static str],
    pub has_dual_screen: bool,
    pub has_touch: bool,
    pub has_lightgun: bool,
    pub has_mic: bool,
    pub has_nfc: bool,
    pub has_disc_swap: bool,
    pub has_rumble: bool,
    pub has_vmu: bool,
    pub has_keyboard: bool,
    pub has_12key: bool,
    pub has_turbo: bool,
    pub has_lid_close: bool,
    pub default_aspect: &'static str,
    pub buttons_spec_json: &'static str,
}

pub const APP_NAME: &str = "STORM DS";
pub const SLUG: &str = "DS";
pub const GH_REPO: &str = "STORM_DS";
pub const SGW_SLUG: &str = "STORM_DS";

pub const SPEC: EmulatorSpec = EmulatorSpec {
    abi_kind: AbiKind::StormDs,
    app_name: "STORM DS",
    slug: "DS",
    gh_repo: "STORM_DS",
    sgw_slug: "STORM_DS",
    dll_name: "storm_ds_core.dll",
    companion_dlls: &[],
    symbol_prefix: "storm_ds",
    platforms: &["Nintendo DS", "Nintendo DSi", "DSiWare"],
    sgw_platform_ids: &[184, 185],
    libretro_systems: &["Nintendo_-_Nintendo_DS", "Nintendo_-_Nintendo_DSi"],
    rom_extensions: &["nds", "dsi", "srl", "app", "zip", "7z"],
    has_dual_screen: true,
    has_touch: true,
    has_lightgun: false,
    has_mic: true,
    has_nfc: false,
    has_disc_swap: false,
    has_rumble: false,
    has_vmu: false,
    has_keyboard: false,
    has_12key: false,
    has_turbo: false,
    has_lid_close: true,
    default_aspect: "4:3",
    buttons_spec_json: r#"{"short_name": "DS", "buttons": ["UP", "DOWN", "LEFT", "RIGHT", "SELECT", "START", "A", "B", "X", "Y", "L", "R"], "has_turbo": false, "has_keypad": false, "has_dual_screen": true, "has_vmu": false}"#,
};
