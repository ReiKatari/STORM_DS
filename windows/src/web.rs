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
use futures_util::{SinkExt, StreamExt};
use rand::Rng;
use serde::Deserialize;
use serde_json::{json, Value};

use crate::core_abi::CoreHost;
use crate::library::{safe_join_under, LibraryEngine};
use crate::models::{PerGameOverride, UpdateInfo, UserEvent};
use crate::ra::{RaClient, RaSessionState};
use crate::sgw::SgwClient;
use crate::spec;
use crate::storage;
use crate::updater;

const UI_INDEX_HTML: &str = include_str!("../ui/index.html");
const UI_STYLES_CSS: &str = include_str!("../ui/styles.css");
const UI_I18N_JS: &str = include_str!("../ui/i18n.js");
const UI_SHADERS_JS: &str = include_str!("../ui/shaders.js");
const UI_VIEWPORT_JS: &str = include_str!("../ui/viewport.js");
const UI_GUIDE_JS: &str = include_str!("../ui/guide.js");
const UI_APP_JS: &str = include_str!("../ui/app.js");

const INDEX_CSP: &str = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https://stormgamesworld.ru https://media.retroachievements.org; font-src 'self' data:; media-src 'self' blob: data:; connect-src 'self' ws://127.0.0.1:* ws://localhost:* blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'none';";

pub type EventCallback = Arc<dyn Fn(UserEvent) + Send + Sync>;

#[derive(Clone)]
pub struct WebState {
    pub library: LibraryEngine,
    pub core: Arc<CoreHost>,
    pub http: reqwest::Client,
    pub sgw: SgwClient,
    pub ra: Arc<RaClient>,
    pub ra_state: Arc<Mutex<RaSessionState>>,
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

// Cryptographic random 24-byte hex session token (48 hex chars).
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
    let needs_auth = path.starts_with("/api/") || path == "/ws/video";
    if needs_auth {
        let is_public_cover = path.starts_with("/api/library/cover/") || path.starts_with("/api/covers/");
        let token_ok = has_valid_token(req.headers(), &st.session_token)
            || has_valid_query_token(req.uri().query(), &st.session_token)
            || is_public_cover;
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

    let state = Arc::new(WebState {
        library,
        core,
        sgw: SgwClient::new(http.clone()),
        ra: Arc::new(RaClient::new(http.clone())),
        ra_state: Arc::new(Mutex::new(RaClient::load_saved_status())),
        last_update: Arc::new(Mutex::new(None)),
        last_installer_path: Arc::new(Mutex::new(None)),
        extra_settings: Arc::new(Mutex::new(BTreeMap::new())),
        http,
        on_event,
        session_token: session_token.clone(),
        expected_host: format!("127.0.0.1:{port}"),
    });

    let app = Router::new()
        // Static UI routes
        .route("/", get(serve_index))
        .route("/index.html", get(serve_index))
        .route("/styles.css", get(serve_css))
        .route("/i18n.js", get(serve_i18n))
        .route("/shaders.js", get(serve_shaders))
        .route("/viewport.js", get(serve_viewport))
        .route("/guide.js", get(serve_guide))
        .route("/app.js", get(serve_app))
        .route("/icon.png", get(serve_icon))
        .route("/guide/{file}", get(serve_guide_asset))
        .route("/assets/{*path}", get(serve_asset_file))
        // Core spec, settings, state
        .route("/api/spec", get(api_spec))
        .route("/api/state", get(api_state))
        .route("/api/stats", get(api_stats))
        .route("/api/settings", get(api_get_settings).post(api_save_settings))
        // Assets manifests
        .route("/api/assets/skins3d", get(api_skins3d_manifest))
        .route("/api/assets/bezels", get(api_bezels_manifest))
        // Library routes
        .route("/api/library", get(api_library_list))
        .route("/api/library/add", post(api_library_add))
        .route("/api/library/scan", post(api_library_scan))
        .route("/api/library/favorite", post(api_library_favorite))
        .route("/api/library/remove", post(api_library_remove))
        .route("/api/library/per_game", post(api_library_per_game))
        .route("/api/library/cover/{id}", get(api_cover_by_id))
        .route("/api/covers/{file}", get(api_cover_by_file))
        // Dialogs & Window actions
        .route("/api/dialog/open_roms", post(api_dialog_open_roms))
        .route("/api/dialog/open_folder", post(api_dialog_open_folder))
        .route("/api/window/{action}", post(api_window_action))
        .route("/api/open-arg", post(api_open_arg))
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
        // SGW Store
        .route("/api/sgw/platforms", get(api_sgw_platforms))
        .route("/api/sgw/catalog", get(api_sgw_catalog))
        .route("/api/sgw/download", post(api_sgw_download))
        // RetroAchievements
        .route("/api/ra/status", get(api_ra_status))
        .route("/api/ra/login", post(api_ra_login))
        .route("/api/ra/logout", post(api_ra_logout))
        .route("/api/ra/refresh", post(api_ra_refresh))
        // Netplay placeholder route (ready for core netplay hooks)
        .route("/api/netplay/action", post(api_netplay_action))
        // Updater
        .route("/api/updater/check", post(api_updater_check))
        .route("/api/updater/download", post(api_updater_download))
        .route("/api/updater/install", post(api_updater_install))
        // Live Video / Telemetry / Input WebSocket
        .route("/ws/video", get(ws_video_handler))
        .layer(DefaultBodyLimit::max(16 * 1024 * 1024))
        .layer(middleware::from_fn_with_state(Arc::clone(&state), security_middleware))
        .with_state(state);

    let join = tokio::spawn(async move {
        let _ = axum::serve(listener, app).await;
    });
    Ok(ServerHandle {
        port,
        token: session_token,
        join,
    })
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
async fn serve_shaders() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_SHADERS_JS))
}
async fn serve_viewport() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_VIEWPORT_JS))
}
async fn serve_guide() -> Response {
    build_resp(StatusCode::OK, &[(CONTENT_TYPE.as_str(), "application/javascript; charset=utf-8")], Body::from(UI_GUIDE_JS))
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
            &[
                (CONTENT_TYPE.as_str(), mime_for_path(&p)),
                (CACHE_CONTROL.as_str(), "public, max-age=300"),
            ],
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
            &[
                (CONTENT_TYPE.as_str(), mime_for_path(&p)),
                (CACHE_CONTROL.as_str(), "public, max-age=300"),
            ],
            Body::from(bytes),
        ),
        Err(_) => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn api_spec() -> Json<Value> {
    let buttons: Value = serde_json::from_str(spec::SPEC.buttons_spec_json).unwrap_or_else(|_| json!([]));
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
        "has_turbo": spec::SPEC.has_turbo,
        "has_lid_close": spec::SPEC.has_lid_close,
        "has_cheats": true,
        "default_aspect": spec::SPEC.default_aspect,
        "buttons_spec_json": spec::SPEC.buttons_spec_json,
        "buttons": buttons,
    }))
}

async fn api_state(State(st): State<Arc<WebState>>) -> Json<Value> {
    let tel = st.core.telemetry();
    Json(serde_json::to_value(&tel).unwrap_or_else(|_| json!({})))
}

async fn api_stats(State(st): State<Arc<WebState>>) -> Json<Value> {
    let (total_games, total_playtime, fav_count) = st.library.read(|s| {
        let pt: u64 = s.roms.iter().map(|r| r.playtime_secs).sum();
        let fc = s.roms.iter().filter(|r| r.favorite).count();
        (s.roms.len(), pt, fc)
    });
    Json(json!({
        "total_games": total_games,
        "total_playtime_secs": total_playtime,
        "favorites": fav_count,
        "telemetry": st.core.telemetry(),
    }))
}

async fn api_get_settings(State(st): State<Arc<WebState>>) -> Json<Value> {
    let s = st.library.read(|ls| ls.settings.clone());
    let mut obj = serde_json::to_value(&s).unwrap_or_else(|_| json!({}));
    if let Some(map) = obj.as_object_mut() {
        map.insert("shader".to_string(), json!(s.video_shader));
        map.insert("check_updates".to_string(), json!(s.auto_check_updates));
        map.insert("dual_layout".to_string(), json!(s.dual_screen_layout));
        map.insert("brightness".to_string(), json!(s.tv_calibration.brightness));
        map.insert("contrast".to_string(), json!(s.tv_calibration.contrast));
        map.insert("saturation".to_string(), json!(s.tv_calibration.saturation));
        map.insert("scan_strength".to_string(), json!(s.tv_calibration.scanlines));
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
            if let Some(v) = m.get("theme").and_then(|x| x.as_str()) { s.theme = v.to_string(); }
            if let Some(v) = m.get("accent").and_then(|x| x.as_str()) { s.accent = v.to_string(); }
            if let Some(v) = m.get("font").and_then(|x| x.as_str()) { s.font = v.to_string(); }
            if let Some(v) = m.get("language").and_then(|x| x.as_str()) { s.language = v.to_string(); }
            if let Some(v) = m.get("ui_scale").and_then(|x| x.as_f64()) { s.ui_scale = v.clamp(0.75, 1.5); }
            if let Some(v) = m.get("compact_mode").and_then(|x| x.as_bool()) { s.compact_mode = v; }
            if let Some(v) = m.get("sidebar_collapsed").and_then(|x| x.as_bool()) { s.sidebar_collapsed = v; }
            if let Some(v) = m.get("close_to_tray").and_then(|x| x.as_bool()) { s.close_to_tray = v; }
            if let Some(v) = m.get("view_mode").and_then(|x| x.as_str()) { s.view_mode = v.to_string(); }
            if let Some(v) = m.get("sort_by").and_then(|x| x.as_str()) { s.sort_by = v.to_string(); }
            if let Some(v) = m.get("sort_dir").and_then(|x| x.as_str()) { s.sort_dir = v.to_string(); }
            if let Some(v) = m.get("video_shader").or_else(|| m.get("shader")).and_then(|x| x.as_str()) { s.video_shader = v.to_string(); }
            if let Some(v) = m.get("aspect_mode").and_then(|x| x.as_str()) { s.aspect_mode = v.to_string(); }
            if let Some(v) = m.get("upscale_factor").and_then(|x| x.as_u64()) { s.upscale_factor = (v as u32).clamp(1, 4); }
            if let Some(v) = m.get("bezel_enabled").and_then(|x| x.as_bool()) { s.bezel_enabled = v; }
            if let Some(v) = m.get("bezel_id").and_then(|x| x.as_str()) { s.bezel_id = v.to_string(); }
            if let Some(v) = m.get("skin3d_enabled").and_then(|x| x.as_bool()) { s.skin3d_enabled = v; }
            if let Some(v) = m.get("skin3d_id").and_then(|x| x.as_str()) { s.skin3d_id = v.to_string(); }
            if let Some(v) = m.get("brightness").and_then(|x| x.as_f64()) { s.tv_calibration.brightness = v as f32; }
            if let Some(v) = m.get("contrast").and_then(|x| x.as_f64()) { s.tv_calibration.contrast = v as f32; }
            if let Some(v) = m.get("saturation").and_then(|x| x.as_f64()) { s.tv_calibration.saturation = v as f32; }
            if let Some(v) = m.get("scan_strength").and_then(|x| x.as_f64()) { s.tv_calibration.scanlines = v as f32; }
            if let Some(v) = m.get("audio_volume").and_then(|x| x.as_f64()) { s.audio_volume = (v as f32).clamp(0.0, 2.0); }
            if let Some(v) = m.get("audio_muted").and_then(|x| x.as_bool()) { s.audio_muted = v; }
            if let Some(v) = m.get("audio_latency_ms").and_then(|x| x.as_u64()) { s.audio_latency_ms = (v as u32).clamp(16, 200); }
            if let Some(v) = m.get("audio_stereo_panorama").and_then(|x| x.as_u64()) { s.audio_stereo_panorama = (v as u8).min(12); }
            if let Some(v) = m.get("compiler_mode").and_then(|x| x.as_u64()) { s.compiler_mode = v as u32; }
            if let Some(v) = m.get("fast_forward_mult").and_then(|x| x.as_f64()) { s.fast_forward_mult = (v as f32).clamp(1.0, 8.0); }
            if let Some(v) = m.get("rewind_enabled").and_then(|x| x.as_bool()) { s.rewind_enabled = v; }
            if let Some(v) = m.get("rewind_buffer_mb").and_then(|x| x.as_u64()) { s.rewind_buffer_mb = (v as u32).clamp(4, 256); }
            if let Some(v) = m.get("dual_screen_layout").or_else(|| m.get("dual_layout")).and_then(|x| x.as_str()) { s.dual_screen_layout = v.to_string(); }
            if let Some(v) = m.get("ra_hardcore").and_then(|x| x.as_bool()) { s.ra_hardcore = v; }
            if let Some(v) = m.get("auto_check_updates").or_else(|| m.get("check_updates")).and_then(|x| x.as_bool()) { s.auto_check_updates = v; }
            if let Some(arr) = m.get("rom_dirs").and_then(|x| x.as_array()) {
                s.rom_dirs = arr.iter().filter_map(|x| x.as_str().map(|t| t.to_string())).collect();
            }
            if let Ok(mut extra) = st.extra_settings.lock() {
                for (k, v) in m {
                    extra.insert(k.clone(), v.clone());
                }
            }
        }
        let _ = storage::save_settings(s);
        s.clone()
    });

    st.core.set_upscale(updated.upscale_factor);
    st.core.set_compiler_mode(updated.compiler_mode);
    st.core.set_audio_latency_ms(updated.audio_latency_ms);
    st.core.set_stereo_panorama(updated.audio_stereo_panorama);
    st.core.set_rewind_config(updated.rewind_enabled, updated.rewind_buffer_mb);
    st.core.set_hardcore_mode(updated.ra_hardcore);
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

async fn api_library_list(State(st): State<Arc<WebState>>, Query(q): Query<LibraryQuery>) -> Json<Value> {
    let sort_by = if q.sort_by.is_empty() { st.library.read(|s| s.settings.sort_by.clone()) } else { q.sort_by };
    let sort_dir = if q.sort_dir.is_empty() { st.library.read(|s| s.settings.sort_dir.clone()) } else { q.sort_dir };
    let games = st.library.filtered_sorted(&q.filter, &q.q, &q.platform, &sort_by, &sort_dir);
    Json(json!({ "games": games }))
}

async fn api_library_add(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let paths: Vec<String> = body
        .get("paths")
        .and_then(|v| v.as_array())
        .map(|arr| arr.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect())
        .unwrap_or_default();
    let mut added = Vec::new();
    let mut errors = Vec::new();
    for p in paths {
        let pb = PathBuf::from(&p);
        if pb.is_dir() {
            let _ = st.library.scan_directories(&[pb]);
        } else {
            match st.library.add_or_update_file(&pb) {
                Ok(r) => added.push(r),
                Err(e) => errors.push(e),
            }
        }
    }
    Json(json!({ "ok": true, "added": added, "errors": errors }))
}

async fn api_library_scan(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let dirs: Vec<PathBuf> = if let Some(p) = body.get("path").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
        vec![PathBuf::from(p)]
    } else {
        st.library.read(|s| s.settings.rom_dirs.iter().map(PathBuf::from).collect())
    };
    let lib = st.library.clone();
    let summary = tokio::task::spawn_blocking(move || lib.scan_directories(&dirs)).await.unwrap_or_default();
    Json(json!({ "ok": true, "summary": summary }))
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
        if let Some(v) = body.get("shader").and_then(|x| x.as_str()).filter(|x| *x != "inherit") {
            ov.video_shader = Some(v.to_string());
        }
        if let Some(v) = body.get("aspect_mode").and_then(|x| x.as_str()).filter(|x| *x != "inherit") {
            ov.aspect_mode = Some(v.to_string());
        }
        if let Some(v) = body.get("bezel_id").and_then(|x| x.as_str()).filter(|x| *x != "inherit") {
            ov.bezel_id = Some(v.to_string());
        }
        if let Some(v) = body.get("upscale_factor").and_then(|x| x.as_u64()) {
            ov.upscale_factor = Some(v as u32);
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

async fn api_dialog_open_roms() -> Json<Value> {
    let exts: Vec<String> = spec::SPEC
        .rom_extensions
        .iter()
        .map(|s| s.trim_start_matches('.').to_string())
        .chain(["zip".to_string(), "7z".to_string()])
        .collect();
    let picked = tokio::task::spawn_blocking(move || {
        let refs: Vec<&str> = exts.iter().map(|s| s.as_str()).collect();
        rfd::FileDialog::new()
            .add_filter(spec::APP_NAME, &refs)
            .pick_files()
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
        "hide" | "tray" => cb(UserEvent::HideToTray),
        "close" => cb(UserEvent::HideToTray),
        "exit" => cb(UserEvent::ExitApp),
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
    st.library.mark_played(&game_id, 0);
    st.core.load_rom(rom_path, game_id.clone(), title.clone());
    let cheats = storage::load_cheats(&game_id);
    if !cheats.is_empty() {
        st.core.set_cheats(cheats);
    }
    if let Some(cb) = &st.on_event {
        cb(UserEvent::UpdateTooltip(format!("{} - {}", spec::APP_NAME, title)));
    }
    Json(json!({ "ok": true, "game_id": game_id, "title": title })).into_response()
}

async fn api_game_stop(State(st): State<Arc<WebState>>) -> Json<Value> {
    st.core.unload_rom();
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

async fn api_game_action(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Json<Value> {
    let action = body.get("action").and_then(|v| v.as_str()).unwrap_or("");
    let tel = st.core.telemetry();
    let gid = storage::sanitize_id(if tel.game_id.is_empty() { "quick" } else { &tel.game_id });
    let slot = body.get("slot").and_then(|v| v.as_u64()).unwrap_or(0);
    let state_path = storage::states_dir().join(format!("{gid}.slot{slot}.state"));
    match action {
        "save_state" => st.core.save_state(state_path),
        "load_state" => st.core.load_state(state_path),
        "rewind" => st.core.rewind_step(),
        "fast_forward" => {
            let mult = body.get("mult").and_then(|v| v.as_f64()).unwrap_or(2.0) as f32;
            let next = if tel.fast_forward > 1.1 { 1.0 } else { mult };
            st.core.set_fast_forward(next);
        }
        "reset" => st.core.reset(false),
        "hard_reset" => st.core.reset(true),
        "disc_swap" => {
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
        "mic_on" => st.core.input().set_mic(true),
        "mic_off" => st.core.input().set_mic(false),
        "lid_close" => st.core.input().set_lid_closed(true),
        "lid_open" => st.core.input().set_lid_closed(false),
        "tape_play" => st.core.tape_action("play"),
        "tape_stop" => st.core.tape_action("stop"),
        "tape_rewind" => st.core.tape_action("rewind"),
        _ => {}
    }
    Json(json!({ "ok": true, "action": action }))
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

async fn api_get_cheats(AxumPath(game_id): AxumPath<String>) -> Json<Value> {
    let list = storage::load_cheats(&game_id);
    Json(json!({ "cheats": list }))
}

async fn api_save_cheats(
    State(st): State<Arc<WebState>>,
    AxumPath(game_id): AxumPath<String>,
    Json(body): Json<Value>,
) -> Json<Value> {
    let entries: Vec<crate::models::CheatEntry> = body
        .get("cheats")
        .and_then(|v| serde_json::from_value(v.clone()).ok())
        .unwrap_or_default();
    let _ = storage::save_cheats(&game_id, &entries);
    st.core.set_cheats(entries);
    Json(json!({ "ok": true }))
}

async fn api_sgw_platforms(State(st): State<Arc<WebState>>) -> Response {
    match st.sgw.fetch_platforms().await {
        Ok(list) => Json(json!({ "platforms": list })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e, "platforms": [] }))).into_response(),
    }
}

async fn api_sgw_catalog(State(st): State<Arc<WebState>>, Query(q): Query<SgwQuery>) -> Response {
    let pid = if q.platform_id.is_empty() { None } else { Some(q.platform_id.as_str()) };
    let tr = q.translated == "1" || q.translated == "true";
    match st.sgw.fetch_games(pid, tr).await {
        Ok(games) => Json(json!({ "games": games })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e, "games": [] }))).into_response(),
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
        .download_game(&id, rid.as_deref(), &name, move |done, total, pct| {
            if let Some(cb) = &ev_cb {
                cb(UserEvent::TaskbarProgress { done, total });
                let _ = pct;
            }
        })
        .await
    {
        Ok(dest) => {
            let rec = st.library.add_or_update_file(&dest).ok();
            if let Some(cb) = &st.on_event {
                cb(UserEvent::TaskbarProgress { done: 0, total: 0 });
            }
            Json(json!({ "ok": true, "path": dest.to_string_lossy(), "game": rec })).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_ra_status(State(st): State<Arc<WebState>>) -> Json<Value> {
    let mut s = st.ra_state.lock().unwrap_or_else(|e| e.into_inner()).clone();
    s.hardcore = st.library.read(|ls| ls.settings.ra_hardcore);
    Json(serde_json::to_value(&s).unwrap_or_else(|_| json!({})))
}

async fn api_ra_login(State(st): State<Arc<WebState>>, Json(body): Json<Value>) -> Response {
    let user = body.get("username").and_then(|v| v.as_str()).unwrap_or("");
    let pass = body.get("password").and_then(|v| v.as_str()).unwrap_or("");
    match st.ra.login(user, pass).await {
        Ok(u) => {
            st.library.write(|ls| {
                ls.settings.ra_username = u.clone();
                let _ = storage::save_settings(&ls.settings);
            });
            if let Ok(mut g) = st.ra_state.lock() {
                g.logged_in = true;
                g.username = u.clone();
                g.last_error.clear();
            }
            Json(json!({ "ok": true, "username": u })).into_response()
        }
        Err(e) => (StatusCode::UNAUTHORIZED, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_ra_logout(State(st): State<Arc<WebState>>) -> Json<Value> {
    st.ra.logout();
    if let Ok(mut g) = st.ra_state.lock() {
        *g = RaSessionState::default();
    }
    Json(json!({ "ok": true }))
}

async fn api_ra_refresh(State(st): State<Arc<WebState>>) -> Response {
    let hash = st.core.loaded_ra_hash();
    if hash.is_empty() {
        return Json(json!({ "ok": false, "error": "No game hash available" })).into_response();
    }
    match st.ra.fetch_game_by_hash(&hash).await {
        Ok((gid, title, list)) => {
            if let Ok(mut g) = st.ra_state.lock() {
                g.game_id = gid;
                g.game_title = title.clone();
                g.game_hash = hash;
                g.achievements = list.clone();
                g.last_error.clear();
            }
            Json(json!({ "ok": true, "game_id": gid, "title": title, "achievements": list })).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": e }))).into_response(),
    }
}

async fn api_netplay_action(Json(body): Json<Value>) -> Json<Value> {
    let act = body.get("action").and_then(|v| v.as_str()).unwrap_or("");
    Json(json!({ "ok": true, "action": act, "status": "ready" }))
}

async fn api_updater_check(State(st): State<Arc<WebState>>) -> Json<Value> {
    let info = updater::check_for_updates(&st.http).await;
    if let Ok(mut g) = st.last_update.lock() {
        *g = Some(info.clone());
    }
    Json(json!({
        "available": info.has_update,
        "has_update": info.has_update,
        "current": info.current_version,
        "current_version": info.current_version,
        "latest": info.latest_version,
        "latest_version": info.latest_version,
        "title": info.title,
        "notes": info.notes,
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
            ev(UserEvent::UpdateDownloadProgress {
                downloaded: dl,
                total: tot,
                percent: pct,
                status: "downloading".to_string(),
            });
        }
    })
    .await
    {
        Ok(dest) => {
            if let Ok(mut slot) = st.last_installer_path.lock() {
                *slot = Some(dest.clone());
            }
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

async fn ws_video_handler(State(st): State<Arc<WebState>>, ws: WebSocketUpgrade) -> Response {
    ws.on_upgrade(move |socket| handle_ws_video(st, socket))
}

async fn handle_ws_video(st: Arc<WebState>, socket: WebSocket) {
    let (mut sender, mut receiver) = socket.split();
    let mut frame_rx = st.core.subscribe_frames();
    let mut tel_tick = tokio::time::interval(Duration::from_millis(100)); // ~10 Hz telemetry

    loop {
        tokio::select! {
            changed = frame_rx.changed() => {
                if changed.is_err() {
                    break;
                }
                if !st.core.is_running() {
                    continue;
                }
                let pkt = frame_rx.borrow_and_update().clone();
                if pkt.bytes.len() >= 16 {
                    let b = Bytes::copy_from_slice(&pkt.bytes);
                    if sender.send(Message::Binary(b)).await.is_err() {
                        break;
                    }
                }
            }
            _ = tel_tick.tick() => {
                let t = st.core.telemetry();
                let payload = json!({
                    "fps": t.fps,
                    "audio_fill": t.audio_fill_ratio,
                    "rumble": t.rumble_strength,
                    "disc_index": t.disc_index,
                    "disc_count": t.disc_count,
                    "rewind_frames": t.rewind_frames,
                    "paused": t.paused,
                    "running": t.running,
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
