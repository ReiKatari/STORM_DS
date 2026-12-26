use std::fs;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use chrono::{DateTime, Utc};
use serde_json::{json, Value};

use crate::models::{AppSettings, RomRecord, SaveSlotMeta};
use crate::storage;

pub fn list_all_saves(settings: &AppSettings, roms: &[RomRecord], game_filter: Option<&str>) -> Vec<SaveSlotMeta> {
    let mut out = Vec::new();
    let find_title = |gid: &str| -> String {
        roms.iter()
            .find(|r| storage::sanitize_id(&r.id) == gid || r.id == gid)
            .map(|r| r.title.clone())
            .unwrap_or_else(|| gid.to_string())
    };

    let states_dir = storage::effective_states_dir(settings);
    if let Ok(rd) = fs::read_dir(&states_dir) {
        for ent in rd.flatten() {
            let p = ent.path();
            let ext = p.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase();
            if ext != "state" {
                continue;
            }
            let fname = p.file_name().and_then(|n| n.to_str()).unwrap_or("").to_string();
            let stem = &fname[..fname.len() - 6];
            let (gid, tail) = stem.split_once('.').unwrap_or((stem, "slot0"));
            if let Some(gf) = game_filter.filter(|s| !s.is_empty() && *s != "all") {
                if storage::sanitize_id(gf) != gid && gf != gid {
                    continue;
                }
            }
            let meta_path = p.with_extension("meta.json");
            let meta_val: Value = fs::read(&meta_path)
                .ok()
                .and_then(|b| serde_json::from_slice(&b).ok())
                .unwrap_or_else(|| json!({}));

            let (kind, slot, default_label) = if tail == "undo" {
                ("undo".to_string(), None, "Undo Backup".to_string())
            } else if let Some(s) = tail.strip_prefix("slot") {
                let n = s.parse::<u32>().ok();
                ("quick".to_string(), n, format!("Slot {}", n.unwrap_or(0)))
            } else if let Some(s) = tail.strip_prefix("manual_") {
                ("manual".to_string(), None, s.replace('_', " "))
            } else {
                ("auto".to_string(), None, tail.to_string())
            };

            let thumb_path = p.with_extension("png");
            let thumb_file = if thumb_path.exists() {
                thumb_path.file_name().and_then(|n| n.to_str()).map(|s| s.to_string())
            } else {
                None
            };
            let fs_meta = fs::metadata(&p).ok();
            let size = fs_meta.as_ref().map(|m| m.len()).unwrap_or(0);
            let created = meta_val
                .get("created_at")
                .and_then(|v| v.as_str())
                .map(|s| s.to_string())
                .unwrap_or_else(|| {
                    fs_meta
                        .and_then(|m| m.modified().ok())
                        .map(fmt_systime)
                        .unwrap_or_else(|| Utc::now().to_rfc3339())
                });
            let label = meta_val
                .get("label")
                .and_then(|v| v.as_str())
                .filter(|s| !s.is_empty())
                .unwrap_or(&default_label)
                .to_string();
            let pt = meta_val.get("playtime_secs").and_then(|v| v.as_u64()).unwrap_or(0);

            out.push(SaveSlotMeta {
                id: fname.clone(),
                game_id: gid.to_string(),
                game_title: find_title(gid),
                kind,
                slot,
                label,
                file_name: fname,
                thumb_file,
                size_bytes: size,
                playtime_secs: pt,
                created_at: created,
            });
        }
    }

    let saves_dir = storage::effective_saves_dir(settings);
    if let Ok(rd) = fs::read_dir(&saves_dir) {
        for ent in rd.flatten() {
            let p = ent.path();
            let ext = p.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase();
            if !matches!(ext.as_str(), "srm" | "sav" | "ram" | "eep" | "fla" | "mpk") {
                continue;
            }
            let fname = p.file_name().and_then(|n| n.to_str()).unwrap_or("").to_string();
            let gid = p.file_stem().and_then(|s| s.to_str()).unwrap_or("").to_string();
            if let Some(gf) = game_filter.filter(|s| !s.is_empty() && *s != "all") {
                if storage::sanitize_id(gf) != gid && gf != gid {
                    continue;
                }
            }
            let fs_meta = fs::metadata(&p).ok();
            let size = fs_meta.as_ref().map(|m| m.len()).unwrap_or(0);
            let created = fs_meta
                .and_then(|m| m.modified().ok())
                .map(fmt_systime)
                .unwrap_or_else(|| Utc::now().to_rfc3339());
            out.push(SaveSlotMeta {
                id: format!("sram:{fname}"),
                game_id: gid.clone(),
                game_title: find_title(&gid),
                kind: "sram".to_string(),
                slot: None,
                label: format!("Battery Save (.{ext})"),
                file_name: fname,
                thumb_file: None,
                size_bytes: size,
                playtime_secs: 0,
                created_at: created,
            });
        }
    }

    out.sort_by(|a, b| b.created_at.cmp(&a.created_at));
    out
}

pub fn write_state_meta(state_path: &Path, label: &str, playtime_secs: u64) {
    let meta_path = state_path.with_extension("meta.json");
    let obj = json!({
        "label": label,
        "playtime_secs": playtime_secs,
        "created_at": Utc::now().to_rfc3339(),
    });
    let _ = storage::write_atomic_bytes(&meta_path, obj.to_string().as_bytes());
}

pub fn resolve_save_path(settings: &AppSettings, id_or_file: &str) -> Result<(PathBuf, bool), String> {
    if let Some(fname) = id_or_file.strip_prefix("sram:") {
        let p = crate::library::safe_join_under(&storage::effective_saves_dir(settings), fname)?;
        Ok((p, true))
    } else {
        let p = crate::library::safe_join_under(&storage::effective_states_dir(settings), id_or_file)?;
        Ok((p, false))
    }
}

pub fn rename_state(settings: &AppSettings, file_name: &str, new_label: &str) -> Result<(), String> {
    let (p, is_sram) = resolve_save_path(settings, file_name)?;
    if is_sram {
        return Err("Battery saves cannot be renamed directly".to_string());
    }
    let meta_path = p.with_extension("meta.json");
    let mut obj: Value = fs::read(&meta_path)
        .ok()
        .and_then(|b| serde_json::from_slice(&b).ok())
        .unwrap_or_else(|| json!({}));
    obj["label"] = json!(new_label.trim());
    storage::write_atomic_bytes(&meta_path, obj.to_string().as_bytes())
}

pub fn duplicate_state(settings: &AppSettings, file_name: &str) -> Result<String, String> {
    let (p, is_sram) = resolve_save_path(settings, file_name)?;
    if is_sram {
        return Err("Only save states can be duplicated".to_string());
    }
    let orig_name = p.file_name().and_then(|n| n.to_str()).unwrap_or("x.state");
    let stem = orig_name.trim_end_matches(".state");
    let gid = stem.split_once('.').map(|(a, _)| a).unwrap_or("quick");
    let ts = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let new_name = format!("{gid}.manual_copy_{ts}.state");
    let dst = storage::effective_states_dir(settings).join(&new_name);
    fs::copy(&p, &dst).map_err(|e| e.to_string())?;
    let src_png = p.with_extension("png");
    if src_png.exists() {
        let _ = fs::copy(&src_png, dst.with_extension("png"));
    }
    write_state_meta(&dst, &format!("Copy {ts}"), 0);
    Ok(new_name)
}

pub fn delete_save(settings: &AppSettings, id_or_file: &str) -> Result<(), String> {
    let (p, is_sram) = resolve_save_path(settings, id_or_file)?;
    fs::remove_file(&p).map_err(|e| e.to_string())?;
    if !is_sram {
        let _ = fs::remove_file(p.with_extension("png"));
        let _ = fs::remove_file(p.with_extension("meta.json"));
    }
    Ok(())
}

pub fn reveal_in_explorer(path: &Path) {
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        let _ = std::process::Command::new("explorer.exe")
            .arg(if path.is_file() {
                format!("/select,{}", path.display())
            } else {
                path.display().to_string()
            })
            .creation_flags(CREATE_NO_WINDOW)
            .spawn();
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = path;
    }
}

fn fmt_systime(t: SystemTime) -> String {
    let dt: DateTime<Utc> = t.into();
    dt.to_rfc3339()
}
