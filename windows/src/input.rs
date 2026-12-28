use std::sync::atomic::{AtomicBool, AtomicI16, AtomicI32, AtomicU32, AtomicU8, Ordering};
use std::sync::Mutex;

use libloading::Library;

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct XInputGamepad {
    buttons: u16,
    left_trigger: u8,
    right_trigger: u8,
    thumb_lx: i16,
    thumb_ly: i16,
    thumb_rx: i16,
    thumb_ry: i16,
}

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct XInputState {
    packet_number: u32,
    gamepad: XInputGamepad,
}

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct XInputVibration {
    left_motor_speed: u16,
    right_motor_speed: u16,
}

type FnXInputGetState = unsafe extern "system" fn(u32, *mut XInputState) -> u32;
type FnXInputSetState = unsafe extern "system" fn(u32, *mut XInputVibration) -> u32;

const ERROR_SUCCESS: u32 = 0;

// XInput bit positions
const XI_DPAD_UP: u16 = 0x0001;
const XI_DPAD_DOWN: u16 = 0x0002;
const XI_DPAD_LEFT: u16 = 0x0004;
const XI_DPAD_RIGHT: u16 = 0x0008;
const XI_START: u16 = 0x0010;
const XI_BACK: u16 = 0x0020;
const XI_LEFT_THUMB: u16 = 0x0040;
const XI_RIGHT_THUMB: u16 = 0x0080;
const XI_LB: u16 = 0x0100;
const XI_RB: u16 = 0x0200;
const XI_A: u16 = 0x1000;
const XI_B: u16 = 0x2000;
const XI_X: u16 = 0x4000;
const XI_Y: u16 = 0x8000;

// Unified Storm host button mask matching ui/viewport.js BTN_BITS 1:1
// (remapped inside core_abi per AbiKind / emulator prefix).
pub const HKEY_B: u32 = 1 << 0;
pub const HKEY_Y: u32 = 1 << 1;
pub const HKEY_SELECT: u32 = 1 << 2;
pub const HKEY_START: u32 = 1 << 3;
pub const HKEY_UP: u32 = 1 << 4;
pub const HKEY_DOWN: u32 = 1 << 5;
pub const HKEY_LEFT: u32 = 1 << 6;
pub const HKEY_RIGHT: u32 = 1 << 7;
pub const HKEY_A: u32 = 1 << 8;
pub const HKEY_X: u32 = 1 << 9;
pub const HKEY_L: u32 = 1 << 10;
pub const HKEY_R: u32 = 1 << 11;
pub const HKEY_L2: u32 = 1 << 12;
pub const HKEY_R2: u32 = 1 << 13;
pub const HKEY_L3: u32 = 1 << 14; // also C / FIRE2
pub const HKEY_R3: u32 = 1 << 15; // also Z
#[allow(dead_code)]
pub const HKEY_HOME: u32 = 1 << 16;
#[allow(dead_code)]
pub const HKEY_MODE: u32 = 1 << 17;
#[allow(dead_code)]
pub const HKEY_TURBO_A: u32 = 1 << 18;
#[allow(dead_code)]
pub const HKEY_TURBO_B: u32 = 1 << 19;

struct XInputApi {
    _lib: Library,
    get_state: FnXInputGetState,
    set_state: Option<FnXInputSetState>,
}

#[derive(Default)]
pub struct PointerState {
    pub x_norm: f32,
    pub y_norm: f32,
    pub pressed: bool,
    pub right_pressed: bool,
    pub offscreen: bool,
}

#[derive(Clone, Copy, Default)]
pub struct AnalogState {
    pub lx: i16,
    pub ly: i16,
    pub rx: i16,
    pub ry: i16,
    pub lt: u8,
    pub rt: u8,
}

pub struct InputManager {
    xinput: Option<XInputApi>,
    web_keys: [AtomicU32; 4],
    vmu_keys: AtomicU32,
    mic_active: AtomicBool,
    lid_closed: AtomicBool,
    pointer: Mutex<PointerState>,
    connected_mask: AtomicU8,
    last_lx: AtomicI16,
    last_ly: AtomicI16,
    last_rx: AtomicI16,
    last_ry: AtomicI16,
    last_lt: AtomicU8,
    last_rt: AtomicU8,
    last_rumble_pct: AtomicI32,
    rumble_enabled: AtomicBool,
    turbo_hz: AtomicU32,
    turbo_active: AtomicBool,
    turbo_tick: AtomicU32,
    pending_keys: Mutex<Vec<(u32, bool)>>,
}

impl InputManager {
    pub fn new() -> Self {
        let xinput = load_xinput();
        Self {
            xinput,
            web_keys: [
                AtomicU32::new(0),
                AtomicU32::new(0),
                AtomicU32::new(0),
                AtomicU32::new(0),
            ],
            vmu_keys: AtomicU32::new(0),
            mic_active: AtomicBool::new(false),
            lid_closed: AtomicBool::new(false),
            pointer: Mutex::new(PointerState::default()),
            connected_mask: AtomicU8::new(0),
            last_lx: AtomicI16::new(0),
            last_ly: AtomicI16::new(0),
            last_rx: AtomicI16::new(0),
            last_ry: AtomicI16::new(0),
            last_lt: AtomicU8::new(0),
            last_rt: AtomicU8::new(0),
            last_rumble_pct: AtomicI32::new(0),
            rumble_enabled: AtomicBool::new(true),
            turbo_hz: AtomicU32::new(15),
            turbo_active: AtomicBool::new(false),
            turbo_tick: AtomicU32::new(0),
            pending_keys: Mutex::new(Vec::new()),
        }
    }

    pub fn set_rumble_enabled(&self, enabled: bool) {
        self.rumble_enabled.store(enabled, Ordering::Relaxed);
        if !enabled {
            self.set_rumble(0.0);
        }
    }

    pub fn set_turbo_hz(&self, hz: u32) {
        self.turbo_hz.store(hz.clamp(5, 30), Ordering::Relaxed);
    }

    pub fn toggle_turbo(&self) -> bool {
        let next = !self.turbo_active.load(Ordering::Relaxed);
        self.turbo_active.store(next, Ordering::Relaxed);
        next
    }

    #[allow(dead_code)]
    pub fn is_turbo_active(&self) -> bool {
        self.turbo_active.load(Ordering::Relaxed)
    }

    pub fn set_web_keys(&self, port: usize, mask: u32) {
        if port < 4 {
            self.web_keys[port].store(mask, Ordering::Relaxed);
        }
    }

    pub fn set_vmu_keys(&self, mask: u32) {
        self.vmu_keys.store(mask, Ordering::Relaxed);
    }

    pub fn vmu_keys(&self) -> u32 {
        self.vmu_keys.load(Ordering::Relaxed)
    }

    pub fn set_mic(&self, active: bool) {
        self.mic_active.store(active, Ordering::Relaxed);
    }

    pub fn mic_active(&self) -> bool {
        self.mic_active.load(Ordering::Relaxed)
    }

    pub fn set_lid_closed(&self, closed: bool) {
        self.lid_closed.store(closed, Ordering::Relaxed);
    }

    pub fn lid_closed(&self) -> bool {
        self.lid_closed.load(Ordering::Relaxed)
    }

    pub fn push_keyboard_event(&self, code: u32, pressed: bool) {
        let mut g = self.pending_keys.lock().unwrap_or_else(|e| e.into_inner());
        if g.len() < 128 {
            g.push((code, pressed));
        }
    }

    pub fn drain_keyboard_events(&self) -> Vec<(u32, bool)> {
        let mut g = self.pending_keys.lock().unwrap_or_else(|e| e.into_inner());
        std::mem::take(&mut *g)
    }

    pub fn set_pointer(&self, x_norm: f32, y_norm: f32, pressed: bool, right_pressed: bool) {
        let offscreen = !(0.0..=1.0).contains(&x_norm) || !(0.0..=1.0).contains(&y_norm);
        let mut p = self.pointer.lock().unwrap_or_else(|e| e.into_inner());
        p.x_norm = x_norm.clamp(0.0, 1.0);
        p.y_norm = y_norm.clamp(0.0, 1.0);
        p.pressed = pressed;
        p.right_pressed = right_pressed;
        p.offscreen = offscreen;
    }

    pub fn pointer(&self) -> (f32, f32, bool, bool, bool) {
        let p = self.pointer.lock().unwrap_or_else(|e| e.into_inner());
        (p.x_norm, p.y_norm, p.pressed, p.right_pressed, p.offscreen)
    }

    pub fn connected_mask(&self) -> u8 {
        self.connected_mask.load(Ordering::Relaxed)
    }

    pub fn last_analog(&self) -> AnalogState {
        AnalogState {
            lx: self.last_lx.load(Ordering::Relaxed),
            ly: self.last_ly.load(Ordering::Relaxed),
            rx: self.last_rx.load(Ordering::Relaxed),
            ry: self.last_ry.load(Ordering::Relaxed),
            lt: self.last_lt.load(Ordering::Relaxed),
            rt: self.last_rt.load(Ordering::Relaxed),
        }
    }

    pub fn poll_all_ports(&self) -> [u32; 4] {
        let mut masks = [
            self.web_keys[0].load(Ordering::Relaxed),
            self.web_keys[1].load(Ordering::Relaxed),
            self.web_keys[2].load(Ordering::Relaxed),
            self.web_keys[3].load(Ordering::Relaxed),
        ];
        let mut conn = 0u8;
        if let Some(ref xi) = self.xinput {
            for i in 0u32..4 {
                let mut st = XInputState::default();
                let res = unsafe { (xi.get_state)(i, &mut st) };
                if res == ERROR_SUCCESS {
                    conn |= 1u8 << i;
                    let gp = st.gamepad;
                    let mut m = 0u32;
                    if gp.buttons & XI_A != 0 { m |= HKEY_A; }
                    if gp.buttons & XI_B != 0 { m |= HKEY_B; }
                    if gp.buttons & XI_X != 0 { m |= HKEY_X; }
                    if gp.buttons & XI_Y != 0 { m |= HKEY_Y; }
                    if gp.buttons & XI_BACK != 0 { m |= HKEY_SELECT; }
                    if gp.buttons & XI_START != 0 { m |= HKEY_START; }
                    if gp.buttons & XI_DPAD_UP != 0 { m |= HKEY_UP; }
                    if gp.buttons & XI_DPAD_DOWN != 0 { m |= HKEY_DOWN; }
                    if gp.buttons & XI_DPAD_LEFT != 0 { m |= HKEY_LEFT; }
                    if gp.buttons & XI_DPAD_RIGHT != 0 { m |= HKEY_RIGHT; }
                    if gp.buttons & XI_LB != 0 { m |= HKEY_L; }
                    if gp.buttons & XI_RB != 0 { m |= HKEY_R; }
                    if gp.left_trigger > 64 { m |= HKEY_L2; }
                    if gp.right_trigger > 64 { m |= HKEY_R2; }
                    if gp.buttons & XI_LEFT_THUMB != 0 { m |= HKEY_L3; }
                    if gp.buttons & XI_RIGHT_THUMB != 0 { m |= HKEY_R3; }
                    // Left stick digital fallback with deadzone.
                    if gp.thumb_ly > 16000 { m |= HKEY_UP; }
                    if gp.thumb_ly < -16000 { m |= HKEY_DOWN; }
                    if gp.thumb_lx < -16000 { m |= HKEY_LEFT; }
                    if gp.thumb_lx > 16000 { m |= HKEY_RIGHT; }
                    masks[i as usize] |= m;
                    if i == 0 {
                        self.last_lx.store(gp.thumb_lx, Ordering::Relaxed);
                        self.last_ly.store(gp.thumb_ly, Ordering::Relaxed);
                        self.last_rx.store(gp.thumb_rx, Ordering::Relaxed);
                        self.last_ry.store(gp.thumb_ry, Ordering::Relaxed);
                        self.last_lt.store(gp.left_trigger, Ordering::Relaxed);
                        self.last_rt.store(gp.right_trigger, Ordering::Relaxed);
                    }
                }
            }
        }
        self.connected_mask.store(conn, Ordering::Relaxed);
        let tick = self.turbo_tick.fetch_add(1, Ordering::Relaxed);
        let hz = self.turbo_hz.load(Ordering::Relaxed).clamp(5, 30);
        let period = (60u32 / hz).max(2);
        let turbo_high = (tick % period) < (period / 2);
        let global_turbo = self.turbo_active.load(Ordering::Relaxed);
        for m in &mut masks {
            if (*m & HKEY_TURBO_A) != 0 {
                if turbo_high { *m |= HKEY_A; } else { *m &= !HKEY_A; }
            }
            if (*m & HKEY_TURBO_B) != 0 {
                if turbo_high { *m |= HKEY_B; } else { *m &= !HKEY_B; }
            }
            if global_turbo && !turbo_high {
                *m &= !(HKEY_A | HKEY_B | HKEY_X | HKEY_Y);
            }
        }
        masks
    }

    pub fn set_rumble(&self, strength_0_to_1: f32) {
        let clamped = if self.rumble_enabled.load(Ordering::Relaxed) {
            strength_0_to_1.clamp(0.0, 1.0)
        } else {
            0.0
        };
        let pct = (clamped * 100.0) as i32;
        if self.last_rumble_pct.swap(pct, Ordering::Relaxed) == pct {
            return;
        }
        if let Some(ref xi) = self.xinput {
            if let Some(set_state) = xi.set_state {
                let speed = (clamped * u16::MAX as f32) as u16;
                let mut vib = XInputVibration {
                    left_motor_speed: speed,
                    right_motor_speed: (speed as f32 * 0.7) as u16,
                };
                unsafe {
                    let _ = set_state(0, &mut vib);
                }
            }
        }
    }
}

fn load_xinput() -> Option<XInputApi> {
    let lib = unsafe {
        Library::new("xinput1_4.dll").or_else(|_| Library::new("xinput9_1_0.dll"))
    }
    .ok()?;
    let get_state: FnXInputGetState = unsafe { *lib.get::<FnXInputGetState>(b"XInputGetState\0").ok()? };
    let set_state: Option<FnXInputSetState> =
        unsafe { lib.get::<FnXInputSetState>(b"XInputSetState\0").ok().map(|s| *s) };
    Some(XInputApi {
        _lib: lib,
        get_state,
        set_state,
    })
}
