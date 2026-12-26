use std::collections::HashSet;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::models::{RaAchievement, RaLeaderboard, RaPendingItem};
use crate::storage;

const RA_ENDPOINT: &str = "https://retroachievements.org/dorequest.php";

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct RaSessionState {
    pub logged_in: bool,
    pub username: String,
    pub avatar_url: String,
    pub points: u32,
    pub softcore_points: u32,
    pub rank: u32,
    pub motto: String,
    pub unread_messages: u32,
    pub hardcore: bool,
    pub game_id: u32,
    pub game_title: String,
    pub game_icon_url: String,
    pub box_art_url: String,
    pub rich_presence_patch: String,
    pub rich_presence_text: String,
    pub game_hash: String,
    pub pending_queue_len: usize,
    pub achievements: Vec<RaAchievement>,
    pub leaderboards: Vec<RaLeaderboard>,
    pub last_error: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RaDiagnostics {
    pub server_reachable: bool,
    pub latency_ms: u64,
    pub authenticated: bool,
    pub username: String,
    pub pending_queue: usize,
    pub message: String,
}

pub struct RaClient {
    http: reqwest::Client,
}

impl RaClient {
    pub fn new(http: reqwest::Client) -> Self {
        Self { http }
    }

    fn ua() -> String {
        format!(
            "{}/{} (Windows)",
            crate::spec::APP_NAME.replace(' ', "-"),
            env!("CARGO_PKG_VERSION")
        )
    }

    pub fn load_saved_status() -> RaSessionState {
        let q_len = storage::load_ra_pending_queue().len();
        if let Some((user, _)) = storage::load_ra_credentials() {
            RaSessionState {
                logged_in: true,
                avatar_url: format!(
                    "https://media.retroachievements.org/UserPic/{}.png",
                    url_encode_simple(&user)
                ),
                username: user,
                pending_queue_len: q_len,
                ..Default::default()
            }
        } else {
            RaSessionState {
                pending_queue_len: q_len,
                ..Default::default()
            }
        }
    }

    pub async fn login(&self, username: &str, password: &str) -> Result<RaSessionState, String> {
        let user = username.trim();
        if user.is_empty() || password.is_empty() {
            return Err("Username and password are required".to_string());
        }
        let resp = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(12))
            .header("User-Agent", Self::ua())
            .form(&[("r", "login2"), ("u", user), ("p", password)])
            .send()
            .await
            .map_err(|e| format!("RetroAchievements request failed: {e}"))?;
        let val: Value = resp
            .json()
            .await
            .map_err(|e| format!("Invalid RetroAchievements response: {e}"))?;
        if !val.get("Success").and_then(|v| v.as_bool()).unwrap_or(false) {
            return Err(val
                .get("Error")
                .and_then(|v| v.as_str())
                .unwrap_or("Login rejected")
                .to_string());
        }
        let token = val
            .get("Token")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "Missing token in RetroAchievements reply".to_string())?;
        storage::save_ra_credentials(user, token)?;
        Ok(RaSessionState {
            logged_in: true,
            username: user.to_string(),
            avatar_url: format!(
                "https://media.retroachievements.org/UserPic/{}.png",
                url_encode_simple(user)
            ),
            points: val.get("Score").and_then(|v| v.as_u64()).unwrap_or(0) as u32,
            softcore_points: val.get("SoftcoreScore").and_then(|v| v.as_u64()).unwrap_or(0) as u32,
            unread_messages: val.get("Messages").and_then(|v| v.as_u64()).unwrap_or(0) as u32,
            pending_queue_len: storage::load_ra_pending_queue().len(),
            ..Default::default()
        })
    }

    pub fn logout(&self) {
        storage::clear_ra_credentials();
    }

    pub async fn test_connection(&self) -> RaDiagnostics {
        let t0 = Instant::now();
        let creds = storage::load_ra_credentials();
        let q_len = storage::load_ra_pending_queue().len();
        let resp = self
            .http
            .get(RA_ENDPOINT)
            .timeout(Duration::from_secs(8))
            .header("User-Agent", Self::ua())
            .query(&[("r", "gameid"), ("m", "00000000000000000000000000000000")])
            .send()
            .await;
        let lat = t0.elapsed().as_millis() as u64;
        match resp {
            Ok(r) if r.status().is_success() => {
                let (auth, user) = match creds {
                    Some((u, _)) => (true, u),
                    None => (false, String::new()),
                };
                RaDiagnostics {
                    server_reachable: true,
                    latency_ms: lat,
                    authenticated: auth,
                    username: user,
                    pending_queue: q_len,
                    message: if auth {
                        format!("Connected ({lat} ms)")
                    } else {
                        format!("Server reachable ({lat} ms), sign in required")
                    },
                }
            }
            Ok(r) => RaDiagnostics {
                server_reachable: false,
                latency_ms: lat,
                authenticated: false,
                username: String::new(),
                pending_queue: q_len,
                message: format!("HTTP {}", r.status()),
            },
            Err(e) => RaDiagnostics {
                server_reachable: false,
                latency_ms: lat,
                authenticated: false,
                username: String::new(),
                pending_queue: q_len,
                message: e.to_string(),
            },
        }
    }

    pub async fn fetch_game_session(
        &self,
        hash_md5: &str,
        hardcore: bool,
    ) -> Result<RaSessionState, String> {
        let clean = hash_md5.trim().to_ascii_lowercase();
        if clean.len() != 32 {
            return Err("Invalid RA hash length".to_string());
        }
        let (user, token) = storage::load_ra_credentials()
            .ok_or_else(|| "Not logged in to RetroAchievements".to_string())?;

        // 1. Lookup GameID
        let id_resp = self
            .http
            .get(RA_ENDPOINT)
            .timeout(Duration::from_secs(10))
            .header("User-Agent", Self::ua())
            .query(&[("r", "gameid"), ("m", clean.as_str())])
            .send()
            .await
            .map_err(|e| format!("RA gameid lookup failed: {e}"))?;
        let id_json: Value = id_resp.json().await.map_err(|e| e.to_string())?;
        let game_id = id_json.get("GameID").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
        if game_id == 0 {
            return Err("Game not recognized by RetroAchievements".to_string());
        }
        let gid_s = game_id.to_string();

        // 2. Start session
        let _ = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(8))
            .header("User-Agent", Self::ua())
            .form(&[
                ("r", "startsession"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("g", gid_s.as_str()),
                ("h", if hardcore { "1" } else { "0" }),
                ("m", clean.as_str()),
            ])
            .send()
            .await;

        // 3. Patch (Achievements + Leaderboards + RichPresence)
        let patch_resp = self
            .http
            .get(RA_ENDPOINT)
            .timeout(Duration::from_secs(14))
            .header("User-Agent", Self::ua())
            .query(&[
                ("r", "patch"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("g", gid_s.as_str()),
            ])
            .send()
            .await
            .map_err(|e| format!("RA patch fetch failed: {e}"))?;
        let patch_json: Value = patch_resp.json().await.map_err(|e| e.to_string())?;
        let patch_obj = patch_json.get("PatchData").unwrap_or(&patch_json);

        let title = patch_obj.get("Title").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let icon_url = patch_obj
            .get("ImageIconURL")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();
        let rp_patch = patch_obj
            .get("RichPresencePatch")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        // 4. Fetch unlocks (casual + hardcore)
        let mut unlocked_sc = HashSet::<u32>::new();
        let mut unlocked_hc = HashSet::<u32>::new();
        for (hc_flag, set) in [("0", &mut unlocked_sc), ("1", &mut unlocked_hc)] {
            if let Ok(r) = self
                .http
                .get(RA_ENDPOINT)
                .timeout(Duration::from_secs(10))
                .header("User-Agent", Self::ua())
                .query(&[
                    ("r", "unlocks"),
                    ("u", user.as_str()),
                    ("t", token.as_str()),
                    ("g", gid_s.as_str()),
                    ("h", hc_flag),
                ])
                .send()
                .await
            {
                if let Ok(v) = r.json::<Value>().await {
                    if let Some(arr) = v.get("UserUnlocks").and_then(|x| x.as_array()) {
                        for item in arr {
                            if let Some(aid) = item.as_u64() {
                                set.insert(aid as u32);
                            }
                        }
                    }
                }
            }
        }

        let mut achievements = Vec::new();
        if let Some(arr) = patch_obj.get("Achievements").and_then(|v| v.as_array()) {
            for a in arr {
                let id = a.get("ID").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
                let flags = a.get("Flags").and_then(|v| v.as_u64()).unwrap_or(3) as u32;
                let badge = a.get("BadgeName").and_then(|v| v.as_str()).unwrap_or("").to_string();
                let is_hc = unlocked_hc.contains(&id);
                let is_un = is_hc || unlocked_sc.contains(&id);
                let badge_url = if badge.is_empty() {
                    String::new()
                } else {
                    format!(
                        "https://media.retroachievements.org/Badge/{}{}.png",
                        badge,
                        if is_un { "" } else { "_lock" }
                    )
                };
                achievements.push(RaAchievement {
                    id,
                    title: a.get("Title").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    description: a.get("Description").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    points: a.get("Points").and_then(|v| v.as_u64()).unwrap_or(0) as u32,
                    badge_name: badge,
                    badge_url,
                    flags,
                    ach_type: a.get("Type").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    is_unofficial: flags != 3,
                    unlocked: is_un,
                    unlocked_hardcore: is_hc,
                    unlocked_at: None,
                    mem_addr: a.get("MemAddr").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    progress_val: 0,
                    progress_target: 0,
                });
            }
        }

        let mut leaderboards = Vec::new();
        if let Some(arr) = patch_obj.get("Leaderboards").and_then(|v| v.as_array()) {
            for lb in arr {
                let id = lb.get("ID").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
                if id == 0 {
                    continue;
                }
                leaderboards.push(RaLeaderboard {
                    id,
                    title: lb.get("Title").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    description: lb.get("Description").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    mem: lb.get("Mem").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    format: lb.get("Format").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    lower_is_better: lb.get("LowerIsBetter").and_then(|v| v.as_bool()).unwrap_or(false),
                    hidden: lb.get("Hidden").and_then(|v| v.as_bool()).unwrap_or(false),
                    entries: Vec::new(),
                });
            }
        }

        Ok(RaSessionState {
            logged_in: true,
            username: user.clone(),
            avatar_url: format!(
                "https://media.retroachievements.org/UserPic/{}.png",
                url_encode_simple(&user)
            ),
            hardcore,
            game_id,
            game_title: title,
            game_icon_url: icon_url,
            rich_presence_patch: rp_patch,
            game_hash: clean,
            pending_queue_len: storage::load_ra_pending_queue().len(),
            achievements,
            leaderboards,
            ..Default::default()
        })
    }

    pub async fn award_achievement(
        &self,
        achievement_id: u32,
        hardcore: bool,
        game_hash: &str,
    ) -> Result<(), String> {
        let Some((user, token)) = storage::load_ra_credentials() else {
            return Err("Not logged in".to_string());
        };
        let aid = achievement_id.to_string();
        let hc = if hardcore { "1" } else { "0" };
        let res = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(10))
            .header("User-Agent", Self::ua())
            .form(&[
                ("r", "awardachievement"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("a", aid.as_str()),
                ("h", hc),
                ("m", game_hash),
            ])
            .send()
            .await;
        match res {
            Ok(r) if r.status().is_success() => Ok(()),
            _ => {
                enqueue_pending("award", achievement_id, hardcore, 0, game_hash);
                Err("Queued offline".to_string())
            }
        }
    }

    pub async fn submit_leaderboard(&self, lb_id: u32, score: i32, game_hash: &str) -> Result<(), String> {
        let Some((user, token)) = storage::load_ra_credentials() else {
            return Err("Not logged in".to_string());
        };
        let lid = lb_id.to_string();
        let sc = score.to_string();
        let res = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(10))
            .header("User-Agent", Self::ua())
            .form(&[
                ("r", "submitlbentry"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("i", lid.as_str()),
                ("s", sc.as_str()),
                ("m", game_hash),
            ])
            .send()
            .await;
        match res {
            Ok(r) if r.status().is_success() => Ok(()),
            _ => {
                enqueue_pending("lb", lb_id, true, score, game_hash);
                Err("Queued offline".to_string())
            }
        }
    }

    pub async fn send_ping(&self, game_id: u32, rich_presence: &str, game_hash: &str, hardcore: bool) {
        let Some((user, token)) = storage::load_ra_credentials() else {
            return;
        };
        let gid = game_id.to_string();
        let _ = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(8))
            .header("User-Agent", Self::ua())
            .form(&[
                ("r", "ping"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("g", gid.as_str()),
                ("m", rich_presence),
                ("h", if hardcore { "1" } else { "0" }),
                ("k", game_hash),
            ])
            .send()
            .await;
    }

    pub async fn flush_pending_queue(&self) -> usize {
        let q = storage::load_ra_pending_queue();
        if q.is_empty() {
            return 0;
        }
        let mut remaining = Vec::new();
        let mut sent = 0;
        for item in q {
            let ok = if item.kind == "lb" {
                self.submit_leaderboard(item.id, item.score, &item.game_hash).await.is_ok()
            } else {
                self.award_achievement(item.id, item.hardcore, &item.game_hash).await.is_ok()
            };
            if ok {
                sent += 1;
            } else {
                remaining.push(item);
            }
        }
        let _ = storage::save_ra_pending_queue(&remaining);
        sent
    }
}

fn enqueue_pending(kind: &str, id: u32, hardcore: bool, score: i32, game_hash: &str) {
    let mut q = storage::load_ra_pending_queue();
    if q.iter().any(|x| x.kind == kind && x.id == id && x.score == score && x.hardcore == hardcore) {
        return;
    }
    let ts = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0);
    q.push(RaPendingItem {
        kind: kind.to_string(),
        id,
        hardcore,
        score,
        game_hash: game_hash.to_string(),
        timestamp_ms: ts,
    });
    let _ = storage::save_ra_pending_queue(&q);
}

fn url_encode_simple(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for b in s.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}
