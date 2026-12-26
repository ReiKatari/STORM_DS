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
        use windows_sys::Win32::Globalization::GetUserDefaultUILanguage;
        let lang_id = unsafe { GetUserDefaultUILanguage() };
        let primary = lang_id & 0x03FF;
        let code = match primary {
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
        };
        return code.to_string();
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
    merge_default_hotkeys(&mut s.hotkey_map);
    s
}

pub fn save_settings(s: &AppSettings) -> Result<(), String> {
    save_json(&settings_path(), s)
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
