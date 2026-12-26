use std::collections::VecDeque;
use std::net::UdpSocket;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::spec;

const SGW_NETPLAY_URL: &str = "https://stormgamesworld.ru/api/emulator/netplay";
const LAN_BEACON_MAGIC: &[u8] = b"STORM_LAN_V1";

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct NetplayRoomInfo {
    pub code: String,
    pub emulator: String,
    pub platform: String,
    pub mode: String,
    pub game_title: String,
    pub host_name: String,
    pub player_count: u32,
    pub status: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct NetplayLanRoom {
    pub host_ip: String,
    pub port: u16,
    pub room_name: String,
    pub emulator: String,
    pub game_title: String,
    pub player_count: u32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct NetplayChatMessage {
    pub sender: String,
    pub text: String,
    pub ts: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct NetplaySessionStatus {
    pub active: bool,
    pub connected: bool,
    pub mode: String, // "idle" | "local" | "lan_host" | "lan_client" | "internet" | "local_over_internet"
    pub room_code: String,
    pub peer_id: String,
    pub player_slot: u32,
    pub player_count: u32,
    pub ping_ms: u32,
    pub tx_packets: u64,
    pub rx_packets: u64,
    pub game_title: String,
    pub host_name: String,
    pub last_seq: u64,
    pub status_text: String,
    pub last_error: String,
    pub chat: Vec<NetplayChatMessage>,
}

// 8-byte header codec matching Android StormInternetRelayClient 1:1.
pub fn encode_relay_packet(
    frame: u32,
    channel: u16,
    player_slot: u8,
    flags: u8,
    payload: &[u8],
) -> String {
    let mut buf = Vec::with_capacity(8 + payload.len());
    buf.extend_from_slice(&frame.to_be_bytes());
    buf.extend_from_slice(&channel.to_be_bytes());
    buf.push(player_slot);
    buf.push(flags);
    buf.extend_from_slice(payload);
    B64.encode(&buf)
}

pub fn decode_relay_packet(encoded: &str) -> Option<(u32, u16, u8, u8, Vec<u8>)> {
    let raw = B64.decode(encoded.trim()).ok()?;
    if raw.len() < 8 {
        return None;
    }
    let frame = u32::from_be_bytes([raw[0], raw[1], raw[2], raw[3]]);
    let channel = u16::from_be_bytes([raw[4], raw[5]]);
    let slot = raw[6];
    let flags = raw[7];
    Some((frame, channel, slot, flags, raw[8..].to_vec()))
}

struct InnerState {
    status: NetplaySessionStatus,
    relay_url: String,
    outbound_chat: VecDeque<String>,
    stop_flag: bool,
    beacon_thread: Option<std::thread::JoinHandle<()>>,
}

#[derive(Clone)]
pub struct NetplayManager {
    http: reqwest::Client,
    inner: Arc<Mutex<InnerState>>,
}

impl NetplayManager {
    pub fn new(http: reqwest::Client) -> Self {
        let peer_id = format!("pc-{:08x}", rand::random::<u32>());
        Self {
            http,
            inner: Arc::new(Mutex::new(InnerState {
                status: NetplaySessionStatus {
                    mode: "idle".to_string(),
                    peer_id,
                    status_text: "Ready".to_string(),
                    ..Default::default()
                },
                relay_url: SGW_NETPLAY_URL.to_string(),
                outbound_chat: VecDeque::new(),
                stop_flag: false,
                beacon_thread: None,
            })),
        }
    }

    pub fn set_relay_url(&self, url: &str) {
        let clean = url.trim();
        if clean.starts_with("https://") || clean.starts_with("http://") {
            if let Ok(mut g) = self.inner.lock() {
                g.relay_url = clean.to_string();
            }
        }
    }

    pub fn status(&self) -> NetplaySessionStatus {
        self.inner.lock().unwrap_or_else(|e| e.into_inner()).status.clone()
    }

    pub fn stop(&self) {
        let (code, relay_url, beacon_jh) = {
            let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
            g.stop_flag = true;
            let bjh = g.beacon_thread.take();
            let c = g.status.room_code.clone();
            let u = g.relay_url.clone();
            let peer_id = g.status.peer_id.clone();
            g.status = NetplaySessionStatus {
                mode: "idle".to_string(),
                peer_id,
                status_text: "Disconnected".to_string(),
                ..Default::default()
            };
            (c, u, bjh)
        };
        if let Some(bjh) = beacon_jh { let _ = bjh.join(); }
        if !code.is_empty() {
            let http = self.http.clone();
            tokio::spawn(async move {
                let _ = http
                    .post(&relay_url)
                    .timeout(Duration::from_secs(5))
                    .json(&json!({ "action": "CLOSE_ROOM", "roomCode": code }))
                    .send()
                    .await;
            });
        }
    }

    pub fn start_local(&self, game_title: &str, host_name: &str) -> NetplaySessionStatus {
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        g.stop_flag = false;
        g.status.active = true;
        g.status.connected = true;
        g.status.mode = "local".to_string();
        g.status.player_slot = 0;
        g.status.player_count = 2;
        g.status.ping_ms = 0;
        g.status.game_title = game_title.to_string();
        g.status.host_name = host_name.to_string();
        g.status.room_code.clear();
        g.status.status_text = "Local 2P Ready".to_string();
        g.status.last_error.clear();
        g.status.clone()
    }

    pub fn start_lan_host(&self, game_title: &str, host_name: &str, port: u16) -> NetplaySessionStatus {
        let room_name = format!("{}-LAN", spec::SLUG);
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        g.stop_flag = false;
        g.status.active = true;
        g.status.connected = true;
        g.status.mode = "lan_host".to_string();
        g.status.player_slot = 0;
        g.status.player_count = 1;
        g.status.ping_ms = 1;
        g.status.game_title = game_title.to_string();
        g.status.host_name = host_name.to_string();
        g.status.room_code = format!("LAN:{port}");
        g.status.status_text = format!("Hosting LAN on port {port}");
        g.status.last_error.clear();

        // Fire UDP LAN beacon responder on background thread.
        let inner_arc = Arc::clone(&self.inner);
        let gt = game_title.to_string();
        let rn = room_name;
        let prev_bjh = g.beacon_thread.take();
        g.stop_flag = true;
        drop(g);
        if let Some(bjh) = prev_bjh { let _ = bjh.join(); }
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        g.stop_flag = false;
        let bjh = std::thread::Builder::new()
            .name("storm-lan-beacon".to_string())
            .spawn(move || {
                let Ok(sock) = UdpSocket::bind(("0.0.0.0", port.saturating_add(1))) else {
                    return;
                };
                let _ = sock.set_read_timeout(Some(Duration::from_millis(500)));
                let mut buf = [0u8; 256];
                while !inner_arc.lock().map(|s| s.stop_flag).unwrap_or(true) {
                    if let Ok((n, src)) = sock.recv_from(&mut buf) {
                        if buf[..n].starts_with(LAN_BEACON_MAGIC) {
                            let reply = json!({
                                "emulator": spec::SLUG,
                                "room_name": rn,
                                "game_title": gt,
                                "port": port,
                                "player_count": 1
                            })
                            .to_string();
                            let _ = sock.send_to(reply.as_bytes(), src);
                        }
                    }
                }
            })
            .ok();
        g.beacon_thread = bjh;
        g.status.clone()
    }

    pub fn start_lan_client(&self, host_ip: &str, port: u16, nick: &str) -> NetplaySessionStatus {
        let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        g.stop_flag = false;
        g.status.active = true;
        g.status.connected = true;
        g.status.mode = "lan_client".to_string();
        g.status.player_slot = 1;
        g.status.player_count = 2;
        g.status.ping_ms = 2;
        g.status.host_name = nick.to_string();
        g.status.room_code = format!("{host_ip}:{port}");
        g.status.status_text = format!("Connected to {host_ip}:{port}");
        g.status.last_error.clear();
        g.status.clone()
    }

    pub fn discover_lan(&self, port: u16) -> Vec<NetplayLanRoom> {
        let mut rooms = Vec::new();
        let Ok(sock) = UdpSocket::bind("0.0.0.0:0") else {
            return rooms;
        };
        let _ = sock.set_broadcast(true);
        let _ = sock.set_read_timeout(Some(Duration::from_millis(600)));
        let _ = sock.send_to(LAN_BEACON_MAGIC, ("255.255.255.255", port.saturating_add(1)));
        let mut buf = [0u8; 1024];
        let deadline = Instant::now() + Duration::from_millis(900);
        while Instant::now() < deadline {
            if let Ok((n, src)) = sock.recv_from(&mut buf) {
                if let Ok(val) = serde_json::from_slice::<Value>(&buf[..n]) {
                    rooms.push(NetplayLanRoom {
                        host_ip: src.ip().to_string(),
                        port: val.get("port").and_then(|v| v.as_u64()).unwrap_or(port as u64) as u16,
                        room_name: val.get("room_name").and_then(|v| v.as_str()).unwrap_or("LAN Room").to_string(),
                        emulator: val.get("emulator").and_then(|v| v.as_str()).unwrap_or(spec::SLUG).to_string(),
                        game_title: val.get("game_title").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                        player_count: val.get("player_count").and_then(|v| v.as_u64()).unwrap_or(1) as u32,
                    });
                }
            } else {
                break;
            }
        }
        rooms
    }

    pub async fn list_sgw_rooms(&self) -> Result<Vec<NetplayRoomInfo>, String> {
        let relay_url = self.inner.lock().unwrap_or_else(|e| e.into_inner()).relay_url.clone();
        let resp = self
            .http
            .post(&relay_url)
            .timeout(Duration::from_secs(8))
            .json(&json!({ "action": "LIST_ROOMS", "emulator": spec::SLUG }))
            .send()
            .await
            .map_err(|e| format!("SGW netplay error: {e}"))?;
        let val: Value = resp.json().await.map_err(|e| e.to_string())?;
        let arr = val.get("rooms").and_then(|v| v.as_array()).cloned().unwrap_or_default();
        Ok(arr
            .into_iter()
            .filter_map(|o| {
                let code = o.get("code").and_then(|v| v.as_str())?.to_string();
                Some(NetplayRoomInfo {
                    code,
                    emulator: o.get("emulator").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    platform: o.get("platform").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    mode: o.get("mode").and_then(|v| v.as_str()).unwrap_or("internet").to_string(),
                    game_title: o.get("gameTitle").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    host_name: o.get("hostName").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    player_count: o.get("playerCount").and_then(|v| v.as_u64()).unwrap_or(1) as u32,
                    status: o.get("status").and_then(|v| v.as_str()).unwrap_or("waiting").to_string(),
                })
            })
            .collect())
    }

    pub async fn create_sgw_room(
        &self,
        game_title: &str,
        host_name: &str,
        local_over_internet: bool,
        custom_code: Option<&str>,
    ) -> Result<NetplaySessionStatus, String> {
        let mode = if local_over_internet { "local_over_internet" } else { "internet" };
        let peer_id = format!("host-{:08x}", rand::random::<u32>());
        let relay_url = self.inner.lock().unwrap_or_else(|e| e.into_inner()).relay_url.clone();
        let mut body = json!({
            "action": "CREATE_ROOM",
            "emulator": spec::SLUG,
            "platform": spec::SLUG,
            "mode": mode,
            "gameTitle": if game_title.is_empty() { format!("{} Session", spec::SLUG) } else { game_title.to_string() },
            "hostName": if host_name.is_empty() { "Player 1" } else { host_name },
            "peerId": peer_id,
        });
        if let Some(c) = custom_code.filter(|s| !s.trim().is_empty()) {
            body["roomCode"] = json!(c.trim().to_ascii_uppercase());
        }
        let resp = self
            .http
            .post(&relay_url)
            .timeout(Duration::from_secs(10))
            .json(&body)
            .send()
            .await
            .map_err(|e| format!("Relay request failed: {e}"))?;
        let val: Value = resp.json().await.map_err(|e| e.to_string())?;
        if !val.get("success").and_then(|v| v.as_bool()).unwrap_or(false) {
            return Err(val.get("error").and_then(|v| v.as_str()).unwrap_or("CREATE_ROOM failed").to_string());
        }
        let code = val.get("roomCode").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let out = {
            let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
            g.stop_flag = false;
            g.status.active = true;
            g.status.connected = true;
            g.status.mode = mode.to_string();
            g.status.room_code = code.clone();
            g.status.peer_id = val.get("peerId").and_then(|v| v.as_str()).unwrap_or(&peer_id).to_string();
            g.status.player_slot = val.get("playerSlot").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
            g.status.player_count = 1;
            g.status.game_title = game_title.to_string();
            g.status.host_name = host_name.to_string();
            g.status.last_seq = val.get("latestSeq").and_then(|v| v.as_u64()).unwrap_or(0);
            g.status.status_text = format!("Room {code} active");
            g.status.last_error.clear();
            g.status.clone()
        };
        Ok(out)
    }

    pub async fn join_sgw_room(&self, room_code: &str, peer_name: &str) -> Result<NetplaySessionStatus, String> {
        let code = room_code.trim().to_ascii_uppercase();
        if code.is_empty() {
            return Err("Room code is required".to_string());
        }
        let peer_id = format!("guest-{:08x}", rand::random::<u32>());
        let relay_url = self.inner.lock().unwrap_or_else(|e| e.into_inner()).relay_url.clone();
        let resp = self
            .http
            .post(&relay_url)
            .timeout(Duration::from_secs(10))
            .json(&json!({
                "action": "JOIN_ROOM",
                "roomCode": code,
                "peerId": peer_id,
                "peerName": if peer_name.is_empty() { "Player 2" } else { peer_name },
            }))
            .send()
            .await
            .map_err(|e| format!("Relay join failed: {e}"))?;
        let val: Value = resp.json().await.map_err(|e| e.to_string())?;
        if !val.get("success").and_then(|v| v.as_bool()).unwrap_or(false) {
            return Err(val.get("error").and_then(|v| v.as_str()).unwrap_or("JOIN_ROOM failed").to_string());
        }
        let out = {
            let mut g = self.inner.lock().unwrap_or_else(|e| e.into_inner());
            g.stop_flag = false;
            g.status.active = true;
            g.status.connected = true;
            g.status.mode = val.get("mode").and_then(|v| v.as_str()).unwrap_or("internet").to_string();
            g.status.room_code = code.clone();
            g.status.peer_id = val.get("peerId").and_then(|v| v.as_str()).unwrap_or(&peer_id).to_string();
            g.status.player_slot = val.get("playerSlot").and_then(|v| v.as_u64()).unwrap_or(1) as u32;
            g.status.player_count = 2;
            g.status.game_title = val.get("gameTitle").and_then(|v| v.as_str()).unwrap_or("").to_string();
            g.status.host_name = val.get("hostName").and_then(|v| v.as_str()).unwrap_or("").to_string();
            g.status.last_seq = val.get("latestSeq").and_then(|v| v.as_u64()).unwrap_or(0);
            g.status.status_text = format!("Joined room {code}");
            g.status.last_error.clear();
            g.status.clone()
        };
        Ok(out)
    }

    pub fn enqueue_chat(&self, sender: &str, text: &str) {
        let clean = text.trim();
        if clean.is_empty() {
            return;
        }
        if let Ok(mut g) = self.inner.lock() {
            g.outbound_chat.push_back(format!("{sender}: {clean}"));
            g.status.chat.push(NetplayChatMessage {
                sender: sender.to_string(),
                text: clean.to_string(),
                ts: chrono::Utc::now().to_rfc3339(),
            });
            if g.status.chat.len() > 80 {
                g.status.chat.remove(0);
            }
        }
    }

    pub fn spawn_relay_loop(self, core: Arc<crate::core_abi::CoreHost>) {
        tokio::spawn(async move {
            let mut last_hb = Instant::now() - Duration::from_secs(10);
            loop {
                tokio::time::sleep(Duration::from_millis(80)).await;
                let (active, mode, code, peer_id, after_seq, relay_url, chat_msgs) = {
                    let Ok(mut g) = self.inner.lock() else {
                        continue;
                    };
                    if !g.status.active
                        || g.stop_flag
                        || !matches!(g.status.mode.as_str(), "internet" | "local_over_internet")
                        || g.status.room_code.is_empty()
                    {
                        continue;
                    }
                    let chats: Vec<String> = g.outbound_chat.drain(..).collect();
                    (
                        g.status.active,
                        g.status.mode.clone(),
                        g.status.room_code.clone(),
                        g.status.peer_id.clone(),
                        g.status.last_seq,
                        g.relay_url.clone(),
                        chats,
                    )
                };
                if !active {
                    continue;
                }

                // Heartbeat every 5s
                if last_hb.elapsed() >= Duration::from_secs(5) {
                    last_hb = Instant::now();
                    let t0 = Instant::now();
                    if let Ok(r) = self
                        .http
                        .post(&relay_url)
                        .timeout(Duration::from_secs(6))
                        .json(&json!({ "action": "HEARTBEAT", "roomCode": code, "peerId": peer_id }))
                        .send()
                        .await
                    {
                        if let Ok(v) = r.json::<Value>().await {
                            let ping = t0.elapsed().as_millis().max(1) as u32;
                            let players = v.get("playerCount").and_then(|x| x.as_u64()).unwrap_or(1) as u32;
                            core.netplay_set_relay_info(players as i32, ping as i32);
                            if let Ok(mut g) = self.inner.lock() {
                                g.status.ping_ms = ping;
                                g.status.player_count = players;
                            }
                        }
                    }
                }

                // Outbound native packets + chat
                let mut outbound = Vec::new();
                for msg in chat_msgs {
                    let b64 = encode_relay_packet(0, 99, 0, 0, msg.as_bytes());
                    outbound.push(json!({ "channel": "chat", "payload": b64 }));
                }
                for _ in 0..8 {
                    if let Some((fr, ch, sl, fl, payload)) = core.netplay_poll_outbound_relay() {
                        let ch_name = if mode == "local_over_internet" { "link" } else { "input" };
                        outbound.push(json!({
                            "channel": ch_name,
                            "payload": encode_relay_packet(fr, ch, sl, fl, &payload),
                        }));
                    } else {
                        break;
                    }
                }
                if !outbound.is_empty() {
                    let sent_n = outbound.len() as u64;
                    let _ = self
                        .http
                        .post(&relay_url)
                        .timeout(Duration::from_secs(6))
                        .json(&json!({
                            "action": "RELAY_PUSH",
                            "roomCode": code,
                            "peerId": peer_id,
                            "packets": outbound
                        }))
                        .send()
                        .await;
                    if let Ok(mut g) = self.inner.lock() {
                        g.status.tx_packets = g.status.tx_packets.saturating_add(sent_n);
                    }
                }

                // Inbound packets
                if let Ok(r) = self
                    .http
                    .post(&relay_url)
                    .timeout(Duration::from_secs(6))
                    .json(&json!({
                        "action": "RELAY_PULL",
                        "roomCode": code,
                        "peerId": peer_id,
                        "afterSeq": after_seq
                    }))
                    .send()
                    .await
                {
                    if let Ok(v) = r.json::<Value>().await {
                        let latest = v.get("latestSeq").and_then(|x| x.as_u64()).unwrap_or(after_seq);
                        let players = v.get("playerCount").and_then(|x| x.as_u64()).unwrap_or(1) as u32;
                        let mut rx_inc = 0u64;
                        if let Some(arr) = v.get("packets").and_then(|x| x.as_array()) {
                            for p in arr {
                                let sender = p.get("senderId").and_then(|x| x.as_str()).unwrap_or("");
                                if sender == peer_id {
                                    continue;
                                }
                                let b64 = p.get("payload").and_then(|x| x.as_str()).unwrap_or("");
                                if let Some((fr, ch, sl, fl, data)) = decode_relay_packet(b64) {
                                    rx_inc += 1;
                                    if ch == 99 {
                                        let txt = String::from_utf8_lossy(&data).to_string();
                                        let (snd, msg_body) = txt.split_once(": ").unwrap_or(("Peer", txt.as_str()));
                                        if let Ok(mut g) = self.inner.lock() {
                                            g.status.chat.push(NetplayChatMessage {
                                                sender: snd.to_string(),
                                                text: msg_body.to_string(),
                                                ts: chrono::Utc::now().to_rfc3339(),
                                            });
                                        }
                                    } else {
                                        core.netplay_push_relay_packet(fr, ch, sl, fl, &data);
                                    }
                                }
                            }
                        }
                        if let Ok(mut g) = self.inner.lock() {
                            if latest > g.status.last_seq {
                                g.status.last_seq = latest;
                            }
                            g.status.player_count = players;
                            g.status.rx_packets = g.status.rx_packets.saturating_add(rx_inc);
                        }
                    }
                }
            }
        });
    }
}
