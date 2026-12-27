use std::collections::{HashMap, HashSet};
use std::fs::{self, File};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use futures_util::future::join_all;
use futures_util::StreamExt;
use serde_json::Value;

use crate::models::SgwGame;
use crate::spec;
use crate::storage;

const SGW_BASE: &str = "https://stormgamesworld.ru";
const CACHE_TTL: Duration = Duration::from_secs(15 * 60);

struct CachedCatalog {
    fetched_at: Instant,
    games: Vec<SgwGame>,
}

#[derive(Clone)]
pub struct SgwClient {
    http: reqwest::Client,
    cache: Arc<Mutex<HashMap<String, CachedCatalog>>>,
}

impl SgwClient {
    pub fn new(http: reqwest::Client) -> Self {
        Self {
            http,
            cache: Arc::new(Mutex::new(HashMap::new())),
        }
    }

    pub fn allowed_platform_ids() -> HashSet<u32> {
        spec::SPEC.sgw_platform_ids.iter().copied().collect()
    }

    pub async fn fetch_platforms(&self) -> Result<Vec<Value>, String> {
        let allowed = Self::allowed_platform_ids();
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

        // Strictly restrict platforms to those supported by this emulator (Item 1).
        let filtered: Vec<Value> = arr
            .into_iter()
            .filter(|p| {
                p.get("id")
                    .and_then(|x| x.as_u64().or_else(|| x.as_str().and_then(|s| s.parse().ok())))
                    .map(|id| allowed.contains(&(id as u32)))
                    .unwrap_or(false)
            })
            .collect();
        Ok(filtered)
    }

    pub async fn fetch_games(
        &self,
        platform_id: Option<&str>,
        translated_only: bool,
    ) -> Result<Vec<SgwGame>, String> {
        self.fetch_games_opts(platform_id, translated_only, false).await
    }

    pub async fn fetch_games_opts(
        &self,
        platform_id: Option<&str>,
        translated_only: bool,
        force_refresh: bool,
    ) -> Result<Vec<SgwGame>, String> {
        let allowed = Self::allowed_platform_ids();
        let pid_clean = platform_id.unwrap_or("").trim();
        let target_ids: Vec<u32> = if pid_clean.is_empty() || pid_clean.eq_ignore_ascii_case("all") {
            spec::SPEC.sgw_platform_ids.to_vec()
        } else if let Ok(id) = pid_clean.parse::<u32>() {
            if !allowed.contains(&id) {
                return Ok(Vec::new());
            }
            vec![id]
        } else {
            // Try matching by name against allowed platform list; otherwise return empty.
            spec::SPEC.sgw_platform_ids.to_vec()
        };

        let cache_key = format!(
            "{}|{}",
            if pid_clean.is_empty() { "all" } else { pid_clean },
            if translated_only { "tr" } else { "all" }
        );
        if !force_refresh {
            if let Ok(g) = self.cache.lock() {
                if let Some(entry) = g.get(&cache_key) {
                    if entry.fetched_at.elapsed() < CACHE_TTL {
                        return Ok(entry.games.clone());
                    }
                }
            }
        }

        // Fetch strictly per emulator platformId in bounded chunks of 4.
        let mut combined: Vec<SgwGame> = Vec::new();
        let mut seen: HashSet<(String, String)> = HashSet::new();
        let mut last_err: Option<String> = None;

        for chunk in target_ids.chunks(4) {
            let futs = chunk.iter().map(|&pid| {
                let http = self.http.clone();
                async move {
                    let url = if translated_only {
                        format!(
                            "{SGW_BASE}/api/translations?mode=games&platformId={pid}&onlyTranslated=true"
                        )
                    } else {
                        format!("{SGW_BASE}/api/games?platformId={pid}&limit=200")
                    };
                    fetch_one_platform_url(&http, &url, pid).await
                }
            });
            for res in join_all(futs).await {
                match res {
                    Ok(games) => {
                        for game in games {
                            // Hard defensive filter: never let a foreign platform leak in.
                            let Ok(num_pid) = game.platform_id.parse::<u32>() else {
                                continue;
                            };
                            if !allowed.contains(&num_pid) {
                                continue;
                            }
                            let key = (game.platform_id.clone(), game.id.clone());
                            if seen.insert(key) {
                                combined.push(game);
                            }
                        }
                    }
                    Err(e) => last_err = Some(e),
                }
            }
        }

        // If user passed a platform name string, narrow results to that exact name.
        if !pid_clean.is_empty()
            && !pid_clean.eq_ignore_ascii_case("all")
            && pid_clean.parse::<u32>().is_err()
        {
            let pl = pid_clean.to_ascii_lowercase();
            combined.retain(|g| g.platform_name.to_ascii_lowercase() == pl);
        }

        if combined.is_empty() {
            if let Some(err) = last_err {
                return Err(err);
            }
        } else {
            // Sort popular first (downloads desc, translated first, title asc).
            combined.sort_by(|a, b| {
                b.is_translated
                    .cmp(&a.is_translated)
                    .then_with(|| b.downloads.cmp(&a.downloads))
                    .then_with(|| a.title.to_ascii_lowercase().cmp(&b.title.to_ascii_lowercase()))
            });
            if let Ok(mut g) = self.cache.lock() {
                g.insert(
                    cache_key,
                    CachedCatalog {
                        fetched_at: Instant::now(),
                        games: combined.clone(),
                    },
                );
            }
        }

        Ok(combined)
    }

    pub async fn fetch_proxy_image(&self, raw_url: &str) -> Result<(Vec<u8>, String), String> {
        let abs = normalize_remote_image_url(raw_url)?;
        if !is_allowed_image_url(&abs) {
            return Err("Blocked untrusted cover host".to_string());
        }
        let cache_key = crate::metadata::md5_hex(abs.as_bytes());
        let cache_dir = storage::cache_dir().join("sgw_covers");
        let _ = fs::create_dir_all(&cache_dir);
        let cache_path = cache_dir.join(format!("{cache_key}.bin"));
        let mime_path = cache_dir.join(format!("{cache_key}.mime"));
        if cache_path.exists() {
            if let Ok(bytes) = fs::read(&cache_path) {
                let mime = fs::read_to_string(&mime_path).unwrap_or_else(|_| "image/webp".to_string());
                return Ok((bytes, mime));
            }
        }

        let resp = self
            .http
            .get(&abs)
            .timeout(Duration::from_secs(12))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| format!("Image fetch failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("Image HTTP {}", resp.status()));
        }
        let mime = resp
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("image/webp")
            .split(';')
            .next()
            .unwrap_or("image/webp")
            .trim()
            .to_string();
        let bytes = resp.bytes().await.map_err(|e| e.to_string())?;
        if bytes.is_empty() || bytes.len() > 8 * 1024 * 1024 {
            return Err("Invalid image size".to_string());
        }
        let _ = storage::write_atomic_bytes(&cache_path, &bytes);
        let _ = storage::write_atomic_bytes(&mime_path, mime.as_bytes());
        Ok((bytes.to_vec(), mime))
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

    pub async fn cache_cover_to_path(&self, dest: &Path, url: &str) -> Result<PathBuf, String> {
        let (bytes, _) = self.fetch_proxy_image(url).await?;
        storage::write_atomic_bytes(dest, &bytes)?;
        Ok(dest.to_path_buf())
    }
}

async fn fetch_one_platform_url(
    http: &reqwest::Client,
    url: &str,
    expected_pid: u32,
) -> Result<Vec<SgwGame>, String> {
    let resp = http
        .get(url)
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

    Ok(arr
        .iter()
        .filter_map(|item| parse_sgw_game(item, expected_pid))
        .collect())
}

fn ua() -> String {
    format!("{}/{}", spec::APP_NAME.replace(' ', "-"), env!("CARGO_PKG_VERSION"))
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
        Some("stormgamesworld.ru")
            | Some("github.com")
            | Some("objects.githubusercontent.com")
            | Some("release-assets.githubusercontent.com")
    )
}

fn is_allowed_image_url(raw: &str) -> bool {
    let Ok(u) = url::Url::parse(raw.trim()) else {
        return false;
    };
    if u.scheme() != "https" {
        return false;
    }
    matches!(
        u.host_str().map(|h| h.to_ascii_lowercase()).as_deref(),
        Some("stormgamesworld.ru")
            | Some("thumbnails.libretro.com")
            | Some("media.retroachievements.org")
    )
}

pub fn normalize_remote_image_url(raw: &str) -> Result<String, String> {
    let t = raw.trim();
    if t.is_empty() {
        return Err("Empty URL".to_string());
    }
    if t.starts_with('/') {
        let enc_path = encode_url_path(t);
        return Ok(format!("{SGW_BASE}{enc_path}"));
    }
    if let Ok(u) = url::Url::parse(t) {
        return Ok(u.to_string());
    }
    Err("Invalid URL".to_string())
}

pub fn encode_url_path(path: &str) -> String {
    path.split('/')
        .map(|seg| {
            let mut out = String::with_capacity(seg.len());
            for b in seg.bytes() {
                if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
                    out.push(b as char);
                } else {
                    out.push_str(&format!("%{b:02X}"));
                }
            }
            out
        })
        .collect::<Vec<_>>()
        .join("/")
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
        if let Some(rest) = p
            .strip_prefix("filename=")
            .or_else(|| p.strip_prefix("FILENAME="))
        {
            return Some(rest.trim_matches('"').trim().to_string());
        }
    }
    None
}

fn sanitize_filename(raw: &str, fallback: &str) -> String {
    let base = raw.rsplit(['/', '\\']).next().unwrap_or(fallback);
    let cleaned: String = base
        .chars()
        .filter(|c| {
            !c.is_control() && !matches!(*c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|')
        })
        .take(140)
        .collect();
    let trimmed = cleaned.trim().trim_start_matches('.');
    if trimmed.is_empty() {
        fallback.to_string()
    } else {
        trimmed.to_string()
    }
}

fn extract_region_token(raw: &str) -> Option<&'static str> {
    let mut rest = raw;
    while let Some(open) = rest.find('[') {
        let after = &rest[open + 1..];
        let Some(close) = after.find(']') else {
            break;
        };
        let token = after[..close].trim().to_ascii_uppercase();
        match token.as_str() {
            "US" | "USA" => return Some("US"),
            "EU" | "EUR" | "EUROPE" => return Some("EU"),
            "JP" | "JPN" | "JAPAN" => return Some("JP"),
            "RU" | "RUS" | "RUSSIA" => return Some("RU"),
            "W" | "WORLD" => return Some("WORLD"),
            _ => {}
        }
        rest = &after[close + 1..];
    }
    None
}

fn json_str_vec(v: &Value, key: &str) -> Vec<String> {
    v.get(key)
        .and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|it| it.as_str().map(|s| s.trim().to_string()))
                .filter(|s| !s.is_empty())
                .collect()
        })
        .unwrap_or_default()
}

fn strip_html_clean(raw: &str) -> String {
    if raw.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(raw.len());
    let mut in_tag = false;
    for ch in raw.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            '\u{2012}'..='\u{2015}' => if !in_tag { out.push('-'); },
            _ => if !in_tag { out.push(ch); },
        }
    }
    out.replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&mdash;", "-")
        .replace("&ndash;", "-")
        .trim()
        .to_string()
}

fn parse_sgw_game(v: &Value, expected_pid: u32) -> Option<SgwGame> {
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
        .or_else(|| v.get("correctTitle"))
        .or_else(|| v.get("name"))
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .trim()
        .to_string();
    if id.is_empty() && title.is_empty() {
        return None;
    }

    let raw_pid = v
        .get("platformId")
        .or_else(|| v.get("platform_id"))
        .map(|x| {
            if let Some(n) = x.as_u64() {
                n.to_string()
            } else if let Some(s) = x.as_str() {
                s.trim().to_string()
            } else {
                String::new()
            }
        })
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| expected_pid.to_string());

    let cover_raw = v
        .get("coverUrl")
        .or_else(|| v.get("cover_url"))
        .or_else(|| v.get("cover"))
        .and_then(|x| x.as_str())
        .unwrap_or("");
    let cover_url = if cover_raw.trim().is_empty() {
        String::new()
    } else if cover_raw.starts_with('/') {
        format!("{SGW_BASE}{}", encode_url_path(cover_raw))
    } else {
        normalize_remote_image_url(cover_raw).unwrap_or_default()
    };

    let release_id = v
        .get("releaseId")
        .or_else(|| v.get("release_id"))
        .and_then(|x| {
            x.as_str()
                .map(|s| s.to_string())
                .or_else(|| x.as_u64().map(|n| n.to_string()))
        });

    let genres = json_str_vec(v, "genres");
    let mut regions = json_str_vec(v, "regions");
    let editions = json_str_vec(v, "editions");
    let text_langs = json_str_vec(v, "textLangs");
    let voice_langs = json_str_vec(v, "voiceLangs");
    let original_title_clean = v
        .get("originalTitle")
        .or_else(|| v.get("finalTitle"))
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .replace(['\u{2012}', '\u{2013}', '\u{2014}', '\u{2015}'], "-");
    if regions.is_empty() {
        if let Some(reg) = extract_region_token(&original_title_clean) {
            regions.push(reg.to_string());
        }
    }

    let release_date = v
        .get("releaseDate")
        .or_else(|| v.get("release_date"))
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    let year = v
        .get("year")
        .map(|x| {
            x.as_str()
                .map(|s| s.to_string())
                .or_else(|| x.as_u64().map(|n| n.to_string()))
                .unwrap_or_default()
        })
        .filter(|s| !s.is_empty())
        .or_else(|| {
            if release_date.len() >= 4 {
                let tail: String = release_date.chars().rev().take(4).collect::<Vec<_>>().into_iter().rev().collect();
                if tail.chars().all(|c| c.is_ascii_digit()) {
                    return Some(tail);
                }
            }
            None
        });

    let is_translated = v
        .get("isTranslated")
        .or_else(|| v.get("translated"))
        .and_then(|x| x.as_bool())
        .unwrap_or_else(|| {
            text_langs.iter().any(|s| {
                s.eq_ignore_ascii_case("RUS") || s.eq_ignore_ascii_case("RU")
            })
        });

    let mut translation_author = v
        .get("translationAuthor")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    let mut translation_version = v
        .get("translationVersion")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    if translation_author.is_empty() {
        if let Some(mods) = v.get("mods").and_then(|x| x.as_array()) {
            for m in mods {
                let desc = m.get("description").and_then(|x| x.as_str()).unwrap_or("");
                if !desc.is_empty() && desc.to_ascii_lowercase().contains("rus") || m.get("lang").and_then(|x| x.as_str()).map(|s| s.eq_ignore_ascii_case("RUS")).unwrap_or(false) {
                    translation_author = m.get("name").and_then(|x| x.as_str()).unwrap_or("").to_string();
                    if translation_version.is_empty() {
                        translation_version = m.get("version").and_then(|x| x.as_str()).unwrap_or("").to_string();
                    }
                    break;
                }
            }
        }
    }

    let raw_desc = v
        .get("description")
        .or_else(|| v.get("adminComment"))
        .and_then(|x| x.as_str())
        .unwrap_or("");

    let genre = v
        .get("genre")
        .and_then(|x| x.as_str())
        .map(|s| s.to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| genres.join(", "));

    Some(SgwGame {
        id: if id.is_empty() {
            storage::sanitize_id(&title)
        } else {
            id
        },
        release_id,
        title: title.replace(['\u{2012}', '\u{2013}', '\u{2014}', '\u{2015}'], "-"),
        original_title: original_title_clean,
        platform_id: raw_pid,
        platform_name: v
            .get("platform")
            .and_then(|p| p.get("name").and_then(|x| x.as_str()).or_else(|| p.as_str()))
            .or_else(|| v.get("platformName").and_then(|x| x.as_str()))
            .unwrap_or("")
            .to_string(),
        year,
        release_date,
        developer: v.get("developer").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        publisher: v.get("publisher").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        franchise: v.get("franchise").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        players_count: v
            .get("playersCount")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        genre,
        genres,
        regions,
        editions,
        text_langs,
        voice_langs,
        version: v
            .get("version")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .trim_start_matches(['v', 'V'])
            .to_string(),
        code_name: v.get("codeName").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        serial_id: v.get("serialId").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        description: strip_html_clean(raw_desc),
        cover_url,
        download_url: v
            .get("downloadUrl")
            .or_else(|| v.get("download_url"))
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        size_bytes: v
            .get("fileSizeBytes")
            .or_else(|| v.get("sizeBytes"))
            .or_else(|| v.get("size"))
            .and_then(|x| x.as_u64())
            .unwrap_or(0),
        file_name: v
            .get("fileName")
            .or_else(|| v.get("file_name"))
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        file_exists: v.get("fileExists").and_then(|x| x.as_bool()).unwrap_or(false),
        has_ra: v.get("retroachievements").and_then(|x| x.as_bool()).unwrap_or(false),
        ra_url: v
            .get("retroachievementsUrl")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        downloads: v.get("downloads").and_then(|x| x.as_u64()).unwrap_or(0),
        is_translated,
        translation_author,
        translation_version: translation_version.trim_start_matches(['v', 'V']).to_string(),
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
        if let Some(p) = files
            .iter()
            .find(|p| crate::library::file_ext_lower(p) == meta_ext)
        {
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


// ---------- Wave 2: Live SGW Walkthrough, Bosses, Secrets, Cheats, Mods & Maps ----------
const WALKTHROUGH_TTL_SECS: u64 = 7 * 24 * 60 * 60;

pub fn clean_game_title(raw: &str) -> String {
    let mut s = raw.trim().to_string();
    // Strip common ROM extensions
    for ext in [
        ".nes", ".fds", ".unf", ".unif", ".sfc", ".smc", ".md", ".gen", ".bin", ".sms", ".gg",
        ".gb", ".gbc", ".gba", ".pce", ".cue", ".chd", ".iso", ".gdi", ".cdi", ".z64", ".n64",
        ".v64", ".rvz", ".gcm", ".wud", ".wux", ".rpx", ".wua", ".nds", ".3ds", ".cia", ".zip",
        ".7z", ".rar", ".tap", ".tzx", ".dsk", ".j64", ".jag", ".a26", ".a78", ".lnx", ".exe",
    ] {
        if s.to_ascii_lowercase().ends_with(ext) && s.len() > ext.len() {
            s.truncate(s.len() - ext.len());
            break;
        }
    }
    // Remove (...) and [...] tags
    let re_parens = regex::Regex::new(r"\([^)]*\)|\[[^\]]*\]").ok();
    if let Some(re) = re_parens {
        s = re.replace_all(&s, " ").to_string();
    }
    // Normalize separators and collapse spaces
    s = s.replace('_', " ");
    let collapsed: Vec<&str> = s.split_whitespace().collect();
    let out = collapsed.join(" ");
    if out.is_empty() { raw.trim().to_string() } else { out }
}

fn walkthrough_cache_path(title: &str, platform: &str) -> PathBuf {
    let raw_key = format!("{}__{}", platform.to_ascii_lowercase(), clean_game_title(title).to_ascii_lowercase());
    let key = storage::sanitize_id(&raw_key);
    storage::walkthrough_cache_dir().join(format!("{key}.json"))
}

fn read_cached_walkthrough(path: &Path, max_age_secs: Option<u64>) -> Option<Value> {
    let meta = fs::metadata(path).ok()?;
    if let Some(max_age) = max_age_secs {
        let modified = meta.modified().ok()?;
        let age = modified.elapsed().ok()?;
        if age.as_secs() > max_age {
            return None;
        }
    }
    let raw = fs::read_to_string(path).ok()?;
    serde_json::from_str::<Value>(&raw).ok()
}

fn write_cached_walkthrough(path: &Path, val: &Value) {
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(bytes) = serde_json::to_vec_pretty(val) {
        let tmp = path.with_extension("json.tmp");
        if fs::write(&tmp, bytes).is_ok() {
            let _ = fs::rename(&tmp, path);
        }
    }
}

impl SgwClient {
    pub async fn fetch_walkthrough(
        &self,
        raw_title: &str,
        raw_platform: &str,
        game_id: Option<&str>,
        refresh: bool,
    ) -> Result<Value, String> {
        let clean_title = clean_game_title(raw_title);
        let platform = if raw_platform.trim().is_empty() {
            spec::SPEC.platforms.first().copied().unwrap_or("Retro").to_string()
        } else {
            raw_platform.trim().to_string()
        };
        let cache_path = walkthrough_cache_path(&clean_title, &platform);
        if !refresh {
            if let Some(mut cached) = read_cached_walkthrough(&cache_path, Some(WALKTHROUGH_TTL_SECS)) {
                if let Some(obj) = cached.as_object_mut() {
                    obj.insert("cached".to_string(), Value::Bool(true));
                }
                return Ok(cached);
            }
        }

        let mut wt_url = format!(
            "{SGW_BASE}/api/games/walkthrough?title={}&platform={}",
            url_encode(&clean_title),
            url_encode(&platform)
        );
        if let Some(gid) = game_id {
            if !gid.trim().is_empty() {
                wt_url.push_str(&format!("&gameId={}", url_encode(gid.trim())));
            }
        }
        if refresh {
            wt_url.push_str("&refresh=1");
        }

        let pid_opt = spec::SPEC.sgw_platform_ids.first().copied();
        let games_url = match pid_opt {
            Some(pid) => format!(
                "{SGW_BASE}/api/games?search={}&platformId={pid}&limit=5",
                url_encode(&clean_title)
            ),
            None => format!(
                "{SGW_BASE}/api/games?search={}&limit=5",
                url_encode(&clean_title)
            ),
        };
        let ai_url = format!(
            "{SGW_BASE}/api/games/ai-guide?title={}&platform={}",
            url_encode(&clean_title),
            url_encode(&platform)
        );

        let user_agent = ua();
        let http_wt = self.http.clone();
        let http_games = self.http.clone();
        let http_ai = self.http.clone();
        let ua_wt = user_agent.clone();
        let ua_games = user_agent.clone();
        let ua_ai = user_agent;

        let wt_fut = async move {
            let resp = http_wt
                .get(&wt_url)
                .timeout(Duration::from_secs(20))
                .header("User-Agent", ua_wt)
                .send()
                .await
                .map_err(|e| format!("SGW walkthrough request failed: {e}"))?;
            if !resp.status().is_success() {
                return Err(format!("SGW walkthrough HTTP {}", resp.status()));
            }
            resp.json::<Value>().await.map_err(|e| e.to_string())
        };

        let games_fut = async move {
            let resp = http_games
                .get(&games_url)
                .timeout(Duration::from_secs(8))
                .header("User-Agent", ua_games)
                .send()
                .await
                .ok()?;
            if !resp.status().is_success() {
                return None;
            }
            resp.json::<Value>().await.ok()
        };

        let ai_fut = async move {
            let resp = http_ai
                .get(&ai_url)
                .timeout(Duration::from_secs(8))
                .header("User-Agent", ua_ai)
                .send()
                .await
                .ok()?;
            if !resp.status().is_success() {
                return None;
            }
            resp.json::<Value>().await.ok()
        };

        let (wt_res, games_opt, ai_opt) = tokio::join!(wt_fut, games_fut, ai_fut);

        match wt_res {
            Ok(mut payload) => {
                if let Some(obj) = payload.as_object_mut() {
                    obj.entry("cleanTitle".to_string())
                        .or_insert_with(|| Value::String(clean_title.clone()));
                    // Enrich mods, manuals, RA link from /api/games catalog match
                    let mut extra_mods: Vec<Value> = Vec::new();
                    let mut extra_manuals: Vec<Value> = Vec::new();
                    if let Some(gv) = games_opt {
                        let arr = gv
                            .get("data")
                            .and_then(|v| v.as_array())
                            .or_else(|| gv.as_array());
                        if let Some(items) = arr {
                            let target_lc = clean_title.to_ascii_lowercase();
                            let best = items
                                .iter()
                                .find(|it| {
                                    let t1 = it.get("title").and_then(|v| v.as_str()).unwrap_or("").to_ascii_lowercase();
                                    let t2 = it.get("finalTitle").and_then(|v| v.as_str()).unwrap_or("").to_ascii_lowercase();
                                    t1 == target_lc || t2 == target_lc
                                })
                                .or_else(|| items.first());
                            if let Some(hit) = best {
                                if let Some(mods) = hit.get("mods").and_then(|v| v.as_array()) {
                                    extra_mods.extend(mods.iter().cloned());
                                }
                                if let Some(mans) = hit.get("manuals").and_then(|v| v.as_array()) {
                                    extra_manuals.extend(mans.iter().cloned());
                                }
                                if let Some(ra_url) = hit.get("retroachievementsUrl").and_then(|v| v.as_str()) {
                                    if !ra_url.is_empty() {
                                        obj.insert("retroachievementsUrl".to_string(), Value::String(ra_url.to_string()));
                                    }
                                }
                                if let Some(sgw_id) = hit.get("id") {
                                    obj.entry("sgwGameId".to_string()).or_insert_with(|| sgw_id.clone());
                                }
                            }
                        }
                    }
                    obj.insert("mods".to_string(), Value::Array(extra_mods));
                    if !extra_manuals.is_empty() {
                        let manuals_entry = obj
                            .entry("manuals".to_string())
                            .or_insert_with(|| Value::Array(Vec::new()));
                        if let Some(existing) = manuals_entry.as_array_mut() {
                            for m in extra_manuals {
                                let m_url = m.get("url").and_then(|v| v.as_str()).unwrap_or("");
                                let dup = !m_url.is_empty()
                                    && existing.iter().any(|e| e.get("url").and_then(|v| v.as_str()) == Some(m_url));
                                if !dup {
                                    existing.push(m);
                                }
                            }
                        }
                    }
                    // Enrich maps/checkpoints from /api/games/ai-guide
                    if let Some(ai) = ai_opt {
                        if let Some(maps) = ai.get("maps").and_then(|v| v.as_array()) {
                            obj.insert("maps".to_string(), Value::Array(maps.clone()));
                        }
                        if let Some(hint) = ai.get("proximityHint") {
                            obj.insert("proximityHint".to_string(), hint.clone());
                        }
                    }
                    obj.insert("cached".to_string(), Value::Bool(false));
                }
                write_cached_walkthrough(&cache_path, &payload);
                Ok(payload)
            }
            Err(err) => {
                if let Some(mut stale) = read_cached_walkthrough(&cache_path, None) {
                    if let Some(obj) = stale.as_object_mut() {
                        obj.insert("cached".to_string(), Value::Bool(true));
                        obj.insert("offlineFallback".to_string(), Value::Bool(true));
                    }
                    Ok(stale)
                } else {
                    Err(err)
                }
            }
        }
    }

    pub async fn fetch_walkthrough_chapter(
        &self,
        chapter_page: &str,
        raw_title: &str,
        raw_platform: &str,
    ) -> Result<Value, String> {
        let clean_title = clean_game_title(raw_title);
        let platform = if raw_platform.trim().is_empty() {
            spec::SPEC.platforms.first().copied().unwrap_or("Retro").to_string()
        } else {
            raw_platform.trim().to_string()
        };
        let url = format!(
            "{SGW_BASE}/api/games/walkthrough?chapterPage={}&title={}&platform={}",
            url_encode(chapter_page),
            url_encode(&clean_title),
            url_encode(&platform)
        );
        let resp = self
            .http
            .get(&url)
            .timeout(Duration::from_secs(20))
            .header("User-Agent", ua())
            .send()
            .await
            .map_err(|e| format!("SGW chapter request failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("SGW chapter HTTP {}", resp.status()));
        }
        let ch_val: Value = resp.json().await.map_err(|e| e.to_string())?;

        // Merge loaded chapter back into disk cache
        let cache_path = walkthrough_cache_path(&clean_title, &platform);
        if let Some(mut cached) = read_cached_walkthrough(&cache_path, None) {
            if let Some(chapters) = cached.get_mut("chapters").and_then(|v| v.as_array_mut()) {
                let new_content = ch_val
                    .get("content")
                    .or_else(|| ch_val.get("chapter").and_then(|c| c.get("content")))
                    .cloned();
                if let Some(content) = new_content {
                    for ch in chapters.iter_mut() {
                        if ch.get("wikiPage").and_then(|v| v.as_str()) == Some(chapter_page) {
                            if let Some(co) = ch.as_object_mut() {
                                co.insert("content".to_string(), content.clone());
                                co.insert("loaded".to_string(), Value::Bool(true));
                            }
                            break;
                        }
                    }
                    write_cached_walkthrough(&cache_path, &cached);
                }
            }
        }
        Ok(ch_val)
    }
}

#[cfg(test)]
mod wave2_sgw_tests {
    use super::*;

    #[test]
    fn test_clean_game_title() {
        assert_eq!(clean_game_title("Battletoads (USA) [!].nes"), "Battletoads");
        assert_eq!(clean_game_title("Super_Mario_Bros_3_(Europe)_[T+Rus].zip"), "Super Mario Bros 3");
        assert_eq!(clean_game_title("Contra (J) (Rev 1).fds"), "Contra");
        assert_eq!(clean_game_title("   "), "");
    }

    #[test]
    fn test_walkthrough_cache_path_deterministic() {
        let a = walkthrough_cache_path("Battletoads (USA).nes", "NES");
        let b = walkthrough_cache_path("Battletoads [T+Rus].zip", "NES");
        assert_eq!(a, b);
    }
}
