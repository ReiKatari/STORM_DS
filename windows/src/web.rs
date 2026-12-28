use std::collections::BTreeMap;
use std::net::SocketAddr;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::Duration;

use axum::body::{Body, Bytes};
use axum::extract::ws::{Message, WebSocket, WebSocketUpgrade};
use axum::extract::{DefaultBodyLimit, Path as AxumPath, Query, Request, State};
use axum::http::header::{CACHE_CONTROL, CONTENT_TYPE, COOKIE, HOST, ORIGIN, SET_COOKIE};
use axum::http::{HeaderMap, HeaderValue, StatusCode};
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use futures_util::{SinkExt, StreamExt};
use rand::Rng;
use serde::Deserialize;
use serde_json::{json, Value};

use crate::core_abi::CoreHost;
use crate::library::{safe_join_under, LibraryEngine};
use crate::media_mgr;
use crate::metadata;
use crate::models::{GameCollection, NoteEntry, PerGameOverride, UpdateInfo, UserEvent};
use crate::netplay::NetplayManager;
use crate::notes;
use crate::ra::{RaClient, RaSessionState};
use crate::saves_mgr;
use crate::sgw::SgwClient;
use crate::spec;
use crate::storage;
use crate::updater;

const UI_INDEX_HTML: &str = include_str!("../ui/index.html");
const UI_STYLES_CSS: &str = include_str!("../ui/styles.css");
const UI_I18N_JS: &str = include_str!("../ui/i18n.js");
const UI_ICONS50_JS: &str = include_str!("../ui/icons50.js");
const UI_SHADERS_JS: &str = include_str!("../ui/shaders.js");
const UI_NEURAL_DEPTH_JS: &str = include_str!("../ui/neural_depth.js");
const UI_RECORDER_JS: &str = include_str!("../ui/recorder.js");
const UI_VIEWPORT_JS: &str = include_str!("../ui/viewport.js");
const UI_MANAGERS_JS: &str = include_str!("../ui/managers.js");
const UI_GUIDE_JS: &str = include_str!("../ui/guide.js");
const UI_WALKTHROUGH_JS: &str = include_str!("../ui/walkthrough.js");
const UI_APP_JS: &str = include_str!("../ui/app.js");

const INDEX_CSP: &str = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https://stormgamesworld.ru https://media.retroachievements.org https://thumbnails.libretro.com; font-src 'self' data:; media-src 'self' blob: data:; connect-src 'self' ws://127.0.0.1:* ws://localhost:* blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'none';";

pub type EventCallback = Arc<dyn Fn(UserEvent) + Send + Sync>;

#[derive(Clone)]
pub struct WebState {
    pub library: LibraryEngine,
    pub core: Arc<CoreHost>,
    pub http: reqwest::Client,
    pub sgw: SgwClient,
    pub ra: Arc<RaClient>,
    pub ra_state: Arc<Mutex<RaSessionState>>,
    pub ra_events_tx: tokio::sync::broadcast::Sender<String>,
    pub netplay: NetplayManager,
    pub last_update: Arc<Mutex<Option<UpdateInfo>>>,
    pub last_installer_path: Arc<Mutex<Option<PathBuf>>>,
    pub extra_settings: Arc<Mutex<BTreeMap<String, Value>>>,
    pub on_event: Option<EventCallback>,
    pub session_token: String,
    pub expected_host: String,
}

#[derive(Deserialize)]
struct LibraryQuery {
    #[serde(default)]
    filter: String,
    #[serde(default)]
    q: String,
    #[serde(default)]
    platform: String,
    #[serde(default)]
    sort_by: String,
    #[serde(default)]
    sort_dir: String,
}

#[derive(Deserialize)]
struct SgwQuery {
    #[serde(default)]
    platform_id: String,
    #[serde(default)]
    translated: String,
    #[serde(default)]
    refresh: String,
}

#[derive(Deserialize)]
struct UrlQuery {
    #[serde(default)]
    url: String,
}

#[derive(Deserialize)]
struct MediaQuery {
    #[serde(default)]
    folder: String,
    #[serde(default)]
    rel: String,
}

#[derive(Deserialize)]
struct NotesQuery {
    #[serde(default)]
    game_id: String,
    #[serde(default)]
    q: String,
}

#[derive(Deserialize)]
struct SavesQuery {
    #[serde(default)]
    game_id: String,
}

#[derive(Deserialize)]
struct OpenArgBody {
    #[serde(default)]
    path: String,
}

#[derive(Deserialize)]
struct WsInputMsg {
    #[serde(rename = "type")]
    kind: String,
    #[serde(default)]
    mask: u32,
    #[serde(default)]
    port: usize,
    #[serde(default)]
    x: f32,
    #[serde(default)]
    y: f32,
    #[serde(default)]
    down: bool,
    #[serde(default)]
    right_down: bool,
    #[serde(default)]
    code: u32,
    #[serde(default)]
    pressed: bool,
}

pub fn generate_session_token() -> String {
    let mut bytes = [0u8; 24];
    rand::rng().fill(&mut bytes);
    let mut hex = String::with_capacity(48);
    for b in bytes {
        hex.push_str(&format!("{b:02x}"));
    }
    hex
}

fn ct_eq(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    if ab.len() != bb.len() {
        return false;
    }
    let mut diff = 0u8;
    for (x, y) in ab.iter().zip(bb.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn has_valid_token(headers: &HeaderMap, expected: &str) -> bool {
    if let Some(hv) = headers.get("x-storm-token").and_then(|v| v.to_str().ok()) {
        if ct_eq(hv.trim(), expected) {
            return true;
        }
    }
    if let Some(ck) = headers.get(COOKIE).and_then(|v| v.to_str().ok()) {
        for part in ck.split(';') {
            if let Some((k, v)) = part.trim().split_once('=') {
                if k.trim() == "storm_sid" && ct_eq(v.trim(), expected) {
                    return true;
                }
            }
        }
    }
    false
}

fn has_valid_query_token(raw_query: Option<&str>, expected: &str) -> bool {
    let Some(q) = raw_query else {
        return false;
    };
    for pair in q.split('&') {
        if let Some((k, v)) = pair.split_once('=') {
            if k == "token" && ct_eq(v.trim(), expected) {
                return true;
            }
        }
    }
    false
}

fn build_resp(status: StatusCode, headers: &[(&'static str, &str)], body: Body) -> Response {
    let mut b = Response::builder().status(status);
    for (k, v) in headers {
        b = b.header(*k, *v);
    }
    b.body(body)
        .unwrap_or_else(|_| StatusCode::INTERNAL_SERVER_ERROR.into_response())
}

async fn security_middleware(
    State(st): State<Arc<WebState>>,
    req: Request,
    next: Next,
) -> Response {
    let host_ok = req
        .headers()
        .get(HOST)
        .and_then(|v| v.to_str().ok())
        .map(|h| h == st.expected_host || h.starts_with("127.0.0.1:") || h.starts_with("localhost:"))
        .unwrap_or(true);
    if !host_ok {
        return StatusCode::FORBIDDEN.into_response();
    }

    let origin_ok = req
        .headers()
        .get(ORIGIN)
        .and_then(|v| v.to_str().ok())
        .map(|o| {
            o == format!("http://{}", st.expected_host)
                || o.starts_with("http://127.0.0.1:")
                || o.starts_with("http://localhost:")
                || o == "null"
        })
        .unwrap_or(true);
    if !origin_ok {
        return StatusCode::FORBIDDEN.into_response();
    }

    let path = req.uri().path();
    let needs_auth = path.starts_with("/api/") || path == "/ws/video" || path == "/ws/audio_tap";
    if needs_auth {
        let is_public_img = path.starts_with("/api/library/cover/")
            || path.starts_with("/api/covers/")
            || path.starts_with("/api/sgw/cover")
            || path.starts_with("/api/saves/thumb/")
            || path.starts_with("/api/media/screenshots/file")
            || path.starts_with("/api/media/videos/file");
        let token_ok = has_valid_token(req.headers(), &st.session_token)
            || has_valid_query_token(req.uri().query(), &st.session_token)
            || is_public_img;
        if !token_ok {
            return StatusCode::UNAUTHORIZED.into_response();
        }
    }

    let mut resp = next.run(req).await;
    let h = resp.headers_mut();
    h.insert("x-content-type-options", HeaderValue::from_static("nosniff"));
    h.insert("referrer-policy", HeaderValue::from_static("no-referrer"));
    h.insert("x-frame-options", HeaderValue::from_static("DENY"));
    resp
}

pub struct ServerHandle {
    pub port: u16,
    pub token: String,
    pub netplay: NetplayManager,
    pub join: tokio::task::JoinHandle<()>,
}

pub async fn start_local_server(
    library: LibraryEngine,
    core: Arc<CoreHost>,
    http: reqwest::Client,
    on_event: Option<EventCallback>,
) -> Result<ServerHandle, String> {
    let listener = tokio::net::TcpListener::bind(SocketAddr::from(([127, 0, 0, 1], 0)))
        .await
        .map_err(|e| format!("Failed to bind local server: {e}"))?;
    let port = listener.local_addr().map_err(|e| e.to_string())?.port();
    let session_token = generate_session_token();
    let (ra_events_tx, _) = tokio::sync::broadcast::channel::<String>(32);

    let netplay = NetplayManager::new(http.clone());
    let netplay_handle = netplay.clone();
    netplay.clone().spawn_relay_loop(Arc::clone(&core));

    let state = Arc::new(WebState {
        library,
        core,
        sgw: SgwClient::new(http.clone()),
        ra: Arc::new(RaClient::new(http.clone())),
        ra_state: Arc::new(Mutex::new(RaClient::load_saved_status())),
        ra_events_tx,
        netplay,
        last_update: Arc::new(Mutex::new(None)),
        last_installer_path: Arc::new(Mutex::new(None)),
        extra_settings: Arc::new(Mutex::new(BTreeMap::new())),
        http,
        on_event,
        session_token: session_token.clone(),
        expected_host: format!("127.0.0.1:{port}"),
    });

    // Spawn 10 Hz background RA event dispatcher (awards + Rich Presence ping + WS toast).
    spawn_ra_runtime_loop(Arc::clone(&state));

    let video_upload_router = Router::new()
        .route("/api/media/videos/save", post(api_media_video_save))
        .layer(DefaultBodyLimit::max(512 * 1024 * 1024));

    let app = Router::new()
        // Static UI routes
        .route("/", get(serve_index))
        .route("/index.html", get(serve_index))
        .route("/styles.css", get(serve_css))
        .route("/fonts.css", get(serve_fonts_css))
        .route("/fonts/{file}", get(serve_font_file))
        .route("/i18n.js", get(serve_i18n))
        .route("/icons50.js", get(serve_icons50))
        .route("/shaders.js", get(serve_shaders))
        .route("/neural_depth.js", get(serve_neural_depth))
        .route("/recorder.js", get(serve_recorder))
        .route("/viewport.js", get(serve_viewport))
        .route("/managers.js", get(serve_managers))
        .route("/guide.js", get(serve_guide))
        .route("/walkthrough.js", get(serve_walkthrough))
        .route("/app.js", get(serve_app))
        .route("/icon.png", get(serve_icon))
        .route("/guide/{file}", get(serve_guide_asset))
        .route("/assets/{*path}", get(serve_asset_file))
        // Core spec, settings, state
        .route("/api/spec", get(api_spec))
        .route("/api/state", get(api_state))
        .route("/api/stats", get(api_stats))
        .route("/api/settings", get(api_get_settings).post(api_save_settings))
        // Asset catalogs & custom import
        .route("/api/assets/skins3d", get(api_skins3d_manifest))
        .route("/api/assets/bezels", get(api_bezels_manifest))
        .route("/api/assets/shaders", get(api_shaders_manifest))
        // Library routes
        .route("/api/library", get(api_library_list))
        .route("/api/library/add", post(api_library_add))
        .route("/api/library/scan", post(api_library_scan))
        .route("/api/library/favorite", post(api_library_favorite))
        .route("/api/library/remove", post(api_library_remove))
        .route("/api/library/per_game", post(api_library_per_game))
        .route("/api/library/fetch_metadata", post(api_library_fetch_metadata))
        .route("/api/library/cover/{id}", get(api_cover_by_id))
        .route("/api/covers/{file}", get(api_cover_by_file))
        // Collections (Item 10)
        .route("/api/collections", get(api_collections_list).post(api_collections_save))
        .route("/api/collections/delete", post(api_collections_delete))
        .route("/api/collections/toggle_game", post(api_collections_toggle_game))
        // Notes (Item 9)
        .route("/api/notes", get(api_notes_list).post(api_notes_save))
        .route("/api/notes/delete", post(api_notes_delete))
        .route("/api/notes/export", get(api_notes_export))
        .route("/api/notes/export_save", post(api_notes_export_save))
        // Saves Manager (Item 6)
        .route("/api/saves", get(api_saves_list))
        .route("/api/saves/thumb/{file}", get(api_saves_thumb))
        .route("/api/saves/save", post(api_saves_create))
        .route("/api/saves/load", post(api_saves_load))
        .route("/api/saves/undo", post(api_saves_undo))
        .route("/api/saves/rename", post(api_saves_rename))
        .route("/api/saves/duplicate", post(api_saves_duplicate))
        .route("/api/saves/delete", post(api_saves_delete))
        .route("/api/saves/reveal", post(api_saves_reveal))
        // Screenshots & Videos Manager (Items 7, 8)
        .route("/api/media/{kind}", get(api_media_list))
        .route("/api/media/{kind}/file", get(api_media_serve_file))
        .route("/api/media/screenshots/capture", post(api_media_screenshot_capture))
        .route("/api/media/{kind}/folder", post(api_media_create_folder))
        .route("/api/media/{kind}/rename", post(api_media_rename))
        .route("/api/media/{kind}/move", post(api_media_move))
        .route("/api/media/{kind}/delete", post(api_media_delete))
        .route("/api/media/{kind}/meta", post(api_media_meta))
        .route("/api/media/{kind}/reveal", post(api_media_reveal))
        .route("/api/media/screenshots/set_cover", post(api_media_set_cover))
        // Dialogs & Window actions
        .route("/api/dialog/open_roms", post(api_dialog_open_roms))
        .route("/api/dialog/open_folder", post(api_dialog_open_folder))
        .route("/api/dialog/open_file", post(api_dialog_open_file))
        .route("/api/window/{action}", post(api_window_action))
        .route("/api/open-arg", post(api_open_arg))
        .route("/api/open-url", post(api_open_url))
        // Game control & Input
        .route("/api/game/launch", post(api_game_launch))
        .route("/api/game/stop", post(api_game_stop))
        .route("/api/game/pause", post(api_game_pause))
        .route("/api/game/reset", post(api_game_reset))
        .route("/api/game/action", post(api_game_action))
        .route("/api/input/state", post(api_input_state))
        .route("/api/input/pointer", post(api_input_pointer))
        // Cheats
        .route("/api/cheats/{game_id}", get(api_get_cheats).post(api_save_cheats))
        // SGW Store (strictly platform-scoped!)
        .route("/api/sgw/platforms", get(api_sgw_platforms))
        .route("/api/sgw/catalog", get(api_sgw_catalog))
        .route("/api/sgw/cover", get(api_sgw_cover))
        .route("/api/sgw/download", post(api_sgw_download))
        // In-Game Walkthrough, Bosses, Secrets, Cheats & Mods (Wave 2)
        .route("/api/walkthrough", get(api_walkthrough))
        .route("/api/walkthrough/chapter", get(api_walkthrough_chapter))
        .route("/api/walkthrough/progress/{game_id}", get(api_walkthrough_progress_get).post(api_walkthrough_progress_save))
        // RetroAchievements (Item 4)
        .route("/api/ra/status", get(api_ra_status))
        .route("/api/ra/login", post(api_ra_login))
        .route("/api/ra/logout", post(api_ra_logout))
        .route("/api/ra/refresh", post(api_ra_refresh))
        .route("/api/ra/test", post(api_ra_test))
        // Netplay 4-Mode (Item 4)
        .route("/api/netplay/status", get(api_netplay_status))
        .route("/api/netplay/rooms", get(api_netplay_rooms))
        .route("/api/netplay/lan_discover", post(api_netplay_lan_discover))
        .route("/api/netplay/action", post(api_netplay_action))
        .route("/api/netplay/chat", post(api_netplay_chat))
        // Updater
        .route("/api/updater/check", post(api_updater_check))
        .route("/api/updater/download", post(api_updater_download))
        .route("/api/updater/install", post(api_updater_install))
        // WebSockets
        .route("/ws/video", get(ws_video_handler))
        .route("/ws/audio_tap", get(ws_audio_tap_handler))
        .layer(DefaultBodyLimit::max(32 * 1024 * 1024))
        .merge(video_upload_router)
        .layer(middleware::from_fn_with_state(Arc::clone(&state), security_middleware))
        .with_state(state);

    let join = tokio::spawn(async move {
        let _ = axum::serve(listener, app).await;
    });
    Ok(ServerHandle {
        port,
        token: session_token,
        netplay: netplay_handle,
        join,
    })
}

fn spawn_ra_runtime_loop(st: Arc<WebState>) {
    tokio::spawn(async move {
        let mut last_ping = std::time::Instant::now();
        loop {
            tokio::time::sleep(Duration::from_millis(200)).await;
            if !st.core.is_running() {
                continue;
            }
            let events = st.core.drain_ra_events();
            let (game_id, game_hash, hardcore) = {
                let g = st.ra_state.lock().unwrap_or_else(|e| e.into_inner());
                (g.game_id, g.game_hash.clone(), st.library.read(|ls| ls.settings.ra_hardcore))
            };
            for ev in events {
                if ev.event_type == 1 && !game_hash.is_empty() {
                    let _ = st.ra.award_achievement(ev.id, hardcore, &game_hash).await;
                    let msg = {
                        let mut g = st.ra_state.lock().unwrap_or_else(|e| e.into_inner());
                        let mut title = format!("Achievement #{}", ev.id);
                        let mut pts = 0u32;
                        for a in &mut g.achievements {
                            if a.id == ev.id {
                                a.unlocked = true;
                                if hardcore { a.unlocked_hardcore = true; }
                                title = a.title.clone();
                                pts = a.points;
                                break;
                            }
                        }
                        json!({
                            "ra_event": {
                                "type": "unlocked",
                                "id": ev.id,
                                "title": title,
                                "points": pts,
                                "hardcore": hardcore
                            }
                        })
                        .to_string()
                    };
                    let _ = st.ra_events_tx.send(msg);
                } else if ev.event_type == 8 && !game_hash.is_empty() {
                    let _ = st.ra.submit_leaderboard(ev.id, ev.value, &game_hash).await;
                }
            }
            if game_id > 0 && last_ping.elapsed() >= Duration::from_secs(120) {
                last_ping = std::time::Instant::now();
                let rp = st.core.ra_rich_presence();
                if let Ok(mut g) = st.ra_state.lock() {
                    g.rich_presence_text = rp.clone();
                }
                if st.library.read(|ls| ls.settings.ra_presence) {
                    st.ra.send_ping(game_id, &rp, &game_hash, hardcore).await;
                }
                let _ = st.ra.flush_pending_queue().await;
            }
        }
    });
}

fn asset_roots() -> Vec<PathBuf> {
    let exe = storage::exe_dir();
    vec![
        exe.join("assets"),
        exe.join("..").join("assets"),
        PathBuf::from("assets"),
        PathBuf::from("../assets"),
    ]
}

fn find_asset(rel: &str) -> Option<PathBuf> {
    for root in asset_roots() {
        if root.exists() && root.is_dir() {
            if let Ok(p) = safe_join_under(&root, rel) {
                if p.is_file() {
                    return Some(p);
                }
            }
        }
    }
    None
}

fn mime_for_path(p: &Path) -> &'static str {
    match p.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase().as_str() {
        "png" => "image/png",
        "jpg" | "jpeg" => "image/jpeg",
        "webp" => "image/webp",
        "ico" => "image/x-icon",
        "bmp" => "image/bmp",
        "svg" => "image/svg+xml",
        "webm" => "video/webm",
        "mp4" => "video/mp4",
        "mkv" => "video/x-matroska",
        "mov" => "video/quicktime",
        "json" => "application/json; charset=utf-8",
        "css" => "text/css; charset=utf-8",
        "js" => "application/javascript; charset=utf-8",
        _ => "application/octet-stream",
    }
}

async fn serve_index(State(st): State<Arc<WebState>>) -> Response {
    let html = UI_INDEX_HTML.replace(
        "</head>",
        &format!(
            "<script>window.__STORM_TOKEN__={:?};</script></head>",
            st.session_token
        ),
    );
    let cookie = format!("storm_sid={}; HttpOnly; SameSite=Strict; Path=/", st.session_token);
    let mut resp = build_resp(
        StatusCode::OK,
        &[
            (CONTENT_TYPE.as_str(), "text/html; charset=utf-8"),
            (CACHE_CONTROL.as_str(), "no-store"),
            ("content-security-policy", INDEX_CSP),
        ],
        Body::from(html),
    );
    if let Ok(hv) = HeaderValue::from_str(&cookie) {
        resp.headers_mut().insert(SET_COOKIE, hv);
    }
    resp
}

async fn serve_css() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "text/css; charset=utf-8")], Body::from(UI_STYLES_CSS))
}
async fn serve_i18n() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_I18N_JS))
}
async fn serve_icons50() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_ICONS50_JS))
}
async fn serve_shaders() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_SHADERS_JS))
}
async fn serve_neural_depth() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_NEURAL_DEPTH_JS))
}
async fn serve_recorder() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_RECORDER_JS))
}
async fn serve_viewport() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_VIEWPORT_JS))
}
async fn serve_managers() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_MANAGERS_JS))
}
async fn serve_fonts_css() -> Response {
    build_resp(
        StatusCode::OK,
        &[
            (CONTENT_TYPE.as_str(), "text/css; charset=utf-8"),
            (CACHE_CONTROL.as_str(), "public, max-age=86400"),
        ],
        Body::from(crate::embedded_fonts::UI_FONTS_CSS),
    )
}
async fn serve_font_file(AxumPath(file): AxumPath<String>) -> Response {
    let key = format!("/fonts/{file}");
    match crate::embedded_fonts::get_font(&key) {
        Some(bytes) => build_resp(
            StatusCode::OK,
            &[
                (CONTENT_TYPE.as_str(), "font/woff2"),
                (CACHE_CONTROL.as_str(), "public, max-age=604800, immutable"),
            ],
            Body::from(bytes),
        ),
        None => StatusCode::NOT_FOUND.into_response(),
    }
}
async fn serve_guide() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_GUIDE_JS))
}
async fn serve_walkthrough() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_WALKTHROUGH_JS))
}
async fn serve_app() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_APP_JS))
}

async fn serve_icon() -> Response {
    for cand in ["icon.png", "icon_128.png", "AppIcon.ico"] {
        if let Some(p) = find_asset(cand) {
            if let Ok(bytes) = tokio::fs::read(&p).await {
                return build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), mime_for_path(&p))], Body::from(bytes));
            }
        }
    }
    StatusCode::NOT_FOUND.into_response()
}

async fn serve_guide_asset(AxumPath(file): AxumPath<String>) -> Response {
    let rel = format!("guide/{file}");
    let Some(p) = find_asset(&rel) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match tokio::fs::read(&p).await {
        Ok(bytes) => build_resp(
            StatusCode::OK,
            &[(CONTENT_TYPE.as_str(), mime_for_path(&p)), (CACHE_CONTROL.as_str(), "public, max-age=300")],
            Body::from(bytes),
        ),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn serve_asset_file(AxumPath(rel): AxumPath<String>) -> Response {
    let Some(p) = find_asset(&rel) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match tokio::fs::read(&p).await {
        Ok(bytes) => build_resp(
            StatusCode::OK,
            &[(CONTENT_TYPE.as_str(), mime_for_path(&p)), (CACHE_CONTROL.as_str(), "public, max-age=300")],
            Body::from(bytes),
        ),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

fn hardcore_forbidden(action: &str) -> Response {
    (
        StatusCode::FORBIDDEN,
        Json(json!({
            "ok": false,
            "hardcore_blocked": true,
            "action": action,
            "error": format!("Blocked in RetroAchievements Hardcore mode: {action}"),
        })),
    )
        .into_response()
}

fn parse_speed_json_val(val: &Value) -> Option<f32> {
    if let Some(num) = val.as_f64() {
        return Some(crate::core_abi::normalize_speed_mult(num as f32));
    }
    if let Some(sv) = val.as_str() {
        let t = sv.trim();
        if t.eq_ignore_ascii_case("max") {
            return Some(0.0);
        }
        if let Ok(num) = t.trim_end_matches(['x', 'X']).parse::<f32>() {
            return Some(crate::core_abi::normalize_speed_mult(num));
        }
    }
    None
}

async fn api_spec() -> Json<Value> {
    let buttons_spec: Value = serde_json::from_str(spec::SPEC.buttons_spec_json).unwrap_or_else(|_| json!({}));
    let buttons: Vec<Value> = if let Some(arr) = buttons_spec.as_array() {
        arr.clone()
    } else {
        buttons_spec
            .get("buttons")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default()
    };
    let has_keypad = buttons_spec
        .get("has_keypad")
        .and_then(|v| v.as_bool())
        .unwrap_or(spec::SPEC.has_12key);
    let short_name = spec::APP_NAME.strip_prefix("STORM ").unwrap_or(spec::APP_NAME);
    Json(json!({
        "name": spec::APP_NAME,
        "app_name": spec::APP_NAME,
        "short_name": short_name,
        "slug": spec::SLUG,
        "gh_repo": spec::GH_REPO,
        "sgw_slug": spec::SGW_SLUG,
        "version": env!("CARGO_PKG_VERSION"),
        "abi": format!("{:?}", spec::SPEC.abi_kind),
        "platforms": spec::SPEC.platforms,
        "sgw_platform_ids": spec::SPEC.sgw_platform_ids,
        "rom_extensions": spec::SPEC.rom_extensions,
        "has_dual_screen": spec::SPEC.has_dual_screen,
        "has_touch": spec::SPEC.has_touch,
        "has_lightgun": spec::SPEC.has_lightgun,
        "has_mic": spec::SPEC.has_mic,
        "has_nfc": spec::SPEC.has_nfc,
        "has_disc_swap": spec::SPEC.has_disc_swap,
        "has_rumble": spec::SPEC.has_rumble,
        "has_vmu": spec::SPEC.has_vmu,
        "has_keyboard": spec::SPEC.has_keyboard,
        "has_12key": spec::SPEC.has_12key,
        "has_keypad": has_keypad,
        "has_turbo": spec::SPEC.has_turbo,
        "has_lid_close": spec::SPEC.has_lid_close,
        "has_cheats": true,
        "is_portable": storage::is_portable(),
        "os_language": storage::detect_os_language(),
        "os_arch": std::env::consts::ARCH,
        "os_name": std::env::consts::OS,
        "default_aspect": spec::SPEC.default_aspect,
        "buttons_spec_json": spec::SPEC.buttons_spec_json,
        "buttons_spec": buttons_spec,
        "buttons": buttons,
    }))
}

async fn api_state(State(st): State<Arc<WebState>>) -> Json<Value> {
    let tel = st.core.telemetry();
    let mut val = serde_json::to_value(&tel).unwrap_or_else(|_| json!({}));
    if let Some(map) = val.as_object_mut() {
        map.insert("speed_multiplier".to_string(), json!(tel.fast_forward));
        map.insert("speed_label".to_string(), json!(tel.speed_label));
        map.insert("fast_forward".to_string(), json!(tel.fast_forward));
        map.insert("active_platform".to_string(), json!(tel.active_platform));
        map.insert("screen_count".to_string(), json!(tel.screen_count));
        map.insert("disc_index".to_string(), json!(tel.disc_index));
        map.insert("disc_count".to_string(), json!(tel.disc_count));
    }
    Json(val)
}

async fn api_stats(State(st): State<Arc<WebState>>) -> Json<Value> {
    let (total_games, total_playtime, fav_count, sessions) = st.library.read(|s| {
        let pt: u64 = s.roms.iter().map(|r| r.playtime_secs).sum();
        let fc = s.roms.iter().filter(|r| r.favorite).count();
        let sc: u32 = s.roms.iter().map(|r| r.play_count).sum();
        (s.roms.len(), pt, fc, sc)
    });
    Json(json!({
        "total_games": total_games,
        "total_playtime_secs": total_playtime,
        "total_hours": (total_playtime as f64) / 3600.0,
        "sessions": sessions,
        "favorites": fav_count,
        "telemetry": st.core.telemetry(),
    }))
}

async fn api_get_settings(State(st): State<Arc<WebState>>) -> Json<Value> {
    let s = st.library.read(|ls| ls.settings.clone());
    let mut obj = serde_json::to_value(&s).unwrap_or_else(|_| json!({}));
    if let Some(map) = obj.as_object_mut() {
        let os_lang = storage::detect_os_language();
        let eff_lang = storage::resolve_effective_language(&s.language);
        map.insert("lang".to_string(), json!(s.language));
        map.insert("language".to_string(), json!(s.language));
        map.insert("os_language".to_string(), json!(os_lang));
        map.insert("effective_language".to_string(), json!(eff_lang));
        map.insert("is_portable".to_string(), json!(storage::is_portable()));
        map.insert("shader".to_string(), json!(s.video_shader));
        map.insert("check_updates".to_string(), json!(s.auto_check_updates));
        map.insert("dual_layout".to_string(), json!(s.dual_screen_layout));
        map.insert("brightness".to_string(), json!(s.tv_calibration.brightness));
        map.insert("contrast".to_string(), json!(s.tv_calibration.contrast));
        map.insert("saturation".to_string(), json!(s.tv_calibration.saturation));
        map.insert("scan_strength".to_string(), json!(s.tv_calibration.scanlines));
        map.insert("volume".to_string(), json!((s.audio_volume * 100.0).round() as i32));
        map.insert("muted".to_string(), json!(s.audio_muted));
        map.insert("audio_latency".to_string(), json!(s.audio_latency_ms));
        map.insert("ff_speed".to_string(), json!(s.fast_forward_mult));
        map.insert("speed_multiplier".to_string(), json!(s.fast_forward_mult));
        map.insert("ecosystem_sync".to_string(), json!(s.ecosystem_sync));
        map.insert("ecosystem_profile_sync".to_string(), json!(s.ecosystem_sync));
        map.insert("show_pad".to_string(), json!(s.overlay_visible));
        if let Ok(extra) = st.extra_settings.lock() {
            for (k, v) in extra.iter() {
                map.entry(k.clone()).or_insert_with(|| v.clone());
            }
        }
    }
    Json(obj)
}

async fn api_save_settings(State(st): State<Arc<WebState>>, Json(patch): Json<Value>) -> Json<Value> {
    let updated = st.library.write(|ls| {
        let s = &mut ls.settings;
        if let Some(m) = patch.as_object() {
            macro_rules! s_str {
                ($k:expr, $field:expr) => {
                    if let Some(v) = m.get($k).and_then(|x| x.as_str()) { $field = v.to_string(); }
                };
            }
            macro_rules! s_bool {
                ($k:expr, $field:expr) => {
                    if let Some(v) = m.get($k).and_then(|x| x.as_bool()) { $field = v; }
                };
            }
            macro_rules! s_f32 {
                ($k:expr, $field:expr, $lo:expr, $hi:expr) => {
                    if let Some(v) = m.get($k).and_then(|x| x.as_f64()) { $field = (v as f32).clamp($lo, $hi); }
                };
            }
            macro_rules! s_u32 {
                ($k:expr, $field:expr, $lo:expr, $hi:expr) => {
                    if let Some(v) = m.get($k).and_then(|x| x.as_u64()) { $field = (v as u32).clamp($lo, $hi); }
                };
            }
            s_str!("theme", s.theme);
            s_str!("accent", s.accent);
            s_str!("font", s.font);
            if let Some(v) = m.get("language").or_else(|| m.get("lang")).and_then(|x| x.as_str()) { s.language = storage::normalize_language_code(v); }
            if let Some(v) = m.get("ui_scale").and_then(|x| x.as_f64()) { s.ui_scale = v.clamp(0.75, 2.0); }
            s_bool!("compact_mode", s.compact_mode);
            s_bool!("sidebar_collapsed", s.sidebar_collapsed);
            s_u32!("sidebar_width", s.sidebar_width, 224, 420);
            if let Some(v) = m.get("ecosystem_sync").or_else(|| m.get("ecosystem_profile_sync")).and_then(|x| x.as_bool()) {
                s.ecosystem_sync = v;
            }
            s_bool!("single_screen_mode", s.single_screen_mode);
            s_bool!("close_to_tray", s.close_to_tray);
            s_str!("region", s.region);
            s_str!("view_mode", s.view_mode);
            s_str!("sort_by", s.sort_by);
            s_str!("sort_dir", s.sort_dir);
            if let Some(v) = m.get("video_shader").or_else(|| m.get("shader")).and_then(|x| x.as_str()) { s.video_shader = v.to_string(); }
            s_str!("aspect_mode", s.aspect_mode);
            s_bool!("integer_scale", s.integer_scale);
            s_u32!("upscale_factor", s.upscale_factor, 1, 4);
            s_bool!("bezel_enabled", s.bezel_enabled);
            if let Some(v) = m.get("bezel_id").and_then(|x| x.as_str()) {
                s.bezel_id = v.to_string();
                if !m.contains_key("bezel_enabled") {
                    s.bezel_enabled = !v.trim().is_empty() && v != "none";
                }
            }
            s_bool!("skin3d_enabled", s.skin3d_enabled);
            if let Some(v) = m.get("skin3d_id").and_then(|x| x.as_str()) {
                s.skin3d_id = v.to_string();
                if !m.contains_key("skin3d_enabled") {
                    s.skin3d_enabled = !v.trim().is_empty() && v != "none";
                }
            }
            s_bool!("tv_calibration_background", s.tv_calibration_background);
            s_f32!("brightness", s.tv_calibration.brightness, 0.3, 2.0);
            s_f32!("contrast", s.tv_calibration.contrast, 0.3, 2.0);
            s_f32!("saturation", s.tv_calibration.saturation, 0.0, 2.5);
            s_f32!("scan_strength", s.tv_calibration.scanlines, 0.0, 1.0);
            s_str!("neural_mode", s.neural_mode);
            s_f32!("neural_sharpness", s.neural_sharpness, 0.0, 1.0);
            s_f32!("neural_denoise", s.neural_denoise, 0.0, 1.0);
            s_f32!("neural_detail", s.neural_detail, 0.0, 1.0);
            s_str!("depth3d_mode", s.depth3d_mode);
            s_f32!("depth3d_strength", s.depth3d_strength, 0.0, 1.5);
            s_f32!("depth3d_convergence", s.depth3d_convergence, -1.0, 1.0);
            s_f32!("depth3d_antighost", s.depth3d_antighost, 0.0, 1.0);
            s_bool!("depth3d_swap_eyes", s.depth3d_swap_eyes);
            if let Some(v) = m.get("volume").and_then(|x| x.as_f64()) { s.audio_volume = ((v as f32) / 100.0).clamp(0.0, 2.0); }
            s_f32!("audio_volume", s.audio_volume, 0.0, 2.0);
            if let Some(v) = m.get("audio_muted").or_else(|| m.get("muted")).and_then(|x| x.as_bool()) { s.audio_muted = v; }
            s_str!("sample_rate", s.sample_rate);
            if let Some(v) = m.get("audio_latency_ms").or_else(|| m.get("audio_latency")).and_then(|x| x.as_u64()) { s.audio_latency_ms = (v as u32).clamp(16, 200); }
            if let Some(v) = m.get("audio_stereo_panorama").and_then(crate::models::parse_stereo_panorama_json) {
                s.audio_stereo_panorama = v;
            }
            if let Some(v) = m.get("compiler_mode").and_then(crate::models::parse_compiler_mode_json) {
                s.compiler_mode = v;
            }
            if let Some(val) = m.get("speed_multiplier").or_else(|| m.get("fast_forward_mult")).or_else(|| m.get("ff_speed")) {
                if let Some(norm) = parse_speed_json_val(val) {
                    s.fast_forward_mult = norm;
                }
            }
            s_bool!("rewind_enabled", s.rewind_enabled);
            s_u32!("rewind_buffer_mb", s.rewind_buffer_mb, 4, 256);
            s_u32!("run_ahead", s.run_ahead, 0, 4);
            s_bool!("auto_save_sram", s.auto_save_sram);
            if let Some(v) = m.get("dual_screen_layout").or_else(|| m.get("dual_layout")).and_then(|x| x.as_str()) { s.dual_screen_layout = v.to_string(); }
            s_bool!("vmu_visible", s.vmu_visible);
            if let Some(v) = m.get("vmu_x").and_then(|x| x.as_i64()) { s.vmu_x = (v as i32).clamp(-2000, 4000); }
            if let Some(v) = m.get("vmu_y").and_then(|x| x.as_i64()) { s.vmu_y = (v as i32).clamp(-2000, 4000); }
            if let Some(v) = m.get("overlay_visible").or_else(|| m.get("show_pad")).and_then(|x| x.as_bool()) { s.overlay_visible = v; }
            s_f32!("overlay_opacity", s.overlay_opacity, 0.2, 1.0);
            s_f32!("overlay_scale", s.overlay_scale, 0.6, 1.5);
            s_str!("dpad_style", s.dpad_style);
            s_bool!("overlay_animations", s.overlay_animations);
            s_bool!("rumble", s.rumble);
            s_u32!("turbo_hz", s.turbo_hz, 5, 30);
            // Paths & media config
            s_str!("roms_dir", s.roms_dir);
            s_str!("saves_dir", s.saves_dir);
            s_str!("states_dir", s.states_dir);
            s_str!("cheats_dir", s.cheats_dir);
            s_str!("bios_path", s.bios_path);
            s_str!("screenshots_dir", s.screenshots_dir);
            s_str!("screenshot_format", s.screenshot_format);
            if let Some(v) = m.get("screenshot_quality").and_then(|x| x.as_u64()) { s.screenshot_quality = (v as u8).clamp(40, 100); }
            s_str!("screenshot_mode", s.screenshot_mode);
            s_bool!("screenshot_auto_game_folder", s.screenshot_auto_game_folder);
            s_bool!("screenshot_include_osd", s.screenshot_include_osd);
            s_str!("screenshot_template", s.screenshot_template);
            s_str!("videos_dir", s.videos_dir);
            s_str!("video_format", s.video_format);
            s_u32!("video_fps", s.video_fps, 15, 60);
            s_u32!("video_bitrate_mbps", s.video_bitrate_mbps, 2, 50);
            s_str!("video_resolution", s.video_resolution);
            s_bool!("video_record_audio", s.video_record_audio);
            s_bool!("video_record_processed", s.video_record_processed);
            s_bool!("video_auto_game_folder", s.video_auto_game_folder);
            s_str!("video_template", s.video_template);
            // Hotkeys map
            if let Some(hk) = m.get("hotkey_map").and_then(|x| x.as_object()) {
                for (k, v) in hk {
                    if let Some(sv) = v.as_str() {
                        s.hotkey_map.insert(k.clone(), sv.to_string());
                    }
                }
            }
            // RA, Netplay, Updates
            s_bool!("ra_hardcore", s.ra_hardcore);
            s_bool!("ra_presence", s.ra_presence);
            s_bool!("ra_notify", s.ra_notify);
            s_str!("netplay_nick", s.netplay_nick);
            if let Some(v) = m.get("netplay_port").and_then(|x| x.as_u64()) { s.netplay_port = (v as u16).max(1024); }
            s_u32!("netplay_rollback", s.netplay_rollback, 0, 8);
            s_str!("netplay_relay", s.netplay_relay);
            s_bool!("netplay_upnp", s.netplay_upnp);
            if let Some(v) = m.get("auto_check_updates").or_else(|| m.get("check_updates")).and_then(|x| x.as_bool()) { s.auto_check_updates = v; }
            s_bool!("auto_fetch_metadata", s.auto_fetch_metadata);
            if let Some(arr) = m.get("rom_dirs").and_then(|x| x.as_array()) {
                s.rom_dirs = arr.iter().filter_map(|x| x.as_str().map(|t| t.to_string())).collect();
            }
            if let Ok(mut extra) = st.extra_settings.lock() {
                for (k, v) in m {
                    extra.insert(k.clone(), v.clone());
                }
                extra.insert("speed_multiplier".to_string(), json!(s.fast_forward_mult));
                extra.insert("ff_speed".to_string(), json!(s.fast_forward_mult));
                extra.insert("ecosystem_sync".to_string(), json!(s.ecosystem_sync));
                extra.insert("ecosystem_profile_sync".to_string(), json!(s.ecosystem_sync));
                extra.insert("audio_stereo_panorama".to_string(), json!(s.audio_stereo_panorama));
                extra.insert("compiler_mode".to_string(), json!(s.compiler_mode));
            }
        }
        let _ = storage::save_settings(s);
        s.clone()
    });

    st.core.set_upscale(updated.upscale_factor);
    st.core.set_compiler_mode(updated.compiler_mode);
    st.core.set_audio_volume(updated.audio_volume);
    st.core.set_audio_muted(updated.audio_muted);
    st.core.set_audio_latency_ms(updated.audio_latency_ms);
    st.core.set_audio_sample_rate(updated.sample_rate.parse::<u32>().unwrap_or(48_000));
    st.core.set_stereo_panorama(updated.audio_stereo_panorama);
    st.core.set_rewind_config(updated.rewind_enabled, updated.rewind_buffer_mb);
    st.core.set_hardcore_mode(updated.ra_hardcore);
    if updated.ra_hardcore {
        st.core.set_cheats(Vec::new());
        let cur_ff = st.core.telemetry().fast_forward;
        if cur_ff > 0.0 && cur_ff < 0.99 {
            st.core.set_fast_forward(1.0);
        }
    }
    st.core.set_auto_save_sram(updated.auto_save_sram);
    st.core.set_region(updated.region.clone());
    st.core.set_single_screen_mode(updated.single_screen_mode);
    st.core.set_runtime_paths(
        storage::effective_saves_dir(&updated),
        storage::effective_bios_dir(&updated),
    );
    st.core.input().set_rumble_enabled(updated.rumble);
    st.core.input().set_turbo_hz(updated.turbo_hz);
    st.netplay.set_relay_url(&updated.netplay_relay);
    if let Some(cb) = &st.on_event {
        cb(UserEvent::UpdateTheme {
            theme: updated.theme.clone(),
            accent: updated.accent.clone(),
            language: updated.language.clone(),
        });
    }
    Json(json!({ "ok": true }))
}

async fn api_skins3d_manifest() -> Response {
    if let Some(p) = find_asset("skins3d/skins3d_manifest.json") {
        if let Ok(bytes) = tokio::fs::read(&p).await {
            return build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/json; charset=utf-8")], Body::from(bytes));
        }
    }
    Json(json!({ "skins": [] })).into_response()
}

async fn api_bezels_manifest() -> Response {
    for rel in ["bezels/bezel_manifest.json", "bezels/bezels_manifest.json"] {
        if let Some(p) = find_asset(rel) {
            if let Ok(bytes) = tokio::fs::read(&p).await {
                return build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/json; charset=utf-8")], Body::from(bytes));
            }
        }
    }
    Json(json!({ "bezels": [] })).into_response()
}

async fn api_shaders_manifest() -> Response {
    if let Some(p) = find_asset("shaders/shaders_catalog.json") {
        if let Ok(bytes) = tokio::fs::read(&p).await {
            return build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/json; charset=utf-8")], Body::from(bytes));
        }
    }
    Json(json!([])).into_response()
}

async fn api_library_list(State(st): State<Arc<WebState>>, Query(q): Query<LibraryQuery>) -> Json<Value> {
    let sort_by = if q.sort_by.is_empty() { st.library.read(|s| s.settings.sort_by.clone()) } else { q.sort_by };
    let sort_dir = if q.sort_dir.is_empty() { st.library.read(|s| s.settings.sort_dir.clone()) } else { q.sort_dir };
    let games = st.library.filtered_sorted(&q.filter, &q.q, &q.platform, &sort_by, &sort_dir);
    Json(json!({ "games": games }))
}

fn spawn_metadata_batch(st: Arc<WebState>, ids: Vec<String>) {
    if ids.is_empty() {
        return;
    }
    tokio::spawn(async move {
        for id in ids {
            let Some(rec) = st.library.find_by_id(&id) else { continue };
            let updated = metadata::fetch_metadata_for_record(&rec, &st.sgw, &st.http).await;
            st.library.write(|s| {
                if let Some(slot) = s.roms.iter_mut().find(|r| r.id == updated.id) {
                    *slot = updated.clone();
                    let _ = storage::save_library(&s.roms);
                }
            });
        }
    });
}

async fn api_library_add(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let paths: Vec<String> = body
        .get("paths")
        .and_then(|v| v.as_array())
        .map(|arr| arr.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect())
        .unwrap_or_default();
    let mut added = Vec::new();
    let mut errors = Vec::new();
    let mut fetch_ids = Vec::new();
    for p in paths {
        let pb = PathBuf::from(&p);
        if pb.is_dir() {
            let _ = st.library.scan_directories(&[pb]);
        } else {
            match st.library.add_or_update_file(&pb) {
                Ok(r) => {
                    fetch_ids.push(r.id.clone());
                    added.push(r);
                }
                Err(e) => errors.push(e),
            }
        }
    }
    if st.library.read(|s| s.settings.auto_fetch_metadata) {
        spawn_metadata_batch(Arc::clone(&st), fetch_ids);
    }
    Json(json!({ "ok": true, "added": added, "errors": errors }))
}

async fn api_library_scan(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let dirs: Vec<PathBuf> = if let Some(p) = body.get("path").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
        vec![PathBuf::from(p)]
    } else {
        st.library.read(|s| {
            let mut list: Vec<PathBuf> = s.settings.rom_dirs.iter().map(PathBuf::from).collect();
            let rd = s.settings.roms_dir.trim();
            if !rd.is_empty() {
                let pb = PathBuf::from(rd);
                if pb.is_dir() && !list.iter().any(|x| x == &pb) {
                    list.push(pb);
                }
            }
            list
        })
    };
    let lib = st.library.clone();
    let summary = tokio::task::spawn_blocking(move || lib.scan_directories(&dirs)).await.unwrap_or_default();
    if st.library.read(|s| s.settings.auto_fetch_metadata) {
        let missing_ids: Vec<String> = st.library.read(|s| {
            s.roms.iter().filter(|r| !r.metadata_fetched).map(|r| r.id.clone()).take(40).collect()
        });
        spawn_metadata_batch(Arc::clone(&st), missing_ids);
    }
    Json(json!({ "ok": true, "summary": summary }))
}

async fn api_library_fetch_metadata(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let single_id = body.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
    if !single_id.is_empty() {
        let Some(rec) = st.library.find_by_id(&single_id) else {
            return Json(json!({ "ok": false, "error": "Game not found" }));
        };
        let updated = metadata::fetch_metadata_for_record(&rec, &st.sgw, &st.http).await;
        st.library.write(|s| {
            if let Some(slot) = s.roms.iter_mut().find(|r| r.id == updated.id) {
                *slot = updated.clone();
                let _ = storage::save_library(&s.roms);
            }
        });
        return Json(json!({ "ok": true, "game": updated }));
    }
    let ids: Vec<String> = st.library.read(|s| s.roms.iter().map(|r| r.id.clone()).collect());
    let cnt = ids.len();
    spawn_metadata_batch(Arc::clone(&st), ids);
    Json(json!({ "ok": true, "queued": cnt }))
}

async fn api_library_favorite(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("");
    let next = st.library.read(|s| s.roms.iter().find(|r| r.id == id).map(|r| !r.favorite).unwrap_or(true));
    let ok = st.library.set_favorite(id, next);
    Json(json!({ "ok": ok, "favorite": next }))
}

async fn api_library_remove(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("");
    let ok = st.library.remove_by_id(id);
    Json(json!({ "ok": ok }))
}

async fn api_library_per_game(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
    if id.is_empty() {
        return Json(json!({ "ok": false }));
    }
    st.library.write(|s| {
        let ov = s.settings.per_game.entry(id).or_insert_with(PerGameOverride::default);
        if let Some(v) = body.get("video_shader").or_else(|| body.get("shader")).and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.video_shader = Some(v.to_string()); }
        if let Some(v) = body.get("aspect_mode").and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.aspect_mode = Some(v.to_string()); }
        if let Some(v) = body.get("region").and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.region = Some(v.to_string()); }
        if let Some(v) = body.get("bezel_id").and_then(|x| x.as_str()).filter(|x| *x != "inherit") {
            ov.bezel_id = Some(v.to_string());
            ov.bezel_enabled = Some(!v.trim().is_empty() && v != "none");
        }
        if let Some(v) = body.get("skin3d_id").and_then(|x| x.as_str()).filter(|x| *x != "inherit") {
            ov.skin3d_id = Some(v.to_string());
            ov.skin3d_enabled = Some(!v.trim().is_empty() && v != "none");
        }
        if let Some(v) = body.get("bezel_enabled").and_then(|x| x.as_bool()) { ov.bezel_enabled = Some(v); }
        if let Some(v) = body.get("skin3d_enabled").and_then(|x| x.as_bool()) { ov.skin3d_enabled = Some(v); }
        if let Some(v) = body.get("compiler_mode").and_then(crate::models::parse_compiler_mode_json) { ov.compiler_mode = Some(v); }
        if let Some(v) = body.get("audio_latency_ms").and_then(|x| x.as_u64()) { ov.audio_latency_ms = Some((v as u32).clamp(16, 200)); }
        if let Some(v) = body.get("audio_stereo_panorama").and_then(crate::models::parse_stereo_panorama_json) { ov.audio_stereo_panorama = Some(v); }
        if let Some(v) = body.get("dual_screen_layout").and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.dual_screen_layout = Some(v.to_string()); }
        if let Some(v) = body.get("neural_mode").and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.neural_mode = Some(v.to_string()); }
        if let Some(v) = body.get("depth3d_mode").and_then(|x| x.as_str()).filter(|x| *x != "inherit") { ov.depth3d_mode = Some(v.to_string()); }
        if let Some(v) = body.get("upscale_factor").and_then(|x| x.as_u64()) { ov.upscale_factor = Some((v as u32).clamp(1, 4)); }
        if let Some(opts) = body.get("core_options").and_then(|x| x.as_object()) {
            for (k, v) in opts {
                if let Some(sv) = v.as_str() {
                    ov.core_options.insert(k.clone(), sv.to_string());
                }
            }
        }
        let _ = storage::save_settings(&s.settings);
    });
    Json(json!({ "ok": true }))
}

async fn api_cover_by_id(AxumPath(id): AxumPath<String>) -> Response {
    let safe = storage::sanitize_id(&id);
    let p = storage::covers_dir().join(format!("{safe}.png"));
    match tokio::fs::read(&p).await {
        Ok(b) => build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "image/png")], Body::from(b)),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn api_cover_by_file(AxumPath(file): AxumPath<String>) -> Response {
    let Ok(p) = safe_join_under(&storage::covers_dir(), &file) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match tokio::fs::read(&p).await {
        Ok(b) => build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), mime_for_path(&p))], Body::from(b)),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

// ---------- Collections (Item 10) ----------
async fn api_collections_list() -> Json<Value> {
    Json(json!({ "collections": storage::load_collections() }))
}

async fn api_collections_save(Json(mut col): Json<GameCollection>) -> Json<Value> {
    let mut list = storage::load_collections();
    if col.id.trim().is_empty() {
        col.id = format!("col_{:08x}", rand::random::<u32>());
        col.created_at = chrono::Utc::now().to_rfc3339();
        col.sort_order = list.len() as u32;
    }
    if col.icon_id.trim().is_empty() {
        col.icon_id = "star".to_string();
    }
    if col.color.trim().is_empty() {
        col.color = "#8b5cf6".to_string();
    }
    if let Some(pos) = list.iter().position(|c| c.id == col.id) {
        if col.created_at.is_empty() { col.created_at = list[pos].created_at.clone(); }
        list[pos] = col.clone();
    } else {
        list.push(col.clone());
    }
    let _ = storage::save_collections(&list);
    Json(json!({ "ok": true, "collection": col, "collections": list }))
}

async fn api_collections_delete(Json(body): Json<Value>) -> Json<Value> {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("");
    let mut list = storage::load_collections();
    list.retain(|c| c.id != id);
    let _ = storage::save_collections(&list);
    Json(json!({ "ok": true, "collections": list }))
}

async fn api_collections_toggle_game(Json(body): Json<Value>) -> Json<Value> {
    let col_id = body.get("collection_id").and_then(|v| v.as_str()).unwrap_or("");
    let game_id = body.get("game_id").and_then(|v| v.as_str()).unwrap_or("");
    let mode = body.get("mode").and_then(|v| v.as_str()).unwrap_or("toggle");
    let mut list = storage::load_collections();
    let mut added = false;
    if let Some(c) = list.iter_mut().find(|c| c.id == col_id) {
        if mode == "add" {
            if !c.game_ids.iter().any(|g| g == game_id) {
                c.game_ids.push(game_id.to_string());
                added = true;
            }
        } else if mode == "remove" {
            c.game_ids.retain(|g| g != game_id);
        } else if let Some(pos) = c.game_ids.iter().position(|g| g == game_id) {
            c.game_ids.remove(pos);
        } else {
            c.game_ids.push(game_id.to_string());
            added = true;
        }
    }
    let _ = storage::save_collections(&list);
    Json(json!({ "ok": true, "added": added, "collections": list }))
}

// ---------- Notes (Item 9) ----------
async fn api_notes_list(Query(q): Query<NotesQuery>) -> Json<Value> {
    let gid = if q.game_id.is_empty() { None } else { Some(q.game_id.as_str()) };
    let search = if q.q.is_empty() { None } else { Some(q.q.as_str()) };
    Json(json!({ "notes": notes::list_notes(gid, search) }))
}

async fn api_notes_save(Json(note): Json<NoteEntry>) -> Response {
    match notes::upsert_note(note) {
        Ok(saved) => Json(json!({ "ok": true, "note": saved })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_notes_delete(Json(body): Json<Value>) -> Json<Value> {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("");
    let ok = notes::delete_note(id).unwrap_or(false);
    Json(json!({ "ok": ok }))
}

async fn api_notes_export() -> Response {
    let list = notes::list_notes(None, None);
    let md = notes::export_markdown(&list);
    build_resp(
        StatusCode::OK,
        &[
            (CONTENT_TYPE.as_str(), "text/markdown; charset=utf-8"),
            ("content-disposition", "attachment; filename=\"storm_notes.md\""),
        ],
        Body::from(md),
    )
}

async fn api_notes_export_save() -> Json<Value> {
    let list = notes::list_notes(None, None);
    let md = notes::export_markdown(&list);
    let picked = tokio::task::spawn_blocking(|| {
        rfd::FileDialog::new()
            .set_file_name("storm_notes.md")
            .add_filter("Markdown", &["md"])
            .save_file()
    })
    .await
    .ok()
    .flatten();
    if let Some(dest) = picked {
        match storage::write_atomic_bytes(&dest, md.as_bytes()) {
            Ok(()) => Json(json!({ "ok": true, "path": dest.to_string_lossy() })),
            Err(e) => Json(json!({ "ok": false, "error": e })),
        }
    } else {
        Json(json!({ "ok": false, "cancelled": true }))
    }
}

// ---------- Saves Manager (Item 6) ----------
async fn api_saves_list(State(st): State<Arc<WebState>>, Query(q): Query<SavesQuery>) -> Json<Value> {
    let (settings, roms) = st.library.read(|s| (s.settings.clone(), s.roms.clone()));
    let gf = if q.game_id.is_empty() { None } else { Some(q.game_id.as_str()) };
    Json(json!({
        "saves": saves_mgr::list_all_saves(&settings, &roms, gf),
        "states_dir": storage::effective_states_dir(&settings).to_string_lossy(),
        "saves_dir": storage::effective_saves_dir(&settings).to_string_lossy(),
    }))
}

async fn api_saves_thumb(State(st): State<Arc<WebState>>, AxumPath(file): AxumPath<String>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let Ok(p) = safe_join_under(&storage::effective_states_dir(&settings), &file) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match tokio::fs::read(&p).await {
        Ok(b) => build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "image/png")], Body::from(b)),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn api_saves_create(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let settings = st.library.read(|s| s.settings.clone());
    let tel = st.core.telemetry();
    let gid = storage::sanitize_id(body.get("game_id").and_then(|v| v.as_str()).filter(|s| !s.is_empty()).unwrap_or(if tel.game_id.is_empty() { "quick" } else { &tel.game_id }));
    let slot_opt = body.get("slot").and_then(|v| v.as_u64());
    let custom_label = body.get("label").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
    let states_dir = storage::effective_states_dir(&settings);
    let fname = if let Some(slot) = slot_opt {
        format!("{gid}.slot{slot}.state")
    } else {
        let slug = storage::sanitize_id(if custom_label.is_empty() { "manual" } else { &custom_label });
        format!("{gid}.manual_{slug}_{}.state", chrono::Utc::now().timestamp())
    };
    let state_path = states_dir.join(&fname);
    let thumb_path = state_path.with_extension("png");
    let label = if custom_label.is_empty() {
        format!("Slot {}", slot_opt.unwrap_or(0))
    } else {
        custom_label
    };
    let pt = st.library.find_by_id(&gid).map(|r| r.playtime_secs).unwrap_or(0);
    st.core.save_state_with_thumb(state_path, thumb_path, label, pt);
    Json(json!({ "ok": true, "file_name": fname }))
}

async fn api_saves_load(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    if settings.ra_hardcore {
        return hardcore_forbidden("load_state");
    }
    let file_name = body.get("file_name").and_then(|v| v.as_str()).unwrap_or("");
    let Ok((p, is_sram)) = saves_mgr::resolve_save_path(&settings, file_name) else {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Invalid save file" }))).into_response();
    };
    if is_sram {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Battery saves load automatically on launch" }))).into_response();
    }
    // Always store Undo backup before loading a state (Item 6).
    let tel = st.core.telemetry();
    let gid = storage::sanitize_id(if tel.game_id.is_empty() { "quick" } else { &tel.game_id });
    let undo_path = storage::effective_states_dir(&settings).join(format!("{gid}.undo.state"));
    st.core.save_state(undo_path);
    st.core.load_state(p);
    Json(json!({ "ok": true })).into_response()
}

async fn api_saves_undo(State(st): State<Arc<WebState>>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    if settings.ra_hardcore {
        return hardcore_forbidden("undo_load");
    }
    let tel = st.core.telemetry();
    let gid = storage::sanitize_id(if tel.game_id.is_empty() { "quick" } else { &tel.game_id });
    let undo_path = storage::effective_states_dir(&settings).join(format!("{gid}.undo.state"));
    if undo_path.exists() {
        st.core.load_state(undo_path);
        Json(json!({ "ok": true })).into_response()
    } else {
        Json(json!({ "ok": false, "error": "No undo backup available" })).into_response()
    }
}

async fn api_saves_rename(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let f = body.get("file_name").and_then(|v| v.as_str()).unwrap_or("");
    let l = body.get("label").and_then(|v| v.as_str()).unwrap_or("");
    match saves_mgr::rename_state(&settings, f, l) {
        Ok(()) => Json(json!({ "ok": true })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_saves_duplicate(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let f = body.get("file_name").and_then(|v| v.as_str()).unwrap_or("");
    match saves_mgr::duplicate_state(&settings, f) {
        Ok(nf) => Json(json!({ "ok": true, "file_name": nf })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_saves_delete(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let f = body.get("id").or_else(|| body.get("file_name")).and_then(|v| v.as_str()).unwrap_or("");
    match saves_mgr::delete_save(&settings, f) {
        Ok(()) => Json(json!({ "ok": true })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_saves_reveal(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let settings = st.library.read(|s| s.settings.clone());
    let f = body.get("id").or_else(|| body.get("file_name")).and_then(|v| v.as_str()).unwrap_or("");
    if f.is_empty() {
        saves_mgr::reveal_in_explorer(&storage::effective_states_dir(&settings));
    } else if let Ok((p, _)) = saves_mgr::resolve_save_path(&settings, f) {
        saves_mgr::reveal_in_explorer(&p);
    }
    Json(json!({ "ok": true }))
}

// ---------- Media Manager: Screenshots & Videos (Items 7, 8) ----------
async fn api_media_list(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Query(q): Query<MediaQuery>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    match media_mgr::list_media(&settings, &kind, &q.folder) {
        Ok(res) => Json(res).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_serve_file(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Query(q): Query<MediaQuery>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let Ok(p) = media_mgr::resolve_file_for_serve(&settings, &kind, &q.rel) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match tokio::fs::read(&p).await {
        Ok(bytes) => build_resp(
            StatusCode::OK,
            &[(CONTENT_TYPE.as_str(), mime_for_path(&p)), (CACHE_CONTROL.as_str(), "public, max-age=120")],
            Body::from(bytes),
        ),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn api_media_screenshot_capture(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let tel = st.core.telemetry();
    let game_id = body.get("game_id").and_then(|v| v.as_str()).filter(|s| !s.is_empty()).unwrap_or(&tel.game_id).to_string();
    let game_title = body.get("game_title").and_then(|v| v.as_str()).filter(|s| !s.is_empty()).unwrap_or(&tel.game_title).to_string();
    let mode = body.get("mode").and_then(|v| v.as_str()).unwrap_or(&settings.screenshot_mode);

    let res = if mode == "raw" {
        if let Some((w, h, rgba)) = st.core.capture_raw_frame_rgba() {
            media_mgr::save_screenshot_bytes(&settings, &rgba, true, w, h, &game_id, &game_title)
        } else {
            Err("No raw frame available yet".to_string())
        }
    } else if let Some(data_url) = body.get("image_b64").and_then(|v| v.as_str()) {
        let payload = data_url.split_once(',').map(|(_, b)| b).unwrap_or(data_url);
        match B64.decode(payload.trim()) {
            Ok(bytes) => media_mgr::save_screenshot_bytes(&settings, &bytes, false, 0, 0, &game_id, &game_title),
            Err(e) => Err(format!("Base64 error: {e}")),
        }
    } else if let Some((w, h, rgba)) = st.core.capture_raw_frame_rgba() {
        media_mgr::save_screenshot_bytes(&settings, &rgba, true, w, h, &game_id, &game_title)
    } else {
        Err("No screenshot image payload supplied".to_string())
    };

    match res {
        Ok(rel) => Json(json!({ "ok": true, "rel_path": rel })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_video_save(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let tel = st.core.telemetry();
    let game_id = body.get("game_id").and_then(|v| v.as_str()).filter(|s| !s.is_empty()).unwrap_or(&tel.game_id).to_string();
    let game_title = body.get("game_title").and_then(|v| v.as_str()).filter(|s| !s.is_empty()).unwrap_or(&tel.game_title).to_string();
    let duration = body.get("duration_secs").and_then(|v| v.as_f64()).unwrap_or(0.0) as f32;
    let vid_b64 = body.get("video_b64").and_then(|v| v.as_str()).unwrap_or("");
    let vid_payload = vid_b64.split_once(',').map(|(_, b)| b).unwrap_or(vid_b64);
    let Ok(vid_bytes) = B64.decode(vid_payload.trim()) else {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Invalid video payload" }))).into_response();
    };
    let poster_bytes = body.get("poster_b64").and_then(|v| v.as_str()).and_then(|raw| {
        let p = raw.split_once(',').map(|(_, b)| b).unwrap_or(raw);
        B64.decode(p.trim()).ok()
    });
    match media_mgr::save_video_bytes(&settings, &vid_bytes, poster_bytes.as_deref(), &game_id, &game_title, duration) {
        Ok(rel) => Json(json!({ "ok": true, "rel_path": rel })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_create_folder(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let parent = body.get("parent").and_then(|v| v.as_str()).unwrap_or("");
    let name = body.get("name").and_then(|v| v.as_str()).unwrap_or("");
    match media_mgr::create_folder(&settings, &kind, parent, name) {
        Ok(rel) => Json(json!({ "ok": true, "rel_path": rel })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_rename(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    let name = body.get("new_name").and_then(|v| v.as_str()).unwrap_or("");
    match media_mgr::rename_item(&settings, &kind, rel, name) {
        Ok(nr) => Json(json!({ "ok": true, "rel_path": nr })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_move(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    let dst = body.get("target_folder").and_then(|v| v.as_str()).unwrap_or("");
    match media_mgr::move_item(&settings, &kind, rel, dst) {
        Ok(nr) => Json(json!({ "ok": true, "rel_path": nr })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_delete(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    match media_mgr::delete_item(&settings, &kind, rel) {
        Ok(()) => Json(json!({ "ok": true })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_meta(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    let tags = body.get("tags").and_then(|v| v.as_array()).map(|a| a.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect());
    let note = body.get("note").and_then(|v| v.as_str()).map(|s| s.to_string());
    let fav = body.get("favorite").and_then(|v| v.as_bool());
    match media_mgr::update_meta(&settings, &kind, rel, tags, note, fav) {
        Ok(m) => Json(json!({ "ok": true, "meta": m })).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_media_reveal(
    State(st): State<Arc<WebState>>,
    AxumPath(kind): AxumPath<String>,
    Json(body): Json<Value>,
) -> Json<Value> {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    if rel.is_empty() {
        saves_mgr::reveal_in_explorer(&media_mgr::root_for_kind(&settings, &kind));
    } else if let Ok(p) = media_mgr::resolve_file_for_serve(&settings, &kind, rel) {
        saves_mgr::reveal_in_explorer(&p);
    }
    Json(json!({ "ok": true }))
}

async fn api_media_set_cover(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let rel = body.get("rel_path").and_then(|v| v.as_str()).unwrap_or("");
    let gid = body.get("game_id").and_then(|v| v.as_str()).unwrap_or("");
    if gid.is_empty() {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Missing game_id" }))).into_response();
    }
    let Ok(src) = media_mgr::resolve_file_for_serve(&settings, "screenshots", rel) else {
        return (StatusCode::NOT_FOUND, Json(json!({ "error": "Screenshot not found" }))).into_response();
    };
    let dst = storage::covers_dir().join(format!("{}.png", storage::sanitize_id(gid)));
    if let Ok(img) = image::open(&src) {
        let mut out = std::io::Cursor::new(Vec::new());
        if img.write_to(&mut out, image::ImageFormat::Png).is_ok() {
            let _ = storage::write_atomic_bytes(&dst, &out.into_inner());
            st.library.write(|s| {
                if let Some(r) = s.roms.iter_mut().find(|x| x.id == gid) {
                    r.cover_url = Some(format!("/api/library/cover/{gid}"));
                    let _ = storage::save_library(&s.roms);
                }
            });
            return Json(json!({ "ok": true })).into_response();
        }
    }
    (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "error": "Failed converting cover" }))).into_response()
}

// ---------- Dialogs & Window ----------
async fn api_dialog_open_roms() -> Json<Value> {
    let exts: Vec<String> = spec::SPEC
        .rom_extensions
        .iter()
        .map(|s| s.trim_start_matches('.').to_string())
        .chain(["zip".to_string(), "7z".to_string()])
        .collect();
    let picked = tokio::task::spawn_blocking(move || {
        let refs: Vec<&str> = exts.iter().map(|s| s.as_str()).collect();
        rfd::FileDialog::new().add_filter(spec::APP_NAME, &refs).pick_files()
    })
    .await
    .ok()
    .flatten()
    .unwrap_or_default();
    let paths: Vec<String> = picked.into_iter().map(|p| p.to_string_lossy().to_string()).collect();
    Json(json!({ "paths": paths }))
}

async fn api_dialog_open_folder() -> Json<Value> {
    let picked = tokio::task::spawn_blocking(|| rfd::FileDialog::new().pick_folder())
        .await
        .ok()
        .flatten();
    Json(json!({ "path": picked.map(|p| p.to_string_lossy().to_string()).unwrap_or_default() }))
}

async fn api_dialog_open_file() -> Json<Value> {
    let picked = tokio::task::spawn_blocking(|| rfd::FileDialog::new().pick_file())
        .await
        .ok()
        .flatten();
    Json(json!({ "path": picked.map(|p| p.to_string_lossy().to_string()).unwrap_or_default() }))
}

async fn api_window_action(
    State(st): State<Arc<WebState>>,
    AxumPath(action): AxumPath<String>,
    body: Option<Json<Value>>,
) -> Json<Value> {
    let dir = body.and_then(|Json(v)| v.get("dir").and_then(|d| d.as_str()).map(|s| s.to_string()));
    if let Some(cb) = &st.on_event {
        dispatch_window_action(cb, &action, dir.as_deref());
    }
    Json(json!({ "ok": true }))
}

pub fn dispatch_window_action(cb: &EventCallback, action: &str, dir: Option<&str>) {
    match action {
        "drag" => cb(UserEvent::DragWindow),
        "min" | "minimize" => cb(UserEvent::MinimizeWindow),
        "max" | "maximize" => cb(UserEvent::ToggleMaximizeWindow),
        // Item 14: Closing always exits directly.
        "hide" | "tray" | "close" | "exit" => cb(UserEvent::ExitApp),
        "compact" => cb(UserEvent::ToggleCompact),
        "fullscreen" => cb(UserEvent::SetFullscreen(true)),
        "exit_fullscreen" => cb(UserEvent::SetFullscreen(false)),
        "resize" => {
            #[cfg(target_os = "windows")]
            if let Some(d) = dir.and_then(parse_resize_dir) {
                cb(UserEvent::DragResizeWindow(d));
            }
        }
        _ => {}
    }
}

#[cfg(target_os = "windows")]
pub fn parse_resize_dir(s: &str) -> Option<tao::window::ResizeDirection> {
    use tao::window::ResizeDirection;
    match s {
        "n" => Some(ResizeDirection::North),
        "s" => Some(ResizeDirection::South),
        "e" => Some(ResizeDirection::East),
        "w" => Some(ResizeDirection::West),
        "ne" => Some(ResizeDirection::NorthEast),
        "nw" => Some(ResizeDirection::NorthWest),
        "se" => Some(ResizeDirection::SouthEast),
        "sw" => Some(ResizeDirection::SouthWest),
        _ => None,
    }
}

async fn api_open_arg(State(st): State<Arc<WebState>>, Json(body): Json<OpenArgBody>) -> Json<Value> {
    if let Some(cb) = &st.on_event {
        if body.path.trim().is_empty() {
            cb(UserEvent::ShowWindow);
        } else {
            cb(UserEvent::OpenFileFromExternal(body.path));
        }
    }
    Json(json!({ "ok": true }))
}

// ---------- Gameplay ----------
async fn api_game_launch(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
    let explicit_path = body.get("path").and_then(|v| v.as_str()).unwrap_or("").to_string();
    let rec = if !id.is_empty() { st.library.find_by_id(&id) } else { None };
    let (rom_path, game_id, title) = if let Some(r) = rec {
        (PathBuf::from(&r.path), r.id, r.title)
    } else if !explicit_path.is_empty() {
        let p = PathBuf::from(&explicit_path);
        let t = p.file_stem().and_then(|s| s.to_str()).unwrap_or("Game").to_string();
        (p, storage::sanitize_id(&t), t)
    } else {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Missing ROM id or path" }))).into_response();
    };
    if !rom_path.exists() {
        return (StatusCode::NOT_FOUND, Json(json!({ "error": "ROM file not found" }))).into_response();
    }
    let settings = st.library.read(|ls| ls.settings.clone());
    let ov = settings.per_game.get(&game_id).cloned();

    // Apply ALL 15 PerGameOverride fields and effective paths/settings on game launch.
    let eff_upscale = ov.as_ref().and_then(|o| o.upscale_factor).unwrap_or(settings.upscale_factor);
    let eff_compiler = ov.as_ref().and_then(|o| o.compiler_mode).unwrap_or(settings.compiler_mode);
    let eff_latency = ov.as_ref().and_then(|o| o.audio_latency_ms).unwrap_or(settings.audio_latency_ms);
    let eff_pano = ov.as_ref().and_then(|o| o.audio_stereo_panorama).unwrap_or(settings.audio_stereo_panorama);
    let eff_region = ov.as_ref().and_then(|o| o.region.clone()).unwrap_or_else(|| settings.region.clone());
    let eff_shader = ov.as_ref().and_then(|o| o.video_shader.clone()).unwrap_or_else(|| settings.video_shader.clone());
    let eff_aspect = ov.as_ref().and_then(|o| o.aspect_mode.clone()).unwrap_or_else(|| settings.aspect_mode.clone());
    let eff_bezel_id = ov.as_ref().and_then(|o| o.bezel_id.clone()).unwrap_or_else(|| settings.bezel_id.clone());
    let eff_bezel_en = ov.as_ref().and_then(|o| o.bezel_enabled).unwrap_or_else(|| {
        if ov.as_ref().and_then(|o| o.bezel_id.as_ref()).is_some() {
            !eff_bezel_id.trim().is_empty() && eff_bezel_id != "none"
        } else {
            settings.bezel_enabled
        }
    });
    let eff_skin_id = ov.as_ref().and_then(|o| o.skin3d_id.clone()).unwrap_or_else(|| settings.skin3d_id.clone());
    let eff_skin_en = ov.as_ref().and_then(|o| o.skin3d_enabled).unwrap_or_else(|| {
        if ov.as_ref().and_then(|o| o.skin3d_id.as_ref()).is_some() {
            !eff_skin_id.trim().is_empty() && eff_skin_id != "none"
        } else {
            settings.skin3d_enabled
        }
    });
    let eff_neural = ov.as_ref().and_then(|o| o.neural_mode.clone()).unwrap_or_else(|| settings.neural_mode.clone());
    let eff_depth3d = ov.as_ref().and_then(|o| o.depth3d_mode.clone()).unwrap_or_else(|| settings.depth3d_mode.clone());
    let eff_dual_layout = ov.as_ref().and_then(|o| o.dual_screen_layout.clone()).unwrap_or_else(|| settings.dual_screen_layout.clone());
    let eff_core_options = ov.as_ref().map(|o| o.core_options.clone()).unwrap_or_default();

    st.core.set_runtime_paths(
        storage::effective_saves_dir(&settings),
        storage::effective_bios_dir(&settings),
    );
    st.core.set_hardcore_mode(settings.ra_hardcore);
    st.core.set_auto_save_sram(settings.auto_save_sram);
    st.core.set_single_screen_mode(settings.single_screen_mode);
    st.core.set_upscale(eff_upscale);
    st.core.set_compiler_mode(eff_compiler);
    st.core.set_audio_latency_ms(eff_latency);
    st.core.set_stereo_panorama(eff_pano);
    st.core.set_region(eff_region.clone());
    st.core.set_core_options(eff_core_options.clone());
    st.core.set_rewind_config(settings.rewind_enabled && !settings.ra_hardcore, settings.rewind_buffer_mb);
    st.core.set_fast_forward(1.0);
    st.core.input().set_rumble_enabled(settings.rumble);
    st.core.input().set_turbo_hz(settings.turbo_hz);

    let effective_settings = json!({
        "video_shader": eff_shader,
        "aspect_mode": eff_aspect,
        "upscale_factor": eff_upscale,
        "region": eff_region,
        "bezel_enabled": eff_bezel_en,
        "bezel_id": eff_bezel_id,
        "skin3d_enabled": eff_skin_en,
        "skin3d_id": eff_skin_id,
        "neural_mode": eff_neural,
        "depth3d_mode": eff_depth3d,
        "compiler_mode": eff_compiler,
        "audio_latency_ms": eff_latency,
        "audio_stereo_panorama": eff_pano,
        "dual_screen_layout": eff_dual_layout,
        "core_options": eff_core_options,
    });

    st.library.mark_played(&game_id, 0);
    st.core.load_rom(rom_path, game_id.clone(), title.clone());
    if settings.ra_hardcore {
        st.core.set_cheats(Vec::new());
    } else {
        let cheats = storage::load_cheats_for(&settings, &game_id);
        if !cheats.is_empty() {
            st.core.set_cheats(cheats);
        }
    }
    if let Some(cb) = &st.on_event {
        if ov.is_some() {
            if let Ok(eff_js) = serde_json::to_string(&effective_settings) {
                cb(UserEvent::EvalJs(format!(
                    "window.STORM_VIEWPORT?.applySettings?.(Object.assign({{}}, window.__STORM_APP__?.settings || {{}}, {eff_js}));"
                )));
            }
        }
    }
    // Auto-start RA session in background if logged in.
    if storage::load_ra_credentials().is_some() {
        let st_bg = Arc::clone(&st);
        tokio::spawn(async move {
            tokio::time::sleep(Duration::from_millis(600)).await;
            let hash = st_bg.core.loaded_ra_hash();
            if hash.len() == 32 {
                let hc = st_bg.library.read(|ls| ls.settings.ra_hardcore);
                if let Ok(sess) = st_bg.ra.fetch_game_session(&hash, hc).await {
                    let achs: Vec<(u32, String)> = sess.achievements.iter().filter(|a| !a.unlocked || !hc).map(|a| (a.id, a.mem_addr.clone())).collect();
                    let lbs: Vec<(u32, String, String)> = sess.leaderboards.iter().map(|l| (l.id, l.mem.clone(), l.format.clone())).collect();
                    st_bg.core.ra_activate_session(achs, lbs, sess.rich_presence_patch.clone());
                    if let Ok(mut g) = st_bg.ra_state.lock() {
                        *g = sess;
                    }
                }
            }
        });
    }
    if let Some(cb) = &st.on_event {
        cb(UserEvent::UpdateTooltip(format!("{} - {}", spec::APP_NAME, title)));
    }
    Json(json!({ "ok": true, "game_id": game_id, "title": title, "overrides": ov, "effective_settings": effective_settings })).into_response()
}

async fn api_game_stop(State(st): State<Arc<WebState>>) -> Json<Value> {
    st.core.ra_reset();
    st.core.unload_rom();
    let settings = st.library.read(|ls| ls.settings.clone());
    st.core.set_upscale(settings.upscale_factor);
    st.core.set_compiler_mode(settings.compiler_mode);
    st.core.set_audio_latency_ms(settings.audio_latency_ms);
    st.core.set_stereo_panorama(settings.audio_stereo_panorama);
    st.core.set_region(settings.region);
    st.core.set_fast_forward(1.0);
    if let Some(cb) = &st.on_event {
        cb(UserEvent::UpdateTooltip(spec::APP_NAME.to_string()));
    }
    Json(json!({ "ok": true }))
}

async fn api_game_pause(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let paused = body.get("paused").and_then(|v| v.as_bool()).unwrap_or(!st.core.is_paused());
    st.core.set_paused(paused);
    Json(json!({ "ok": true, "paused": paused }))
}

async fn api_game_reset(State(st): State<Arc<WebState>>) -> Json<Value> {
    st.core.reset(false);
    Json(json!({ "ok": true }))
}

async fn api_game_action(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let settings = st.library.read(|s| s.settings.clone());
    let action = body.get("action").and_then(|v| v.as_str()).unwrap_or("");
    let tel = st.core.telemetry();
    let gid = storage::sanitize_id(if tel.game_id.is_empty() { "quick" } else { &tel.game_id });
    let slot = body.get("slot").and_then(|v| v.as_u64()).unwrap_or(0);
    let states_dir = storage::effective_states_dir(&settings);
    let state_path = states_dir.join(format!("{gid}.slot{slot}.state"));
    let thumb_path = state_path.with_extension("png");
    match action {
        "save_state" | "save" => {
            st.core.save_state_with_thumb(state_path, thumb_path, format!("Slot {slot}"), 0);
        }
        "load_state" | "load" => {
            if settings.ra_hardcore { return hardcore_forbidden("load_state"); }
            let undo = states_dir.join(format!("{gid}.undo.state"));
            st.core.save_state(undo);
            st.core.load_state(state_path);
        }
        "undo_load" => {
            if settings.ra_hardcore { return hardcore_forbidden("undo_load"); }
            let undo = states_dir.join(format!("{gid}.undo.state"));
            if undo.exists() { st.core.load_state(undo); }
        }
        "rewind" | "rewind_step" => {
            if settings.ra_hardcore { return hardcore_forbidden("rewind"); }
            st.core.rewind_step();
        }
        "rewind_start" => {
            if settings.ra_hardcore { return hardcore_forbidden("rewind_start"); }
            st.core.set_rewind_hold(true);
        }
        "rewind_stop" => st.core.set_rewind_hold(false),
        "frame_advance" => {
            if settings.ra_hardcore { return hardcore_forbidden("frame_advance"); }
            st.core.frame_advance();
        }
        "set_speed" => {
            let norm = body
                .get("speed_multiplier")
                .or_else(|| body.get("mult"))
                .or_else(|| body.get("speed"))
                .or_else(|| body.get("value"))
                .and_then(parse_speed_json_val)
                .unwrap_or(1.0);
            if settings.ra_hardcore && norm > 0.0 && norm < 0.99 {
                return hardcore_forbidden("slow_motion");
            }
            st.core.set_fast_forward(norm);
            return Json(json!({
                "ok": true,
                "action": action,
                "speed_multiplier": norm,
                "speed_label": crate::core_abi::format_speed_label(norm),
            })).into_response();
        }
        "cycle_speed" => {
            const PRESETS: [f32; 8] = [0.5, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 0.0];
            let mut next = if body.get("reset").and_then(|v| v.as_bool()).unwrap_or(false) {
                1.0
            } else {
                let cur = crate::core_abi::normalize_speed_mult(tel.fast_forward);
                let idx = PRESETS.iter().position(|&p| (p - cur).abs() < 0.05).unwrap_or(1);
                PRESETS[(idx + 1) % PRESETS.len()]
            };
            if settings.ra_hardcore && next > 0.0 && next < 0.99 {
                next = 1.0;
            }
            st.core.set_fast_forward(next);
            return Json(json!({
                "ok": true,
                "action": action,
                "speed_multiplier": next,
                "speed_label": crate::core_abi::format_speed_label(next),
            })).into_response();
        }
        "slow_motion" => {
            if settings.ra_hardcore { return hardcore_forbidden("slow_motion"); }
            let cur = crate::core_abi::normalize_speed_mult(tel.fast_forward);
            let next = body
                .get("active")
                .and_then(|v| v.as_bool())
                .map(|on| if on { 0.5 } else { 1.0 })
                .unwrap_or_else(|| if (cur - 0.5).abs() < 0.05 { 1.0 } else { 0.5 });
            st.core.set_fast_forward(next);
            return Json(json!({
                "ok": true,
                "action": action,
                "speed_multiplier": next,
                "speed_label": crate::core_abi::format_speed_label(next),
            })).into_response();
        }
        "fast_forward" | "ff" => {
            let explicit = body
                .get("speed_multiplier")
                .or_else(|| body.get("mult"))
                .or_else(|| body.get("speed"));
            let target = explicit
                .and_then(parse_speed_json_val)
                .unwrap_or_else(|| crate::core_abi::normalize_speed_mult(settings.fast_forward_mult));
            let cur = crate::core_abi::normalize_speed_mult(tel.fast_forward);
            let is_active = cur == 0.0 || (cur - 1.0).abs() > 0.05;
            let next = if explicit.is_some() {
                target
            } else if is_active {
                1.0
            } else if (target - 1.0).abs() < 0.05 {
                2.0
            } else {
                target
            };
            if settings.ra_hardcore && next > 0.0 && next < 0.99 {
                return hardcore_forbidden("slow_motion");
            }
            st.core.set_fast_forward(next);
            return Json(json!({
                "ok": true,
                "action": action,
                "speed_multiplier": next,
                "speed_label": crate::core_abi::format_speed_label(next),
            })).into_response();
        }
        "swap_screens" => {
            st.core.swap_screens();
        }
        "toggle_single_screen" => {
            let en = body.get("enabled").and_then(|v| v.as_bool()).unwrap_or(!settings.single_screen_mode);
            st.library.write(|ls| {
                ls.settings.single_screen_mode = en;
                let _ = storage::save_settings(&ls.settings);
            });
            st.core.set_single_screen_mode(en);
        }
        "toggle_walkthrough" => {
            return Json(json!({ "ok": true, "action": "toggle_walkthrough" })).into_response();
        }
        "cheats_list" => {
            let list = storage::load_cheats_for(&settings, &gid);
            return Json(json!({ "ok": true, "action": action, "cheats": list })).into_response();
        }
        "cheats_toggle" => {
            if settings.ra_hardcore { return hardcore_forbidden("cheats_toggle"); }
            let cid = body.get("id").and_then(|v| v.as_str()).unwrap_or("");
            let idx_opt = body.get("index").and_then(|v| v.as_u64()).map(|n| n as usize);
            let mut list = storage::load_cheats_for(&settings, &gid);
            if !cid.is_empty() {
                for ch in &mut list {
                    if ch.id == cid {
                        ch.enabled = !ch.enabled;
                    }
                }
            } else if let Some(idx) = idx_opt {
                if let Some(ch) = list.get_mut(idx) {
                    ch.enabled = !ch.enabled;
                }
            }
            let _ = storage::save_cheats_for(&settings, &gid, &list);
            st.core.set_cheats(list.clone());
            return Json(json!({ "ok": true, "action": action, "cheats": list })).into_response();
        }
        "cheats_add" => {
            if settings.ra_hardcore { return hardcore_forbidden("cheats_add"); }
            let name = body.get("name").and_then(|v| v.as_str()).unwrap_or("Cheat").trim().to_string();
            let code = body.get("code").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
            let enabled = body.get("enabled").and_then(|v| v.as_bool()).unwrap_or(true);
            let mut list = storage::load_cheats_for(&settings, &gid);
            if !code.is_empty() {
                let id = format!("ch_{:08x}", rand::random::<u32>());
                list.push(crate::models::CheatEntry { id, name, code, enabled });
                let _ = storage::save_cheats_for(&settings, &gid, &list);
                st.core.set_cheats(list.clone());
            }
            return Json(json!({ "ok": true, "action": action, "cheats": list })).into_response();
        }
        "turbo_toggle" => {
            let active = st.core.input().toggle_turbo();
            return Json(json!({ "ok": true, "action": action, "turbo_active": active })).into_response();
        }
        "reset" => st.core.reset(false),
        "hard_reset" => st.core.reset(true),
        "disc_swap" | "swap_disc" => {
            let idx = body.get("index").and_then(|v| v.as_i64()).unwrap_or((tel.disc_index + 1) as i64) as i32;
            let p = body.get("path").and_then(|v| v.as_str()).map(PathBuf::from);
            st.core.swap_disc(idx, p);
        }
        "fds_flip" => st.core.fds_flip_side(),
        "amiibo_remove" => st.core.remove_amiibo(),
        "amiibo_load" => {
            if let Some(p) = body.get("path").and_then(|v| v.as_str()) {
                st.core.load_amiibo(PathBuf::from(p));
            }
        }
        "amiibo" => {
            if body.get("remove").and_then(|v| v.as_bool()).unwrap_or(false) {
                st.core.remove_amiibo();
            } else if let Some(p) = body.get("path").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
                st.core.load_amiibo(PathBuf::from(p));
            } else {
                let picked = tokio::task::spawn_blocking(|| {
                    rfd::FileDialog::new().add_filter("Amiibo / NFC", &["bin", "nfc"]).pick_file()
                }).await.ok().flatten();
                if let Some(p) = picked {
                    st.core.load_amiibo(p);
                }
            }
        }
        "mic_on" | "mic" => st.core.input().set_mic(!st.core.input().mic_active()),
        "mic_off" => st.core.input().set_mic(false),
        "lid_close" | "lid" => st.core.input().set_lid_closed(!st.core.input().lid_closed()),
        "lid_open" => st.core.input().set_lid_closed(false),
        "tape_play" => st.core.tape_action("play"),
        "tape_stop" => st.core.tape_action("stop"),
        "tape_rewind" => st.core.tape_action("rewind"),
        _ => {}
    }
    Json(json!({ "ok": true, "action": action })).into_response()
}

async fn api_input_state(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let mask = body.get("mask").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
    let port = body.get("port").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
    st.core.input().set_web_keys(port, mask);
    Json(json!({ "ok": true }))
}

async fn api_input_pointer(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let x = body.get("x").and_then(|v| v.as_f64()).unwrap_or(0.5) as f32;
    let y = body.get("y").and_then(|v| v.as_f64()).unwrap_or(0.5) as f32;
    let down = body.get("down").and_then(|v| v.as_bool()).unwrap_or(false);
    let right = body.get("right_down").and_then(|v| v.as_bool()).unwrap_or(false);
    st.core.input().set_pointer(x, y, down, right);
    Json(json!({ "ok": true }))
}

async fn api_get_cheats(State(st): State<Arc<WebState>>, AxumPath(game_id): AxumPath<String>) -> Json<Value> {
    let settings = st.library.read(|ls| ls.settings.clone());
    Json(json!({ "cheats": storage::load_cheats_for(&settings, &game_id) }))
}

async fn api_save_cheats(
    State(st): State<Arc<WebState>>,
    AxumPath(game_id): AxumPath<String>,
    Json(body): Json<Value>,
) -> Response {
    let settings = st.library.read(|ls| ls.settings.clone());
    if settings.ra_hardcore {
        return hardcore_forbidden("cheats_save");
    }
    let entries: Vec<crate::models::CheatEntry> = body
        .get("cheats")
        .and_then(|v| serde_json::from_value(v.clone()).ok())
        .unwrap_or_default();
    let _ = storage::save_cheats_for(&settings, &game_id, &entries);
    st.core.set_cheats(entries);
    Json(json!({ "ok": true })).into_response()
}

// ---------- SGW Store (strictly platform-scoped!) ----------
async fn api_sgw_platforms(State(st): State<Arc<WebState>>) -> Response {
    match st.sgw.fetch_platforms().await {
        Ok(list) => Json(json!({ "platforms": list })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e, "platforms": [] }))).into_response(),
    }
}

async fn api_sgw_catalog(State(st): State<Arc<WebState>>, Query(q): Query<SgwQuery>) -> Response {
    let pid = if q.platform_id.is_empty() { None } else { Some(q.platform_id.as_str()) };
    let tr = q.translated == "1" || q.translated == "true";
    let force = q.refresh == "1" || q.refresh == "true";
    match st.sgw.fetch_games_opts(pid, tr, force).await {
        Ok(games) => Json(json!({ "games": games })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e, "games": [] }))).into_response(),
    }
}

async fn api_sgw_cover(State(st): State<Arc<WebState>>, Query(q): Query<UrlQuery>) -> Response {
    match st.sgw.fetch_proxy_image(&q.url).await {
        Ok((bytes, mime)) => {
            let mut resp = Response::builder().status(StatusCode::OK);
            resp = resp.header(CONTENT_TYPE, mime);
            resp = resp.header(CACHE_CONTROL, "public, max-age=86400");
            resp.body(Body::from(bytes)).unwrap_or_else(|_| StatusCode::INTERNAL_SERVER_ERROR.into_response())
        }
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn api_sgw_download(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let id = body.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
    let rid = body.get("release_id").and_then(|v| v.as_str()).map(|s| s.to_string());
    let name = body.get("file_name").and_then(|v| v.as_str()).unwrap_or("").to_string();
    if id.is_empty() {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Missing game id" }))).into_response();
    }
    let ev_cb = st.on_event.clone();
    match st
        .sgw
        .download_game(&id, rid.as_deref(), &name, move |done, total, _pct| {
            if let Some(cb) = &ev_cb {
                cb(UserEvent::TaskbarProgress { done, total });
            }
        })
        .await
    {
        Ok(dest) => {
            let rec = st.library.add_or_update_file(&dest).ok();
            if let Some(ref r) = rec {
                spawn_metadata_batch(Arc::clone(&st), vec![r.id.clone()]);
            }
            if let Some(cb) = &st.on_event {
                cb(UserEvent::TaskbarProgress { done: 0, total: 0 });
            }
            Json(json!({ "ok": true, "path": dest.to_string_lossy(), "game": rec })).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

// ---------- RetroAchievements ----------
async fn api_ra_status(State(st): State<Arc<WebState>>) -> Json<Value> {
    let mut s = st.ra_state.lock().unwrap_or_else(|e| e.into_inner()).clone();
    s.hardcore = st.library.read(|ls| ls.settings.ra_hardcore);
    s.pending_queue_len = storage::load_ra_pending_queue().len();
    Json(serde_json::to_value(&s).unwrap_or_else(|_| json!({})))
}

async fn api_ra_login(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let user = body.get("username").and_then(|v| v.as_str()).unwrap_or("");
    let pass = body.get("password").and_then(|v| v.as_str()).unwrap_or("");
    match st.ra.login(user, pass).await {
        Ok(sess) => {
            st.library.write(|ls| {
                ls.settings.ra_username = sess.username.clone();
                let _ = storage::save_settings(&ls.settings);
            });
            if let Ok(mut g) = st.ra_state.lock() {
                *g = sess.clone();
            }
            let _ = st.ra.flush_pending_queue().await;
            Json(json!({ "ok": true, "session": sess })).into_response()
        }
        Err(e) => (StatusCode::UNAUTHORIZED, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_ra_logout(State(st): State<Arc<WebState>>) -> Json<Value> {
    st.ra.logout();
    st.core.ra_reset();
    if let Ok(mut g) = st.ra_state.lock() {
        *g = RaSessionState::default();
    }
    Json(json!({ "ok": true }))
}

async fn api_ra_refresh(State(st): State<Arc<WebState>>) -> Response {
    let hash = st.core.loaded_ra_hash();
    if hash.is_empty() {
        return Json(json!({ "ok": false, "error": "No active game hash" })).into_response();
    }
    let hc = st.library.read(|ls| ls.settings.ra_hardcore);
    match st.ra.fetch_game_session(&hash, hc).await {
        Ok(sess) => {
            let achs: Vec<(u32, String)> = sess.achievements.iter().filter(|a| !a.unlocked || !hc).map(|a| (a.id, a.mem_addr.clone())).collect();
            let lbs: Vec<(u32, String, String)> = sess.leaderboards.iter().map(|l| (l.id, l.mem.clone(), l.format.clone())).collect();
            st.core.ra_activate_session(achs, lbs, sess.rich_presence_patch.clone());
            if let Ok(mut g) = st.ra_state.lock() {
                *g = sess.clone();
            }
            Json(json!({ "ok": true, "session": sess })).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_ra_test(State(st): State<Arc<WebState>>) -> Json<Value> {
    Json(serde_json::to_value(st.ra.test_connection().await).unwrap_or_else(|_| json!({})))
}

// ---------- Netplay ----------
async fn api_netplay_status(State(st): State<Arc<WebState>>) -> Json<Value> {
    Json(serde_json::to_value(st.netplay.status()).unwrap_or_else(|_| json!({})))
}

async fn api_netplay_rooms(State(st): State<Arc<WebState>>) -> Response {
    match st.netplay.list_sgw_rooms().await {
        Ok(rooms) => Json(json!({ "rooms": rooms })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e, "rooms": [] }))).into_response(),
    }
}

async fn api_netplay_lan_discover(State(st): State<Arc<WebState>>) -> Json<Value> {
    let port = st.library.read(|ls| ls.settings.netplay_port);
    let np = st.netplay.clone();
    let rooms = tokio::task::spawn_blocking(move || np.discover_lan(port)).await.unwrap_or_default();
    Json(json!({ "rooms": rooms }))
}

async fn api_netplay_action(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let act = body.get("action").and_then(|v| v.as_str()).unwrap_or("");
    let mode = body.get("mode").and_then(|v| v.as_str()).unwrap_or("local");
    let nick = body.get("nick").and_then(|v| v.as_str()).unwrap_or("STORM Player").to_string();
    let host_raw = body.get("host").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
    let room_code = body.get("room_code").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
    let tel = st.core.telemetry();
    let title = if tel.game_title.is_empty() { format!("{} Session", spec::SLUG) } else { tel.game_title };
    let default_port = st.library.read(|ls| ls.settings.netplay_port);

    let res = match act {
        "stop" => {
            st.core.netplay_stop();
            st.netplay.stop();
            Ok(st.netplay.status())
        }
        "host" => match mode {
            "local" => {
                st.core.netplay_start_local(title.clone());
                Ok(st.netplay.start_local(&title, &nick))
            }
            "lan" => {
                st.core.netplay_start_lan_host(title.clone(), format!("{}-LAN", spec::SLUG), default_port);
                Ok(st.netplay.start_lan_host(&title, &nick, default_port))
            }
            "online" | "internet" | "link" | "local_over_internet" => {
                let is_link = mode == "link" || mode == "local_over_internet";
                let r = st.netplay.create_sgw_room(&title, &nick, is_link, if room_code.is_empty() { None } else { Some(&room_code) }).await;
                if let Ok(ref sess) = r {
                    st.core.netplay_start_internet(if is_link { 6 } else { 4 }, sess.room_code.clone(), sess.player_slot as i32, title);
                }
                r
            }
            _ => Err("Unknown netplay mode".to_string()),
        },
        "join" => match mode {
            "lan" => {
                let (ip, port) = if let Some((h, p)) = host_raw.split_once(':') {
                    (h.to_string(), p.parse().unwrap_or(default_port))
                } else {
                    (host_raw, default_port)
                };
                st.core.netplay_start_lan_client(ip.clone(), port);
                Ok(st.netplay.start_lan_client(&ip, port, &nick))
            }
            "online" | "internet" | "link" | "local_over_internet" => {
                let code = if room_code.is_empty() { host_raw } else { room_code };
                let r = st.netplay.join_sgw_room(&code, &nick).await;
                if let Ok(ref sess) = r {
                    let is_link = sess.mode == "local_over_internet";
                    st.core.netplay_start_internet(if is_link { 7 } else { 5 }, sess.room_code.clone(), sess.player_slot as i32, sess.game_title.clone());
                }
                r
            }
            _ => Ok(st.netplay.start_local(&title, &nick)),
        },
        _ => Ok(st.netplay.status()),
    };

    match res {
        Ok(status) => Json(json!({ "ok": true, "status": status })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_netplay_chat(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let nick = body.get("sender").and_then(|v| v.as_str()).unwrap_or("Player");
    let text = body.get("text").and_then(|v| v.as_str()).unwrap_or("");
    st.netplay.enqueue_chat(nick, text);
    Json(json!({ "ok": true, "status": st.netplay.status() }))
}

// ---------- Updater ----------
async fn api_updater_check(State(st): State<Arc<WebState>>) -> Json<Value> {
    let info = updater::check_for_updates(&st.http).await;
    if let Ok(mut g) = st.last_update.lock() { *g = Some(info.clone()); }
    Json(json!({
        "available": info.has_update,
        "has_update": info.has_update,
        "current": info.current_version,
        "current_version": info.current_version,
        "latest": info.latest_version,
        "latest_version": info.latest_version,
        "title": info.title,
        "notes": info.notes,
        "published_at": info.published_at,
        "source": info.source,
        "asset_name": info.asset_name,
        "download_url": info.download_url,
        "sgw_download_url": info.sgw_download_url,
        "github_download_url": info.github_download_url,
        "error": info.error,
    }))
}

async fn api_updater_download(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let mirror = body.get("mirror").and_then(|v| v.as_str()).unwrap_or("github");
    let Some(mut info) = st.last_update.lock().unwrap_or_else(|e| e.into_inner()).clone() else {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "Check for updates first" }))).into_response();
    };
    if mirror == "sgw" && !info.sgw_download_url.is_empty() {
        info.download_url = info.sgw_download_url.clone();
        info.asset_name = info.sgw_asset_name.clone();
    } else if mirror == "github" && !info.github_download_url.is_empty() {
        info.download_url = info.github_download_url.clone();
        info.asset_name = info.github_asset_name.clone();
    }
    let cb = st.on_event.clone();
    match updater::download_installer(&st.http, &info, move |dl, tot, pct| {
        if let Some(ev) = &cb {
            ev(UserEvent::TaskbarProgress { done: pct as u64, total: 100 });
            ev(UserEvent::UpdateDownloadProgress { downloaded: dl, total: tot, percent: pct, status: "downloading".to_string() });
        }
    })
    .await
    {
        Ok(dest) => {
            if let Ok(mut slot) = st.last_installer_path.lock() { *slot = Some(dest.clone()); }
            Json(json!({ "ok": true, "path": dest.to_string_lossy() })).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_updater_install(State(st): State<Arc<WebState>>) -> Response {
    let Some(path) = st.last_installer_path.lock().unwrap_or_else(|e| e.into_inner()).clone() else {
        return (StatusCode::BAD_REQUEST, Json(json!({ "error": "No downloaded installer" }))).into_response();
    };
    if let Some(cb) = &st.on_event {
        cb(UserEvent::LaunchInstaller(path));
    } else if let Err(e) = updater::launch_installer_uac(&path) {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "error": e }))).into_response();
    }
    Json(json!({ "ok": true })).into_response()
}

// ---------- WebSockets ----------
async fn ws_video_handler(State(st): State<Arc<WebState>>, ws: WebSocketUpgrade) -> Response {
    ws.on_upgrade(move |socket| handle_ws_video(st, socket))
}

async fn handle_ws_video(st: Arc<WebState>, socket: WebSocket) {
    let (mut sender, mut receiver) = socket.split();
    let mut frame_rx = st.core.subscribe_frames();
    let mut ra_rx = st.ra_events_tx.subscribe();
    let mut tel_tick = tokio::time::interval(Duration::from_millis(120));

    loop {
        tokio::select! {
            changed = frame_rx.changed() => {
                if changed.is_err() { break; }
                if !st.core.is_running() { continue; }
                let pkt = frame_rx.borrow_and_update().clone();
                if pkt.bytes.len() >= 16 {
                    if sender.send(Message::Binary(Bytes::copy_from_slice(&pkt.bytes))).await.is_err() {
                        break;
                    }
                }
            }
            Ok(ra_msg) = ra_rx.recv() => {
                if sender.send(Message::Text(ra_msg.into())).await.is_err() {
                    break;
                }
            }
            _ = tel_tick.tick() => {
                let t = st.core.telemetry();
                let np = st.netplay.status();
                let payload = json!({
                    "fps": t.fps,
                    "audio_fill": t.audio_fill_ratio,
                    "rumble": t.rumble_strength,
                    "disc_index": t.disc_index,
                    "disc_count": t.disc_count,
                    "rewind_frames": t.rewind_frames,
                    "paused": t.paused,
                    "running": t.running,
                    "active_platform": t.active_platform,
                    "screen_count": t.screen_count,
                    "dual_screen": t.screen_count > 1,
                    "fast_forward": t.fast_forward,
                    "speed_multiplier": t.fast_forward,
                    "speed_label": t.speed_label,
                    "netplay_active": np.active,
                    "netplay_ping": np.ping_ms,
                    "netplay_players": np.player_count,
                    "vmu_b64": Value::Null,
                });
                if sender.send(Message::Text(payload.to_string().into())).await.is_err() {
                    break;
                }
            }
            incoming = receiver.next() => {
                match incoming {
                    Some(Ok(Message::Text(txt))) => {
                        if let Ok(msg) = serde_json::from_str::<WsInputMsg>(&txt) {
                            match msg.kind.as_str() {
                                "keys" => st.core.input().set_web_keys(msg.port, msg.mask),
                                "pointer" => st.core.input().set_pointer(msg.x, msg.y, msg.down, msg.right_down),
                                "vmu_keys" => st.core.input().set_vmu_keys(msg.mask),
                                "keyboard" => st.core.input().push_keyboard_event(msg.code, msg.pressed),
                                _ => {}
                            }
                        }
                    }
                    Some(Ok(Message::Close(_))) | None | Some(Err(_)) => break,
                    _ => {}
                }
            }
        }
    }
}

async fn ws_audio_tap_handler(State(st): State<Arc<WebState>>, ws: WebSocketUpgrade) -> Response {
    ws.on_upgrade(move |socket| handle_ws_audio_tap(st, socket))
}

async fn handle_ws_audio_tap(st: Arc<WebState>, mut socket: WebSocket) {
    let mut rx = st.core.subscribe_audio_tap();
    loop {
        tokio::select! {
            res = rx.recv() => match res {
                Ok(samples) => {
                    let bytes: &[u8] = unsafe {
                        std::slice::from_raw_parts(samples.as_ptr() as *const u8, samples.len() * 2)
                    };
                    if socket.send(Message::Binary(Bytes::copy_from_slice(bytes))).await.is_err() {
                        break;
                    }
                }
                Err(tokio::sync::broadcast::error::RecvError::Lagged(_)) => continue,
                Err(_) => break,
            },
            incoming = socket.recv() => {
                if matches!(incoming, Some(Ok(Message::Close(_))) | None | Some(Err(_))) {
                    break;
                }
            }
        }
    }
}


// ---------- Wave 2: Safe External URL Opener & In-Game SGW Walkthrough API ----------
#[derive(Deserialize)]
struct OpenUrlBody {
    #[serde(default)]
    url: String,
}

fn is_allowed_external_url(raw: &str) -> bool {
    let Ok(u) = url::Url::parse(raw.trim()) else {
        return false;
    };
    if u.scheme() != "https" {
        return false;
    }
    let Some(host) = u.host_str().map(|h| h.to_ascii_lowercase()) else {
        return false;
    };
    const ALLOWED: &[&str] = &[
        "stormgamesworld.ru",
        "github.com",
        "strategywiki.org",
        "wikipedia.org",
        "retroachievements.org",
        "archive.org",
    ];
    ALLOWED.iter().any(|d| host == *d || host.ends_with(&format!(".{d}")))
}

async fn api_open_url(Json(body): Json<OpenUrlBody>) -> Response {
    if !is_allowed_external_url(&body.url) {
        return (StatusCode::BAD_REQUEST, Json(json!({ "ok": false, "error": "URL not allowed" }))).into_response();
    }
    let u = body.url.trim().to_string();
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        let _ = std::process::Command::new("rundll32")
            .args(["url.dll,FileProtocolHandler", &u])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn();
    }
    Json(json!({ "ok": true })).into_response()
}

#[derive(Deserialize)]
struct WalkthroughQuery {
    #[serde(default)]
    title: String,
    #[serde(default)]
    platform: String,
    #[serde(default)]
    game_id: String,
    #[serde(default)]
    refresh: String,
}

#[derive(Deserialize)]
struct WalkthroughChapterQuery {
    #[serde(default)]
    chapter_page: String,
    #[serde(default)]
    title: String,
    #[serde(default)]
    platform: String,
}

async fn api_walkthrough(
    State(st): State<Arc<WebState>>,
    Query(q): Query<WalkthroughQuery>,
) -> Response {
    let title = if q.title.trim().is_empty() {
        st.core.telemetry().game_title
    } else {
        q.title.clone()
    };
    if title.trim().is_empty() {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Missing game title" }))).into_response();
    }
    let platform = if q.platform.trim().is_empty() {
        spec::SPEC.platforms.first().copied().unwrap_or("Retro").to_string()
    } else {
        q.platform.clone()
    };
    let refresh = q.refresh == "1" || q.refresh.eq_ignore_ascii_case("true");
    let gid_opt = if q.game_id.trim().is_empty() { None } else { Some(q.game_id.as_str()) };
    let ra_hardcore = st.library.read(|ls| ls.settings.ra_hardcore);
    match st.sgw.fetch_walkthrough(&title, &platform, gid_opt, refresh).await {
        Ok(mut val) => {
            if let Some(obj) = val.as_object_mut() {
                obj.insert("raHardcore".to_string(), Value::Bool(ra_hardcore));
            }
            Json(val).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "success": false, "error": e, "raHardcore": ra_hardcore }))).into_response(),
    }
}

async fn api_walkthrough_chapter(
    State(st): State<Arc<WebState>>,
    Query(q): Query<WalkthroughChapterQuery>,
) -> Response {
    if q.chapter_page.trim().is_empty() {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Missing chapter_page" }))).into_response();
    }
    match st.sgw.fetch_walkthrough_chapter(&q.chapter_page, &q.title, &q.platform).await {
        Ok(val) => Json(val).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "success": false, "error": e }))).into_response(),
    }
}

async fn api_walkthrough_progress_get(AxumPath(game_id): AxumPath<String>) -> Json<Value> {
    Json(storage::load_walkthrough_progress(&game_id))
}

async fn api_walkthrough_progress_save(
    AxumPath(game_id): AxumPath<String>,
    Json(body): Json<Value>,
) -> Json<Value> {
    let _ = storage::save_walkthrough_progress(&game_id, body);
    Json(json!({ "ok": true }))
}
