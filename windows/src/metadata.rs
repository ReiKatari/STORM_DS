use std::collections::HashSet;
use std::fs::{self, File};
use std::io::Read;
use std::path::Path;
use std::time::Duration;

use regex::Regex;

use crate::models::RomRecord;
use crate::sgw::SgwClient;
use crate::spec;
use crate::storage;

// Pure-Rust RFC 1321 MD5 digest (zero external crate needed for --offline builds).
pub fn md5_hex(data: &[u8]) -> String {
    const S: [u32; 64] = [
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    ];
    const K: [u32; 64] = [
        0xd76aa478, 0xe8c7b756, 0x242070db, 0xc1bdceee, 0xf57c0faf, 0x4787c62a, 0xa8304613, 0xfd469501,
        0x698098d8, 0x8b44f7af, 0xffff5bb1, 0x895cd7be, 0x6b901122, 0xfd987193, 0xa679438e, 0x49b40821,
        0xf61e2562, 0xc040b340, 0x265e5a51, 0xe9b6c7aa, 0xd62f105d, 0x02441453, 0xd8a1e681, 0xe7d3fbc8,
        0x21e1cde6, 0xc33707d6, 0xf4d50d87, 0x455a14ed, 0xa9e3e905, 0xfcefa3f8, 0x676f02d9, 0x8d2a4c8a,
        0xfffa3942, 0x8771f681, 0x6d9d6122, 0xfde5380c, 0xa4beea44, 0x4bdecfa9, 0xf6bb4b60, 0xbebfbc70,
        0x289b7ec6, 0xeaa127fa, 0xd4ef3085, 0x04881d05, 0xd9d4d039, 0xe6db99e5, 0x1fa27cf8, 0xc4ac5665,
        0xf4292244, 0x432aff97, 0xab9423a7, 0xfc93a039, 0x655b59c3, 0x8f0ccc92, 0xffeff47d, 0x85845dd1,
        0x6fa87e4f, 0xfe2ce6e0, 0xa3014314, 0x4e0811a1, 0xf7537e82, 0xbd3af235, 0x2ad7d2bb, 0xeb86d391,
    ];

    let mut msg = data.to_vec();
    let bit_len = (data.len() as u64).wrapping_mul(8);
    msg.push(0x80);
    while (msg.len() % 64) != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_le_bytes());

    let (mut a0, mut b0, mut c0, mut d0) = (
        0x67452301u32,
        0xefcdab89u32,
        0x98badcfeu32,
        0x10325476u32,
    );

    for chunk in msg.chunks_exact(64) {
        let mut m = [0u32; 16];
        for i in 0..16 {
            m[i] = u32::from_le_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        let (mut a, mut b, mut c, mut d) = (a0, b0, c0, d0);
        for i in 0..64 {
            let (f, g) = match i {
                0..=15 => ((b & c) | ((!b) & d), i),
                16..=31 => ((d & b) | ((!d) & c), (5 * i + 1) % 16),
                32..=47 => (b ^ c ^ d, (3 * i + 5) % 16),
                _ => (c ^ (b | (!d)), (7 * i) % 16),
            };
            let temp = d;
            d = c;
            c = b;
            let sum = a.wrapping_add(f).wrapping_add(K[i]).wrapping_add(m[g]);
            b = b.wrapping_add(sum.rotate_left(S[i]));
            a = temp;
        }
        a0 = a0.wrapping_add(a);
        b0 = b0.wrapping_add(b);
        c0 = c0.wrapping_add(c);
        d0 = d0.wrapping_add(d);
    }

    let mut out = String::with_capacity(32);
    for word in [a0, b0, c0, d0] {
        for byte in word.to_le_bytes() {
            out.push_str(&format!("{byte:02x}"));
        }
    }
    out
}

pub fn compute_file_md5_fast(path: &Path, size: u64) -> String {
    if size > 64 * 1024 * 1024 {
        return String::new();
    }
    let Ok(mut f) = File::open(path) else {
        return String::new();
    };
    let mut buf = Vec::with_capacity(size as usize);
    if f.read_to_end(&mut buf).is_err() {
        return String::new();
    }
    md5_hex(&buf)
}

#[derive(Debug, Default, Clone)]
pub struct ParsedRomHints {
    pub clean_title: String,
    pub region: String,
    pub edition: String,
    pub version: String,
    pub is_mod: bool,
    pub is_translated: bool,
    pub is_beta_or_proto: bool,
}

pub fn parse_rom_hints(file_name: &str) -> ParsedRomHints {
    let stem = Path::new(file_name)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or(file_name)
        .replace('_', " ");

    let low = stem.to_ascii_lowercase();
    let mut region = String::new();
    for (needle, label) in [
        ("(usa, europe", "US/EU"),
        ("(world", "World"),
        ("(russia", "Russia"),
        ("(usa", "USA"),
        ("(u)", "USA"),
        ("[u]", "USA"),
        ("(europe", "Europe"),
        ("(e)", "Europe"),
        ("[e]", "Europe"),
        ("(japan", "Japan"),
        ("(j)", "Japan"),
        ("[j]", "Japan"),
        ("(australia", "Australia"),
        ("(asia", "Asia"),
        ("(france", "France"),
        ("(germany", "Germany"),
        ("(spain", "Spain"),
        ("(italy", "Italy"),
    ] {
        if low.contains(needle) {
            region = label.to_string();
            break;
        }
    }

    let mut edition = String::new();
    for (needle, label) in [
        ("director's cut", "Director's Cut"),
        ("collector's", "Collector's Edition"),
        ("special edition", "Special Edition"),
        ("deluxe", "Deluxe Edition"),
        ("goty", "Game of the Year"),
        ("dx", "DX"),
        ("unleashed", "Unleashed"),
        ("greatest hits", "Greatest Hits"),
        ("player's choice", "Player's Choice"),
        ("disc 1", "Disc 1"),
        ("disc 2", "Disc 2"),
        ("disc 3", "Disc 3"),
        ("disc 4", "Disc 4"),
    ] {
        if low.contains(needle) {
            edition = label.to_string();
            break;
        }
    }

    let mut version = String::new();
    if let Ok(re) = Regex::new(r"(?i)\((rev\s*[a-z0-9.]+|v?\d+\.\d+(?:\.\d+)?[a-z]?)\)") {
        if let Some(cap) = re.captures(&stem) {
            if let Some(m) = cap.get(1) {
                version = m.as_str().trim_start_matches(['v', 'V']).to_string();
            }
        }
    }

    let is_mod = low.contains("[hack")
        || low.contains("(hack")
        || low.contains("[mod")
        || low.contains("[t+")
        || low.contains("translation");
    let is_translated = low.contains("[t+rus")
        || low.contains("(rus)")
        || low.contains("russian")
        || low.contains(" rus");
    let is_beta_or_proto = low.contains("(beta")
        || low.contains("(proto")
        || low.contains("(sample")
        || low.contains("(demo");

    // Strip (...) and [...] tags for clean matching title.
    let re_paren = Regex::new(r"\s*[\(\[][^\)\]]*[\)\]]").unwrap();
    let clean = re_paren
        .replace_all(&stem, "")
        .replace(['\u{2012}', '\u{2013}', '\u{2014}', '\u{2015}'], "-")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");

    ParsedRomHints {
        clean_title: if clean.is_empty() { stem } else { clean },
        region,
        edition,
        version,
        is_mod,
        is_translated,
        is_beta_or_proto,
    }
}

pub fn normalize_match_key(s: &str) -> String {
    let re_paren = Regex::new(r"\s*[\(\[][^\)\]]*[\)\]]").unwrap();
    let stripped = re_paren.replace_all(s, "");
    stripped
        .chars()
        .filter_map(|c| {
            if c.is_alphanumeric() {
                Some(c.to_ascii_lowercase())
            } else if c.is_whitespace() || matches!(c, '-' | ':' | '_') {
                Some(' ')
            } else {
                None
            }
        })
        .collect::<String>()
        .split_whitespace()
        .filter(|tok| !matches!(*tok, "the" | "a" | "an"))
        .collect::<Vec<_>>()
        .join(" ")
}

fn token_set(norm: &str) -> HashSet<String> {
    norm.split_whitespace().map(|s| s.to_string()).collect()
}

fn jaccard(a: &HashSet<String>, b: &HashSet<String>) -> f32 {
    if a.is_empty() || b.is_empty() {
        return 0.0;
    }
    let inter = a.intersection(b).count() as f32;
    let uni = a.union(b).count() as f32;
    if uni > 0.0 { inter / uni } else { 0.0 }
}

fn find_boxart_index_files() -> Vec<(String, std::path::PathBuf)> {
    let exe = storage::exe_dir();
    let roots = [
        exe.join("assets").join("boxart_index"),
        exe.join("..").join("assets").join("boxart_index"),
        storage::cache_dir().join("boxart_index"),
        std::path::PathBuf::from("assets/boxart_index"),
    ];
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    for root in roots {
        if !root.is_dir() {
            continue;
        }
        if let Ok(rd) = fs::read_dir(&root) {
            for ent in rd.flatten() {
                let p = ent.path();
                if p.extension().and_then(|e| e.to_str()).map(|e| e.eq_ignore_ascii_case("txt")).unwrap_or(false) {
                    let stem = p.file_stem().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
                    if seen.insert(stem.clone()) {
                        out.push((stem, p));
                    }
                }
            }
        }
    }
    out
}

fn map_index_stem_to_libretro_repo(stem: &str) -> Option<&'static str> {
    for &sys in spec::SPEC.libretro_systems {
        let low = sys.to_ascii_lowercase();
        if low == stem || low.ends_with(stem) || low.contains(stem) {
            return Some(sys);
        }
    }
    spec::SPEC.libretro_systems.first().copied()
}

pub async fn fetch_metadata_for_record(
    rec: &RomRecord,
    sgw: &SgwClient,
    http: &reqwest::Client,
) -> RomRecord {
    let mut updated = rec.clone();
    let hints = parse_rom_hints(&rec.file_name);
    if updated.region.is_empty() && !hints.region.is_empty() {
        updated.region = hints.region.clone();
    }
    if updated.edition.is_empty() && !hints.edition.is_empty() {
        updated.edition = hints.edition.clone();
    }
    if updated.version.is_empty() && !hints.version.is_empty() {
        updated.version = hints.version.clone();
    }
    if hints.is_mod {
        updated.is_mod = true;
    }
    if hints.is_translated {
        updated.is_translated = true;
    }
    if updated.md5.is_empty() {
        let p = Path::new(&rec.path);
        if p.exists() {
            updated.md5 = compute_file_md5_fast(p, rec.size_bytes);
        }
    }

    let target_norm = normalize_match_key(&hints.clean_title);
    let target_tokens = token_set(&target_norm);
    let cover_dest = storage::covers_dir().join(format!("{}.png", storage::sanitize_id(&rec.id)));
    let snap_dest = storage::covers_dir().join(format!("{}_snap.png", storage::sanitize_id(&rec.id)));

    // Tier 1: Match strictly against this emulator's SGW catalog (exact platform IDs).
    if let Ok(sgw_games) = sgw.fetch_games(None, false).await {
        let mut best: Option<(f32, &crate::models::SgwGame)> = None;
        for g in &sgw_games {
            let gn = normalize_match_key(&g.title);
            let mut score = if gn == target_norm && !gn.is_empty() {
                1.0
            } else {
                jaccard(&target_tokens, &token_set(&gn))
            };
            if score < 0.62 {
                continue;
            }
            // Region bonus
            if !hints.region.is_empty() {
                let reg_low = hints.region.to_ascii_lowercase();
                if g.regions.iter().any(|r| {
                    let rl = r.to_ascii_lowercase();
                    (reg_low.contains("usa") && (rl == "us" || rl == "usa"))
                        || (reg_low.contains("eur") && (rl == "eu" || rl == "eur"))
                        || (reg_low.contains("jap") && (rl == "jp" || rl == "jpn"))
                        || (reg_low.contains("rus") && rl == "ru")
                        || rl == "ww"
                }) {
                    score += 0.14;
                }
            }
            // Version/Edition bonus
            if !hints.version.is_empty() && g.version.eq_ignore_ascii_case(&hints.version) {
                score += 0.08;
            }
            if !hints.edition.is_empty()
                && g.editions.iter().any(|e| e.to_ascii_lowercase().contains(&hints.edition.to_ascii_lowercase()))
            {
                score += 0.08;
            }
            if best.map(|(bs, _)| score > bs).unwrap_or(true) {
                best = Some((score, g));
            }
        }

        if let Some((_, matched)) = best {
            updated.sgw_id = Some(matched.id.clone());
            if !matched.description.is_empty() {
                updated.description = matched.description.clone();
            }
            if !matched.developer.is_empty() {
                updated.developer = matched.developer.clone();
            }
            if !matched.publisher.is_empty() {
                updated.publisher = matched.publisher.clone();
            }
            if let Some(ref y) = matched.year {
                updated.year = y.clone();
            }
            if !matched.genre.is_empty() {
                updated.genre = matched.genre.clone();
            }
            if !matched.franchise.is_empty() {
                updated.franchise = matched.franchise.clone();
            }
            if !matched.players_count.is_empty() {
                updated.players = matched.players_count.clone();
            }
            if updated.version.is_empty() && !matched.version.is_empty() {
                updated.version = matched.version.clone();
            }
            if updated.serial_id.is_empty() && !matched.serial_id.is_empty() {
                updated.serial_id = matched.serial_id.clone();
            }
            if updated.code_name.is_empty() && !matched.code_name.is_empty() {
                updated.code_name = matched.code_name.clone();
            }
            if updated.region.is_empty() && !matched.regions.is_empty() {
                updated.region = matched.regions.join(", ");
            }
            if updated.edition.is_empty() && !matched.editions.is_empty() {
                updated.edition = matched.editions.join(", ");
            }
            if matched.is_translated {
                updated.is_translated = true;
            }
            if !cover_dest.exists() && !matched.cover_url.is_empty() {
                if sgw.cache_cover_to_path(&cover_dest, &matched.cover_url).await.is_ok() {
                    updated.cover_url = Some(format!("/api/library/cover/{}", updated.id));
                }
            }
        }
    }

    // Tier 2: Match against local boxart_index/*.txt -> thumbnails.libretro.com (Named_Boxarts + Named_Snaps).
    let need_cover = !cover_dest.exists();
    let need_snap = !snap_dest.exists();
    if need_cover || need_snap {
        if let Some((repo, best_png)) = find_best_libretro_entry(&target_norm, &target_tokens, &hints) {
            let encoded = crate::sgw::encode_url_path(&best_png);
            if need_cover {
                let url = format!("https://thumbnails.libretro.com/{repo}/Named_Boxarts/{encoded}");
                if download_image_to(http, &url, &cover_dest).await {
                    updated.cover_url = Some(format!("/api/library/cover/{}", updated.id));
                }
            }
            if need_snap {
                let url = format!("https://thumbnails.libretro.com/{repo}/Named_Snaps/{encoded}");
                if download_image_to(http, &url, &snap_dest).await {
                    updated.snap_url = Some(format!("/api/covers/{}_snap.png", storage::sanitize_id(&updated.id)));
                }
            }
        }
    }

    if cover_dest.exists() && updated.cover_url.is_none() {
        updated.cover_url = Some(format!("/api/library/cover/{}", updated.id));
    }
    if snap_dest.exists() && updated.snap_url.is_none() {
        updated.snap_url = Some(format!("/api/covers/{}_snap.png", storage::sanitize_id(&updated.id)));
    }
    updated.metadata_fetched = true;
    updated
}

fn find_best_libretro_entry(
    target_norm: &str,
    target_tokens: &HashSet<String>,
    hints: &ParsedRomHints,
) -> Option<(String, String)> {
    let idx_files = find_boxart_index_files();
    if idx_files.is_empty() || target_norm.is_empty() {
        return None;
    }

    let mut best: Option<(f32, String, String)> = None;
    for (stem, path) in idx_files {
        let Some(repo) = map_index_stem_to_libretro_repo(&stem) else {
            continue;
        };
        let Ok(raw) = fs::read_to_string(&path) else {
            continue;
        };
        for line in raw.lines() {
            let fname = line.trim();
            if fname.is_empty() || !fname.to_ascii_lowercase().ends_with(".png") {
                continue;
            }
            let base = &fname[..fname.len() - 4];
            let norm = normalize_match_key(base);
            let mut score = if norm == target_norm {
                1.0
            } else {
                jaccard(target_tokens, &token_set(&norm))
            };
            if score < 0.60 {
                continue;
            }
            let fl = fname.to_ascii_lowercase();
            // Region matching priority (exact match strongly favored)
            if !hints.region.is_empty() {
                let rl = hints.region.to_ascii_lowercase();
                if rl.contains("usa") && fl.contains("(usa") {
                    score += 0.20;
                } else if rl.contains("eur") && fl.contains("(europe") {
                    score += 0.20;
                } else if rl.contains("jap") && fl.contains("(japan") {
                    score += 0.20;
                } else if rl.contains("world") && fl.contains("(world") {
                    score += 0.16;
                }
            } else if fl.contains("(usa, europe") {
                score += 0.10;
            } else if fl.contains("(usa") {
                score += 0.08;
            } else if fl.contains("(world") {
                score += 0.06;
            } else if fl.contains("(europe") {
                score += 0.04;
            }
            // Revision / Version match
            if !hints.version.is_empty() && fl.contains(&hints.version.to_ascii_lowercase()) {
                score += 0.09;
            }
            // Penalize Beta/Proto/Demo unless ROM itself is one.
            if !hints.is_beta_or_proto
                && (fl.contains("(beta") || fl.contains("(proto") || fl.contains("(sample") || fl.contains("(demo"))
            {
                score -= 0.18;
            }
            if best.as_ref().map(|(bs, _, _)| score > *bs).unwrap_or(true) {
                best = Some((score, repo.to_string(), fname.to_string()));
            }
        }
    }
    best.map(|(_, repo, name)| (repo, name))
}

async fn download_image_to(http: &reqwest::Client, url: &str, dest: &Path) -> bool {
    let Ok(resp) = http
        .get(url)
        .timeout(Duration::from_secs(10))
        .header(
            "User-Agent",
            format!("{}/{}", spec::APP_NAME.replace(' ', "-"), env!("CARGO_PKG_VERSION")),
        )
        .send()
        .await
    else {
        return false;
    };
    if !resp.status().is_success() {
        return false;
    }
    let Ok(bytes) = resp.bytes().await else {
        return false;
    };
    if bytes.len() < 128 || bytes.len() > 8 * 1024 * 1024 {
        return false;
    }
    storage::write_atomic_bytes(dest, &bytes).is_ok()
}
