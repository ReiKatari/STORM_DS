use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{OnceLock, RwLock};

use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use serde::{de::DeserializeOwned, Serialize};

use crate::models::{
    merge_default_hotkeys, AppSettings, CheatEntry, GameCollection, MediaItemMeta, NoteEntry,
    RaPendingItem, RomRecord,
};

static DATA_DIR_OVERRIDE: OnceLock<RwLock<Option<PathBuf>>> = OnceLock::new();
static OS_LANG_OVERRIDE: OnceLock<RwLock<Option<String>>> = OnceLock::new();

#[allow(dead_code)]
pub fn set_data_dir_override(path: PathBuf) {
    let lock = DATA_DIR_OVERRIDE.get_or_init(|| RwLock::new(None));
    if let Ok(mut g) = lock.write() {
        *g = Some(path);
    }
}

#[allow(dead_code)]
pub fn set_os_language_override(lang: String) {
    let lock = OS_LANG_OVERRIDE.get_or_init(|| RwLock::new(None));
    if let Ok(mut g) = lock.write() {
        *g = Some(lang);
    }
}


pub fn map_win32_lang_id(lang_id: u16) -> &'static str {
    let primary = lang_id & 0x03FF;
    match primary {
        0x01 => "ar",
        0x04 => "zh",
        0x07 => "de",
        0x09 => "en",
        0x0A => "es",
        0x0C => "fr",
        0x10 => "it",
        0x11 => "ja",
        0x16 => "pt-BR",
        0x19 => "ru",
        0x20 => "ur",
        0x22 => "uk",
        0x23 => "be",
        0x2A => "vi",
        0x39 => "hi",
        0x45 => "bn",
        _ => "en",
    }
}

pub fn normalize_language_code(raw: &str) -> String {
    match raw.trim() {
        "auto" | "" => "auto".to_string(),
        "de" | "en" | "es" | "fr" | "it" | "pt-BR" | "vi" | "be" | "ru" | "uk" | "ur" | "ar"
        | "hi" | "bn" | "ja" | "zh" => raw.trim().to_string(),
        "pt" | "pt-PT" | "pt_BR" => "pt-BR".to_string(),
        _ => "en".to_string(),
    }
}

pub fn resolve_effective_language(raw: &str) -> String {
    let norm = normalize_language_code(raw);
    if norm == "auto" {
        detect_os_language()
    } else {
        norm
    }
}

pub fn normalize_loaded_settings(s: &mut AppSettings) -> bool {
    let mut changed = false;
    let norm_lang = normalize_language_code(&s.language);
    if s.language != norm_lang {
        s.language = norm_lang;
        changed = true;
    }
    // E333: one-time migration resetting legacy stuck close_to_tray=true -> false
    if !s.close_to_tray_e333_migrated {
        if s.close_to_tray {
            s.close_to_tray = false;
        }
        s.close_to_tray_e333_migrated = true;
        changed = true;
    }
    // Law 59: one-time migration setting default font to Century Gothic
    if !s.font_default_v2_migrated {
        if s.font.trim().is_empty() || s.font.eq_ignore_ascii_case("inter") {
            s.font = "Century Gothic".to_string();
        }
        s.font_default_v2_migrated = true;
        changed = true;
    }
    changed
}

pub fn walkthrough_cache_dir() -> PathBuf {
    let d = cache_dir().join("walkthrough");
    let _ = fs::create_dir_all(&d);
    d
}

fn walkthrough_progress_path() -> PathBuf {
    data_dir().join("walkthrough_progress.json")
}

pub fn load_walkthrough_progress(game_id: &str) -> serde_json::Value {
    let all: serde_json::Map<String, serde_json::Value> =
        load_json_or_default(&walkthrough_progress_path());
    let key = sanitize_id(game_id);
    all.get(&key)
        .cloned()
        .unwrap_or_else(|| serde_json::json!({ "chapters": [], "secrets": [], "prefs": {} }))
}

pub fn save_walkthrough_progress(game_id: &str, val: serde_json::Value) -> Result<(), String> {
    let path = walkthrough_progress_path();
    let mut all: serde_json::Map<String, serde_json::Value> = load_json_or_default(&path);
    all.insert(sanitize_id(game_id), val);
    save_json(&path, &all)
}

pub fn detect_os_language() -> String {
    if let Some(lock) = OS_LANG_OVERRIDE.get() {
        if let Ok(g) = lock.read() {
            if let Some(ref lang) = *g {
                if !lang.trim().is_empty() {
                    return lang.clone();
                }
            }
        }
    }
    #[cfg(target_os = "windows")]
    {
        use windows_sys::Win32::Globalization::{GetSystemDefaultUILanguage, GetUserDefaultUILanguage};
        let user_lang = unsafe { GetUserDefaultUILanguage() };
        let lang_id = if user_lang != 0 {
            user_lang
        } else {
            unsafe { GetSystemDefaultUILanguage() }
        };
        return map_win32_lang_id(lang_id).to_string();
    }
    #[cfg(not(target_os = "windows"))]
    {
        "en".to_string()
    }
}

pub fn exe_dir() -> PathBuf {
    std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|d| d.to_path_buf()))
        .unwrap_or_else(|| PathBuf::from("."))
}

pub fn is_portable() -> bool {
    exe_dir().join(".portable").exists()
}

pub fn data_dir() -> PathBuf {
    if let Some(lock) = DATA_DIR_OVERRIDE.get() {
        if let Ok(g) = lock.read() {
            if let Some(ref p) = *g {
                let _ = fs::create_dir_all(p);
                return p.clone();
            }
        }
    }
    let dir = if is_portable() {
        exe_dir().join("data")
    } else if let Ok(appdata) = std::env::var("APPDATA") {
        PathBuf::from(appdata).join(crate::spec::APP_NAME)
    } else {
        exe_dir().join("data")
    };
    let _ = fs::create_dir_all(&dir);
    dir
}

fn ensure_sub(name: &str) -> PathBuf {
    let d = data_dir().join(name);
    let _ = fs::create_dir_all(&d);
    d
}

pub fn saves_dir() -> PathBuf {
    ensure_sub("saves")
}

pub fn states_dir() -> PathBuf {
    ensure_sub("states")
}

pub fn bios_dir() -> PathBuf {
    ensure_sub("bios")
}

pub fn covers_dir() -> PathBuf {
    ensure_sub("covers")
}

pub fn roms_dir() -> PathBuf {
    ensure_sub("roms")
}

#[allow(dead_code)]
pub fn cache_dir() -> PathBuf {
    ensure_sub("cache")
}

pub fn updates_dir() -> PathBuf {
    ensure_sub("updates")
}

pub fn screenshots_dir() -> PathBuf {
    ensure_sub("screenshots")
}

pub fn videos_dir() -> PathBuf {
    ensure_sub("videos")
}

#[allow(dead_code)]
pub fn custom_bezels_dir() -> PathBuf {
    ensure_sub("custom_bezels")
}

#[allow(dead_code)]
pub fn custom_skins3d_dir() -> PathBuf {
    ensure_sub("custom_skins3d")
}

pub fn effective_screenshots_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.screenshots_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    screenshots_dir()
}

pub fn effective_videos_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.videos_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    videos_dir()
}

pub fn effective_saves_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.saves_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    saves_dir()
}

pub fn effective_states_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.states_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    states_dir()
}

pub fn effective_cheats_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.cheats_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    ensure_sub("cheats")
}

pub fn effective_bios_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.bios_path.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if p.is_file() {
            if let Some(parent) = p.parent() {
                return parent.to_path_buf();
            }
        }
        if fs::create_dir_all(&p).is_ok() {
            return p;
        }
    }
    bios_dir()
}

#[allow(dead_code)]
pub fn effective_roms_dir(settings: &AppSettings) -> PathBuf {
    let custom = settings.roms_dir.trim();
    if !custom.is_empty() {
        let p = PathBuf::from(custom);
        if p.is_dir() {
            return p;
        }
    }
    roms_dir()
}

pub fn cheats_path_for(settings: &AppSettings, game_id: &str) -> PathBuf {
    let safe = sanitize_id(game_id);
    effective_cheats_dir(settings).join(format!("{safe}.json"))
}

pub fn load_cheats_for(settings: &AppSettings, game_id: &str) -> Vec<CheatEntry> {
    let p = cheats_path_for(settings, game_id);
    if p.exists() {
        load_json_or_default(&p)
    } else {
        load_cheats(game_id)
    }
}

pub fn save_cheats_for(settings: &AppSettings, game_id: &str, entries: &[CheatEntry]) -> Result<(), String> {
    save_json(&cheats_path_for(settings, game_id), &entries)
}

#[derive(Debug, Clone, Default, serde::Serialize, serde::Deserialize)]
#[serde(default)]
pub struct EcosystemProfile {
    pub theme: Option<String>,
    pub accent: Option<String>,
    pub font: Option<String>,
    pub language: Option<String>,
    pub ui_scale: Option<f64>,
    pub compact_mode: Option<bool>,
    pub updated_at: Option<String>,
    pub updated_by: Option<String>,
}

pub fn ecosystem_profile_path() -> Option<PathBuf> {
    if let Some(lock) = DATA_DIR_OVERRIDE.get() {
        if let Ok(g) = lock.read() {
            if let Some(ref p) = *g {
                return Some(p.join("ecosystem_profile.json"));
            }
        }
    }
    std::env::var("APPDATA")
        .ok()
        .filter(|s| !s.trim().is_empty())
        .map(|a| PathBuf::from(a).join("STORM").join("ecosystem_profile.json"))
}

pub fn sync_from_ecosystem_profile(s: &mut AppSettings) -> bool {
    if !s.ecosystem_sync {
        return false;
    }
    let Some(path) = ecosystem_profile_path() else {
        return false;
    };
    let Ok(bytes) = fs::read(&path) else {
        return false;
    };
    let Ok(prof) = serde_json::from_slice::<EcosystemProfile>(&bytes) else {
        return false;
    };
    let mut changed = false;
    if let Some(ref t) = prof.theme {
        let clean = t.trim().to_ascii_lowercase();
        if !clean.is_empty() && s.theme != clean {
            s.theme = clean;
            changed = true;
        }
    }
    if let Some(ref a) = prof.accent {
        let clean = a.trim().to_string();
        if clean.starts_with('#') && clean.len() >= 4 && s.accent != clean {
            s.accent = clean;
            changed = true;
        }
    }
    if let Some(ref f) = prof.font {
        let clean = f.trim().to_string();
        if !clean.is_empty() && s.font != clean {
            s.font = clean;
            changed = true;
        }
    }
    if let Some(ref l) = prof.language {
        let norm = normalize_language_code(l);
        if s.language != norm {
            s.language = norm;
            changed = true;
        }
    }
    if let Some(sc) = prof.ui_scale {
        let cl = sc.clamp(0.75, 2.0);
        if (s.ui_scale - cl).abs() > 0.001 {
            s.ui_scale = cl;
            changed = true;
        }
    }
    if let Some(cm) = prof.compact_mode {
        if s.compact_mode != cm {
            s.compact_mode = cm;
            changed = true;
        }
    }
    changed
}

pub fn write_ecosystem_profile(s: &AppSettings) {
    if !s.ecosystem_sync {
        return;
    }
    let Some(path) = ecosystem_profile_path() else {
        return;
    };
    let prof = EcosystemProfile {
        theme: Some(s.theme.clone()),
        accent: Some(s.accent.clone()),
        font: Some(s.font.clone()),
        language: Some(s.language.clone()),
        ui_scale: Some(s.ui_scale.clamp(0.75, 2.0)),
        compact_mode: Some(s.compact_mode),
        updated_at: Some(chrono::Utc::now().to_rfc3339()),
        updated_by: Some(crate::spec::APP_NAME.to_string()),
    };
    let _ = save_json(&path, &prof);
}

pub fn collections_path() -> PathBuf {
    data_dir().join("collections.json")
}

pub fn notes_path() -> PathBuf {
    data_dir().join("notes.json")
}

pub fn media_meta_path() -> PathBuf {
    data_dir().join("media_meta.json")
}

pub fn ra_pending_queue_path() -> PathBuf {
    data_dir().join("ra_pending_queue.json")
}

pub fn sanitize_filename_segment(raw: &str, fallback: &str) -> String {
    let cleaned: String = raw
        .chars()
        .map(|c| {
            if c.is_control() || matches!(c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
                '_'
            } else {
                c
            }
        })
        .take(96)
        .collect();
    let trimmed = cleaned.trim().trim_matches('.').trim();
    if trimmed.is_empty() {
        fallback.to_string()
    } else {
        trimmed.to_string()
    }
}

pub fn webview_data_dir() -> PathBuf {
    ensure_sub("webview_data")
}

pub fn runtime_port_path() -> PathBuf {
    data_dir().join("runtime_port.txt")
}

pub fn write_runtime_endpoint(port: u16, token: &str) {
    let _ = write_atomic_bytes(&runtime_port_path(), format!("{port}:{token}").as_bytes());
}

pub fn read_runtime_endpoint() -> Option<(u16, String)> {
    let raw = fs::read_to_string(runtime_port_path()).ok()?;
    let trimmed = raw.trim();
    if let Some((p, tok)) = trimmed.split_once(':') {
        let port = p.parse::<u16>().ok()?;
        return Some((port, tok.to_string()));
    }
    let port = trimmed.parse::<u16>().ok()?;
    Some((port, String::new()))
}

pub fn clear_runtime_port() {
    let _ = fs::remove_file(runtime_port_path());
}

pub fn write_atomic_bytes(path: &Path, data: &[u8]) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Failed to create dir: {e}"))?;
    }
    let tmp = path.with_extension(format!(
        "tmp.{}.{}",
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.subsec_nanos())
            .unwrap_or(0)
    ));
    {
        let mut f = fs::File::create(&tmp).map_err(|e| format!("Create tmp failed: {e}"))?;
        f.write_all(data)
            .map_err(|e| format!("Write tmp failed: {e}"))?;
        f.flush().map_err(|e| format!("Flush tmp failed: {e}"))?;
    }
    if path.exists() {
        let _ = fs::remove_file(path);
    }
    fs::rename(&tmp, path).map_err(|e| {
        let _ = fs::remove_file(&tmp);
        format!("Rename tmp failed: {e}")
    })
}

pub fn load_json_or_default<T: DeserializeOwned + Default>(path: &Path) -> T {
    let Ok(bytes) = fs::read(path) else {
        return T::default();
    };
    serde_json::from_slice(&bytes).unwrap_or_default()
}

pub fn save_json<T: Serialize>(path: &Path, value: &T) -> Result<(), String> {
    let bytes = serde_json::to_vec_pretty(value).map_err(|e| format!("JSON serialize error: {e}"))?;
    write_atomic_bytes(path, &bytes)
}

pub fn settings_path() -> PathBuf {
    data_dir().join("settings.json")
}

pub fn library_path() -> PathBuf {
    data_dir().join("library.json")
}

pub fn cheats_path(game_id: &str) -> PathBuf {
    let safe = sanitize_id(game_id);
    ensure_sub("cheats").join(format!("{safe}.json"))
}

pub fn ra_credentials_path() -> PathBuf {
    data_dir().join("ra_auth.dpapi")
}

pub fn sanitize_id(raw: &str) -> String {
    let s: String = raw
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(*c, '_' | '-'))
        .take(80)
        .collect();
    if s.is_empty() {
        "default".to_string()
    } else {
        s
    }
}

pub fn load_settings() -> AppSettings {
    let p = settings_path();
    let mut s = if p.exists() {
        load_json_or_default(&p)
    } else {
        AppSettings::default()
    };
    let mut changed = normalize_loaded_settings(&mut s);
    let eco_newer = ecosystem_profile_path()
        .and_then(|ep| fs::metadata(&ep).ok().and_then(|em| em.modified().ok()))
        .map(|et| {
            fs::metadata(&p)
                .ok()
                .and_then(|sm| sm.modified().ok())
                .map(|st| et > st)
                .unwrap_or(true)
        })
        .unwrap_or(false);
    if (!p.exists() || eco_newer) && sync_from_ecosystem_profile(&mut s) {
        changed = true;
    }
    s.sidebar_width = s.sidebar_width.clamp(224, 420);
    s.ui_scale = s.ui_scale.clamp(0.75, 2.0);
    if changed && p.exists() {
        let _ = save_json(&p, &s);
    }
    merge_default_hotkeys(&mut s.hotkey_map);
    s
}

pub fn save_settings(s: &AppSettings) -> Result<(), String> {
    let res = save_json(&settings_path(), s);
    if res.is_ok() {
        write_ecosystem_profile(s);
    }
    res
}

pub fn load_library() -> Vec<RomRecord> {
    load_json_or_default(&library_path())
}

pub fn save_library(records: &[RomRecord]) -> Result<(), String> {
    save_json(&library_path(), &records)
}

pub fn load_cheats(game_id: &str) -> Vec<CheatEntry> {
    load_json_or_default(&cheats_path(game_id))
}

pub fn save_cheats(game_id: &str, entries: &[CheatEntry]) -> Result<(), String> {
    save_json(&cheats_path(game_id), &entries)
}

pub fn load_collections() -> Vec<GameCollection> {
    load_json_or_default(&collections_path())
}

pub fn save_collections(items: &[GameCollection]) -> Result<(), String> {
    save_json(&collections_path(), &items)
}

pub fn load_notes() -> Vec<NoteEntry> {
    load_json_or_default(&notes_path())
}

pub fn save_notes(items: &[NoteEntry]) -> Result<(), String> {
    save_json(&notes_path(), &items)
}

pub fn load_media_meta() -> std::collections::BTreeMap<String, MediaItemMeta> {
    load_json_or_default(&media_meta_path())
}

pub fn save_media_meta(items: &std::collections::BTreeMap<String, MediaItemMeta>) -> Result<(), String> {
    save_json(&media_meta_path(), items)
}

pub fn load_ra_pending_queue() -> Vec<RaPendingItem> {
    load_json_or_default(&ra_pending_queue_path())
}

pub fn save_ra_pending_queue(items: &[RaPendingItem]) -> Result<(), String> {
    save_json(&ra_pending_queue_path(), &items)
}

pub fn save_ra_credentials(username: &str, token: &str) -> Result<(), String> {
    let payload = serde_json::json!({
        "username": username,
        "token": token,
    })
    .to_string();
    let enc = dpapi_encrypt(&payload)?;
    write_atomic_bytes(&ra_credentials_path(), enc.as_bytes())
}

pub fn load_ra_credentials() -> Option<(String, String)> {
    let raw = fs::read_to_string(ra_credentials_path()).ok()?;
    let dec = dpapi_decrypt(raw.trim()).ok()?;
    let val: serde_json::Value = serde_json::from_str(&dec).ok()?;
    let user = val.get("username").and_then(|v| v.as_str())?.to_string();
    let tok = val.get("token").and_then(|v| v.as_str())?.to_string();
    if user.is_empty() || tok.is_empty() {
        return None;
    }
    Some((user, tok))
}

pub fn clear_ra_credentials() {
    let _ = fs::remove_file(ra_credentials_path());
}

pub fn dpapi_encrypt(plain: &str) -> Result<String, String> {
    #[cfg(target_os = "windows")]
    {
        use std::ptr;
        use windows_sys::Win32::Foundation::LocalFree;
        use windows_sys::Win32::Security::Cryptography::{
            CryptProtectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
        };

        if plain.is_empty() {
            return Ok(String::new());
        }
        let mut bytes = plain.as_bytes().to_vec();
        let in_blob = CRYPT_INTEGER_BLOB {
            cbData: bytes.len() as u32,
            pbData: bytes.as_mut_ptr(),
        };
        let mut out_blob = CRYPT_INTEGER_BLOB {
            cbData: 0,
            pbData: ptr::null_mut(),
        };
        let ok = unsafe {
            CryptProtectData(
                &in_blob,
                ptr::null(),
                ptr::null(),
                ptr::null_mut(),
                ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 {
            return Err("DPAPI CryptProtectData failed".to_string());
        }
        let encoded = unsafe {
            let slice = std::slice::from_raw_parts(out_blob.pbData, out_blob.cbData as usize);
            let s = B64.encode(slice);
            LocalFree(out_blob.pbData as _);
            s
        };
        return Ok(encoded);
    }
    #[cfg(not(target_os = "windows"))]
    {
        Err("DPAPI is Windows-only".to_string())
    }
}

pub fn dpapi_decrypt(encoded: &str) -> Result<String, String> {
    #[cfg(target_os = "windows")]
    {
        use std::ptr;
        use windows_sys::Win32::Foundation::LocalFree;
        use windows_sys::Win32::Security::Cryptography::{
            CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
        };

        if encoded.trim().is_empty() {
            return Ok(String::new());
        }
        let mut cipher = B64
            .decode(encoded.trim())
            .map_err(|e| format!("Base64 decode failed: {e}"))?;
        let in_blob = CRYPT_INTEGER_BLOB {
            cbData: cipher.len() as u32,
            pbData: cipher.as_mut_ptr(),
        };
        let mut out_blob = CRYPT_INTEGER_BLOB {
            cbData: 0,
            pbData: ptr::null_mut(),
        };
        let ok = unsafe {
            CryptUnprotectData(
                &in_blob,
                ptr::null_mut(),
                ptr::null(),
                ptr::null_mut(),
                ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 {
            return Err("DPAPI CryptUnprotectData failed".to_string());
        }
        let res = unsafe {
            let slice = std::slice::from_raw_parts(out_blob.pbData, out_blob.cbData as usize);
            let s = String::from_utf8(slice.to_vec())
                .map_err(|e| format!("UTF-8 decode failed: {e}"));
            LocalFree(out_blob.pbData as _);
            s
        };
        return res;
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = encoded;
        Err("DPAPI is Windows-only".to_string())
    }
}


#[cfg(test)]
mod wave2_storage_tests {
    use super::*;

    #[test]
    fn test_map_win32_lang_id() {
        assert_eq!(map_win32_lang_id(0x0419), "ru");
        assert_eq!(map_win32_lang_id(0x0409), "en");
        assert_eq!(map_win32_lang_id(0x0416), "pt-BR");
        assert_eq!(map_win32_lang_id(0x0401), "ar");
        assert_eq!(map_win32_lang_id(0x0420), "ur");
        assert_eq!(map_win32_lang_id(0x0411), "ja");
        assert_eq!(map_win32_lang_id(0x0804), "zh");
        assert_eq!(map_win32_lang_id(0x9999), "en");
    }

    #[test]
    fn test_e333_and_font_v2_migration() {
        let mut s = AppSettings::default();
        s.close_to_tray = true;
        s.close_to_tray_e333_migrated = false;
        s.font = "inter".to_string();
        s.font_default_v2_migrated = false;
        s.language = "pt".to_string();
        assert!(normalize_loaded_settings(&mut s));
        assert!(!s.close_to_tray);
        assert!(s.close_to_tray_e333_migrated);
        assert_eq!(s.font, "Century Gothic");
        assert!(s.font_default_v2_migrated);
        assert_eq!(s.language, "pt-BR");
    }

    #[test]
    fn test_normalize_language_auto() {
        assert_eq!(normalize_language_code(""), "auto");
        assert_eq!(normalize_language_code("auto"), "auto");
        assert_eq!(normalize_language_code("ru"), "ru");
        assert_eq!(normalize_language_code("pt_BR"), "pt-BR");
        assert_eq!(normalize_language_code("xx"), "en");
    }

    #[test]
    fn test_ecosystem_profile_roundtrip() {
        let mut s = AppSettings::default();
        s.theme = "storm".to_string();
        s.accent = "#06b6d4".to_string();
        s.ui_scale = 1.25;
        let prof = EcosystemProfile {
            theme: Some("day".to_string()),
            accent: Some("#10b981".to_string()),
            font: Some("Century Gothic".to_string()),
            language: Some("ru".to_string()),
            ui_scale: Some(1.5),
            compact_mode: Some(true),
            updated_at: None,
            updated_by: None,
        };
        let raw = serde_json::to_string(&prof).unwrap();
        let parsed: EcosystemProfile = serde_json::from_str(&raw).unwrap();
        assert_eq!(parsed.theme.as_deref(), Some("day"));
        assert_eq!(parsed.ui_scale, Some(1.5));
        assert!(s.ecosystem_sync);
    }
}
