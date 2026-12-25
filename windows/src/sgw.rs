use std::fs::{self, File};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::time::Duration;

use futures_util::StreamExt;
use serde_json::Value;

use crate::models::SgwGame;
use crate::storage;

const SGW_BASE: &str = "https://stormgamesworld.ru";

#[derive(Clone)]
pub struct SgwClient {
    http: reqwest::Client,
}

impl SgwClient {
    pub fn new(http: reqwest::Client) -> Self {
        Self { http }
    }

    pub async fn fetch_platforms(&self) -> Result<Vec<Value>, String> {
        let url = format!("{SGW_BASE}/api/platforms?all=1");
        let resp = self
            .http
            .get(&url)
            .timeout(Duration::from_secs(12))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| format!("SGW platforms request failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("SGW HTTP {}", resp.status()));
        }
        let val: Value = resp.json().await.map_err(|e| e.to_string())?;
        let arr = val
            .as_array()
            .cloned()
            .or_else(|| val.get("platforms").and_then(|v| v.as_array()).cloned())
            .or_else(|| val.get("items").and_then(|v| v.as_array()).cloned())
            .unwrap_or_default();
        Ok(arr)
    }

    pub async fn fetch_games(&self, platform_id: Option<&str>, translated_only: bool) -> Result<Vec<SgwGame>, String> {
        let pid = platform_id.unwrap_or("").trim();
        let url = if translated_only {
            if pid.is_empty() {
                format!("{SGW_BASE}/api/translations?mode=games&onlyTranslated=true")
            } else {
                format!("{SGW_BASE}/api/translations?mode=games&platformId={}&onlyTranslated=true", url_encode(pid))
            }
        } else if pid.is_empty() {
            format!("{SGW_BASE}/api/games")
        } else {
            format!("{SGW_BASE}/api/games?platformId={}", url_encode(pid))
        };

        let resp = self
            .http
            .get(&url)
            .timeout(Duration::from_secs(15))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| format!("SGW catalog request failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("SGW HTTP {}", resp.status()));
        }
        let val: Value = resp.json().await.map_err(|e| e.to_string())?;
        let arr = val
            .as_array()
            .or_else(|| val.get("games").and_then(|v| v.as_array()))
            .or_else(|| val.get("items").and_then(|v| v.as_array()))
            .or_else(|| val.get("data").and_then(|v| v.as_array()))
            .map(|v| v.as_slice())
            .unwrap_or(&[]);

        Ok(arr.iter().filter_map(parse_sgw_game).collect())
    }

    pub async fn download_game<F>(
        &self,
        game_id: &str,
        release_id: Option<&str>,
        suggested_name: &str,
        mut on_progress: F,
    ) -> Result<PathBuf, String>
    where
        F: FnMut(u64, u64, u8),
    {
        let dl_url = if let Some(rid) = release_id.filter(|s| !s.trim().is_empty()) {
            format!("{SGW_BASE}/dl/{}", url_encode(rid.trim()))
        } else {
            format!("{SGW_BASE}/api/games/{}/download", url_encode(game_id.trim()))
        };
        if !is_allowed_sgw_url(&dl_url) {
            return Err("Blocked untrusted SGW download URL".to_string());
        }

        let resp = self
            .http
            .get(&dl_url)
            .timeout(Duration::from_secs(600))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| format!("SGW download failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("SGW download HTTP {}", resp.status()));
        }
        if !is_allowed_sgw_url(resp.url().as_str()) {
            return Err("Blocked redirect to untrusted download host".to_string());
        }

        let header_name = resp
            .headers()
            .get(reqwest::header::CONTENT_DISPOSITION)
            .and_then(|v| v.to_str().ok())
            .and_then(parse_content_disposition_filename);
        let raw_name = header_name
            .as_deref()
            .filter(|s| !s.trim().is_empty())
            .unwrap_or(suggested_name);
        let safe_name = sanitize_filename(raw_name, &format!("{game_id}.zip"));

        let dest = storage::roms_dir().join(&safe_name);
        let part = dest.with_extension(format!("part.{}", std::process::id()));
        let total = resp.content_length().unwrap_or(0);
        let mut f = File::create(&part).map_err(|e| format!("Create .part failed: {e}"))?;
        let mut stream = resp.bytes_stream();
        let mut downloaded: u64 = 0;
        let mut last_pct: u8 = 255;

        while let Some(chunk) = stream.next().await {
            let bytes = chunk.map_err(|e| format!("Download stream error: {e}"))?;
            if let Err(e) = f.write_all(&bytes) {
                let _ = fs::remove_file(&part);
                return Err(format!("Write error: {e}"));
            }
            downloaded = downloaded.saturating_add(bytes.len() as u64);
            let pct = if total > 0 {
                ((downloaded as f64 / total as f64) * 100.0).min(100.0) as u8
            } else {
                0
            };
            if pct != last_pct {
                last_pct = pct;
                on_progress(downloaded, total, pct);
            }
        }
        f.flush().map_err(|e| e.to_string())?;
        drop(f);

        if dest.exists() {
            let _ = fs::remove_file(&dest);
        }
        fs::rename(&part, &dest).map_err(|e| {
            let _ = fs::remove_file(&part);
            format!("Atomic rename failed: {e}")
        })?;

        // Auto-extract zip packages into a per-game subfolder when possible.
        if dest
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| e.eq_ignore_ascii_case("zip"))
            .unwrap_or(false)
        {
            if let Ok(extracted) = extract_zip_safe(&dest) {
                if let Some(first_rom) = pick_primary_rom(&extracted) {
                    return Ok(first_rom);
                }
            }
        }
        Ok(dest)
    }

    #[allow(dead_code)]
    pub async fn cache_cover(&self, id: &str, url: &str) -> Result<PathBuf, String> {
        let safe_id = storage::sanitize_id(id);
        let dest = storage::covers_dir().join(format!("{safe_id}.png"));
        if dest.exists() {
            return Ok(dest);
        }
        let abs = if url.starts_with('/') {
            format!("{SGW_BASE}{url}")
        } else {
            url.to_string()
        };
        if !abs.starts_with("https://") {
            return Err("Only HTTPS covers allowed".to_string());
        }
        let resp = self
            .http
            .get(&abs)
            .timeout(Duration::from_secs(12))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !resp.status().is_success() {
            return Err(format!("Cover HTTP {}", resp.status()));
        }
        let bytes = resp.bytes().await.map_err(|e| e.to_string())?;
        if bytes.len() > 8 * 1024 * 1024 {
            return Err("Cover image too large".to_string());
        }
        storage::write_atomic_bytes(&dest, &bytes)?;
        Ok(dest)
    }
}

fn ua() -> String {
    format!("{}/{}", crate::spec::APP_NAME.replace(' ', "-"), env!("CARGO_PKG_VERSION"))
}

fn is_allowed_sgw_url(raw: &str) -> bool {
    let Ok(u) = url::Url::parse(raw.trim()) else {
        return false;
    };
    if u.scheme() != "https" {
        return false;
    }
    matches!(
        u.host_str().map(|h| h.to_ascii_lowercase()).as_deref(),
        Some("stormgamesworld.ru") | Some("github.com") | Some("objects.githubusercontent.com") | Some("release-assets.githubusercontent.com")
    )
}

fn url_encode(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for b in raw.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

fn parse_content_disposition_filename(cd: &str) -> Option<String> {
    for part in cd.split(';') {
        let p = part.trim();
        if let Some(rest) = p.strip_prefix("filename=").or_else(|| p.strip_prefix("FILENAME=")) {
            return Some(rest.trim_matches('"').trim().to_string());
        }
    }
    None
}

fn sanitize_filename(raw: &str, fallback: &str) -> String {
    let base = raw.rsplit(['/', '\\']).next().unwrap_or(fallback);
    let cleaned: String = base
        .chars()
        .filter(|c| !c.is_control() && !matches!(*c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|'))
        .take(140)
        .collect();
    let trimmed = cleaned.trim().trim_start_matches('.');
    if trimmed.is_empty() {
        fallback.to_string()
    } else {
        trimmed.to_string()
    }
}

fn parse_sgw_game(v: &Value) -> Option<SgwGame> {
    let id = v
        .get("id")
        .or_else(|| v.get("gameId"))
        .map(|x| {
            if let Some(s) = x.as_str() {
                s.to_string()
            } else if let Some(n) = x.as_u64() {
                n.to_string()
            } else {
                String::new()
            }
        })
        .unwrap_or_default();
    let title = v
        .get("title")
        .or_else(|| v.get("name"))
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    if id.is_empty() && title.is_empty() {
        return None;
    }
    let cover_raw = v
        .get("coverUrl")
        .or_else(|| v.get("cover_url"))
        .or_else(|| v.get("cover"))
        .and_then(|x| x.as_str())
        .unwrap_or("");
    let cover_url = if cover_raw.starts_with('/') {
        format!("{SGW_BASE}{cover_raw}")
    } else {
        cover_raw.to_string()
    };
    let release_id = v
        .get("releaseId")
        .or_else(|| v.get("release_id"))
        .and_then(|x| x.as_str().map(|s| s.to_string()).or_else(|| x.as_u64().map(|n| n.to_string())));

    Some(SgwGame {
        id: if id.is_empty() { storage::sanitize_id(&title) } else { id },
        release_id,
        title,
        original_title: v.get("originalTitle").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        platform_id: v
            .get("platformId")
            .or_else(|| v.get("platform_id"))
            .map(|x| x.as_str().map(|s| s.to_string()).unwrap_or_else(|| x.to_string()))
            .unwrap_or_default(),
        platform_name: v
            .get("platform")
            .and_then(|p| p.get("name").and_then(|x| x.as_str()).or_else(|| p.as_str()))
            .or_else(|| v.get("platformName").and_then(|x| x.as_str()))
            .unwrap_or("")
            .to_string(),
        year: v.get("year").map(|x| x.as_str().map(|s| s.to_string()).or_else(|| x.as_u64().map(|n| n.to_string())).unwrap_or_default()),
        developer: v.get("developer").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        genre: v.get("genre").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        description: v.get("description").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        cover_url,
        download_url: v
            .get("downloadUrl")
            .or_else(|| v.get("download_url"))
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        size_bytes: v.get("sizeBytes").or_else(|| v.get("size")).and_then(|x| x.as_u64()).unwrap_or(0),
        file_name: v.get("fileName").or_else(|| v.get("file_name")).and_then(|x| x.as_str()).unwrap_or("").to_string(),
        is_translated: v
            .get("isTranslated")
            .or_else(|| v.get("translated"))
            .and_then(|x| x.as_bool())
            .unwrap_or_else(|| {
                v.get("textLangs")
                    .and_then(|a| a.as_array())
                    .map(|arr| {
                        arr.iter().any(|item| {
                            item.as_str()
                                .map(|s| s.eq_ignore_ascii_case("RUS") || s.eq_ignore_ascii_case("RU"))
                                .unwrap_or(false)
                        })
                    })
                    .unwrap_or(false)
            }),
        translation_author: v.get("translationAuthor").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        translation_version: v.get("translationVersion").and_then(|x| x.as_str()).unwrap_or("").to_string(),
    })
}

fn extract_zip_safe(zip_path: &Path) -> Result<Vec<PathBuf>, String> {
    let file = File::open(zip_path).map_err(|e| e.to_string())?;
    let mut archive = zip::ZipArchive::new(file).map_err(|e| e.to_string())?;
    let stem = zip_path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("game");
    let out_dir = storage::roms_dir().join(storage::sanitize_id(stem));
    fs::create_dir_all(&out_dir).map_err(|e| e.to_string())?;
    let mut files = Vec::new();
    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
        let Some(rel) = entry.enclosed_name() else {
            continue;
        };
        let target = out_dir.join(rel);
        if entry.is_dir() {
            let _ = fs::create_dir_all(&target);
            continue;
        }
        if let Some(parent) = target.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let mut out_f = File::create(&target).map_err(|e| e.to_string())?;
        std::io::copy(&mut entry, &mut out_f).map_err(|e| e.to_string())?;
        files.push(target);
    }
    Ok(files)
}

fn pick_primary_rom(files: &[PathBuf]) -> Option<PathBuf> {
    for meta_ext in ["m3u", "cue", "gdi", "chd"] {
        if let Some(p) = files.iter().find(|p| crate::library::file_ext_lower(p) == meta_ext) {
            return Some(p.clone());
        }
    }
    let allowed = crate::library::allowed_extensions();
    files
        .iter()
        .find(|p| allowed.contains(&crate::library::file_ext_lower(p)))
        .cloned()
        .or_else(|| files.first().cloned())
}
