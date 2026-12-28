use std::collections::HashSet;
use std::fs::{self, File};
use std::io::Read;
use std::path::{Component, Path, PathBuf};
use std::sync::{Arc, RwLock};

use chrono::Utc;
use regex::Regex;
use sha2::{Digest, Sha256};
use walkdir::WalkDir;

use crate::models::{AppSettings, RomRecord};
use crate::storage;

const DISC_META_EXTS: &[&str] = &["cue", "m3u", "gdi"];
const ARCHIVE_EXTS: &[&str] = &["zip", "7z"];
const COMPANION_TRACK_EXTS: &[&str] = &["bin", "iso", "raw", "img", "wav", "ogg", "flac", "sub", "ccd"];

pub struct LibraryState {
    pub settings: AppSettings,
    pub roms: Vec<RomRecord>,
}

#[derive(Clone)]
pub struct LibraryEngine {
    inner: Arc<RwLock<LibraryState>>,
}

impl LibraryEngine {
    pub fn load() -> Self {
        let settings = storage::load_settings();
        let mut roms = storage::load_library();
        for r in &mut roms {
            r.missing = !Path::new(&r.path).exists();
        }
        Self {
            inner: Arc::new(RwLock::new(LibraryState { settings, roms })),
        }
    }

    pub fn read<R>(&self, f: impl FnOnce(&LibraryState) -> R) -> R {
        let g = self.inner.read().unwrap_or_else(|e| e.into_inner());
        f(&g)
    }

    pub fn write<R>(&self, f: impl FnOnce(&mut LibraryState) -> R) -> R {
        let mut g = self.inner.write().unwrap_or_else(|e| e.into_inner());
        f(&mut g)
    }

    pub fn find_by_id(&self, id: &str) -> Option<RomRecord> {
        self.read(|s| s.roms.iter().find(|r| r.id == id).cloned())
    }

    #[allow(dead_code)]
    pub fn save_all(&self) {
        let (settings, roms) = self.read(|s| (s.settings.clone(), s.roms.clone()));
        let _ = storage::save_settings(&settings);
        let _ = storage::save_library(&roms);
    }

    pub fn add_or_update_file(&self, path: &Path) -> Result<RomRecord, String> {
        let canon = safe_canonicalize_file(path)?;
        let rec = build_rom_record(&canon, &[])?;
        self.write(|s| {
            if let Some(existing) = s.roms.iter_mut().find(|r| r.id == rec.id || eq_path(&r.path, &rec.path)) {
                existing.missing = false;
                existing.size_bytes = rec.size_bytes;
                existing.crc32 = rec.crc32.clone();
                if existing.title.is_empty() {
                    existing.title = rec.title.clone();
                }
                let out = existing.clone();
                let _ = storage::save_library(&s.roms);
                out
            } else {
                s.roms.push(rec.clone());
                let _ = storage::save_library(&s.roms);
                rec
            }
        })
        .pipe(Ok)
    }

    pub fn scan_directories(&self, dirs: &[PathBuf]) -> ScanSummary {
        let allowed = allowed_extensions();
        let mut discovered_files: Vec<PathBuf> = Vec::new();
        for d in dirs {
            if !d.exists() || !d.is_dir() {
                continue;
            }
            for entry in WalkDir::new(d).follow_links(false).max_depth(8).into_iter().flatten() {
                if !entry.file_type().is_file() {
                    continue;
                }
                let p = entry.path();
                let ext = file_ext_lower(p);
                if allowed.contains(&ext) || ARCHIVE_EXTS.contains(&ext.as_str()) {
                    discovered_files.push(p.to_path_buf());
                }
            }
        }

        // Collect companion tracks referenced by .cue / .m3u / .gdi so we deduplicate them cleanly.
        let mut hidden_companions: HashSet<String> = HashSet::new();
        let mut companion_map: std::collections::HashMap<String, Vec<String>> =
            std::collections::HashMap::new();

        for p in &discovered_files {
            let ext = file_ext_lower(p);
            if DISC_META_EXTS.contains(&ext.as_str()) {
                let refs = parse_descriptor_tracks(p, &ext);
                let mut list = Vec::new();
                for rp in refs {
                    let key = norm_key(&rp);
                    hidden_companions.insert(key);
                    list.push(rp.to_string_lossy().to_string());
                }
                companion_map.insert(norm_key(p), list);
            }
        }

        // Also hide .bin/.iso tracks sitting right beside a matching .cue/.gdi/.m3u stem.
        let descriptor_stems: HashSet<String> = discovered_files
            .iter()
            .filter(|p| DISC_META_EXTS.contains(&file_ext_lower(p).as_str()))
            .filter_map(|p| {
                let dir = p.parent()?;
                let stem = p.file_stem()?.to_str()?.to_ascii_lowercase();
                Some(format!("{}|{}", norm_key(dir), stem))
            })
            .collect();

        let mut summary = ScanSummary::default();
        let mut new_records = Vec::new();

        for p in discovered_files {
            let key = norm_key(&p);
            let ext = file_ext_lower(&p);
            if hidden_companions.contains(&key) {
                summary.deduped_tracks += 1;
                continue;
            }
            if COMPANION_TRACK_EXTS.contains(&ext.as_str()) {
                if let (Some(dir), Some(stem)) = (p.parent(), p.file_stem().and_then(|s| s.to_str())) {
                    let stem_key = format!("{}|{}", norm_key(dir), stem.to_ascii_lowercase());
                    if descriptor_stems.contains(&stem_key) {
                        summary.deduped_tracks += 1;
                        continue;
                    }
                }
            }
            let comps = companion_map.remove(&key).unwrap_or_default();
            match build_rom_record(&p, &comps) {
                Ok(rec) => new_records.push(rec),
                Err(_) => summary.skipped += 1,
            }
        }

        self.write(|s| {
            for r in &mut s.roms {
                r.missing = !Path::new(&r.path).exists();
            }
            for rec in new_records {
                if let Some(ex) = s.roms.iter_mut().find(|r| r.id == rec.id || eq_path(&r.path, &rec.path)) {
                    ex.missing = false;
                    ex.companion_files = rec.companion_files;
                    ex.size_bytes = rec.size_bytes;
                    if ex.crc32.is_empty() {
                        ex.crc32 = rec.crc32;
                    }
                    summary.updated += 1;
                } else {
                    s.roms.push(rec);
                    summary.added += 1;
                }
            }
            let _ = storage::save_library(&s.roms);
        });

        summary
    }

    pub fn filtered_sorted(&self, filter: &str, search: &str, platform: &str, sort_by: &str, sort_dir: &str) -> Vec<RomRecord> {
        let q = search.trim().to_ascii_lowercase();
        let pf = platform.trim().to_ascii_lowercase();
        let mut items: Vec<RomRecord> = self.read(|s| {
            s.roms
                .iter()
                .filter(|r| match filter {
                    "favorites" | "fav" => r.favorite,
                    "recent" => r.last_played_at.is_some(),
                    "mod" | "mods" => r.is_mod,
                    "platform" if !pf.is_empty() && pf != "all" => {
                        r.platform.eq_ignore_ascii_case(&pf)
                    }
                    _ => {
                        if !pf.is_empty() && pf != "all" {
                            r.platform.eq_ignore_ascii_case(&pf)
                        } else {
                            true
                        }
                    }
                })
                .filter(|r| {
                    if q.is_empty() {
                        true
                    } else {
                        r.title.to_ascii_lowercase().contains(&q)
                            || r.file_name.to_ascii_lowercase().contains(&q)
                            || r.platform.to_ascii_lowercase().contains(&q)
                    }
                })
                .cloned()
                .collect()
        });

        let desc = sort_dir.eq_ignore_ascii_case("desc");
        items.sort_by(|a, b| {
            let ord = match sort_by {
                "platform" => a.platform.cmp(&b.platform).then_with(|| a.title.cmp(&b.title)),
                "size" => a.size_bytes.cmp(&b.size_bytes),
                "playtime" => a.playtime_secs.cmp(&b.playtime_secs),
                "added_at" => a.added_at.cmp(&b.added_at),
                "last_played_at" => a.last_played_at.cmp(&b.last_played_at),
                _ => a.title.to_ascii_lowercase().cmp(&b.title.to_ascii_lowercase()),
            };
            if desc { ord.reverse() } else { ord }
        });
        items
    }

    pub fn set_favorite(&self, id: &str, fav: bool) -> bool {
        self.write(|s| {
            if let Some(r) = s.roms.iter_mut().find(|r| r.id == id) {
                r.favorite = fav;
                let _ = storage::save_library(&s.roms);
                true
            } else {
                false
            }
        })
    }

    pub fn mark_played(&self, id: &str, add_secs: u64) {
        self.write(|s| {
            if let Some(r) = s.roms.iter_mut().find(|r| r.id == id) {
                if add_secs == 0 {
                    r.play_count = r.play_count.saturating_add(1);
                }
                r.playtime_secs = r.playtime_secs.saturating_add(add_secs);
                r.last_played_at = Some(Utc::now().to_rfc3339());
                let _ = storage::save_library(&s.roms);
            }
        });
    }

    pub fn remove_by_id(&self, id: &str) -> bool {
        self.write(|s| {
            let before = s.roms.len();
            s.roms.retain(|r| r.id != id);
            if s.roms.len() != before {
                let _ = storage::save_library(&s.roms);
                true
            } else {
                false
            }
        })
    }
}

trait Pipe: Sized {
    fn pipe<R>(self, f: impl FnOnce(Self) -> R) -> R {
        f(self)
    }
}
impl<T> Pipe for T {}

#[derive(Debug, Default, serde::Serialize)]
pub struct ScanSummary {
    pub added: usize,
    pub updated: usize,
    pub skipped: usize,
    pub deduped_tracks: usize,
}

pub fn allowed_extensions() -> HashSet<String> {
    crate::spec::SPEC
        .rom_extensions
        .iter()
        .map(|s| s.trim_start_matches('.').to_ascii_lowercase())
        .collect()
}

pub fn file_ext_lower(p: &Path) -> String {
    p.extension()
        .and_then(|e| e.to_str())
        .map(|e| e.to_ascii_lowercase())
        .unwrap_or_default()
}

fn norm_key(p: &Path) -> String {
    p.to_string_lossy().replace('\\', "/").to_ascii_lowercase()
}

fn eq_path(a: &str, b: &str) -> bool {
    a.replace('\\', "/").eq_ignore_ascii_case(&b.replace('\\', "/"))
}

// Path-Traversal guard (Law 45): reject `..` segments and ensure target resolves to a real file.
pub fn safe_canonicalize_file(path: &Path) -> Result<PathBuf, String> {
    for c in path.components() {
        if matches!(c, Component::ParentDir) {
            return Err("Path traversal segments are forbidden".to_string());
        }
    }
    if !path.exists() || !path.is_file() {
        return Err("File does not exist".to_string());
    }
    fs::canonicalize(path).map_err(|e| format!("Canonicalize failed: {e}"))
}

// Law 45: ensure a requested child path stays strictly inside `root`.
pub fn safe_join_under(root: &Path, rel: &str) -> Result<PathBuf, String> {
    let cleaned = rel.trim().trim_start_matches(['/', '\\']).replace('\\', "/");
    if cleaned.is_empty() || cleaned.contains('\0') {
        return Err("Empty or invalid relative path".to_string());
    }
    let rel_path = Path::new(&cleaned);
    for c in rel_path.components() {
        match c {
            Component::Normal(_) => {}
            _ => return Err("Forbidden path component".to_string()),
        }
    }
    let joined = root.join(rel_path);
    let root_canon = fs::canonicalize(root).unwrap_or_else(|_| root.to_path_buf());
    let cand_canon = fs::canonicalize(&joined).map_err(|_| "Not found".to_string())?;
    if !cand_canon.starts_with(&root_canon) {
        return Err("Path escapes allowed directory".to_string());
    }
    Ok(cand_canon)
}

fn parse_descriptor_tracks(path: &Path, ext: &str) -> Vec<PathBuf> {
    let Ok(text) = fs::read_to_string(path) else {
        return Vec::new();
    };
    let parent = match path.parent() {
        Some(p) => p,
        None => return Vec::new(),
    };
    let mut out = Vec::new();
    match ext {
        "cue" => {
            if let Ok(re) = Regex::new(r#"(?i)FILE\s+"([^"]+)"|FILE\s+(\S+)"#) {
                for cap in re.captures_iter(&text) {
                    if let Some(m) = cap.get(1).or_else(|| cap.get(2)) {
                        let t = m.as_str().trim();
                        if !t.contains("..") {
                            out.push(parent.join(t));
                        }
                    }
                }
            }
        }
        "m3u" => {
            for line in text.lines() {
                let t = line.trim();
                if t.is_empty() || t.starts_with('#') || t.contains("..") {
                    continue;
                }
                let track = parent.join(t);
                // Also pull tracks referenced inside child .cue/.gdi files.
                let t_ext = file_ext_lower(&track);
                if t_ext == "cue" || t_ext == "gdi" {
                    out.extend(parse_descriptor_tracks(&track, &t_ext));
                }
                out.push(track);
            }
        }
        "gdi" => {
            for line in text.lines().skip(1) {
                let t = line.trim();
                if t.is_empty() {
                    continue;
                }
                let fname = if let Some(start) = t.find('"') {
                    let rest = &t[start + 1..];
                    rest.find('"').map(|end| &rest[..end])
                } else {
                    t.split_whitespace().nth(4)
                };
                if let Some(name) = fname {
                    if !name.contains("..") {
                        out.push(parent.join(name));
                    }
                }
            }
        }
        _ => {}
    }
    out
}

// Generic-filename parent folder fallback (E289).
fn resolve_title(path: &Path) -> String {
    let raw_stem = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Unknown")
        .trim();
    let lower = raw_stem.to_ascii_lowercase();
    let is_generic = matches!(
        lower.as_str(),
        "game"
            | "rom"
            | "disc"
            | "disc1"
            | "disc 1"
            | "disk"
            | "disk1"
            | "disk 1"
            | "cd"
            | "cd1"
            | "cd 1"
            | "track01"
            | "track 01"
            | "boot"
            | "data"
            | "play"
            | "start"
            | "main"
            | "run"
            | "index"
            | "content"
            | "00050000"
    ) || lower.len() <= 2;

    let base = if is_generic {
        path.parent()
            .and_then(|d| d.file_name())
            .and_then(|n| n.to_str())
            .filter(|n| !n.trim().is_empty())
            .unwrap_or(raw_stem)
    } else {
        raw_stem
    };
    base.replace('_', " ").trim().to_string()
}

fn detect_platform(path: &Path, ext: &str) -> String {
    let hint = path.to_string_lossy().to_ascii_lowercase();
    for p in crate::spec::SPEC.platforms {
        let pl = p.to_ascii_lowercase();
        if !pl.is_empty() && hint.contains(&format!("\\{pl}\\")) || hint.contains(&format!("/{pl}/")) {
            return (*p).to_string();
        }
    }
    match ext {
        "gba" => "GBA",
        "gbc" => "GBC",
        "gb" => "GB",
        "fds" => "FDS",
        "nes" | "unf" => "NES",
        "sfc" | "smc" => "SNES",
        "md" | "gen" | "smd" => "Mega Drive",
        "32x" => "32X",
        "sms" => "Master System",
        "gg" => "Game Gear",
        "n64" | "z64" | "v64" => "N64",
        "nds" | "dsi" => "NDS",
        "pw" => "Pokewalker",
        "vb" | "vboy" => "Virtual Boy",
        "3ds" | "cci" | "cia" | "cxi" => "3DS",
        "min" => "Pokemon Mini",
        "gcm" | "rvz" | "wbfs" | "wad" => "GameCube/Wii",
        "wud" | "wux" | "rpx" => "Wii U",
        "gdi" | "cdi" => "Dreamcast",
        "pce" | "sgx" => "PC Engine",
        "tzx" | "tap" | "z80" | "sna" | "trd" | "scl" => "ZX Spectrum",
        "dsk" | "cas" | "mx1" | "mx2" => "MSX",
        "a26" => "Atari 2600",
        "a52" => "Atari 5200",
        "a78" => "Atari 7800",
        "lnx" => "Atari Lynx",
        "j64" | "jag" => "Atari Jaguar",
        "neo" | "ngp" | "ngc" => "Neo Geo",
        _ => crate::spec::SPEC.platforms.first().copied().unwrap_or(crate::spec::APP_NAME),
    }
    .to_string()
}

fn compute_crc32_fast(path: &Path, size: u64) -> String {
    const CAP: u64 = 32 * 1024 * 1024;
    if size > CAP {
        // Avoid stalling UI on multi-GB disc images: hash header + tail sample.
        let Ok(mut f) = File::open(path) else {
            return String::new();
        };
        let mut buf = vec![0u8; 64 * 1024];
        let mut crc: u32 = 0xFFFF_FFFF;
        if let Ok(n) = f.read(&mut buf) {
            crc = crc32_update(crc, &buf[..n]);
        }
        return format!("{:08X}", !crc);
    }
    let Ok(mut f) = File::open(path) else {
        return String::new();
    };
    let mut buf = [0u8; 64 * 1024];
    let mut crc: u32 = 0xFFFF_FFFF;
    while let Ok(n) = f.read(&mut buf) {
        if n == 0 {
            break;
        }
        crc = crc32_update(crc, &buf[..n]);
    }
    format!("{:08X}", !crc)
}

fn crc32_update(mut crc: u32, data: &[u8]) -> u32 {
    for &b in data {
        crc ^= b as u32;
        for _ in 0..8 {
            let mask = 0u32.wrapping_sub(crc & 1);
            crc = (crc >> 1) ^ (0xEDB8_8320 & mask);
        }
    }
    crc
}

fn build_rom_record(path: &Path, companions: &[String]) -> Result<RomRecord, String> {
    let meta = fs::metadata(path).map_err(|e| e.to_string())?;
    let size = meta.len();
    let ext = file_ext_lower(path);
    let path_str = path.to_string_lossy().to_string();
    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("")
        .to_string();
    let title = resolve_title(path);
    let hints = crate::metadata::parse_rom_hints(&file_name);
    let lower_title = title.to_ascii_lowercase();
    let is_mod = hints.is_mod
        || lower_title.contains("[hack]")
        || lower_title.contains("(hack)")
        || lower_title.contains("[mod]")
        || lower_title.contains("rus")
        || lower_title.contains("[t+")
        || lower_title.contains("translation");
    let is_translated = hints.is_translated
        || lower_title.contains("rus")
        || lower_title.contains("[t+rus")
        || lower_title.contains("russian")
        || path_str.to_ascii_lowercase().contains("storm");
    let archive_note = if ext == "7z" {
        Some("7z archive metadata indexed; extract to launch if core requires raw file".to_string())
    } else if ext == "zip" {
        zip::ZipArchive::new(File::open(path).map_err(|e| e.to_string())?)
            .ok()
            .and_then(|mut z| z.by_index(0).ok().map(|e| format!("ZIP entry: {}", e.name())))
    } else {
        None
    };

    let mut id_hasher = Sha256::new();
    id_hasher.update(norm_key(path).as_bytes());
    let digest = id_hasher.finalize();
    let id: String = digest.iter().take(12).map(|b| format!("{b:02x}")).collect();
    let crc32 = compute_crc32_fast(path, size);
    let platform = detect_platform(path, &ext);

    let cover_path = storage::covers_dir().join(format!("{id}.png"));
    let cover_url = if cover_path.exists() {
        Some(format!("/api/covers/{id}.png"))
    } else {
        None
    };

    Ok(RomRecord {
        id,
        path: path_str,
        file_name,
        title,
        platform,
        ext,
        size_bytes: size,
        crc32,
        md5: String::new(),
        region: hints.region,
        edition: hints.edition,
        version: hints.version,
        year: String::new(),
        developer: String::new(),
        publisher: String::new(),
        genre: String::new(),
        description: String::new(),
        franchise: String::new(),
        players: String::new(),
        serial_id: String::new(),
        code_name: String::new(),
        snap_url: None,
        sgw_id: None,
        ra_game_id: 0,
        metadata_fetched: false,
        is_mod,
        is_translated,
        favorite: false,
        play_count: 0,
        playtime_secs: 0,
        added_at: Utc::now().to_rfc3339(),
        last_played_at: None,
        cover_url,
        companion_files: companions.to_vec(),
        archive_note,
        missing: false,
    })
}
