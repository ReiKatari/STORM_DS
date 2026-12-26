use std::fs;
use std::path::{Component, Path, PathBuf};

use chrono::Utc;
use image::{ImageFormat, RgbaImage};
use serde::Serialize;

use crate::models::{AppSettings, MediaItemMeta};
use crate::storage;

#[derive(Debug, Clone, Serialize)]
pub struct MediaEntry {
    pub name: String,
    pub rel_path: String,
    pub is_dir: bool,
    pub size_bytes: u64,
    pub modified_at: String,
    pub thumb_rel: Option<String>,
    pub tags: Vec<String>,
    pub note: String,
    pub favorite: bool,
    pub game_id: String,
    pub game_title: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct MediaListResponse {
    pub root: String,
    pub folder: String,
    pub folders: Vec<String>,
    pub items: Vec<MediaEntry>,
}

pub fn root_for_kind(settings: &AppSettings, kind: &str) -> PathBuf {
    if kind == "videos" {
        storage::effective_videos_dir(settings)
    } else {
        storage::effective_screenshots_dir(settings)
    }
}

fn meta_key(kind: &str, rel_path: &str) -> String {
    format!("{}:{}", kind, rel_path.replace('\\', "/").trim_matches('/'))
}

fn safe_rel_path(root: &Path, rel: &str) -> Result<PathBuf, String> {
    let clean = rel.trim().replace('\\', "/");
    let clean = clean.trim_start_matches('/');
    if clean.is_empty() {
        return Ok(root.to_path_buf());
    }
    if clean.contains('\0') {
        return Err("Invalid path".to_string());
    }
    let rel_p = Path::new(clean);
    for c in rel_p.components() {
        match c {
            Component::Normal(_) => {}
            _ => return Err("Forbidden path segment".to_string()),
        }
    }
    let joined = root.join(rel_p);
    let rc = fs::canonicalize(root).unwrap_or_else(|_| root.to_path_buf());
    if joined.exists() {
        let jc = fs::canonicalize(&joined).map_err(|e| e.to_string())?;
        if !jc.starts_with(&rc) {
            return Err("Path escapes media root".to_string());
        }
        Ok(jc)
    } else {
        Ok(joined)
    }
}

fn collect_folders(root: &Path, cur: &Path, out: &mut Vec<String>) {
    let Ok(rd) = fs::read_dir(cur) else {
        return;
    };
    let mut dirs: Vec<PathBuf> = rd
        .flatten()
        .map(|e| e.path())
        .filter(|p| p.is_dir() && !p.file_name().and_then(|n| n.to_str()).map(|s| s.starts_with('.')).unwrap_or(false))
        .collect();
    dirs.sort();
    for d in dirs {
        if let Ok(rel) = d.strip_prefix(root) {
            let rel_s = rel.to_string_lossy().replace('\\', "/");
            if !rel_s.is_empty() {
                out.push(rel_s);
            }
        }
        collect_folders(root, &d, out);
    }
}

pub fn list_media(settings: &AppSettings, kind: &str, folder: &str) -> Result<MediaListResponse, String> {
    let root = root_for_kind(settings, kind);
    let _ = fs::create_dir_all(&root);
    let target = safe_rel_path(&root, folder)?;
    let _ = fs::create_dir_all(&target);

    let mut folders = Vec::new();
    collect_folders(&root, &root, &mut folders);

    let metas = storage::load_media_meta();
    let allowed_exts: &[&str] = if kind == "videos" {
        &["webm", "mp4", "mkv", "avi", "mov"]
    } else {
        &["png", "webp", "jpg", "jpeg", "bmp"]
    };

    let mut items = Vec::new();
    if let Ok(rd) = fs::read_dir(&target) {
        for ent in rd.flatten() {
            let p = ent.path();
            let fname = p.file_name().and_then(|n| n.to_str()).unwrap_or("").to_string();
            if fname.starts_with('.') {
                continue;
            }
            let rel_p = p.strip_prefix(&root).unwrap_or(&p).to_string_lossy().replace('\\', "/");
            if p.is_dir() {
                let m = fs::metadata(&p).ok();
                let mod_at = m.and_then(|x| x.modified().ok()).map(|t| chrono::DateTime::<Utc>::from(t).to_rfc3339()).unwrap_or_default();
                items.push(MediaEntry {
                    name: fname,
                    rel_path: rel_p,
                    is_dir: true,
                    size_bytes: 0,
                    modified_at: mod_at,
                    thumb_rel: None,
                    tags: Vec::new(),
                    note: String::new(),
                    favorite: false,
                    game_id: String::new(),
                    game_title: String::new(),
                });
                continue;
            }
            let ext = p.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase();
            if !allowed_exts.contains(&ext.as_str()) {
                continue;
            }
            if kind == "videos" && fname.ends_with(".poster.png") {
                continue;
            }
            let m = fs::metadata(&p).ok();
            let size = m.as_ref().map(|x| x.len()).unwrap_or(0);
            let mod_at = m.and_then(|x| x.modified().ok()).map(|t| chrono::DateTime::<Utc>::from(t).to_rfc3339()).unwrap_or_default();
            let thumb_rel = if kind == "videos" {
                let poster = p.with_extension("poster.png");
                if poster.exists() {
                    Some(poster.strip_prefix(&root).unwrap_or(&poster).to_string_lossy().replace('\\', "/"))
                } else {
                    None
                }
            } else {
                Some(rel_p.clone())
            };
            let meta = metas.get(&meta_key(kind, &rel_p)).cloned().unwrap_or_default();
            items.push(MediaEntry {
                name: fname,
                rel_path: rel_p,
                is_dir: false,
                size_bytes: size,
                modified_at: mod_at,
                thumb_rel,
                tags: meta.tags,
                note: meta.note,
                favorite: meta.favorite,
                game_id: meta.game_id,
                game_title: meta.game_title,
            });
        }
    }

    items.sort_by(|a, b| b.is_dir.cmp(&a.is_dir).then_with(|| b.modified_at.cmp(&a.modified_at)));
    Ok(MediaListResponse {
        root: root.to_string_lossy().to_string(),
        folder: folder.trim().replace('\\', "/").trim_matches('/').to_string(),
        folders,
        items,
    })
}

pub fn format_media_stem(template: &str, game_title: &str) -> String {
    let now = chrono::Local::now();
    let date = now.format("%Y-%m-%d").to_string();
    let time = now.format("%H-%M-%S").to_string();
    let safe_game = storage::sanitize_filename_segment(if game_title.is_empty() { crate::spec::APP_NAME } else { game_title }, "game");
    let tpl = if template.trim().is_empty() { "{game}_{date}_{time}" } else { template.trim() };
    let built = tpl
        .replace("{game}", &safe_game)
        .replace("{date}", &date)
        .replace("{time}", &time)
        .replace("{emu}", crate::spec::SLUG);
    storage::sanitize_filename_segment(&built, &format!("{safe_game}_{date}_{time}"))
}

pub fn save_screenshot_bytes(
    settings: &AppSettings,
    raw_bytes: &[u8],
    is_rgba: bool,
    rgba_w: u32,
    rgba_h: u32,
    game_id: &str,
    game_title: &str,
) -> Result<String, String> {
    let root = root_for_kind(settings, "screenshots");
    let dir = if settings.screenshot_auto_game_folder && !game_title.trim().is_empty() {
        let sub = storage::sanitize_filename_segment(game_title, "game");
        root.join(sub)
    } else {
        root.clone()
    };
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;

    let fmt_str = settings.screenshot_format.to_ascii_lowercase();
    let (ext, img_fmt) = match fmt_str.as_str() {
        "jpg" | "jpeg" => ("jpg", ImageFormat::Jpeg),
        "webp" => ("webp", ImageFormat::WebP),
        _ => ("png", ImageFormat::Png),
    };
    let stem = format_media_stem(&settings.screenshot_template, game_title);
    let mut dest = dir.join(format!("{stem}.{ext}"));
    let mut idx = 1;
    while dest.exists() {
        dest = dir.join(format!("{stem}_{idx}.{ext}"));
        idx += 1;
    }

    let img = if is_rgba && rgba_w > 0 && rgba_h > 0 {
        RgbaImage::from_raw(rgba_w, rgba_h, raw_bytes.to_vec())
            .map(image::DynamicImage::ImageRgba8)
            .ok_or_else(|| "Invalid RGBA buffer".to_string())?
    } else {
        image::load_from_memory(raw_bytes).map_err(|e| format!("Decode screenshot failed: {e}"))?
    };

    let (w, h) = (img.width(), img.height());
    match img_fmt {
        ImageFormat::Jpeg => {
            let rgb = img.to_rgb8();
            let mut out = Vec::new();
            let mut enc = image::codecs::jpeg::JpegEncoder::new_with_quality(&mut out, settings.screenshot_quality.clamp(40, 100));
            enc.encode_image(&rgb).map_err(|e| e.to_string())?;
            storage::write_atomic_bytes(&dest, &out)?;
        }
        ImageFormat::WebP => {
            let mut out = std::io::Cursor::new(Vec::new());
            img.write_to(&mut out, ImageFormat::WebP).map_err(|e| e.to_string())?;
            storage::write_atomic_bytes(&dest, &out.into_inner())?;
        }
        _ => {
            let mut out = std::io::Cursor::new(Vec::new());
            img.write_to(&mut out, ImageFormat::Png).map_err(|e| e.to_string())?;
            storage::write_atomic_bytes(&dest, &out.into_inner())?;
        }
    }

    let rel = dest.strip_prefix(&root).unwrap_or(&dest).to_string_lossy().replace('\\', "/");
    let mut metas = storage::load_media_meta();
    metas.insert(
        meta_key("screenshots", &rel),
        MediaItemMeta {
            rel_path: rel.clone(),
            game_id: game_id.to_string(),
            game_title: game_title.to_string(),
            width: w,
            height: h,
            captured_at: Utc::now().to_rfc3339(),
            ..Default::default()
        },
    );
    let _ = storage::save_media_meta(&metas);
    Ok(rel)
}

pub fn save_video_bytes(
    settings: &AppSettings,
    video_bytes: &[u8],
    poster_png: Option<&[u8]>,
    game_id: &str,
    game_title: &str,
    duration_secs: f32,
) -> Result<String, String> {
    let root = root_for_kind(settings, "videos");
    let dir = if settings.video_auto_game_folder && !game_title.trim().is_empty() {
        let sub = storage::sanitize_filename_segment(game_title, "game");
        root.join(sub)
    } else {
        root.clone()
    };
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;

    let stem = format_media_stem(&settings.video_template, game_title);
    let mut webm_dest = dir.join(format!("{stem}.webm"));
    let mut idx = 1;
    while webm_dest.exists() {
        webm_dest = dir.join(format!("{stem}_{idx}.webm"));
        idx += 1;
    }
    storage::write_atomic_bytes(&webm_dest, video_bytes)?;

    let mut final_path = webm_dest.clone();
    // Optional remux to MP4 if user selected MP4 and ffmpeg is installed (silent, CREATE_NO_WINDOW).
    if settings.video_format.eq_ignore_ascii_case("mp4") {
        let mp4_dest = webm_dest.with_extension("mp4");
        #[cfg(target_os = "windows")]
        let remux_ok = {
            use std::os::windows::process::CommandExt;
            const CREATE_NO_WINDOW: u32 = 0x0800_0000;
            std::process::Command::new("ffmpeg")
                .args(["-y", "-i"])
                .arg(&webm_dest)
                .args(["-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-c:a", "aac", "-movflags", "+faststart"])
                .arg(&mp4_dest)
                .creation_flags(CREATE_NO_WINDOW)
                .status()
                .map(|s| s.success() && mp4_dest.exists())
                .unwrap_or(false)
        };
        #[cfg(not(target_os = "windows"))]
        let remux_ok = false;

        if remux_ok {
            let _ = fs::remove_file(&webm_dest);
            final_path = mp4_dest;
        }
    }

    if let Some(poster) = poster_png.filter(|b| !b.is_empty()) {
        let poster_dest = final_path.with_extension("poster.png");
        let _ = storage::write_atomic_bytes(&poster_dest, poster);
    }

    let rel = final_path.strip_prefix(&root).unwrap_or(&final_path).to_string_lossy().replace('\\', "/");
    let mut metas = storage::load_media_meta();
    metas.insert(
        meta_key("videos", &rel),
        MediaItemMeta {
            rel_path: rel.clone(),
            game_id: game_id.to_string(),
            game_title: game_title.to_string(),
            duration_secs,
            captured_at: Utc::now().to_rfc3339(),
            ..Default::default()
        },
    );
    let _ = storage::save_media_meta(&metas);
    Ok(rel)
}

pub fn create_folder(settings: &AppSettings, kind: &str, parent_rel: &str, name: &str) -> Result<String, String> {
    let root = root_for_kind(settings, kind);
    let parent = safe_rel_path(&root, parent_rel)?;
    let safe_name = storage::sanitize_filename_segment(name, "New Folder");
    let dest = parent.join(&safe_name);
    fs::create_dir_all(&dest).map_err(|e| e.to_string())?;
    Ok(dest.strip_prefix(&root).unwrap_or(&dest).to_string_lossy().replace('\\', "/"))
}

pub fn rename_item(settings: &AppSettings, kind: &str, rel_path: &str, new_name: &str) -> Result<String, String> {
    let root = root_for_kind(settings, kind);
    let src = safe_rel_path(&root, rel_path)?;
    if !src.exists() {
        return Err("Item not found".to_string());
    }
    let parent = src.parent().ok_or_else(|| "Invalid parent".to_string())?;
    let mut clean = storage::sanitize_filename_segment(new_name, "renamed");
    if src.is_file() {
        if let Some(ext) = src.extension().and_then(|e| e.to_str()) {
            let dot_ext = format!(".{}", ext.to_ascii_lowercase());
            if !clean.to_ascii_lowercase().ends_with(&dot_ext) {
                clean.push_str(&dot_ext);
            }
        }
    }
    let dst = parent.join(&clean);
    fs::rename(&src, &dst).map_err(|e| e.to_string())?;
    if src.is_file() && kind == "videos" {
        let old_p = src.with_extension("poster.png");
        if old_p.exists() {
            let _ = fs::rename(&old_p, dst.with_extension("poster.png"));
        }
    }
    let old_rel = rel_path.replace('\\', "/").trim_matches('/').to_string();
    let new_rel = dst.strip_prefix(&root).unwrap_or(&dst).to_string_lossy().replace('\\', "/");
    let mut metas = storage::load_media_meta();
    if let Some(mut m) = metas.remove(&meta_key(kind, &old_rel)) {
        m.rel_path = new_rel.clone();
        metas.insert(meta_key(kind, &new_rel), m);
        let _ = storage::save_media_meta(&metas);
    }
    Ok(new_rel)
}

pub fn move_item(settings: &AppSettings, kind: &str, rel_path: &str, target_folder_rel: &str) -> Result<String, String> {
    let root = root_for_kind(settings, kind);
    let src = safe_rel_path(&root, rel_path)?;
    let dst_dir = safe_rel_path(&root, target_folder_rel)?;
    if !src.exists() {
        return Err("Source not found".to_string());
    }
    fs::create_dir_all(&dst_dir).map_err(|e| e.to_string())?;
    let fname = src.file_name().ok_or_else(|| "Invalid file name".to_string())?;
    let dst = dst_dir.join(fname);
    if src == dst {
        return Ok(rel_path.to_string());
    }
    fs::rename(&src, &dst).map_err(|e| e.to_string())?;
    if src.is_file() && kind == "videos" {
        let old_p = src.with_extension("poster.png");
        if old_p.exists() {
            let _ = fs::rename(&old_p, dst.with_extension("poster.png"));
        }
    }
    let old_rel = rel_path.replace('\\', "/").trim_matches('/').to_string();
    let new_rel = dst.strip_prefix(&root).unwrap_or(&dst).to_string_lossy().replace('\\', "/");
    let mut metas = storage::load_media_meta();
    if let Some(mut m) = metas.remove(&meta_key(kind, &old_rel)) {
        m.rel_path = new_rel.clone();
        metas.insert(meta_key(kind, &new_rel), m);
        let _ = storage::save_media_meta(&metas);
    }
    Ok(new_rel)
}

pub fn delete_item(settings: &AppSettings, kind: &str, rel_path: &str) -> Result<(), String> {
    let root = root_for_kind(settings, kind);
    let src = safe_rel_path(&root, rel_path)?;
    if src == root {
        return Err("Cannot delete root folder".to_string());
    }
    if src.is_dir() {
        fs::remove_dir_all(&src).map_err(|e| e.to_string())?;
    } else if src.is_file() {
        fs::remove_file(&src).map_err(|e| e.to_string())?;
        if kind == "videos" {
            let _ = fs::remove_file(src.with_extension("poster.png"));
        }
    }
    let mut metas = storage::load_media_meta();
    metas.remove(&meta_key(kind, rel_path));
    let _ = storage::save_media_meta(&metas);
    Ok(())
}

pub fn update_meta(
    settings: &AppSettings,
    kind: &str,
    rel_path: &str,
    tags: Option<Vec<String>>,
    note: Option<String>,
    favorite: Option<bool>,
) -> Result<MediaItemMeta, String> {
    let root = root_for_kind(settings, kind);
    let _ = safe_rel_path(&root, rel_path)?;
    let key = meta_key(kind, rel_path);
    let mut metas = storage::load_media_meta();
    let entry = metas.entry(key).or_insert_with(|| MediaItemMeta {
        rel_path: rel_path.replace('\\', "/").trim_matches('/').to_string(),
        captured_at: Utc::now().to_rfc3339(),
        ..Default::default()
    });
    if let Some(t) = tags {
        entry.tags = t;
    }
    if let Some(n) = note {
        entry.note = n;
    }
    if let Some(f) = favorite {
        entry.favorite = f;
    }
    let out = entry.clone();
    storage::save_media_meta(&metas)?;
    Ok(out)
}

pub fn resolve_file_for_serve(settings: &AppSettings, kind: &str, rel_path: &str) -> Result<PathBuf, String> {
    let root = root_for_kind(settings, kind);
    let p = safe_rel_path(&root, rel_path)?;
    if !p.is_file() {
        return Err("Not a file".to_string());
    }
    Ok(p)
}
