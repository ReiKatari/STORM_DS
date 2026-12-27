#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod audio;
mod core_abi;
mod embedded_fonts;
mod input;
mod library;
mod media_mgr;
mod metadata;
mod models;
mod netplay;
mod notes;
mod ra;
mod saves_mgr;
mod sgw;
mod spec;
mod storage;
mod taskbar;
mod tray;
mod updater;
mod web;

use std::ffi::OsStr;
use std::os::windows::ffi::OsStrExt;
use std::path::{Path, PathBuf};
use std::ptr;
use std::sync::Arc;
use std::time::Duration;

use serde_json::{json, Value};
use tao::dpi::{LogicalPosition, LogicalSize};
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder};
use tao::platform::windows::WindowExtWindows;
use tao::window::{Icon, Window, WindowBuilder};
use windows_sys::core::BOOL;
use windows_sys::Win32::Foundation::{GetLastError, ERROR_ACCESS_DENIED, ERROR_ALREADY_EXISTS, HWND, LPARAM};
use windows_sys::Win32::Graphics::Dwm::DwmSetWindowAttribute;
use windows_sys::Win32::Graphics::Gdi::{
    CreateCompatibleBitmap, CreateCompatibleDC, DeleteDC, DeleteObject, GetDC, GetDIBits,
    ReleaseDC, SelectObject, BITMAPINFO, BITMAPINFOHEADER, BI_RGB, DIB_RGB_COLORS,
};
use windows_sys::Win32::Storage::Xps::PrintWindow;
use windows_sys::Win32::System::Threading::CreateMutexW;
use windows_sys::Win32::UI::HiDpi::{
    SetProcessDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
};
use windows_sys::Win32::UI::Shell::{DragAcceptFiles, SetCurrentProcessExplicitAppUserModelID};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    AllowSetForegroundWindow, ChangeWindowMessageFilterEx, EnumWindows, GetClientRect, GetWindowLongPtrW, GetWindowTextW,
    IsIconic, SetForegroundWindow, SetWindowLongPtrW, ShowWindow, ASFW_ANY, GWL_EXSTYLE, MSGFLT_ALLOW,
    SW_RESTORE, SW_SHOW, SW_SHOWNOACTIVATE, WS_EX_NOACTIVATE, WS_EX_TOOLWINDOW,
};
use wry::{DragDropEvent, WebContext, WebViewBuilder};

use crate::audio::AudioEngine;
use crate::core_abi::CoreHost;
use crate::input::InputManager;
use crate::library::LibraryEngine;
use crate::models::UserEvent;

const WM_COPYGLOBALDATA_MSG: u32 = 0x0049;
const WM_COPYDATA_MSG: u32 = 0x004A;
const WM_DROPFILES_MSG: u32 = 0x0233;
const DWMWA_USE_IMMERSIVE_DARK_MODE: u32 = 20;
const DWMWA_CLOAK: u32 = 13;
const PW_RENDERFULLCONTENT: u32 = 2;

fn to_wide(s: &str) -> Vec<u16> {
    OsStr::new(s).encode_wide().chain(std::iter::once(0)).collect()
}

fn extract_cli_file_arg() -> Option<String> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let mut skip_next = false;
    for raw in args {
        if skip_next {
            skip_next = false;
            continue;
        }
        if raw == "--capture-screenshots" {
            skip_next = true;
            continue;
        }
        let t = raw.trim();
        if t.is_empty() || t.starts_with('-') {
            continue;
        }
        let p = Path::new(t);
        if p.exists() && p.is_file() {
            return Some(
                std::fs::canonicalize(p)
                    .unwrap_or_else(|_| p.to_path_buf())
                    .to_string_lossy()
                    .to_string(),
            );
        }
    }
    None
}

fn parse_capture_dir() -> Option<PathBuf> {
    let mut it = std::env::args().skip(1);
    while let Some(arg) = it.next() {
        if arg == "--capture-screenshots" {
            if let Some(dir) = it.next() {
                return Some(PathBuf::from(dir));
            }
        }
    }
    None
}

fn activate_existing_instance(cli_arg: Option<&str>) -> bool {
    let slug_u = spec::SLUG.to_ascii_uppercase().replace('-', "_");
    unsafe {
        let name = to_wide(&format!("Local\\STORM_{slug_u}_SINGLE_INSTANCE_V1"));
        let _mutex = CreateMutexW(ptr::null(), 1, name.as_ptr());
        let err = GetLastError();
        if err == ERROR_ALREADY_EXISTS || err == ERROR_ACCESS_DENIED {
            let _ = AllowSetForegroundWindow(ASFW_ANY);
            if let Some((port, tok)) = storage::read_runtime_endpoint() {
                if let Ok(rt) = tokio::runtime::Builder::new_current_thread().enable_all().build() {
                    if let Ok(c) = reqwest::Client::builder().timeout(Duration::from_secs(2)).build() {
                        let url = format!("http://127.0.0.1:{port}/api/open-arg");
                        let body = json!({ "path": cli_arg.unwrap_or("") });
                        let _ = rt.block_on(async {
                            c.post(&url).header("X-Storm-Token", &tok).json(&body).send().await
                        });
                    }
                }
            }
            unsafe extern "system" fn enum_proc(hwnd: HWND, _lp: LPARAM) -> BOOL {
                let mut buf = [0u16; 128];
                let len = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
                if len > 0 {
                    let title = String::from_utf16_lossy(&buf[..len as usize]);
                    if title.starts_with(spec::APP_NAME)
                        && !title.ends_with("Tray")
                        && !title.ends_with("Menu")
                    {
                        if IsIconic(hwnd) != 0 {
                            ShowWindow(hwnd, SW_RESTORE);
                        } else {
                            ShowWindow(hwnd, SW_SHOW);
                        }
                        SetForegroundWindow(hwnd);
                        return 0;
                    }
                }
                1
            }
            EnumWindows(Some(enum_proc), 0);
            return true;
        }
    }
    false
}

fn perform_clean_exit(
    window: &Window,
    core: &Arc<CoreHost>,
    audio: &Arc<AudioEngine>,
    netplay: &netplay::NetplayManager,
    tray_handle: &tray::TrayHandle,
) -> ! {
    window.set_visible(false);
    storage::clear_runtime_port();
    tray_handle.shutdown();
    netplay.stop();
    let core_c = Arc::clone(core);
    let audio_c = Arc::clone(audio);
    let (tx, rx) = std::sync::mpsc::channel::<()>();
    std::thread::spawn(move || {
        core_c.shutdown();
        audio_c.shutdown();
        let _ = tx.send(());
    });
    let _ = rx.recv_timeout(Duration::from_millis(1500));
    std::process::exit(0);
}

fn load_window_icon() -> Option<Icon> {
    let exe = storage::exe_dir();
    for rel in ["assets/icon.png", "assets/icon_128.png", "../assets/icon.png", "../assets/icon_128.png"] {
        let p = exe.join(rel);
        if p.exists() {
            if let Ok(img) = image::open(&p) {
                let rgba = img.into_rgba8();
                let (w, h) = rgba.dimensions();
                if let Ok(ic) = Icon::from_rgba(rgba.into_raw(), w, h) {
                    return Some(ic);
                }
            }
        }
    }
    None
}

fn apply_normal_geometry(window: &Window, saved_w: Option<u32>, saved_h: Option<u32>) {
    let w = saved_w.unwrap_or(1360).max(1140) as f64;
    let h = saved_h.unwrap_or(840).max(680) as f64;
    window.set_min_inner_size(Some(LogicalSize::new(1140.0, 680.0)));
    if let Some(m) = window.current_monitor().or_else(|| window.primary_monitor()) {
        let scale = m.scale_factor();
        let lw = m.size().width as f64 / scale;
        let lh = m.size().height as f64 / scale;
        let cw = w.min((lw - 40.0).max(1140.0));
        let ch = h.min((lh - 60.0).max(680.0));
        window.set_inner_size(LogicalSize::new(cw, ch));
        let x = (m.position().x as f64 / scale) + ((lw - cw) / 2.0).max(0.0);
        let y = (m.position().y as f64 / scale) + ((lh - ch) / 2.0).max(0.0);
        window.set_outer_position(LogicalPosition::new(x, y));
    } else {
        window.set_inner_size(LogicalSize::new(w, h));
    }
}

fn capture_hwnd_png(hwnd: HWND, out_path: &Path) -> Result<(), String> {
    unsafe {
        let mut rc = windows_sys::Win32::Foundation::RECT {
            left: 0,
            top: 0,
            right: 0,
            bottom: 0,
        };
        if GetClientRect(hwnd, &mut rc) == 0 {
            return Err("GetClientRect failed".to_string());
        }
        let w = (rc.right - rc.left).max(1);
        let h = (rc.bottom - rc.top).max(1);
        let screen_dc = GetDC(hwnd);
        if screen_dc.is_null() {
            return Err("GetDC failed".to_string());
        }
        let mem_dc = CreateCompatibleDC(screen_dc);
        let bmp = CreateCompatibleBitmap(screen_dc, w, h);
        let old = SelectObject(mem_dc, bmp);
        let ok = PrintWindow(hwnd, mem_dc, PW_RENDERFULLCONTENT);
        if ok == 0 {
            let _ = PrintWindow(hwnd, mem_dc, 0);
        }

        let mut bi = BITMAPINFO {
            bmiHeader: BITMAPINFOHEADER {
                biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: w,
                biHeight: -h, // top-down
                biPlanes: 1,
                biBitCount: 32,
                biCompression: BI_RGB,
                biSizeImage: 0,
                biXPelsPerMeter: 0,
                biYPelsPerMeter: 0,
                biClrUsed: 0,
                biClrImportant: 0,
            },
            bmiColors: [std::mem::zeroed(); 1],
        };
        let mut bgra = vec![0u8; (w as usize) * (h as usize) * 4];
        GetDIBits(
            mem_dc,
            bmp,
            0,
            h as u32,
            bgra.as_mut_ptr() as *mut _,
            &mut bi,
            DIB_RGB_COLORS,
        );
        SelectObject(mem_dc, old);
        DeleteObject(bmp);
        DeleteDC(mem_dc);
        ReleaseDC(hwnd, screen_dc);

        // BGRA -> RGBA
        for px in bgra.chunks_exact_mut(4) {
            px.swap(0, 2);
            px[3] = 255;
        }
        let img = image::RgbaImage::from_raw(w as u32, h as u32, bgra)
            .ok_or_else(|| "Failed to construct RGBA image".to_string())?;
        if let Some(parent) = out_path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        img.save(out_path).map_err(|e| format!("Save PNG failed: {e}"))
    }
}

fn run_selftest() -> Result<Value, String> {
    let settings = storage::load_settings();
    let settings_ok = serde_json::to_string(&settings).is_ok();
    let lib = LibraryEngine::load();
    let lib_count = lib.read(|s| s.roms.len());
    let lib_ok = lib.read(|s| serde_json::to_string(&s.roms).is_ok());

    let audio = Arc::new(AudioEngine::start(
        settings.audio_volume,
        true,
        settings.audio_latency_ms,
        settings.audio_stereo_panorama,
    ));
    let input = Arc::new(InputManager::new());
    let core = Arc::new(CoreHost::spawn(Arc::clone(&audio), Arc::clone(&input)));
    let mut core_info = core.selftest_info();
    for _ in 0..30 {
        if core_info.loaded || !core_info.error.is_empty() {
            break;
        }
        std::thread::sleep(Duration::from_millis(100));
        core_info = core.selftest_info();
    }

    let http = reqwest::Client::builder()
        .timeout(Duration::from_secs(5))
        .build()
        .map_err(|e| e.to_string())?;
    let rt = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .map_err(|e| e.to_string())?;

    let (server_port, unauth_status, spec_status) = rt.block_on(async {
        let srv = web::start_local_server(lib.clone(), Arc::clone(&core), http.clone(), None).await?;
        let unauth = http
            .get(format!("http://127.0.0.1:{}/api/spec", srv.port))
            .send()
            .await
            .map_err(|e| e.to_string())?
            .status()
            .as_u16();
        let spec_st = http
            .get(format!("http://127.0.0.1:{}/api/spec", srv.port))
            .header("X-Storm-Token", &srv.token)
            .send()
            .await
            .map_err(|e| e.to_string())?
            .status()
            .as_u16();
        srv.join.abort();
        Ok::<(u16, u16, u16), String>((srv.port, unauth, spec_st))
    })?;

    if unauth_status != 401 {
        return Err(format!("Expected 401 on unauth /api/spec, got {unauth_status}"));
    }
    if spec_status != 200 {
        return Err(format!("Expected 200 on auth /api/spec, got {spec_status}"));
    }

    let silent_audio = audio.is_silent_sink();
    core.shutdown();
    audio.shutdown();

    Ok(json!({
        "ok": true,
        "app": spec::APP_NAME,
        "version": env!("CARGO_PKG_VERSION"),
        "portable": storage::is_portable(),
        "settings_json_ok": settings_ok,
        "library_json_ok": lib_ok,
        "library_count": lib_count,
        "audio_init_ok": true,
        "audio_silent_sink": silent_audio,
        "server_port": server_port,
        "unauth_status": unauth_status,
        "spec_status": spec_status,
        "core": core_info,
    }))
}

fn run_capture_mode(out_dir: PathBuf) {
    let _ = std::fs::create_dir_all(&out_dir);
    let Ok(rt) = tokio::runtime::Builder::new_multi_thread().worker_threads(2).enable_all().build() else {
        std::process::exit(1);
    };
    let Ok(http) = reqwest::Client::builder().timeout(Duration::from_secs(15)).build() else {
        std::process::exit(1);
    };
    let lib = LibraryEngine::load();
    let settings = lib.read(|s| s.settings.clone());
    let audio = Arc::new(AudioEngine::start(0.0, true, 40, 0));
    let input = Arc::new(InputManager::new());
    let core = Arc::new(CoreHost::spawn(Arc::clone(&audio), Arc::clone(&input)));
    let Ok(srv) = rt.block_on(web::start_local_server(lib, Arc::clone(&core), http, None)) else {
        std::process::exit(1);
    };

    let event_loop = EventLoopBuilder::<UserEvent>::with_user_event().build();
    let proxy = event_loop.create_proxy();
    let window = match WindowBuilder::new()
        .with_title(spec::APP_NAME)
        .with_decorations(false)
        .with_inner_size(LogicalSize::new(1360.0, 840.0))
        .with_position(LogicalPosition::new(-4000.0, -4000.0))
        .with_visible(false)
        .build(&event_loop)
    {
        Ok(w) => w,
        Err(_) => std::process::exit(1),
    };
    let hwnd = window.hwnd() as HWND;
    unsafe {
        // Strictly silent, offscreen, non-activating, cloaked window for background capture.
        let ex = GetWindowLongPtrW(hwnd, GWL_EXSTYLE);
        SetWindowLongPtrW(hwnd, GWL_EXSTYLE, ex | WS_EX_TOOLWINDOW as isize | WS_EX_NOACTIVATE as isize);
        let cloak: i32 = 1;
        let _ = DwmSetWindowAttribute(hwnd, DWMWA_CLOAK, &cloak as *const i32 as *const _, 4);
        ShowWindow(hwnd, SW_SHOWNOACTIVATE);
    }

    let mut web_context = WebContext::new(Some(storage::webview_data_dir()));
    let webview = match WebViewBuilder::new_with_web_context(&mut web_context)
        .with_background_color(models::theme_bg_rgba(&settings.theme))
        .with_url(format!("http://127.0.0.1:{}/?token={}", srv.port, srv.token))
        .with_devtools(false)
        .build(&window)
    {
        Ok(wv) => wv,
        Err(_) => std::process::exit(1),
    };

    let steps: Vec<(&'static str, &'static str, u64)> = vec![
        ("01_library.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.showView('library');", 800),
        ("02_settings.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openSettings('appearance');", 900),
        ("02b_about.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openSettings('about');", 900),
        ("03_gameplay.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openPlayer();", 1100),
        ("04_sgw.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.showView('sgw');", 3800),
        ("05_skins.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.showView('skins');", 1000),
        ("06_pause.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openPause();", 1100),
        ("05_guide.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openGuide(0);", 900),
        ("07_walkthrough.png", "window.__STORM_DEBUG__ && window.__STORM_DEBUG__.openWalkthrough('Battletoads');", 3500),
    ];

    let cap_proxy = proxy.clone();
    let total_steps = steps.len();
    rt.spawn(async move {
        tokio::time::sleep(Duration::from_millis(2400)).await;
        for (i, (_, js, wait_ms)) in steps.iter().enumerate() {
            let _ = cap_proxy.send_event(UserEvent::EvalJs((*js).to_string()));
            tokio::time::sleep(Duration::from_millis(*wait_ms)).await;
            let _ = cap_proxy.send_event(UserEvent::EvalJs(format!("/*capture:{i}*/")));
            tokio::time::sleep(Duration::from_millis(250)).await;
        }
        let _ = cap_proxy.send_event(UserEvent::ExitApp);
    });

    let names: Vec<&'static str> = vec![
        "01_library.png",
        "02_settings.png",
        "02b_about.png",
        "03_gameplay.png",
        "04_sgw.png",
        "05_skins.png",
        "06_pause.png",
        "05_guide.png",
        "07_walkthrough.png",
    ];
    let _ = total_steps;

    event_loop.run(move |event, _, control_flow| {
        let _ = &web_context;
        *control_flow = ControlFlow::Wait;
        if let Event::UserEvent(ue) = event {
            match ue {
                UserEvent::EvalJs(js) => {
                    if let Some(rest) = js.strip_prefix("/*capture:") {
                        if let Some(idx_s) = rest.strip_suffix("*/") {
                            if let Ok(idx) = idx_s.parse::<usize>() {
                                if let Some(fname) = names.get(idx) {
                                    let _ = capture_hwnd_png(hwnd, &out_dir.join(fname));
                                    if idx == 4 {
                                        let guide_dir = storage::exe_dir().join("assets").join("guide");
                                        let _ = std::fs::create_dir_all(&guide_dir);
                                        for gname in ["01_library.png", "02_settings.png", "03_gameplay.png", "04_sgw.png", "05_skins.png"] {
                                            let src = out_dir.join(gname);
                                            if src.exists() {
                                                let _ = std::fs::copy(&src, guide_dir.join(gname));
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        let _ = webview.evaluate_script(&js);
                    }
                }
                UserEvent::ExitApp => {
                    core.shutdown();
                    audio.shutdown();
                    *control_flow = ControlFlow::Exit;
                }
                _ => {}
            }
        }
    });
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.iter().any(|a| a == "--selftest" || a == "--self-test") {
        match run_selftest() {
            Ok(summary) => {
                println!("{}", serde_json::to_string_pretty(&summary).unwrap_or_else(|_| "{\"ok\":true}".to_string()));
                return;
            }
            Err(e) => {
                eprintln!("{}", json!({ "ok": false, "error": e }));
                std::process::exit(1);
            }
        }
    }

    if let Some(cap_dir) = parse_capture_dir() {
        run_capture_mode(cap_dir);
        return;
    }

    let slug_upper = spec::SLUG.to_ascii_uppercase().replace('-', "_");
    unsafe {
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let aumid = to_wide(&format!("STORM.{slug_upper}"));
        let _ = SetCurrentProcessExplicitAppUserModelID(aumid.as_ptr());
    }

    let cli_file = extract_cli_file_arg();
    if activate_existing_instance(cli_file.as_deref()) {
        return;
    }

    let rt = match tokio::runtime::Builder::new_multi_thread()
        .enable_all()
        .worker_threads(3)
        .build()
    {
        Ok(r) => Arc::new(r),
        Err(e) => {
            eprintln!("Failed to create Tokio runtime: {e}");
            std::process::exit(1);
        }
    };

    let http = match reqwest::Client::builder().timeout(Duration::from_secs(30)).build() {
        Ok(c) => c,
        Err(e) => {
            eprintln!("Failed to build HTTP client: {e}");
            std::process::exit(1);
        }
    };

    let library = LibraryEngine::load();
    let settings = library.read(|s| s.settings.clone());

    let audio = Arc::new(AudioEngine::start(
        settings.audio_volume,
        settings.audio_muted,
        settings.audio_latency_ms,
        settings.audio_stereo_panorama,
    ));
    let input = Arc::new(InputManager::new());
    let core = Arc::new(CoreHost::spawn(Arc::clone(&audio), Arc::clone(&input)));
    core.set_upscale(settings.upscale_factor);
    core.set_compiler_mode(settings.compiler_mode);
    core.set_rewind_config(settings.rewind_enabled, settings.rewind_buffer_mb);
    core.set_hardcore_mode(settings.ra_hardcore);

    let event_loop = EventLoopBuilder::<UserEvent>::with_user_event().build();
    let proxy = event_loop.create_proxy();

    let ev_proxy = proxy.clone();
    let on_event: web::EventCallback = Arc::new(move |ev| {
        let _ = ev_proxy.send_event(ev);
    });

    let srv = match rt.block_on(web::start_local_server(
        library.clone(),
        Arc::clone(&core),
        http.clone(),
        Some(Arc::clone(&on_event)),
    )) {
        Ok(s) => s,
        Err(e) => {
            eprintln!("Failed to start local server: {e}");
            std::process::exit(1);
        }
    };
    let server_port = srv.port;
    let session_token = srv.token.clone();
    let netplay_for_exit = srv.netplay.clone();
    storage::write_runtime_endpoint(server_port, &session_token);

    let tray_handle = tray::spawn_tray(
        proxy.clone(),
        &settings.theme,
        &settings.accent,
        &settings.language,
    );

    let mut wb = WindowBuilder::new()
        .with_title(spec::APP_NAME)
        .with_decorations(false)
        .with_transparent(false)
        .with_visible(false);
    if let Some(icon) = load_window_icon() {
        wb = wb.with_window_icon(Some(icon));
    }
    let window = match wb.build(&event_loop) {
        Ok(w) => w,
        Err(e) => {
            eprintln!("Failed to create window: {e}");
            std::process::exit(1);
        }
    };
    let win_hwnd = window.hwnd();
    unsafe {
        let dark: i32 = if settings.theme == "day" { 0 } else { 1 };
        let _ = DwmSetWindowAttribute(
            win_hwnd as HWND,
            DWMWA_USE_IMMERSIVE_DARK_MODE,
            &dark as *const i32 as *const _,
            std::mem::size_of::<i32>() as u32,
        );
        DragAcceptFiles(win_hwnd as HWND, 1);
        let _ = ChangeWindowMessageFilterEx(win_hwnd as HWND, WM_DROPFILES_MSG, MSGFLT_ALLOW, ptr::null_mut());
        let _ = ChangeWindowMessageFilterEx(win_hwnd as HWND, WM_COPYDATA_MSG, MSGFLT_ALLOW, ptr::null_mut());
        let _ = ChangeWindowMessageFilterEx(win_hwnd as HWND, WM_COPYGLOBALDATA_MSG, MSGFLT_ALLOW, ptr::null_mut());
    }
    apply_normal_geometry(&window, settings.window_w, settings.window_h);

    let taskbar_ctrl = taskbar::TaskbarController::new();
    taskbar_ctrl.set_thumbnail_tooltip(win_hwnd, spec::APP_NAME);

    let ipc_ev = Arc::clone(&on_event);
    let dnd_lib = library.clone();
    let dnd_proxy = proxy.clone();
    let allowed_origin = format!("http://127.0.0.1:{server_port}/");
    let mut web_context = WebContext::new(Some(storage::webview_data_dir()));
    let wv_builder = WebViewBuilder::new_with_web_context(&mut web_context)
        .with_background_color(models::theme_bg_rgba(&settings.theme))
        .with_url(format!("http://127.0.0.1:{server_port}/?token={session_token}"))
        .with_navigation_handler(move |url| url.starts_with(&allowed_origin) || url == "about:blank")
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .with_ipc_handler(move |req| {
            if let Ok(val) = serde_json::from_str::<Value>(req.body()) {
                let msg_type = val.get("type").and_then(|v| v.as_str()).unwrap_or("");
                if msg_type == "window" {
                    let act = val.get("action").and_then(|v| v.as_str()).unwrap_or("");
                    let dir = val.get("dir").and_then(|v| v.as_str());
                    web::dispatch_window_action(&ipc_ev, act, dir);
                }
            }
        })
        .with_drag_drop_handler(move |ev| {
            match ev {
                DragDropEvent::Enter { .. } => {
                    let _ = dnd_proxy.send_event(UserEvent::EvalJs(
                        "document.getElementById('dragOverlay')?.classList.remove('hidden');".to_string(),
                    ));
                }
                DragDropEvent::Leave => {
                    let _ = dnd_proxy.send_event(UserEvent::EvalJs(
                        "document.getElementById('dragOverlay')?.classList.add('hidden');".to_string(),
                    ));
                }
                DragDropEvent::Drop { paths, .. } => {
                    let _ = dnd_proxy.send_event(UserEvent::EvalJs(
                        "document.getElementById('dragOverlay')?.classList.add('hidden');".to_string(),
                    ));
                    for p in paths {
                        if p.is_dir() {
                            let _ = dnd_lib.scan_directories(&[p]);
                        } else {
                            let _ = dnd_lib.add_or_update_file(&p);
                        }
                    }
                    let _ = dnd_proxy.send_event(UserEvent::EvalJs(
                        "window.__STORM_APP__?.loadLibrary?.();".to_string(),
                    ));
                }
                _ => {}
            }
            true
        });

    #[cfg(not(debug_assertions))]
    let wv_builder = wv_builder.with_devtools(false);
    let webview = match wv_builder.build(&window) {
        Ok(wv) => wv,
        Err(e) => {
            eprintln!("Failed to initialize WebView2: {e}");
            std::process::exit(1);
        }
    };

    let init_proxy = proxy.clone();
    let init_lib = library.clone();
    let init_core = Arc::clone(&core);
    rt.spawn(async move {
        tokio::time::sleep(Duration::from_millis(900)).await;
        let _ = init_proxy.send_event(UserEvent::UiReady);
        if let Some(fp) = cli_file {
            let p = PathBuf::from(&fp);
            if let Ok(rec) = init_lib.add_or_update_file(&p) {
                init_core.load_rom(p, rec.id, rec.title);
            }
        }
    });

    let mut shown_once = false;
    event_loop.run(move |event, _, control_flow| {
        let _ = &web_context;
        *control_flow = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => {
                // E333: Closing the emulator always exits cleanly (<=1500ms watchdog, zero zombies).
                let _ = control_flow;
                perform_clean_exit(&window, &core, &audio, &netplay_for_exit, &tray_handle);
            }
            Event::UserEvent(ue) => match ue {
                UserEvent::UiReady => {
                    if !shown_once {
                        shown_once = true;
                        let hidden_qa = std::env::var("STORM_QA_HIDDEN")
                            .map(|v| v == "1" || v.eq_ignore_ascii_case("true"))
                            .unwrap_or(false);
                        if !hidden_qa {
                            window.set_visible(true);
                            window.set_focus();
                        }
                    }
                }
                UserEvent::ShowWindow => {
                    shown_once = true;
                    window.set_visible(true);
                    window.set_minimized(false);
                    window.set_focus();
                    unsafe {
                        let hwnd = win_hwnd as HWND;
                        if IsIconic(hwnd) != 0 {
                            ShowWindow(hwnd, SW_RESTORE);
                        } else {
                            ShowWindow(hwnd, SW_SHOW);
                        }
                        SetForegroundWindow(hwnd);
                    }
                }
                UserEvent::HideToTray => {
                    let hide = library.read(|ls| ls.settings.close_to_tray);
                    if hide {
                        window.set_visible(false);
                    } else {
                        perform_clean_exit(&window, &core, &audio, &netplay_for_exit, &tray_handle);
                    }
                }
                UserEvent::MinimizeWindow => window.set_minimized(true),
                UserEvent::ToggleMaximizeWindow => {
                    window.set_maximized(!window.is_maximized());
                }
                UserEvent::SetFullscreen(on) => {
                    window.set_fullscreen(if on {
                        Some(tao::window::Fullscreen::Borderless(None))
                    } else {
                        None
                    });
                }
                UserEvent::ToggleCompact => {
                    let compact = library.write(|s| {
                        s.settings.compact_mode = !s.settings.compact_mode;
                        let _ = storage::save_settings(&s.settings);
                        s.settings.compact_mode
                    });
                    if compact {
                        let _ = window.set_maximized(false);
                        window.set_min_inner_size(Some(LogicalSize::new(420.0, 540.0)));
                        window.set_inner_size(LogicalSize::new(480.0, 720.0));
                    } else {
                        let (sw, sh) = library.read(|s| (s.settings.window_w, s.settings.window_h));
                        apply_normal_geometry(&window, sw, sh);
                    }
                }
                UserEvent::DragWindow => {
                    let _ = window.drag_window();
                }
                #[cfg(target_os = "windows")]
                UserEvent::DragResizeWindow(dir) => {
                    let _ = window.drag_resize_window(dir);
                }
                UserEvent::UpdateTheme { theme, accent, language } => {
                    tray_handle.update_theme(&theme, &accent, &language);
                    unsafe {
                        let dark: i32 = if theme == "day" { 0 } else { 1 };
                        let _ = DwmSetWindowAttribute(
                            win_hwnd as HWND,
                            DWMWA_USE_IMMERSIVE_DARK_MODE,
                            &dark as *const i32 as *const _,
                            std::mem::size_of::<i32>() as u32,
                        );
                    }
                }
                UserEvent::UpdateTooltip(tip) => {
                    tray_handle.update_tooltip(&tip);
                    taskbar_ctrl.set_thumbnail_tooltip(win_hwnd, &tip);
                }
                UserEvent::TriggerOpenRomFromTray => {
                    shown_once = true;
                    window.set_visible(true);
                    window.set_focus();
                    let _ = webview.evaluate_script("document.getElementById('btnAddRoms')?.click();");
                }
                UserEvent::TriggerUpdateCheckFromTray => {
                    shown_once = true;
                    window.set_visible(true);
                    window.set_focus();
                    let _ = webview.evaluate_script("window.__STORM_DEBUG__?.openSettings('about');");
                }
                UserEvent::TaskbarProgress { done, total } => {
                    taskbar_ctrl.set_progress(win_hwnd, done, total);
                }
                UserEvent::UpdateCheckDone(_) => {}
                UserEvent::UpdateDownloadProgress { percent, .. } => {
                    taskbar_ctrl.set_progress(win_hwnd, percent as u64, 100);
                }
                UserEvent::OpenFileFromExternal(fp) => {
                    shown_once = true;
                    window.set_visible(true);
                    window.set_minimized(false);
                    window.set_focus();
                    let p = PathBuf::from(&fp);
                    if let Ok(rec) = library.add_or_update_file(&p) {
                        core.load_rom(p, rec.id, rec.title);
                    }
                }
                UserEvent::LaunchInstaller(path) => {
                    let _ = updater::launch_installer_uac(&path);
                    perform_clean_exit(&window, &core, &audio, &netplay_for_exit, &tray_handle);
                }
                UserEvent::EvalJs(script) => {
                    let _ = webview.evaluate_script(&script);
                }
                UserEvent::Toast { kind, text } => {
                    let kj = serde_json::to_string(&kind).unwrap_or_else(|_| "\"info\"".to_string());
                    let tj = serde_json::to_string(&text).unwrap_or_else(|_| "\"\"".to_string());
                    let _ = webview.evaluate_script(&format!(
                        "window.__STORM_APP__?.toast?.({tj}, {kj});"
                    ));
                }
                UserEvent::ExitApp => {
                    perform_clean_exit(&window, &core, &audio, &netplay_for_exit, &tray_handle);
                }
            },
            _ => {}
        }
    });
}
