use std::ffi::OsStr;
use std::os::windows::ffi::OsStrExt;
use std::ptr;
use std::sync::{Arc, Mutex};

use tao::event_loop::EventLoopProxy;
use windows_sys::Win32::Foundation::{HWND, LPARAM, LRESULT, POINT, RECT, WPARAM};
use windows_sys::Win32::Graphics::Dwm::DwmSetWindowAttribute;
use windows_sys::Win32::Graphics::Gdi::{
    BeginPaint, BitBlt, CreateCompatibleBitmap, CreateCompatibleDC, CreateFontW, CreatePen,
    CreateSolidBrush, DeleteDC, DeleteObject, DrawTextW, EndPaint, FillRect, GetMonitorInfoW,
    InvalidateRect, LineTo, MonitorFromPoint, MoveToEx, SelectObject, SetBkMode, SetTextColor,
    CLEARTYPE_QUALITY, CLIP_DEFAULT_PRECIS, DEFAULT_CHARSET, DEFAULT_PITCH, DT_LEFT,
    DT_SINGLELINE, DT_VCENTER, FF_SWISS, FW_BOLD, FW_NORMAL, HFONT, MONITORINFO,
    MONITOR_DEFAULTTONEAREST, OUT_DEFAULT_PRECIS, PAINTSTRUCT, PS_SOLID, SRCCOPY, TRANSPARENT,
};
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    TrackMouseEvent, TME_LEAVE, TRACKMOUSEEVENT, VK_ESCAPE,
};
use windows_sys::Win32::UI::Shell::{
    Shell_NotifyIconW, NIF_ICON, NIF_MESSAGE, NIF_TIP, NIM_ADD, NIM_DELETE, NIM_MODIFY,
    NOTIFYICONDATAW,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    CreateWindowExW, DefWindowProcW, DestroyWindow, DispatchMessageW, GetClientRect, GetCursorPos,
    GetMessageW, GetWindowLongPtrW, LoadCursorW, LoadImageW, PostMessageW, PostQuitMessage,
    RegisterClassW, SetForegroundWindow, SetWindowLongPtrW, SetWindowPos, ShowWindow,
    TranslateMessage, CW_USEDEFAULT, GWLP_USERDATA, HICON, HWND_TOPMOST, IDC_ARROW, IMAGE_ICON,
    LR_DEFAULTSIZE, LR_SHARED, MSG, SWP_NOACTIVATE, SWP_SHOWWINDOW, SW_HIDE, SW_SHOW,
    WA_INACTIVE, WM_ACTIVATE, WM_APP, WM_CONTEXTMENU, WM_DESTROY, WM_ERASEBKGND, WM_KEYDOWN,
    WM_KILLFOCUS, WM_LBUTTONDBLCLK, WM_LBUTTONUP, WM_MOUSEMOVE, WM_PAINT, WM_RBUTTONUP,
    WNDCLASSW, WS_CLIPSIBLINGS, WS_EX_TOOLWINDOW, WS_EX_TOPMOST, WS_POPUP,
};

use crate::models::{theme_tray_colors, TrayThemeColors, UserEvent};

const WM_TRAY_ICON: u32 = WM_APP + 52;
const WM_UPDATE_TOOLTIP: u32 = WM_APP + 53;
const WM_EXIT_TRAY_THREAD: u32 = WM_APP + 54;
const WM_MOUSELEAVE: u32 = 0x02A3;

const CMD_OPEN: usize = 1001;
const CMD_OPEN_ROM: usize = 1002;
const CMD_UPDATE: usize = 1003;
const CMD_EXIT: usize = 1004;

const MENU_WIDTH: i32 = 248;
const ITEM_HEIGHT: i32 = 34;
const SEP_HEIGHT: i32 = 9;
const PAD_V: i32 = 5;
const MENU_HEIGHT: i32 = PAD_V * 2 + ITEM_HEIGHT * 4 + SEP_HEIGHT;

const DWMWA_WINDOW_CORNER_PREFERENCE: u32 = 33;
const DWMWA_BORDER_COLOR: u32 = 34;
const DWMWCP_DONOTROUND: u32 = 1;

#[derive(Clone)]
struct TraySharedState {
    colors: TrayThemeColors,
    language: String,
    tooltip: String,
}

pub struct TrayHandle {
    hwnd: isize,
    shared: Arc<Mutex<TraySharedState>>,
    thread: Mutex<Option<std::thread::JoinHandle<()>>>,
}

impl TrayHandle {
    pub fn update_theme(&self, theme: &str, accent: &str, language: &str) {
        let mut s = self.shared.lock().unwrap_or_else(|e| e.into_inner());
        s.colors = theme_tray_colors(theme, accent);
        s.language = language.to_string();
    }

    pub fn update_tooltip(&self, tooltip: &str) {
        {
            let mut s = self.shared.lock().unwrap_or_else(|e| e.into_inner());
            s.tooltip = tooltip.to_string();
        }
        if self.hwnd != 0 {
            unsafe {
                PostMessageW(self.hwnd as HWND, WM_UPDATE_TOOLTIP, 0, 0);
            }
        }
    }

    pub fn shutdown(&self) {
        if self.hwnd != 0 {
            unsafe {
                PostMessageW(self.hwnd as HWND, WM_EXIT_TRAY_THREAD, 0, 0);
            }
        }
        if let Some(jh) = self.thread.lock().unwrap_or_else(|e| e.into_inner()).take() {
            let (tx, rx) = std::sync::mpsc::channel();
            let _ = std::thread::spawn(move || {
                let _ = jh.join();
                let _ = tx.send(());
            });
            let _ = rx.recv_timeout(std::time::Duration::from_millis(400));
        }
    }
}

struct ThreadCtx {
    proxy: EventLoopProxy<UserEvent>,
    shared: Arc<Mutex<TraySharedState>>,
    nid: NOTIFYICONDATAW,
    menu_hwnd: HWND,
    hovered_idx: i32,
    tracking_mouse: bool,
}

fn to_wide(s: &str) -> Vec<u16> {
    OsStr::new(s).encode_wide().chain(std::iter::once(0)).collect()
}

// Strictly zero icons or emojis in tray popup menu labels.
fn menu_labels(lang: &str) -> (String, &'static str, &'static str, &'static str) {
    let app = crate::spec::APP_NAME;
    match lang {
        "ru" => (
            format!("Открыть {app}"),
            "Открыть ROM...",
            "Проверить обновления",
            "Выход",
        ),
        "be" => (
            format!("Адкрыць {app}"),
            "Адкрыць ROM...",
            "Праверыць абнаўленні",
            "Выхад",
        ),
        "uk" => (
            format!("Відкрити {app}"),
            "Відкрити ROM...",
            "Перевірити оновлення",
            "Вихід",
        ),
        "de" => (
            format!("{app} öffnen"),
            "ROM öffnen...",
            "Nach Updates suchen",
            "Beenden",
        ),
        "fr" => (
            format!("Ouvrir {app}"),
            "Ouvrir une ROM...",
            "Vérifier les mises à jour",
            "Quitter",
        ),
        "es" => (
            format!("Abrir {app}"),
            "Abrir ROM...",
            "Buscar actualizaciones",
            "Salir",
        ),
        "it" => (
            format!("Apri {app}"),
            "Apri ROM...",
            "Controlla aggiornamenti",
            "Esci",
        ),
        "pt-BR" | "pt" => (
            format!("Abrir {app}"),
            "Abrir ROM...",
            "Verificar atualizações",
            "Sair",
        ),
        "vi" => (
            format!("Mở {app}"),
            "Mở ROM...",
            "Kiểm tra cập nhật",
            "Thoát",
        ),
        "ar" => (
            format!("فتح {app}"),
            "فتح ROM...",
            "التحقق من التحديثات",
            "خروج",
        ),
        "ur" => (
            format!("{app} کھولیں"),
            "ROM کھولیں...",
            "اپ ڈیٹس چیک کریں",
            "باہر نکلیں",
        ),
        "bn" => (
            format!("{app} খুলুন"),
            "ROM খুলুন...",
            "আপডেট পরীক্ষা করুন",
            "প্রস্থান",
        ),
        "hi" => (
            format!("{app} खोलें"),
            "ROM खोलें...",
            "अपडेट जांचें",
            "बाहर निकलें",
        ),
        "ja" => (
            format!("{app} を開く"),
            "ROM を開く...",
            "更新を確認",
            "終了",
        ),
        "zh" => (
            format!("打开 {app}"),
            "打开 ROM...",
            "检查更新",
            "退出",
        ),
        _ => (
            format!("Open {app}"),
            "Open ROM...",
            "Check for Updates",
            "Exit",
        ),
    }
}

#[derive(Clone, Copy)]
struct MenuRow {
    top: i32,
    bottom: i32,
    cmd: Option<usize>,
}

fn menu_rows() -> [MenuRow; 5] {
    let y0 = PAD_V;
    let y1 = y0 + ITEM_HEIGHT;
    let y2 = y1 + ITEM_HEIGHT;
    let y3 = y2 + ITEM_HEIGHT;
    let y4 = y3 + SEP_HEIGHT;
    let y5 = y4 + ITEM_HEIGHT;
    [
        MenuRow {
            top: y0,
            bottom: y1,
            cmd: Some(CMD_OPEN),
        },
        MenuRow {
            top: y1,
            bottom: y2,
            cmd: Some(CMD_OPEN_ROM),
        },
        MenuRow {
            top: y2,
            bottom: y3,
            cmd: Some(CMD_UPDATE),
        },
        MenuRow {
            top: y3,
            bottom: y4,
            cmd: None,
        },
        MenuRow {
            top: y4,
            bottom: y5,
            cmd: Some(CMD_EXIT),
        },
    ]
}

fn hit_test_row(y: i32) -> i32 {
    for (i, row) in menu_rows().iter().enumerate() {
        if row.cmd.is_some() && y >= row.top && y < row.bottom {
            return i as i32;
        }
    }
    -1
}

fn write_tip(nid: &mut NOTIFYICONDATAW, text: &str) {
    nid.szTip.fill(0);
    let max_len = nid.szTip.len() - 1;
    for (i, u) in text.encode_utf16().take(max_len).enumerate() {
        nid.szTip[i] = u;
    }
}

pub fn spawn_tray(
    proxy: EventLoopProxy<UserEvent>,
    theme: &str,
    accent: &str,
    language: &str,
) -> TrayHandle {
    let app_name = crate::spec::APP_NAME;
    let slug_upper = crate::spec::SLUG.to_ascii_uppercase().replace('-', "_");
    let shared = Arc::new(Mutex::new(TraySharedState {
        colors: theme_tray_colors(theme, accent),
        language: language.to_string(),
        tooltip: app_name.to_string(),
    }));
    let shared_clone = Arc::clone(&shared);
    let (tx, rx) = std::sync::mpsc::sync_channel::<isize>(1);
    let thread_name = format!("{}-tray", crate::spec::SLUG);

    let jh = std::thread::Builder::new()
        .name(thread_name)
        .spawn(move || unsafe {
            let hinstance = GetModuleHandleW(ptr::null());
            let class_name = to_wide(&format!("STORM_{slug_upper}_TRAY_WND"));
            let menu_class_name = to_wide(&format!("STORM_{slug_upper}_TRAY_MENU_WND"));

            let wc = WNDCLASSW {
                style: 0,
                lpfnWndProc: Some(tray_wnd_proc),
                cbClsExtra: 0,
                cbWndExtra: 0,
                hInstance: hinstance,
                hIcon: ptr::null_mut(),
                hCursor: ptr::null_mut(),
                hbrBackground: ptr::null_mut(),
                lpszMenuName: ptr::null(),
                lpszClassName: class_name.as_ptr(),
            };
            RegisterClassW(&wc);

            let menu_wc = WNDCLASSW {
                style: 0,
                lpfnWndProc: Some(menu_wnd_proc),
                cbClsExtra: 0,
                cbWndExtra: 0,
                hInstance: hinstance,
                hIcon: ptr::null_mut(),
                hCursor: LoadCursorW(ptr::null_mut(), IDC_ARROW),
                hbrBackground: ptr::null_mut(),
                lpszMenuName: ptr::null(),
                lpszClassName: menu_class_name.as_ptr(),
            };
            RegisterClassW(&menu_wc);

            let hwnd = CreateWindowExW(
                0,
                class_name.as_ptr(),
                to_wide(&format!("{app_name} Tray")).as_ptr(),
                0,
                CW_USEDEFAULT,
                CW_USEDEFAULT,
                0,
                0,
                ptr::null_mut(),
                ptr::null_mut(),
                hinstance,
                ptr::null_mut(),
            );

            let menu_hwnd = CreateWindowExW(
                WS_EX_TOPMOST | WS_EX_TOOLWINDOW,
                menu_class_name.as_ptr(),
                to_wide(&format!("{app_name} Menu")).as_ptr(),
                WS_POPUP | WS_CLIPSIBLINGS,
                0,
                0,
                MENU_WIDTH,
                MENU_HEIGHT,
                hwnd,
                ptr::null_mut(),
                hinstance,
                ptr::null_mut(),
            );

            let hicon = LoadImageW(
                hinstance,
                1usize as *const u16,
                IMAGE_ICON,
                0,
                0,
                LR_DEFAULTSIZE | LR_SHARED,
            ) as HICON;

            let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
            nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
            nid.hWnd = hwnd;
            nid.uID = 1;
            nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
            nid.uCallbackMessage = WM_TRAY_ICON;
            nid.hIcon = hicon;
            write_tip(&mut nid, app_name);

            let ctx = Box::new(ThreadCtx {
                proxy,
                shared: shared_clone,
                nid,
                menu_hwnd,
                hovered_idx: -1,
                tracking_mouse: false,
            });
            let ctx_ptr = Box::into_raw(ctx);
            SetWindowLongPtrW(hwnd, GWLP_USERDATA, ctx_ptr as isize);
            SetWindowLongPtrW(menu_hwnd, GWLP_USERDATA, ctx_ptr as isize);

            Shell_NotifyIconW(NIM_ADD, &(*ctx_ptr).nid);
            let _ = tx.send(hwnd as isize);

            let mut msg: MSG = std::mem::zeroed();
            while GetMessageW(&mut msg, ptr::null_mut(), 0, 0) > 0 {
                TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }

            Shell_NotifyIconW(NIM_DELETE, &(*ctx_ptr).nid);
            let _ = Box::from_raw(ctx_ptr);
        });
    let hwnd = rx.recv().unwrap_or(0);
    TrayHandle {
        hwnd,
        shared,
        thread: Mutex::new(jh.ok()),
    }
}

unsafe fn show_popup_menu(ctx: &mut ThreadCtx) {
    let mut pt = POINT { x: 0, y: 0 };
    GetCursorPos(&mut pt);

    let hmon = MonitorFromPoint(pt, MONITOR_DEFAULTTONEAREST);
    let mut mi: MONITORINFO = std::mem::zeroed();
    mi.cbSize = std::mem::size_of::<MONITORINFO>() as u32;
    let (work_left, work_top, work_right, work_bottom) = if GetMonitorInfoW(hmon, &mut mi) != 0 {
        (mi.rcWork.left, mi.rcWork.top, mi.rcWork.right, mi.rcWork.bottom)
    } else {
        (0, 0, 1920, 1080)
    };

    let mut x = pt.x;
    let mut y = pt.y - MENU_HEIGHT;
    if x + MENU_WIDTH > work_right {
        x = work_right - MENU_WIDTH - 4;
    }
    if x < work_left {
        x = work_left + 4;
    }
    if y < work_top {
        y = pt.y;
    }
    if y + MENU_HEIGHT > work_bottom {
        y = work_bottom - MENU_HEIGHT - 4;
    }

    ctx.hovered_idx = -1;
    let colors = ctx.shared.lock().unwrap_or_else(|e| e.into_inner()).colors.clone();
    let corner: u32 = DWMWCP_DONOTROUND;
    let _ = DwmSetWindowAttribute(
        ctx.menu_hwnd,
        DWMWA_WINDOW_CORNER_PREFERENCE,
        &corner as *const u32 as *const _,
        std::mem::size_of::<u32>() as u32,
    );
    let _ = DwmSetWindowAttribute(
        ctx.menu_hwnd,
        DWMWA_BORDER_COLOR,
        &colors.border as *const u32 as *const _,
        std::mem::size_of::<u32>() as u32,
    );

    SetWindowPos(
        ctx.menu_hwnd,
        HWND_TOPMOST,
        x,
        y,
        MENU_WIDTH,
        MENU_HEIGHT,
        SWP_SHOWWINDOW | SWP_NOACTIVATE,
    );
    ShowWindow(ctx.menu_hwnd, SW_SHOW);
    SetForegroundWindow(ctx.menu_hwnd);
    InvalidateRect(ctx.menu_hwnd, ptr::null(), 1);
}

unsafe fn execute_cmd(ctx: &ThreadCtx, cmd: usize) {
    match cmd {
        CMD_OPEN => {
            let _ = ctx.proxy.send_event(UserEvent::ShowWindow);
        }
        CMD_OPEN_ROM => {
            let _ = ctx.proxy.send_event(UserEvent::TriggerOpenRomFromTray);
        }
        CMD_UPDATE => {
            let _ = ctx.proxy.send_event(UserEvent::TriggerUpdateCheckFromTray);
        }
        CMD_EXIT => {
            let _ = ctx.proxy.send_event(UserEvent::ExitApp);
        }
        _ => {}
    }
}

unsafe extern "system" fn tray_wnd_proc(
    hwnd: HWND,
    msg: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    let ctx_ptr = GetWindowLongPtrW(hwnd, GWLP_USERDATA) as *mut ThreadCtx;
    match msg {
        WM_TRAY_ICON => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                let event = (lparam & 0xFFFF) as u32;
                match event {
                    WM_LBUTTONUP | WM_LBUTTONDBLCLK => {
                        ShowWindow(ctx.menu_hwnd, SW_HIDE);
                        let _ = ctx.proxy.send_event(UserEvent::ShowWindow);
                    }
                    WM_RBUTTONUP | WM_CONTEXTMENU => {
                        show_popup_menu(ctx);
                    }
                    _ => {}
                }
            }
            0
        }
        WM_UPDATE_TOOLTIP => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                let tip = ctx.shared.lock().unwrap_or_else(|e| e.into_inner()).tooltip.clone();
                write_tip(&mut ctx.nid, &tip);
                Shell_NotifyIconW(NIM_MODIFY, &ctx.nid);
            }
            0
        }
        WM_EXIT_TRAY_THREAD => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                Shell_NotifyIconW(NIM_DELETE, &ctx.nid);
                SetWindowLongPtrW(ctx.menu_hwnd, GWLP_USERDATA, 0);
            DestroyWindow(ctx.menu_hwnd);
            }
            SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
            DestroyWindow(hwnd);
            PostQuitMessage(0);
            0
        }
        WM_DESTROY => {
            PostQuitMessage(0);
            0
        }
        _ => DefWindowProcW(hwnd, msg, wparam, lparam),
    }
}

unsafe extern "system" fn menu_wnd_proc(
    hwnd: HWND,
    msg: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    let ctx_ptr = GetWindowLongPtrW(hwnd, GWLP_USERDATA) as *mut ThreadCtx;
    match msg {
        WM_ERASEBKGND => 1,
        WM_PAINT => {
            if !ctx_ptr.is_null() {
                paint_menu(hwnd, &*ctx_ptr);
            }
            0
        }
        WM_MOUSEMOVE => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                if !ctx.tracking_mouse {
                    let mut tme = TRACKMOUSEEVENT {
                        cbSize: std::mem::size_of::<TRACKMOUSEEVENT>() as u32,
                        dwFlags: TME_LEAVE,
                        hwndTrack: hwnd,
                        dwHoverTime: 0,
                    };
                    TrackMouseEvent(&mut tme);
                    ctx.tracking_mouse = true;
                }
                let y = ((lparam >> 16) & 0xFFFF) as i16 as i32;
                let hit = hit_test_row(y);
                if hit != ctx.hovered_idx {
                    ctx.hovered_idx = hit;
                    InvalidateRect(hwnd, ptr::null(), 0);
                }
            }
            0
        }
        WM_MOUSELEAVE => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                ctx.tracking_mouse = false;
                if ctx.hovered_idx != -1 {
                    ctx.hovered_idx = -1;
                    InvalidateRect(hwnd, ptr::null(), 0);
                }
            }
            0
        }
        WM_LBUTTONUP => {
            if !ctx_ptr.is_null() {
                let ctx = &mut *ctx_ptr;
                let y = ((lparam >> 16) & 0xFFFF) as i16 as i32;
                let hit = hit_test_row(y);
                ShowWindow(hwnd, SW_HIDE);
                if hit >= 0 {
                    if let Some(cmd) = menu_rows()[hit as usize].cmd {
                        execute_cmd(ctx, cmd);
                    }
                }
            }
            0
        }
        WM_KEYDOWN => {
            if wparam as u16 == VK_ESCAPE {
                ShowWindow(hwnd, SW_HIDE);
            }
            0
        }
        WM_KILLFOCUS => {
            ShowWindow(hwnd, SW_HIDE);
            0
        }
        WM_ACTIVATE => {
            if (wparam & 0xFFFF) as u32 == WA_INACTIVE {
                ShowWindow(hwnd, SW_HIDE);
            }
            0
        }
        _ => DefWindowProcW(hwnd, msg, wparam, lparam),
    }
}

unsafe fn make_font(height: i32, bold: bool) -> HFONT {
    let face = to_wide("Segoe UI");
    CreateFontW(
        height,
        0,
        0,
        0,
        if bold { FW_BOLD as i32 } else { FW_NORMAL as i32 },
        0,
        0,
        0,
        DEFAULT_CHARSET as u32,
        OUT_DEFAULT_PRECIS as u32,
        CLIP_DEFAULT_PRECIS as u32,
        CLEARTYPE_QUALITY as u32,
        (DEFAULT_PITCH | FF_SWISS) as u32,
        face.as_ptr(),
    )
}

unsafe fn paint_menu(hwnd: HWND, ctx: &ThreadCtx) {
    let mut ps: PAINTSTRUCT = std::mem::zeroed();
    let hdc = BeginPaint(hwnd, &mut ps);
    let mut rc = RECT {
        left: 0,
        top: 0,
        right: MENU_WIDTH,
        bottom: MENU_HEIGHT,
    };
    GetClientRect(hwnd, &mut rc);
    let w = rc.right - rc.left;
    let h = rc.bottom - rc.top;

    let mem_dc = CreateCompatibleDC(hdc);
    let bmp = CreateCompatibleBitmap(hdc, w, h);
    let old_bmp = SelectObject(mem_dc, bmp);

    let (colors, lang) = {
        let s = ctx.shared.lock().unwrap_or_else(|e| e.into_inner());
        (s.colors.clone(), s.language.clone())
    };
    let labels = menu_labels(&lang);

    let bg_brush = CreateSolidBrush(colors.bg);
    FillRect(mem_dc, &rc, bg_brush);
    DeleteObject(bg_brush);

    let pen = CreatePen(PS_SOLID as i32, 1, colors.border);
    let old_pen = SelectObject(mem_dc, pen);
    MoveToEx(mem_dc, 0, 0, ptr::null_mut());
    LineTo(mem_dc, w - 1, 0);
    LineTo(mem_dc, w - 1, h - 1);
    LineTo(mem_dc, 0, h - 1);
    LineTo(mem_dc, 0, 0);
    SelectObject(mem_dc, old_pen);
    DeleteObject(pen);

    SetBkMode(mem_dc, TRANSPARENT as i32);
    let font_regular = make_font(-12, false);
    let font_bold = make_font(-12, true);
    let old_font = SelectObject(mem_dc, font_regular);

    let rows = menu_rows();
    for (i, row) in rows.iter().enumerate() {
        if let Some(cmd) = row.cmd {
            let hovered = ctx.hovered_idx == i as i32;
            let row_rc = RECT {
                left: 5,
                top: row.top,
                right: w - 5,
                bottom: row.bottom,
            };
            if hovered {
                let hb = CreateSolidBrush(colors.hover_bg);
                FillRect(mem_dc, &row_rc, hb);
                DeleteObject(hb);
            }
            let text = match cmd {
                CMD_OPEN => labels.0.as_str(),
                CMD_OPEN_ROM => labels.1,
                CMD_UPDATE => labels.2,
                CMD_EXIT => labels.3,
                _ => "",
            };
            SelectObject(
                mem_dc,
                if cmd == CMD_OPEN {
                    font_bold
                } else {
                    font_regular
                },
            );
            SetTextColor(
                mem_dc,
                if hovered {
                    colors.text_hover
                } else {
                    colors.text
                },
            );
            let mut text_rc = RECT {
                left: 14,
                top: row.top,
                right: w - 12,
                bottom: row.bottom,
            };
            let wide = to_wide(text);
            DrawTextW(
                mem_dc,
                wide.as_ptr(),
                (wide.len() - 1) as i32,
                &mut text_rc,
                DT_LEFT | DT_VCENTER | DT_SINGLELINE,
            );
        } else {
            let mid = (row.top + row.bottom) / 2;
            let spen = CreatePen(PS_SOLID as i32, 1, colors.separator);
            let prev = SelectObject(mem_dc, spen);
            MoveToEx(mem_dc, 12, mid, ptr::null_mut());
            LineTo(mem_dc, w - 12, mid);
            SelectObject(mem_dc, prev);
            DeleteObject(spen);
        }
    }

    SelectObject(mem_dc, old_font);
    DeleteObject(font_regular);
    DeleteObject(font_bold);

    BitBlt(hdc, 0, 0, w, h, mem_dc, 0, 0, SRCCOPY);
    SelectObject(mem_dc, old_bmp);
    DeleteObject(bmp);
    DeleteDC(mem_dc);
    EndPaint(hwnd, &ps);
}
