use std::time::Duration;

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::models::RaAchievement;
use crate::storage;

const RA_ENDPOINT: &str = "https://retroachievements.org/dorequest.php";

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct RaSessionState {
    pub logged_in: bool,
    pub username: String,
    pub hardcore: bool,
    pub game_id: u32,
    pub game_title: String,
    pub game_hash: String,
    pub achievements: Vec<RaAchievement>,
    pub last_error: String,
}

pub struct RaClient {
    http: reqwest::Client,
}

impl RaClient {
    pub fn new(http: reqwest::Client) -> Self {
        Self { http }
    }

    pub fn load_saved_status() -> RaSessionState {
        if let Some((user, _)) = storage::load_ra_credentials() {
            RaSessionState {
                logged_in: true,
                username: user,
                ..Default::default()
            }
        } else {
            RaSessionState::default()
        }
    }

    pub async fn login(&self, username: &str, password: &str) -> Result<String, String> {
        let user = username.trim();
        if user.is_empty() || password.is_empty() {
            return Err("Username and password are required".to_string());
        }
        let resp = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(12))
            .header(
                "User-Agent",
                format!("{}/{}", crate::spec::APP_NAME.replace(' ', "-"), env!("CARGO_PKG_VERSION")),
            )
            .form(&[("r", "login2"), ("u", user), ("p", password)])
            .send()
            .await
            .map_err(|e| format!("RetroAchievements request failed: {e}"))?;
        let val: Value = resp
            .json()
            .await
            .map_err(|e| format!("Invalid RetroAchievements response: {e}"))?;
        let ok = val.get("Success").and_then(|v| v.as_bool()).unwrap_or(false);
        if !ok {
            let msg = val
                .get("Error")
                .and_then(|v| v.as_str())
                .unwrap_or("Login rejected");
            return Err(msg.to_string());
        }
        let token = val
            .get("Token")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "Missing token in RetroAchievements reply".to_string())?;
        storage::save_ra_credentials(user, token)?;
        Ok(user.to_string())
    }

    pub fn logout(&self) {
        storage::clear_ra_credentials();
    }

    pub async fn fetch_game_by_hash(&self, hash_md5: &str) -> Result<(u32, String, Vec<RaAchievement>), String> {
        let clean = hash_md5.trim().to_ascii_lowercase();
        if clean.len() != 32 {
            return Err("Invalid RA hash length".to_string());
        }
        let (user, token) =
            storage::load_ra_credentials().ok_or_else(|| "Not logged in to RetroAchievements".to_string())?;

        // Lookup GameID
        let id_resp = self
            .http
            .get(RA_ENDPOINT)
            .timeout(Duration::from_secs(10))
            .query(&[("r", "gameid"), ("m", clean.as_str())])
            .send()
            .await
            .map_err(|e| format!("RA gameid lookup failed: {e}"))?;
        let id_json: Value = id_resp.json().await.map_err(|e| e.to_string())?;
        let game_id = id_json.get("GameID").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
        if game_id == 0 {
            return Err("Game not recognized by RetroAchievements".to_string());
        }

        // Fetch patch (achievement definitions)
        let gid_s = game_id.to_string();
        let patch_resp = self
            .http
            .get(RA_ENDPOINT)
            .timeout(Duration::from_secs(12))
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
        let title = patch_obj
            .get("Title")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        // Fetch unlocked list
        let mut unlocked_sc = std::collections::HashSet::<u32>::new();
        let mut unlocked_hc = std::collections::HashSet::<u32>::new();
        for (hc_flag, set) in [("0", &mut unlocked_sc), ("1", &mut unlocked_hc)] {
            if let Ok(r) = self
                .http
                .get(RA_ENDPOINT)
                .timeout(Duration::from_secs(10))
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

        let mut list = Vec::new();
        if let Some(arr) = patch_obj.get("Achievements").and_then(|v| v.as_array()) {
            for a in arr {
                let id = a.get("ID").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
                let badge = a
                    .get("BadgeName")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string();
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
                list.push(RaAchievement {
                    id,
                    title: a.get("Title").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    description: a
                        .get("Description")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .to_string(),
                    points: a.get("Points").and_then(|v| v.as_u64()).unwrap_or(0) as u32,
                    badge_name: badge,
                    badge_url,
                    unlocked: is_un,
                    unlocked_hardcore: is_hc,
                    unlocked_at: None,
                    mem_addr: a.get("MemAddr").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    progress_val: 0,
                    progress_target: 0,
                });
            }
        }
        Ok((game_id, title, list))
    }

    #[allow(dead_code)]
    pub async fn award_achievement(
        &self,
        achievement_id: u32,
        hardcore: bool,
        game_hash: &str,
    ) -> Result<(), String> {
        let (user, token) =
            storage::load_ra_credentials().ok_or_else(|| "Not logged in to RetroAchievements".to_string())?;
        let aid = achievement_id.to_string();
        let hc = if hardcore { "1" } else { "0" };
        let resp = self
            .http
            .post(RA_ENDPOINT)
            .timeout(Duration::from_secs(10))
            .form(&[
                ("r", "awardachievement"),
                ("u", user.as_str()),
                ("t", token.as_str()),
                ("a", aid.as_str()),
                ("h", hc),
                ("m", game_hash),
            ])
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !resp.status().is_success() {
            return Err(format!("RA award HTTP {}", resp.status()));
        }
        Ok(())
    }
}
