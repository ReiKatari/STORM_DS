use std::collections::{BTreeMap, VecDeque};
use std::ffi::{c_char, c_int, c_void, CStr, CString, OsStr};
use std::io::{Read, Write};
use std::os::windows::ffi::OsStrExt;
use std::path::{Path, PathBuf};
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::thread;
use std::time::{Duration, Instant};

use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use flate2::Compression;
use libloading::{Library, Symbol};
use tokio::sync::watch;

use crate::audio::AudioEngine;
use crate::input::{self, InputManager};
use crate::models::{CheatEntry, TelemetrySnapshot};
use crate::spec::{self, AbiKind};
use crate::storage;

pub const FRAME_FLAG_DUAL_STACKED: u32 = 0x01;
pub const FRAME_FLAG_VMU_ATTACHED: u32 = 0x02;
pub const FRAME_FLAG_PAUSED: u32 = 0x04;
pub const FRAME_FLAG_HAS_RUMBLE: u32 = 0x08;

const PIXEL_FMT_RGBA8888: c_int = 0;

// Maximum scratch video buffer: 1280x960 RGBA (reused across frames, zero per-frame alloc).
const MAX_VIDEO_W: usize = 1920;
const MAX_VIDEO_H: usize = 1080;
const DEFAULT_FRAME_W: usize = 320;
const DEFAULT_FRAME_H: usize = 240;

#[derive(Clone)]
pub struct VideoPacket {
    pub bytes: Arc<Vec<u8>>, // [u32 w, u32 h, u32 flags, u32 seq, ...RGBA, optional VMU]
}

impl Default for VideoPacket {
    fn default() -> Self {
        let mut v = vec![0u8; 16 + 4];
        v[0..4].copy_from_slice(&1u32.to_le_bytes());
        v[4..8].copy_from_slice(&1u32.to_le_bytes());
        Self { bytes: Arc::new(v) }
    }
}

#[derive(Debug, Clone, serde::Serialize)]
pub struct CoreSelftestInfo {
    pub abi: String,
    pub dll_name: String,
    pub dll_path: String,
    pub loaded: bool,
    pub exports_found: usize,
    pub companion_dlls: Vec<(String, bool)>,
    pub error: String,
}

enum EmuCmd {
    LoadRom { path: PathBuf, game_id: String, title: String },
    Unload,
    Reset { hard: bool },
    SetPaused(bool),
    FrameAdvance,
    SaveState(PathBuf),
    SaveStateWithThumb { state_path: PathBuf, thumb_path: PathBuf, label: String, playtime_secs: u64 },
    LoadState(PathBuf),
    RewindStep,
    SetRewindHold(bool),
    SetRewindConfig { enabled: bool, buffer_mb: u32 },
    SetCheats(Vec<CheatEntry>),
    SetCoreOptions(BTreeMap<String, String>),
    SetCompilerMode(u32),
    SetUpscale(u32),
    SetFastForward(f32),
    SetStereoPanorama(u8),
    SetAudioLatencyMs(u32),
    SetAudioSampleRate(u32),
    SetHardcoreMode(bool),
    SetAutoSaveSram(bool),
    SetRegion(String),
    SetSingleScreenMode(bool),
    SwapScreens,
    SetRuntimePaths { saves_dir: PathBuf, bios_dir: PathBuf },
    SwapDisc(i32, Option<PathBuf>),
    FdsFlipSide,
    LoadAmiibo(PathBuf),
    RemoveAmiibo,
    TapeAction(&'static str),
    RaReset,
    RaActivateSession { achs: Vec<(u32, String)>, lbs: Vec<(u32, String, String)>, rp: String },
    NetplayStartLocal(String),
    NetplayStartLanHost { title: String, room_name: String, port: u16 },
    NetplayStartLanClient { host_ip: String, port: u16 },
    NetplayStartInternet { mode: i32, room_code: String, slot: i32, title: String },
    NetplayStop,
    NetplayPushRelay { frame: u32, channel: u16, slot: u8, flags: u8, payload: Vec<u8> },
    NetplaySetRelayInfo { player_count: i32, ping_ms: i32 },
    Shutdown,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct StormRaEventC {
    event_type: c_int,
    id: u32,
    value: i32,
    target: i32,
    formatted: [c_char; 64],
}

impl Default for StormRaEventC {
    fn default() -> Self {
        Self {
            event_type: 0,
            id: 0,
            value: 0,
            target: 0,
            formatted: [0; 64],
        }
    }
}

#[derive(Debug, Clone, Default, serde::Serialize)]
pub struct CoreRaEvent {
    pub event_type: i32,
    pub id: u32,
    pub value: i32,
    pub target: i32,
    pub formatted: String,
}

pub struct CoreHost {
    cmd_tx: Mutex<std::sync::mpsc::Sender<EmuCmd>>,
    frame_rx: watch::Receiver<VideoPacket>,
    telemetry: Arc<Mutex<TelemetrySnapshot>>,
    input: Arc<InputManager>,
    audio: Arc<AudioEngine>,
    loaded_flag: Arc<AtomicBool>,
    running_flag: Arc<AtomicBool>,
    paused_flag: Arc<AtomicBool>,
    #[allow(dead_code)]
    frame_seq: Arc<AtomicU64>,
    exports_count: Arc<AtomicU32>,
    dll_path_str: Arc<Mutex<String>>,
    last_error: Arc<Mutex<String>>,
    loaded_ra_hash: Arc<Mutex<String>>,
    rewind_enabled: Arc<AtomicBool>,
    #[allow(dead_code)]
    rewind_limit_bytes: Arc<AtomicU64>,
    ra_events_out: Arc<Mutex<Vec<CoreRaEvent>>>,
    ra_rich_presence: Arc<Mutex<String>>,
    netplay_out_q: Arc<Mutex<Vec<(u32, u16, u8, u8, Vec<u8>)>>>,
    last_raw_frame: Arc<Mutex<Option<(u32, u32, Vec<u8>)>>>,
    hardcore_mode: Arc<AtomicBool>,
    thread: Mutex<Option<thread::JoinHandle<()>>>,
}

impl CoreHost {
    pub fn spawn(audio: Arc<AudioEngine>, input: Arc<InputManager>) -> Self {
        let host_pano = matches!(
            spec::SPEC.abi_kind,
            AbiKind::Windos | AbiKind::StormDs | AbiKind::Libretro3ds
        );
        audio.set_host_panorama_enabled(host_pano);

        let (cmd_tx, cmd_rx) = std::sync::mpsc::channel::<EmuCmd>();
        let (frame_tx, frame_rx) = watch::channel(VideoPacket::default());
        let init_sc = if spec::SPEC.has_dual_screen { 2 } else { 1 };
        let (init_plat, _, _) = resolve_platform_and_screens(
            spec::SLUG,
            spec::SPEC.has_dual_screen,
            None,
            0,
            0,
            false,
        );
        let telemetry = Arc::new(Mutex::new(TelemetrySnapshot {
            core_abi: format!("{:?}", spec::SPEC.abi_kind),
            core_name: spec::APP_NAME.to_string(),
            active_platform: init_plat.to_string(),
            screen_count: init_sc,
            aspect: parse_aspect(spec::SPEC.default_aspect),
            fast_forward: 1.0,
            speed_multiplier: 1.0,
            speed_label: "1X".to_string(),
            ..Default::default()
        }));
        let loaded_flag = Arc::new(AtomicBool::new(false));
        let running_flag = Arc::new(AtomicBool::new(false));
        let paused_flag = Arc::new(AtomicBool::new(false));
        let frame_seq = Arc::new(AtomicU64::new(0));
        let exports_count = Arc::new(AtomicU32::new(0));
        let dll_path_str = Arc::new(Mutex::new(String::new()));
        let last_error = Arc::new(Mutex::new(String::new()));
        let loaded_ra_hash = Arc::new(Mutex::new(String::new()));
        let hardcore_mode = Arc::new(AtomicBool::new(false));
        let rewind_enabled = Arc::new(AtomicBool::new(true));
        let rewind_limit_bytes = Arc::new(AtomicU64::new(32 * 1024 * 1024));
        let ra_events_out = Arc::new(Mutex::new(Vec::new()));
        let ra_rich_presence = Arc::new(Mutex::new(String::new()));
        let netplay_out_q = Arc::new(Mutex::new(Vec::new()));
        let last_raw_frame = Arc::new(Mutex::new(None));

        let t_tel = Arc::clone(&telemetry);
        let t_in = Arc::clone(&input);
        let t_aud = Arc::clone(&audio);
        let t_load = Arc::clone(&loaded_flag);
        let t_run = Arc::clone(&running_flag);
        let t_pause = Arc::clone(&paused_flag);
        let t_seq = Arc::clone(&frame_seq);
        let t_exp = Arc::clone(&exports_count);
        let t_path = Arc::clone(&dll_path_str);
        let t_err = Arc::clone(&last_error);
        let t_hash = Arc::clone(&loaded_ra_hash);
        let t_hc = Arc::clone(&hardcore_mode);
        let t_rew_en = Arc::clone(&rewind_enabled);
        let t_rew_lim = Arc::clone(&rewind_limit_bytes);
        let t_ra_ev = Arc::clone(&ra_events_out);
        let t_ra_rp = Arc::clone(&ra_rich_presence);
        let t_np_out = Arc::clone(&netplay_out_q);
        let t_raw = Arc::clone(&last_raw_frame);

        let jh = thread::Builder::new()
            .name(format!("{}-emu", spec::SLUG))
            .spawn(move || {
                configure_dll_search_path();
                let mut runner = EmuRunner {
                    core: None,
                    frame_tx,
                    telemetry: t_tel,
                    input: t_in,
                    audio: t_aud,
                    loaded_flag: t_load,
                    running_flag: t_run,
                    paused_flag: t_pause,
                    frame_seq: t_seq,
                    exports_count: t_exp,
                    dll_path_str: t_path,
                    last_error: t_err,
                    loaded_ra_hash: t_hash,
                    hardcore_mode: t_hc,
                    hardcore: false,
                    sample_rate: 48_000,
                    max_ds_rewind_frames: 240,
                    core_options: BTreeMap::new(),
                    rewind_enabled: t_rew_en,
                    rewind_limit_bytes: t_rew_lim,
                    ra_events_out: t_ra_ev,
                    ra_rich_presence: t_ra_rp,
                    netplay_out_q: t_np_out,
                    last_raw_frame: t_raw,
                    rom_loaded: false,
                    game_id: String::new(),
                    game_title: String::new(),
                    current_sram_path: None,
                    current_rom_path: None,
                    saves_dir: storage::saves_dir(),
                    bios_dir: storage::bios_dir(),
                    auto_save_sram: true,
                    region: "auto".to_string(),
                    single_screen_mode: false,
                    swap_screens: false,
                    rewinding_hold: false,
                    rewind_frame_counter: 0,
                    host_rewind: HostRewindRing::default(),
                    video_w: DEFAULT_FRAME_W,
                    video_h: DEFAULT_FRAME_H,
                    target_fps: 60.0,
                    aspect: parse_aspect(spec::SPEC.default_aspect),
                    fast_forward: 1.0,
                    last_sram_flush: Instant::now(),
                    scratch_rgba: vec![0u32; MAX_VIDEO_W * MAX_VIDEO_H],
                    scratch_top: vec![0u32; 256 * 192],
                    scratch_bot: vec![0u32; 256 * 192],
                    scratch_audio: vec![0i16; 8192 * 2],
                    scratch_vmu: vec![0u32; 48 * 32],
                    packet_buf: Vec::with_capacity(16 + 640 * 480 * 4),
                    gz_rewind_buf: Vec::new(),
                    has_vmu_frame: false,
                };
                runner.try_init_core();
                runner.run_loop(cmd_rx);
            })
            .ok();

        Self {
            cmd_tx: Mutex::new(cmd_tx),
            frame_rx,
            telemetry,
            input,
            audio,
            loaded_flag,
            running_flag,
            paused_flag,
            frame_seq,
            exports_count,
            dll_path_str,
            last_error,
            loaded_ra_hash,
            hardcore_mode,
            rewind_enabled,
            rewind_limit_bytes,
            ra_events_out,
            ra_rich_presence,
            netplay_out_q,
            last_raw_frame,
            thread: Mutex::new(jh),
        }
    }

    pub fn subscribe_frames(&self) -> watch::Receiver<VideoPacket> {
        self.frame_rx.clone()
    }

    pub fn telemetry(&self) -> TelemetrySnapshot {
        self.telemetry.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    pub fn loaded_ra_hash(&self) -> String {
        self.loaded_ra_hash.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    pub fn is_running(&self) -> bool {
        self.running_flag.load(Ordering::Relaxed)
    }

    pub fn is_paused(&self) -> bool {
        self.paused_flag.load(Ordering::Relaxed)
    }

    fn send(&self, cmd: EmuCmd) {
        if let Ok(tx) = self.cmd_tx.lock() {
            let _ = tx.send(cmd);
        }
    }

    pub fn load_rom(&self, path: PathBuf, game_id: String, title: String) {
        self.send(EmuCmd::LoadRom { path, game_id, title });
    }
    pub fn unload_rom(&self) {
        self.send(EmuCmd::Unload);
    }
    pub fn reset(&self, hard: bool) {
        self.send(EmuCmd::Reset { hard });
    }
    pub fn set_paused(&self, paused: bool) {
        self.send(EmuCmd::SetPaused(paused));
    }
    pub fn frame_advance(&self) {
        self.send(EmuCmd::FrameAdvance);
    }
    pub fn save_state(&self, path: PathBuf) {
        self.send(EmuCmd::SaveState(path));
    }
    pub fn save_state_with_thumb(&self, state_path: PathBuf, thumb_path: PathBuf, label: String, playtime_secs: u64) {
        self.send(EmuCmd::SaveStateWithThumb { state_path, thumb_path, label, playtime_secs });
    }
    pub fn load_state(&self, path: PathBuf) {
        self.send(EmuCmd::LoadState(path));
    }
    pub fn subscribe_audio_tap(&self) -> tokio::sync::broadcast::Receiver<Arc<Vec<i16>>> {
        self.audio.subscribe_tap()
    }
    pub fn capture_raw_frame_rgba(&self) -> Option<(u32, u32, Vec<u8>)> {
        self.last_raw_frame.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }
    pub fn ra_reset(&self) {
        self.send(EmuCmd::RaReset);
    }
    pub fn ra_activate_session(&self, achs: Vec<(u32, String)>, lbs: Vec<(u32, String, String)>, rp: String) {
        self.send(EmuCmd::RaActivateSession { achs, lbs, rp });
    }
    pub fn drain_ra_events(&self) -> Vec<CoreRaEvent> {
        let mut g = self.ra_events_out.lock().unwrap_or_else(|e| e.into_inner());
        std::mem::take(&mut *g)
    }
    pub fn ra_rich_presence(&self) -> String {
        self.ra_rich_presence.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }
    pub fn netplay_start_local(&self, title: String) {
        self.send(EmuCmd::NetplayStartLocal(title));
    }
    pub fn netplay_start_lan_host(&self, title: String, room_name: String, port: u16) {
        self.send(EmuCmd::NetplayStartLanHost { title, room_name, port });
    }
    pub fn netplay_start_lan_client(&self, host_ip: String, port: u16) {
        self.send(EmuCmd::NetplayStartLanClient { host_ip, port });
    }
    pub fn netplay_start_internet(&self, mode: i32, room_code: String, slot: i32, title: String) {
        self.send(EmuCmd::NetplayStartInternet { mode, room_code, slot, title });
    }
    pub fn netplay_stop(&self) {
        self.send(EmuCmd::NetplayStop);
    }
    pub fn netplay_push_relay_packet(&self, frame: u32, channel: u16, slot: u8, flags: u8, payload: &[u8]) {
        self.send(EmuCmd::NetplayPushRelay { frame, channel, slot, flags, payload: payload.to_vec() });
    }
    pub fn netplay_set_relay_info(&self, player_count: i32, ping_ms: i32) {
        self.send(EmuCmd::NetplaySetRelayInfo { player_count, ping_ms });
    }
    pub fn netplay_poll_outbound_relay(&self) -> Option<(u32, u16, u8, u8, Vec<u8>)> {
        let mut g = self.netplay_out_q.lock().unwrap_or_else(|e| e.into_inner());
        if g.is_empty() { None } else { Some(g.remove(0)) }
    }
    pub fn rewind_step(&self) {
        self.audio.flush_rewind_audio();
        self.send(EmuCmd::RewindStep);
    }
    pub fn set_rewind_hold(&self, active: bool) {
        self.audio.set_rewinding(active);
        self.send(EmuCmd::SetRewindHold(active));
    }
    pub fn set_cheats(&self, cheats: Vec<CheatEntry>) {
        if self.hardcore_mode.load(Ordering::Relaxed) {
            self.send(EmuCmd::SetCheats(Vec::new()));
            return;
        }
        self.send(EmuCmd::SetCheats(cheats));
    }
    pub fn set_core_options(&self, opts: BTreeMap<String, String>) {
        self.send(EmuCmd::SetCoreOptions(opts));
    }
    pub fn set_compiler_mode(&self, mode: u32) {
        self.send(EmuCmd::SetCompilerMode(mode));
    }
    pub fn set_upscale(&self, factor: u32) {
        self.send(EmuCmd::SetUpscale(factor));
    }
    pub fn set_fast_forward(&self, mult: f32) {
        let mut norm = normalize_speed_mult(mult);
        if self.hardcore_mode.load(Ordering::Relaxed) && norm > 0.0 && norm < 0.99 {
            norm = 1.0;
        }
        self.audio.set_speed(norm);
        self.send(EmuCmd::SetFastForward(norm));
    }
    pub fn set_stereo_panorama(&self, level: u8) {
        self.audio.set_panorama(level);
        self.send(EmuCmd::SetStereoPanorama(level));
    }
    pub fn set_audio_volume(&self, v: f32) {
        self.audio.set_volume(v);
    }

    pub fn set_audio_muted(&self, m: bool) {
        self.audio.set_muted(m);
    }

    pub fn set_audio_latency_ms(&self, ms: u32) {
        self.audio.set_latency_ms(ms);
        self.send(EmuCmd::SetAudioLatencyMs(ms));
    }
    pub fn set_audio_sample_rate(&self, rate: u32) {
        self.audio.set_target_sample_rate(rate);
        self.send(EmuCmd::SetAudioSampleRate(rate));
    }
    pub fn set_hardcore_mode(&self, enabled: bool) {
        self.hardcore_mode.store(enabled, Ordering::Relaxed);
        self.send(EmuCmd::SetHardcoreMode(enabled));
    }
    pub fn set_auto_save_sram(&self, enabled: bool) {
        self.send(EmuCmd::SetAutoSaveSram(enabled));
    }
    pub fn set_region(&self, region: String) {
        self.send(EmuCmd::SetRegion(region));
    }
    pub fn set_single_screen_mode(&self, enabled: bool) {
        self.send(EmuCmd::SetSingleScreenMode(enabled));
    }
    pub fn swap_screens(&self) {
        self.send(EmuCmd::SwapScreens);
    }
    pub fn set_runtime_paths(&self, saves_dir: PathBuf, bios_dir: PathBuf) {
        self.send(EmuCmd::SetRuntimePaths { saves_dir, bios_dir });
    }
    pub fn set_rewind_config(&self, enabled: bool, buffer_mb: u32) {
        let clamped_mb = buffer_mb.clamp(4, 256);
        self.rewind_enabled.store(enabled, Ordering::Relaxed);
        self.rewind_limit_bytes
            .store((clamped_mb as u64) * 1024 * 1024, Ordering::Relaxed);
        self.send(EmuCmd::SetRewindConfig { enabled, buffer_mb: clamped_mb });
    }
    pub fn swap_disc(&self, idx: i32, path: Option<PathBuf>) {
        self.send(EmuCmd::SwapDisc(idx, path));
    }
    pub fn fds_flip_side(&self) {
        self.send(EmuCmd::FdsFlipSide);
    }
    pub fn load_amiibo(&self, path: PathBuf) {
        self.send(EmuCmd::LoadAmiibo(path));
    }
    pub fn remove_amiibo(&self) {
        self.send(EmuCmd::RemoveAmiibo);
    }
    pub fn tape_action(&self, act: &'static str) {
        self.send(EmuCmd::TapeAction(act));
    }
    pub fn input(&self) -> &Arc<InputManager> {
        &self.input
    }

    pub fn selftest_info(&self) -> CoreSelftestInfo {
        let mut companions = Vec::new();
        for c in spec::SPEC.companion_dlls {
            companions.push(((*c).to_string(), find_dll_path(c).is_some()));
        }
        CoreSelftestInfo {
            abi: format!("{:?}", spec::SPEC.abi_kind),
            dll_name: spec::SPEC.dll_name.to_string(),
            dll_path: self.dll_path_str.lock().unwrap_or_else(|e| e.into_inner()).clone(),
            loaded: self.loaded_flag.load(Ordering::Relaxed),
            exports_found: self.exports_count.load(Ordering::Relaxed) as usize,
            companion_dlls: companions,
            error: self.last_error.lock().unwrap_or_else(|e| e.into_inner()).clone(),
        }
    }

    pub fn shutdown(&self) {
        self.send(EmuCmd::Shutdown);
        if let Some(jh) = self.thread.lock().unwrap_or_else(|e| e.into_inner()).take() {
            let _ = jh.join();
        }
    }
}

impl Drop for CoreHost {
    fn drop(&mut self) {
        self.shutdown();
    }
}

fn configure_dll_search_path() {
    #[cfg(target_os = "windows")]
    {
        use windows_sys::Win32::System::LibraryLoader::SetDllDirectoryW;
        let dir = storage::exe_dir();
        let wide: Vec<u16> = OsStr::new(&dir).encode_wide().chain(Some(0)).collect();
        unsafe {
            let _ = SetDllDirectoryW(wide.as_ptr());
        }
    }
}

fn find_dll_path(dll_name: &str) -> Option<PathBuf> {
    let exe = storage::exe_dir();
    let candidates = [
        exe.join(dll_name),
        exe.join("cores").join(dll_name),
        exe.join("libs").join(dll_name),
        PathBuf::from(dll_name),
    ];
    for c in candidates {
        if c.exists() && c.is_file() {
            return Some(c);
        }
    }
    None
}

fn parse_aspect(s: &str) -> f32 {
    if let Some((w, h)) = s.split_once(':') {
        if let (Ok(wf), Ok(hf)) = (w.trim().parse::<f32>(), h.trim().parse::<f32>()) {
            if hf > 0.01 {
                return (wf / hf).clamp(0.4, 3.0);
            }
        }
    }
    4.0 / 3.0
}

pub fn normalize_speed_mult(raw: f32) -> f32 {
    if raw <= 0.01 || raw >= 10.0 {
        0.0
    } else if raw < 0.75 {
        0.5
    } else {
        raw.round().clamp(1.0, 6.0)
    }
}

pub fn format_speed_label(mult: f32) -> String {
    let norm = normalize_speed_mult(mult);
    if norm == 0.0 {
        "MAX".to_string()
    } else if (norm - 0.5).abs() < 0.05 {
        "0.5X".to_string()
    } else {
        format!("{}X", norm.round().clamp(1.0, 6.0) as u32)
    }
}

pub fn compute_speed_pacing(speed_mult: f32, target_fps: f32) -> (u32, i64, bool) {
    let base_ns = (1_000_000_000.0 / target_fps.max(15.0) as f64) as i64;
    let norm = normalize_speed_mult(speed_mult);
    if norm == 0.0 {
        (1, 0, true)
    } else if norm < 0.99 {
        (1, ((base_ns as f64) / (norm as f64)).round() as i64, false)
    } else {
        (norm.round().clamp(1.0, 6.0) as u32, base_ns, false)
    }
}

pub fn resolve_platform_and_screens(
    slug: &str,
    has_dual_spec: bool,
    rom_path: Option<&Path>,
    frame_w: usize,
    frame_h: usize,
    single_screen_mode: bool,
) -> (&'static str, u8, bool) {
    let ext = rom_path
        .and_then(|p| p.extension().and_then(|e| e.to_str()))
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_default();
    let fname = rom_path
        .and_then(|p| p.file_name().and_then(|n| n.to_str()))
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_default();
    let full_low = rom_path
        .map(|p| p.to_string_lossy().to_ascii_lowercase())
        .unwrap_or_default();

    match slug {
        "3DS" => {
            let is_vb = ext == "vb"
                || ext == "vboy"
                || fname.contains(".vb.")
                || fname.contains(".vboy.")
                || (frame_w == 384 && frame_h == 224);
            if is_vb {
                ("virtual_boy", 1, false)
            } else {
                let sc = if has_dual_spec && !single_screen_mode { 2 } else { 1 };
                let plat = if fname.contains("new3ds") || fname.contains("new 3ds") || fname.contains("n3ds") {
                    "new3ds"
                } else {
                    "3ds"
                };
                (plat, sc, sc > 1)
            }
        }
        "DS" => {
            if ext == "pw" || fname.contains("pokewalker") {
                ("pokewalker", 1, false)
            } else {
                let plat = if ext == "dsi" || ext == "app" || fname.contains("dsi") { "dsi" } else { "ds" };
                let sc = if has_dual_spec && !single_screen_mode { 2 } else { 1 };
                (plat, sc, sc > 1)
            }
        }
        "WII_U" => {
            let sc = if has_dual_spec && !single_screen_mode { 2 } else { 1 };
            let plat = if ext == "wuhb" || fname.contains("homebrew") {
                "wiiu_homebrew"
            } else if fname.contains("eshop") || fname.contains("shop") {
                "wiiu_shop"
            } else {
                "wii_u"
            };
            (plat, sc, sc > 1)
        }
        "NES" => {
            let plat = if ext == "fds" || fname.contains("fds") {
                "fds"
            } else if fname.contains("dendy") {
                "dendy"
            } else if fname.contains("famicom") || fname.contains("(j)") || fname.contains("(japan)") {
                "famicom"
            } else if fname.contains("vs.") || fname.contains("vs_") || fname.contains("vssystem") {
                "vs_system"
            } else if fname.contains("playchoice") || fname.contains("pc10") {
                "playchoice10"
            } else if ext == "unf" || ext == "unif" && fname.contains("nesmaker") {
                "nesmaker"
            } else {
                "nes"
            };
            (plat, 1, false)
        }
        "SNES" => {
            let plat = if ext == "bs" || fname.contains("satellaview") {
                "satellaview"
            } else if ext == "st" || fname.contains("sufami") {
                "sufami_turbo"
            } else if ext == "msu" || fname.contains("msu1") || fname.contains("msu-1") {
                "msu1"
            } else if fname.contains("nss") {
                "nss"
            } else if fname.contains("sfc") || fname.contains("super famicom") || fname.contains("(j)") || fname.contains("(japan)") {
                "sfc"
            } else {
                "snes"
            };
            (plat, 1, false)
        }
        "MEGA" => {
            let plat = if ext == "gg" {
                "game_gear"
            } else if ext == "sms" {
                "master_system"
            } else if ext == "sg" {
                "sg_1000"
            } else if ext == "32x" || fname.contains("32x") {
                "sega_32x"
            } else if fname.contains("pico") {
                "pico"
            } else if matches!(ext.as_str(), "cue" | "chd" | "iso" | "m3u") {
                "sega_cd"
            } else if fname.contains("(u)") || fname.contains("(usa)") || fname.contains("genesis") {
                "genesis"
            } else {
                "mega_drive"
            };
            (plat, 1, false)
        }
        "GBCA" => {
            let plat = if ext == "min" || fname.contains("pokemini") {
                "pokemini"
            } else if ext == "sgb" || fname.contains("sgb") {
                "sgb"
            } else if ext == "gbc" {
                "gbc"
            } else if ext == "gb" {
                "gb_dmg"
            } else {
                "gba"
            };
            (plat, 1, false)
        }
        "GRAFX" => {
            let plat = if ext == "sgx" || fname.contains("supergrafx") {
                "sgfx"
            } else if matches!(ext.as_str(), "cue" | "chd" | "iso" | "m3u") {
                if fname.contains("pcfx") || fname.contains("pc-fx") || full_low.contains("pc-fx") {
                    "pcfx"
                } else {
                    "pc_engine_cd"
                }
            } else if matches!(ext.as_str(), "d88" | "t88") {
                "pc8801"
            } else if matches!(ext.as_str(), "hdi" | "fdi" | "nfd") {
                "pc9801"
            } else if fname.contains("tg16") || fname.contains("turbografx") {
                "tg16"
            } else {
                "pc_engine"
            };
            (plat, 1, false)
        }
        "SATURN" => {
            const STV_SETS: &[&str] = &[
                "diehard", "vfremix", "shienryu", "rsgun", "pblbeach", "groovef",
                "sokyugrt", "cotton2", "cottonbm", "grdforce", "elandore", "astrass",
                "danchih", "ejihon", "ffreveng", "fhboxers", "findlove", "finlarch",
                "hanagumi", "introdon", "kiwames", "maruchan", "mausuke", "microman",
                "myfairld", "othellos", "puyosun", "sandor", "sasissu", "shanhigw",
                "stress", "suikoenb", "thoop2", "twcup98", "vfkids", "winterht", "znpwfv",
            ];
            let is_stv = fname.contains("stv")
                || fname.contains("st-v")
                || full_low.contains("\\stv\\")
                || full_low.contains("/stv/")
                || ((ext == "zip" || ext == "7z") && STV_SETS.iter().any(|s| fname.starts_with(s)));
            let plat = if is_stv {
                "stv"
            } else if fname.contains("hisaturn") || fname.contains("hi-saturn") {
                "hi_saturn"
            } else if fname.contains("vsaturn") || fname.contains("v-saturn") {
                "v_saturn"
            } else {
                "saturn"
            };
            (plat, 1, false)
        }
        "SPECTRUM" => {
            let plat = if ext == "o" || ext == "80" || fname.contains("zx80") {
                "zx80"
            } else if ext == "p" || ext == "81" || fname.contains("zx81") {
                "zx81"
            } else if ext == "ql" || fname.contains("sinclair_ql") || fname.contains("sinclair ql") {
                "sinclair_ql"
            } else if ext == "sad" || ext == "mgt" || fname.contains("sam_coupe") || fname.contains("sam coupe") {
                "sam_coupe"
            } else if ext == "ace" || fname.contains("jupiter") {
                "jupiter_ace"
            } else if ext == "nex" || fname.contains("next") {
                "zx_spectrum_next"
            } else {
                "zx_spectrum"
            };
            (plat, 1, false)
        }
        "WINDOS" => {
            let plat = if ext == "mx1" || ext == "rom" {
                "msx"
            } else if ext == "mx2" {
                "msx2"
            } else if ext == "jrc" || fname.contains("pcjr") {
                "ibm_pcjr"
            } else if fname.contains("win95") || fname.contains("win98") || fname.contains("windows 9") {
                "windows_9x"
            } else if fname.contains("win3") || fname.contains("windows 3") {
                "windows_3x"
            } else {
                "ms_dos"
            };
            (plat, 1, false)
        }
        "N64" => {
            let plat = if ext == "ndd" || fname.contains("64dd") {
                "n64dd"
            } else if ext == "u64" || fname.contains("ique") {
                "ique"
            } else if fname.contains("aleck") {
                "aleck64"
            } else {
                "n64"
            };
            (plat, 1, false)
        }
        "GCW" => {
            let plat = if matches!(ext.as_str(), "wii" | "wbfs" | "wad") || fname.contains("wii") || full_low.contains("\\wii\\") || full_low.contains("/wii/") {
                "wii"
            } else if fname.contains("triforce") {
                "triforce"
            } else if fname.contains("panasonic") {
                "panasonic_q"
            } else {
                "gamecube"
            };
            (plat, 1, false)
        }
        "DREAM" => {
            let plat = if matches!(ext.as_str(), "vmu" | "lcd" | "vms") {
                "vmu"
            } else if fname.contains("naomi2") || full_low.contains("naomi2") {
                "naomi2"
            } else if ext == "lst" || fname.contains("naomi") || full_low.contains("naomi") {
                "naomi"
            } else if fname.contains("atomiswave") || full_low.contains("atomiswave") {
                "atomiswave"
            } else if fname.contains("hikaru") || full_low.contains("hikaru") {
                "hikaru"
            } else {
                "dreamcast"
            };
            (plat, 1, false)
        }
        "NEOGEO" => {
            let plat = if ext == "ngp" {
                "ngp"
            } else if ext == "ngc" {
                "ngpc"
            } else if matches!(ext.as_str(), "cue" | "chd" | "iso" | "m3u") {
                "neogeo_cd"
            } else if fname.contains("mvs") {
                "neogeo_mvs"
            } else {
                "neogeo_aes"
            };
            (plat, 1, false)
        }
        "3DO" => {
            let plat = if fname.contains("m2") { "panasonic_m2" } else { "3do" };
            (plat, 1, false)
        }
        "ATARI" => {
            let plat = if ext == "a52" || fname.contains("5200") {
                "atari_5200"
            } else if ext == "a78" || fname.contains("7800") {
                "atari_7800"
            } else if ext == "xex" || ext == "atr" || fname.contains("xegs") {
                "atari_xegs"
            } else {
                "atari_2600"
            };
            (plat, 1, false)
        }
        "JAGUAR" => {
            let plat = if ext == "lnx" || ext == "lyx" {
                "atari_lynx"
            } else if matches!(ext.as_str(), "cue" | "chd" | "iso" | "m3u") {
                "atari_jaguar_cd"
            } else if fname.contains("cojag") {
                "atari_cojag"
            } else {
                "atari_jaguar"
            };
            (plat, 1, false)
        }
        _ => {
            let sc = if has_dual_spec && !single_screen_mode { 2 } else { 1 };
            ("default", sc, sc > 1)
        }
    }
}

#[derive(Default)]
struct HostRewindRing {
    entries: VecDeque<Vec<u8>>,
    total_bytes: usize,
    scratch_gz: Vec<u8>,
}

impl HostRewindRing {
    fn clear(&mut self) {
        self.entries.clear();
        self.total_bytes = 0;
    }

    fn len(&self) -> u32 {
        self.entries.len() as u32
    }

    fn push(&mut self, raw: &[u8], limit_bytes: usize) {
        if raw.is_empty() || limit_bytes < 64 * 1024 {
            return;
        }
        self.scratch_gz.clear();
        let mut enc = GzEncoder::new(&mut self.scratch_gz, Compression::fast());
        if enc.write_all(raw).is_err() || enc.finish().is_err() {
            return;
        }
        if self.scratch_gz.len() > limit_bytes / 2 {
            return;
        }
        let gz = self.scratch_gz.clone();
        while (!self.entries.is_empty() && self.total_bytes + gz.len() > limit_bytes)
            || self.entries.len() >= 240
        {
            if let Some(old) = self.entries.pop_front() {
                self.total_bytes = self.total_bytes.saturating_sub(old.len());
            }
        }
        self.total_bytes += gz.len();
        self.entries.push_back(gz);
    }

    fn pop(&mut self) -> Option<Vec<u8>> {
        let gz = self.entries.pop_back()?;
        self.total_bytes = self.total_bytes.saturating_sub(gz.len());
        let mut dec = GzDecoder::new(gz.as_slice());
        let mut out = Vec::new();
        dec.read_to_end(&mut out).ok()?;
        Some(out)
    }
}

fn to_cstr(s: &str) -> CString {
    CString::new(s.replace('\0', "")).unwrap_or_default()
}

fn copy_fixed_str(dst: &mut [c_char], val: &str) {
    dst.fill(0);
    let max = dst.len().saturating_sub(1);
    for (i, b) in val.as_bytes().iter().take(max).enumerate() {
        dst[i] = *b as c_char;
    }
}

fn remap_keys_for_prefix(host_mask: u32, prefix: &str) -> u32 {
    let b = (host_mask & input::HKEY_B) != 0;
    let y = (host_mask & input::HKEY_Y) != 0;
    let sel = (host_mask & input::HKEY_SELECT) != 0;
    let st = (host_mask & input::HKEY_START) != 0;
    let u = (host_mask & input::HKEY_UP) != 0;
    let d = (host_mask & input::HKEY_DOWN) != 0;
    let l = (host_mask & input::HKEY_LEFT) != 0;
    let r = (host_mask & input::HKEY_RIGHT) != 0;
    let a = (host_mask & input::HKEY_A) != 0;
    let x = (host_mask & input::HKEY_X) != 0;
    let lb = (host_mask & input::HKEY_L) != 0;
    let rb = (host_mask & input::HKEY_R) != 0;
    let l2 = (host_mask & input::HKEY_L2) != 0;
    let r2 = (host_mask & input::HKEY_R2) != 0;
    let c = (host_mask & input::HKEY_L3) != 0;
    let z = (host_mask & input::HKEY_R3) != 0;
    let home = (host_mask & input::HKEY_HOME) != 0;
    let mode = (host_mask & input::HKEY_MODE) != 0;

    if prefix.contains("snes") || prefix.contains("windos") {
        // Exact RetroPad order (matches ui/viewport.js BTN_BITS 1:1).
        let mut m = 0u32;
        if b { m |= 1 << 0; }
        if y { m |= 1 << 1; }
        if sel { m |= 1 << 2; }
        if st { m |= 1 << 3; }
        if u { m |= 1 << 4; }
        if d { m |= 1 << 5; }
        if l { m |= 1 << 6; }
        if r { m |= 1 << 7; }
        if a { m |= 1 << 8; }
        if x { m |= 1 << 9; }
        if lb { m |= 1 << 10; }
        if rb { m |= 1 << 11; }
        if prefix.contains("windos") {
            if l2 { m |= 1 << 12; }
            if r2 { m |= 1 << 13; }
            if c { m |= 1 << 14; }
            if z { m |= 1 << 15; }
        }
        m
    } else if prefix.contains("mega") {
        // A=0, B=1, SEL/MODE=2, ST=3, R=4, L=5, U=6, D=7, Z(R)=8, X(L)=9, C=10, Y=11
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if sel || mode { m |= 1 << 2; }
        if st { m |= 1 << 3; }
        if r { m |= 1 << 4; }
        if l { m |= 1 << 5; }
        if u { m |= 1 << 6; }
        if d { m |= 1 << 7; }
        if z || rb { m |= 1 << 8; }
        if x || lb { m |= 1 << 9; }
        if c { m |= 1 << 10; }
        if y { m |= 1 << 11; }
        m
    } else if prefix.contains("n64") {
        // A=0, B=1, Z=2, ST=3, R=4, L=5, U=6, D=7, C_R=8, C_L=9, C_U=10, C_D=11, L=12, R=13
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if z || l2 { m |= 1 << 2; }
        if st { m |= 1 << 3; }
        if r { m |= 1 << 4; }
        if l { m |= 1 << 5; }
        if u { m |= 1 << 6; }
        if d { m |= 1 << 7; }
        if c { m |= 1 << 8; }
        if r2 { m |= 1 << 9; }
        if x { m |= 1 << 10; }
        if y { m |= 1 << 11; }
        if lb { m |= 1 << 12; }
        if rb { m |= 1 << 13; }
        m
    } else if prefix.contains("gcw") {
        // A=0, B=1, X=2, Y=3, Z=4, ST=5, U=6, D=7, L=8, R=9, L=10, R=11, L2=12, R2=13, MINUS=14, PLUS=15, HOME=18, L3=28, R3=29
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if x { m |= 1 << 2; }
        if y { m |= 1 << 3; }
        if rb { m |= 1 << 4; }
        if st { m |= (1 << 5) | (1 << 15); }
        if u { m |= 1 << 6; }
        if d { m |= 1 << 7; }
        if l { m |= 1 << 8; }
        if r { m |= 1 << 9; }
        if lb { m |= 1 << 10; }
        if rb { m |= 1 << 11; }
        if l2 { m |= 1 << 12; }
        if r2 { m |= 1 << 13; }
        if sel { m |= 1 << 14; }
        if home { m |= 1 << 18; }
        if c { m |= 1 << 28; }
        if z { m |= 1 << 29; }
        m
    } else if prefix.contains("wii_u") {
        // A=0, B=1, X=2, Y=3, L=4, R=5, ZL=6, ZR=7, PLUS=8, MINUS=9, HOME=10, U=11, D=12, L=13, R=14, L3=15, R3=16
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if x { m |= 1 << 2; }
        if y { m |= 1 << 3; }
        if lb { m |= 1 << 4; }
        if rb { m |= 1 << 5; }
        if l2 { m |= 1 << 6; }
        if r2 { m |= 1 << 7; }
        if st { m |= 1 << 8; }
        if sel { m |= 1 << 9; }
        if home { m |= 1 << 10; }
        if u { m |= 1 << 11; }
        if d { m |= 1 << 12; }
        if l { m |= 1 << 13; }
        if r { m |= 1 << 14; }
        if c { m |= 1 << 15; }
        if z { m |= 1 << 16; }
        m
    } else if prefix.contains("grafx") {
        let mut m = 0u32;
        if u { m |= 1 << 0; }
        if d { m |= 1 << 1; }
        if l { m |= 1 << 2; }
        if r { m |= 1 << 3; }
        if a { m |= 1 << 4; }
        if b { m |= 1 << 5; }
        if x { m |= 1 << 6; }
        if y { m |= 1 << 7; }
        if lb { m |= 1 << 8; }
        if rb { m |= 1 << 9; }
        if st { m |= 1 << 10; }
        if sel { m |= 1 << 11; }
        m
    } else if prefix.contains("saturn") {
        let mut m = 0u32;
        if u { m |= 1 << 0; }
        if d { m |= 1 << 1; }
        if l { m |= 1 << 2; }
        if r { m |= 1 << 3; }
        if a { m |= 1 << 4; }
        if b { m |= 1 << 5; }
        if c { m |= 1 << 6; }
        if x { m |= 1 << 7; }
        if y { m |= 1 << 8; }
        if z { m |= 1 << 9; }
        if lb || l2 { m |= 1 << 10; }
        if rb || r2 { m |= 1 << 11; }
        if st { m |= 1 << 12; }
        if sel { m |= 1 << 13; }
        if mode { m |= 1 << 14; }
        m
    } else if prefix.contains("spectrum") {
        let mut m = 0u32;
        if u { m |= 1 << 0; }
        if d { m |= 1 << 1; }
        if l { m |= 1 << 2; }
        if r { m |= 1 << 3; }
        if a || b { m |= 1 << 4; }
        if x || y { m |= 1 << 5; }
        if st { m |= 1 << 6; }
        m
    } else if prefix.contains("dream") {
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if x { m |= 1 << 2; }
        if y { m |= 1 << 3; }
        if st { m |= 1 << 4; }
        if r { m |= 1 << 5; }
        if l { m |= 1 << 6; }
        if u { m |= 1 << 7; }
        if d { m |= 1 << 8; }
        if lb { m |= 1 << 9; }
        if rb { m |= 1 << 10; }
        if c { m |= 1 << 11; }
        if z { m |= 1 << 12; }
        m
    } else {
        // GBA/NES-style standard cores: nes, gbca, neogeo, 3do, atari, jaguar
        // A/FIRE=0, B/FIRE2=1, SEL=2, ST=3, R=4, L=5, U=6, D=7, R1/RESET=8, L1/PAUSE=9, C=10
        let mut m = 0u32;
        if a { m |= 1 << 0; }
        if b { m |= 1 << 1; }
        if sel { m |= 1 << 2; }
        if st { m |= 1 << 3; }
        if r { m |= 1 << 4; }
        if l { m |= 1 << 5; }
        if u { m |= 1 << 6; }
        if d { m |= 1 << 7; }
        if rb { m |= 1 << 8; }
        if lb { m |= 1 << 9; }
        if c || x { m |= 1 << 10; }
        if prefix.contains("neogeo") && mode { m |= 1 << 13; }
        m
    }
}

fn load_opt<T: Copy>(lib: &Library, prefix: &str, suffix: &str, counter: &mut u32) -> Option<T> {
    let name = format!("{prefix}_{suffix}\0");
    let sym: Result<Symbol<'_, T>, _> = unsafe { lib.get(name.as_bytes()) };
    if let Ok(s) = sym {
        *counter += 1;
        Some(*s)
    } else {
        None
    }
}

fn load_opt_any<T: Copy>(lib: &Library, prefix: &str, suffixes: &[&str], counter: &mut u32) -> Option<T> {
    for s in suffixes {
        if let Some(f) = load_opt::<T>(lib, prefix, s, counter) {
            return Some(f);
        }
    }
    None
}

// ---------- ABI 1: Standard (NES/SNES/MEGA/GBCA/GRAFX/N64/GCW/WII U/DREAM/NEOGEO/3DO/ATARI/JAGUAR) ----------
struct StandardCore {
    _lib: Library,
    ctx: *mut c_void,
    prefix: &'static str,
    destroy: Option<unsafe extern "C" fn(*mut c_void)>,
    global_shutdown: Option<unsafe extern "C" fn()>,
    reset: Option<unsafe extern "C" fn(*mut c_void)>,
    load_rom_file: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int,
    unload_rom: Option<unsafe extern "C" fn(*mut c_void)>,
    set_keys: Option<unsafe extern "C" fn(*mut c_void, u32)>,
    set_player_keys: Option<unsafe extern "C" fn(*mut c_void, c_int, u32)>,
    run_frame: unsafe extern "C" fn(*mut c_void) -> c_int,
    get_video_info: Option<unsafe extern "C" fn(*mut c_void, *mut c_int, *mut c_int, *mut f32) -> c_int>,
    copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int,
    read_audio: Option<unsafe extern "C" fn(*mut c_void, *mut i16, c_int) -> c_int>,
    save_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    load_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    save_sram_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    load_sram_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    rewind_step: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    rewind_available_frames: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    set_rewind_active: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_rewind_config: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_region: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    cheats_clear: Option<unsafe extern "C" fn(*mut c_void)>,
    cheat_add: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char, c_int) -> c_int>,
    set_audio_stereo_panorama: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_audio_latency_ms: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_compiler_config: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_upscale: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_fast_forward: Option<unsafe extern "C" fn(*mut c_void, f32)>,
    set_hardcore_mode: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    compute_ra_hash: Option<unsafe extern "C" fn(*const c_char, c_int, *mut c_char) -> c_int>,
    get_loaded_ra_hash: Option<unsafe extern "C" fn(*mut c_void, *mut c_char) -> c_int>,
    flush_rewind_audio: Option<unsafe extern "C" fn(*mut c_void)>,
    #[allow(dead_code)]
    set_system_dir: Option<unsafe extern "C" fn(*mut c_void, *const c_char)>,
    // Optional hardware hooks
    set_mic: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_zapper: Option<unsafe extern "C" fn(*mut c_void, f32, f32, c_int, c_int)>,
    set_lightgun: Option<unsafe extern "C" fn(*mut c_void, f32, f32, c_int, c_int)>,
    swap_disc_path: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    swap_disc_idx: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    swap_media: Option<unsafe extern "C" fn(*mut c_void, c_int, *const c_char) -> c_int>,
    set_keypad: Option<unsafe extern "C" fn(*mut c_void, c_int, u32)>,
    load_amiibo_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    remove_amiibo: Option<unsafe extern "C" fn(*mut c_void)>,
    get_rumble: Option<unsafe extern "C" fn(*mut c_void) -> f32>,
    get_rumble_state_u32: Option<unsafe extern "C" fn(*mut c_void, c_int) -> u32>,
    get_rumble_strength: Option<unsafe extern "C" fn(*mut c_void, c_int) -> f32>,
    set_player_analog: Option<unsafe extern "C" fn(*mut c_void, c_int, i16, i16)>,
    disc_swap_next: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    set_disc_index: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    get_vmu_lcd: Option<unsafe extern "C" fn(*mut c_void, *mut u32, c_int) -> c_int>,
    vmu_set_buttons: Option<unsafe extern "C" fn(*mut c_void, u32)>,
    fds_flip_side: Option<unsafe extern "C" fn(*mut c_void)>,
    set_mvs_service: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_keyboard_key: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_output_sample_rate: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    get_audio_sample_rate: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    get_disc_count: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    // Optional RA runtime hooks (Step B1)
    ra_reset: Option<unsafe extern "C" fn(*mut c_void)>,
    ra_clear_all: Option<unsafe extern "C" fn(*mut c_void)>,
    ra_activate_achievement: Option<unsafe extern "C" fn(*mut c_void, u32, *const c_char) -> c_int>,
    ra_activate_leaderboard: Option<unsafe extern "C" fn(*mut c_void, u32, *const c_char, *const c_char) -> c_int>,
    ra_activate_rich_presence: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    ra_poll_event: Option<unsafe extern "C" fn(*mut c_void, *mut StormRaEventC) -> c_int>,
    ra_get_rich_presence: Option<unsafe extern "C" fn(*mut c_void, *mut c_char, c_int) -> c_int>,
    // Optional Netplay hooks (Step B2)
    np_start_local: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    np_start_lan_host: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char, u16) -> c_int>,
    np_start_lan_client: Option<unsafe extern "C" fn(*mut c_void, *const c_char, u16) -> c_int>,
    np_start_internet: Option<unsafe extern "C" fn(*mut c_void, c_int, *const c_char, c_int, *const c_char, *const c_void, *mut c_void) -> c_int>,
    np_push_relay: Option<unsafe extern "C" fn(*mut c_void, u32, u16, u8, u8, *const u8, u16) -> c_int>,
    np_poll_outbound: Option<unsafe extern "C" fn(*mut c_void, *mut u32, *mut u16, *mut u8, *mut u8, *mut u8, c_int) -> c_int>,
    np_set_relay_info: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int) -> c_int>,
    np_stop: Option<unsafe extern "C" fn(*mut c_void)>,
}

// ---------- ABI 2: Saturn ----------
struct SaturnCore {
    _lib: Library,
    ctx: *mut c_void,
    destroy: Option<unsafe extern "C" fn(*mut c_void)>,
    reset: Option<unsafe extern "C" fn(*mut c_void)>,
    load_game: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int,
    unload_game: Option<unsafe extern "C" fn(*mut c_void)>,
    set_keys: Option<unsafe extern "C" fn(*mut c_void, c_int, u32)>,
    set_analog: Option<unsafe extern "C" fn(*mut c_void, c_int, i16, i16, u16, u16)>,
    get_audio_sample_rate: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    run_frame: unsafe extern "C" fn(*mut c_void) -> c_int,
    get_video_info: Option<unsafe extern "C" fn(*mut c_void, *mut c_int, *mut c_int, *mut f32, *mut f32) -> c_int>,
    copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int,
    read_audio: Option<unsafe extern "C" fn(*mut c_void, *mut i16, c_int) -> c_int>,
    save_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    load_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    save_backup_ram: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    load_backup_ram: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    disc_swap: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    disc_get_count: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    disc_get_index: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    set_fast_forward: Option<unsafe extern "C" fn(*mut c_void, f32)>,
    rewind_step: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    rewind_available_frames: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    set_rewind_active: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_rewind_config: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_region: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    cheats_clear: Option<unsafe extern "C" fn(*mut c_void)>,
    cheat_add: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char, c_int) -> c_int>,
    set_audio_stereo_panorama: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    get_loaded_ra_hash: Option<unsafe extern "C" fn(*mut c_void, *mut c_char) -> c_int>,
    set_hardcore_mode: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    set_compiler_config: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int, c_int, c_int, c_int, c_int, c_int, c_int) -> c_int>,
    set_compiler_options: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int, c_int) -> c_int>,
    sync_bios_aliases: Option<unsafe extern "C" fn(*const c_char) -> c_int>,
}

// ---------- ABI 3: Spectrum ----------
struct SpectrumCore {
    _lib: Library,
    ctx: *mut c_void,
    destroy: Option<unsafe extern "C" fn(*mut c_void)>,
    reset: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    load_file: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int,
    unload: Option<unsafe extern "C" fn(*mut c_void)>,
    set_joystick: Option<unsafe extern "C" fn(*mut c_void, c_int, u32)>,
    set_key: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    run_frame: unsafe extern "C" fn(*mut c_void) -> c_int,
    get_video_info: Option<unsafe extern "C" fn(*mut c_void, *mut c_int, *mut c_int, *mut f32) -> c_int>,
    copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int,
    read_audio: Option<unsafe extern "C" fn(*mut c_void, *mut i16, c_int) -> c_int>,
    save_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    load_state_file: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int>,
    tape_play: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    tape_stop: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    tape_rewind: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    insert_disk: Option<unsafe extern "C" fn(*mut c_void, c_int, *const c_char) -> c_int>,
    rewind_step: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    rewind_available_frames: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    set_rewind_active: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_rewind_config: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_region: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    cheats_clear: Option<unsafe extern "C" fn(*mut c_void)>,
    cheat_add: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char, c_int) -> c_int>,
    set_audio_stereo_panorama: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    set_upscale: Option<unsafe extern "C" fn(*mut c_void, c_int, c_int)>,
    set_fast_forward: Option<unsafe extern "C" fn(*mut c_void, f32)>,
    set_hardcore_mode: Option<unsafe extern "C" fn(*mut c_void, c_int) -> c_int>,
    get_loaded_ra_hash: Option<unsafe extern "C" fn(*mut c_void, *mut c_char) -> c_int>,
    flush_rewind_audio: Option<unsafe extern "C" fn(*mut c_void)>,
    set_compiler_mode: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
}

// ---------- ABI 4: Windos ----------
#[repr(C)]
#[derive(Default)]
struct StormWindosVideoInfo {
    width: i32,
    height: i32,
    fps: f64,
    aspect_ratio: f32,
}

#[repr(C)]
#[derive(Default)]
struct StormWindosAudioInfo {
    sample_rate: i32,
    channels: i32,
}

struct WindosCore {
    _lib: Library,
    ctx: *mut c_void,
    destroy: Option<unsafe extern "C" fn(*mut c_void)>,
    reset: Option<unsafe extern "C" fn(*mut c_void)>,
    #[allow(dead_code)]
    set_system_dir: Option<unsafe extern "C" fn(*mut c_void, *const c_char)>,
    #[allow(dead_code)]
    set_save_dir: Option<unsafe extern "C" fn(*mut c_void, *const c_char)>,
    load_game: unsafe extern "C" fn(*mut c_void, *const c_char, i32) -> i32,
    unload_game: Option<unsafe extern "C" fn(*mut c_void)>,
    set_gamepad_state: Option<unsafe extern "C" fn(*mut c_void, i32, u32, i16, i16, i16, i16)>,
    send_key_event: Option<unsafe extern "C" fn(*mut c_void, u32, i32, u32, u16)>,
    send_mouse_event: Option<unsafe extern "C" fn(*mut c_void, i32, i32, i32, i32, i32, u32, i32)>,
    run_frame: unsafe extern "C" fn(*mut c_void),
    get_video_info: Option<unsafe extern "C" fn(*mut c_void, *mut StormWindosVideoInfo)>,
    copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, i32, i32, *mut i32, *mut i32) -> i32,
    get_audio_info: Option<unsafe extern "C" fn(*mut c_void, *mut StormWindosAudioInfo)>,
    read_audio: Option<unsafe extern "C" fn(*mut c_void, *mut i16, i32) -> i32>,
    get_state_size: Option<unsafe extern "C" fn(*mut c_void) -> usize>,
    save_state: Option<unsafe extern "C" fn(*mut c_void, *mut c_void, usize) -> i32>,
    load_state: Option<unsafe extern "C" fn(*mut c_void, *const c_void, usize) -> i32>,
    swap_disk: Option<unsafe extern "C" fn(*mut c_void, i32) -> i32>,
    get_disk_count: Option<unsafe extern "C" fn(*mut c_void) -> i32>,
    set_upscale: Option<unsafe extern "C" fn(*mut c_void, i32, i32)>,
    set_compiler_mode: Option<unsafe extern "C" fn(*mut c_void, i32)>,
    set_fast_forward: Option<unsafe extern "C" fn(*mut c_void, f32)>,
    set_core_option: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char)>,
    dbp_cheat_reset: Option<unsafe extern "C" fn()>,
    dbp_cheat_set: Option<unsafe extern "C" fn(u32, bool, *const c_char)>,
    bmsx_cheat_reset: Option<unsafe extern "C" fn()>,
    bmsx_cheat_set: Option<unsafe extern "C" fn(u32, bool, *const c_char)>,
}

// ---------- ABI 5: StormDs ----------
#[repr(C, packed(8))]
struct StormDsConfig {
    console_type: i32,
    direct_boot: i32,
    renderer_backend: i32,
    vulkan_tier_mode: i32,
    compositor_mode: i32,
    upscale_factor: i32,
    jit_enable: i32,
    arm9_overclock: i32,
    audio_interpolation: i32,
    dsp_bass_boost: i32,
    mic_mode: i32,
    bios9_path: [c_char; 512],
    bios7_path: [c_char; 512],
    firmware_path: [c_char; 512],
    dsi_bios9_path: [c_char; 512],
    dsi_bios7_path: [c_char; 512],
    dsi_firmware_path: [c_char; 512],
    dsi_nand_path: [c_char; 512],
    save_dir: [c_char; 512],
}

#[repr(C, packed(8))]
#[derive(Default)]
struct StormDsFrameStats {
    frame_index: u32,
    active_backend: i32,
    active_vulkan_tier: i32,
    active_compositor_mode: i32,
    audio_frames_written: i32,
    power_cnt1: i32,
    vk_top_image_handle: u64,
    vk_bottom_image_handle: u64,
    core_frame_ms: f32,
}

#[repr(C, packed(8))]
struct StormDsCheatEntry {
    name: [c_char; 64],
    enabled: i32,
    code_words: [u32; 64],
    code_word_count: i32,
}

struct StormDsCore {
    _lib: Library,
    handle: *mut c_void,
    destroy: Option<unsafe extern "C" fn(*mut c_void)>,
    reset: Option<unsafe extern "C" fn(*mut c_void)>,
    load_rom: unsafe extern "C" fn(*mut c_void, *const u8, usize, *const c_char, *const c_char) -> i32,
    set_input: Option<unsafe extern "C" fn(*mut c_void, u32, i32, i32, i32, i32)>,
    set_mic_state: Option<unsafe extern "C" fn(*mut c_void, i32, *const i16, i32)>,
    run_frame: unsafe extern "C" fn(*mut c_void, *mut u32, *mut u32, i32, i32, *mut i16, i32, *mut StormDsFrameStats) -> i32,
    save_state: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> i32>,
    load_state: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> i32>,
    rewind_push: Option<unsafe extern "C" fn(*mut c_void) -> i32>,
    rewind_pop: Option<unsafe extern "C" fn(*mut c_void) -> i32>,
    set_cheats: Option<unsafe extern "C" fn(*mut c_void, *const StormDsCheatEntry, i32) -> i32>,
    set_fast_forward: Option<unsafe extern "C" fn(*mut c_void, f32)>,
    set_compiler_block_size: Option<unsafe extern "C" fn(*mut c_void, i32)>,
    rewind_count: u32,
}

// ---------- ABI 6: Libretro3ds ----------
const RETRO_ENVIRONMENT_GET_CAN_DUPE: u32 = 3;
const RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: u32 = 9;
const RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: u32 = 10;
const RETRO_ENVIRONMENT_GET_VARIABLE: u32 = 15;
const RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: u32 = 31;
const RETRO_ENVIRONMENT_GET_INPUT_BITMASKS: u32 = 51;

const RETRO_PIXEL_FORMAT_0RGB1555: i32 = 0;
const RETRO_PIXEL_FORMAT_XRGB8888: i32 = 1;
const RETRO_PIXEL_FORMAT_RGB565: i32 = 2;

const RETRO_DEVICE_JOYPAD: u32 = 1;
const RETRO_DEVICE_POINTER: u32 = 6;
const RETRO_DEVICE_ID_JOYPAD_MASK: u32 = 256;
const RETRO_DEVICE_ID_POINTER_X: u32 = 0;
const RETRO_DEVICE_ID_POINTER_Y: u32 = 1;
const RETRO_DEVICE_ID_POINTER_PRESSED: u32 = 2;

#[repr(C)]
struct RetroGameInfo {
    path: *const c_char,
    data: *const c_void,
    size: usize,
    meta: *const c_char,
}

#[repr(C)]
#[derive(Default)]
struct RetroGameGeometry {
    base_width: u32,
    base_height: u32,
    max_width: u32,
    max_height: u32,
    aspect_ratio: f32,
}

#[repr(C)]
#[derive(Default)]
struct RetroSystemTiming {
    fps: f64,
    sample_rate: f64,
}

#[repr(C)]
#[derive(Default)]
struct RetroSystemAvInfo {
    geometry: RetroGameGeometry,
    timing: RetroSystemTiming,
}

#[repr(C)]
struct RetroVariableC {
    key: *const c_char,
    value: *const c_char,
}

struct LibretroBridge {
    pixel_format: i32,
    frame_rgba: Vec<u32>,
    frame_w: usize,
    frame_h: usize,
    audio_buf: Vec<i16>,
    sample_rate: u32,
    keys_p1: u32,
    ptr_x: i16,
    ptr_y: i16,
    ptr_down: bool,
    mic_active: bool,
    lid_closed: bool,
    amiibo_path: Option<PathBuf>,
    core_vars: BTreeMap<String, CString>,
    var_updated: bool,
    sys_dir: CString,
    save_dir: CString,
}

fn libretro_state() -> &'static Mutex<LibretroBridge> {
    static ST: OnceLock<Mutex<LibretroBridge>> = OnceLock::new();
    ST.get_or_init(|| {
        Mutex::new(LibretroBridge {
            pixel_format: RETRO_PIXEL_FORMAT_RGB565,
            frame_rgba: vec![0u32; 800 * 600],
            frame_w: 400,
            frame_h: 480,
            audio_buf: Vec::with_capacity(8192),
            sample_rate: 32728,
            keys_p1: 0,
            ptr_x: 0,
            ptr_y: 0,
            ptr_down: false,
            mic_active: false,
            lid_closed: false,
            amiibo_path: None,
            core_vars: BTreeMap::new(),
            var_updated: false,
            sys_dir: to_cstr(&storage::bios_dir().to_string_lossy()),
            save_dir: to_cstr(&storage::saves_dir().to_string_lossy()),
        })
    })
}

unsafe extern "C" fn lr_env_cb(cmd: u32, data: *mut c_void) -> bool {
    let base = cmd & !0x10000;
    match base {
        RETRO_ENVIRONMENT_GET_CAN_DUPE => {
            if !data.is_null() {
                *(data as *mut bool) = true;
            }
            true
        }
        RETRO_ENVIRONMENT_GET_INPUT_BITMASKS => true,
        RETRO_ENVIRONMENT_SET_PIXEL_FORMAT => {
            if data.is_null() {
                return false;
            }
            let fmt = *(data as *const i32);
            if matches!(fmt, RETRO_PIXEL_FORMAT_0RGB1555 | RETRO_PIXEL_FORMAT_XRGB8888 | RETRO_PIXEL_FORMAT_RGB565) {
                if let Ok(mut g) = libretro_state().lock() {
                    g.pixel_format = fmt;
                }
                true
            } else {
                false
            }
        }
        RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY => {
            if !data.is_null() {
                if let Ok(g) = libretro_state().lock() {
                    *(data as *mut *const c_char) = g.sys_dir.as_ptr();
                }
            }
            true
        }
        RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY => {
            if !data.is_null() {
                if let Ok(g) = libretro_state().lock() {
                    *(data as *mut *const c_char) = g.save_dir.as_ptr();
                }
            }
            true
        }
        17 => {
            if !data.is_null() {
                if let Ok(mut g) = libretro_state().lock() {
                    *(data as *mut bool) = g.var_updated;
                    g.var_updated = false;
                    return true;
                }
            }
            false
        }
        RETRO_ENVIRONMENT_GET_VARIABLE => {
            if !data.is_null() {
                let var = &mut *(data as *mut RetroVariableC);
                if !var.key.is_null() {
                    let key = CStr::from_ptr(var.key).to_string_lossy();
                    if let Ok(g) = libretro_state().lock() {
                        if let Some(val) = g.core_vars.get(key.as_ref()) {
                            var.value = val.as_ptr();
                            return true;
                        }
                    }
                }
            }
            false
        }
        _ => false,
    }
}

unsafe extern "C" fn lr_video_cb(data: *const c_void, width: u32, height: u32, pitch: usize) {
    if data.is_null() || width == 0 || height == 0 {
        return;
    }
    let w = (width as usize).min(MAX_VIDEO_W);
    let h = (height as usize).min(MAX_VIDEO_H);
    let Ok(mut g) = libretro_state().lock() else {
        return;
    };
    let needed = w * h;
    if g.frame_rgba.len() < needed {
        g.frame_rgba.resize(needed, 0xFF00_0000);
    }
    let src_bytes = data as *const u8;
    let fmt = g.pixel_format;
    for y in 0..h {
        let row = src_bytes.add(y * pitch);
        let dst_off = y * w;
        match fmt {
            RETRO_PIXEL_FORMAT_XRGB8888 => {
                let row32 = row as *const u32;
                for x in 0..w {
                    let p = *row32.add(x);
                    let r = (p >> 16) & 0xFF;
                    let gr = (p >> 8) & 0xFF;
                    let b = p & 0xFF;
                    g.frame_rgba[dst_off + x] = 0xFF00_0000 | (b << 16) | (gr << 8) | r;
                }
            }
            RETRO_PIXEL_FORMAT_RGB565 => {
                let row16 = row as *const u16;
                for x in 0..w {
                    let p = *row16.add(x) as u32;
                    let r = ((p >> 11) & 0x1F) * 255 / 31;
                    let gr = ((p >> 5) & 0x3F) * 255 / 63;
                    let b = (p & 0x1F) * 255 / 31;
                    g.frame_rgba[dst_off + x] = 0xFF00_0000 | (b << 16) | (gr << 8) | r;
                }
            }
            _ => {
                let row16 = row as *const u16;
                for x in 0..w {
                    let p = *row16.add(x) as u32;
                    let r = ((p >> 10) & 0x1F) * 255 / 31;
                    let gr = ((p >> 5) & 0x1F) * 255 / 31;
                    let b = (p & 0x1F) * 255 / 31;
                    g.frame_rgba[dst_off + x] = 0xFF00_0000 | (b << 16) | (gr << 8) | r;
                }
            }
        }
    }
    g.frame_w = w;
    g.frame_h = h;
}

unsafe extern "C" fn lr_audio_sample_cb(left: i16, right: i16) {
    if let Ok(mut g) = libretro_state().lock() {
        if g.audio_buf.len() < 16384 {
            g.audio_buf.push(left);
            g.audio_buf.push(right);
        }
    }
}

unsafe extern "C" fn lr_audio_batch_cb(data: *const i16, frames: usize) -> usize {
    if data.is_null() || frames == 0 {
        return 0;
    }
    if let Ok(mut g) = libretro_state().lock() {
        let slice = std::slice::from_raw_parts(data, frames * 2);
        let avail = 16384usize.saturating_sub(g.audio_buf.len());
        let take = slice.len().min(avail);
        g.audio_buf.extend_from_slice(&slice[..take]);
    }
    frames
}

unsafe extern "C" fn lr_input_poll_cb() {}

unsafe extern "C" fn lr_input_state_cb(port: u32, device: u32, _index: u32, id: u32) -> i16 {
    if port != 0 {
        return 0;
    }
    let Ok(g) = libretro_state().lock() else {
        return 0;
    };
    match device & 0xFF {
        RETRO_DEVICE_JOYPAD => {
            if id == RETRO_DEVICE_ID_JOYPAD_MASK {
                (g.keys_p1 & 0xFFFF) as i16
            } else if id < 16 {
                if (g.keys_p1 & (1u32 << id)) != 0 { 1 } else { 0 }
            } else {
                0
            }
        }
        RETRO_DEVICE_POINTER => match id {
            RETRO_DEVICE_ID_POINTER_X => g.ptr_x,
            RETRO_DEVICE_ID_POINTER_Y => g.ptr_y,
            RETRO_DEVICE_ID_POINTER_PRESSED => if g.ptr_down { 1 } else { 0 },
            _ => 0,
        },
        _ => 0,
    }
}

struct LibretroCore {
    _lib: Library,
    #[allow(dead_code)]
    init: unsafe extern "C" fn(),
    deinit: Option<unsafe extern "C" fn()>,
    load_game: unsafe extern "C" fn(*const RetroGameInfo) -> bool,
    unload_game: Option<unsafe extern "C" fn()>,
    run: unsafe extern "C" fn(),
    reset: Option<unsafe extern "C" fn()>,
    get_av_info: Option<unsafe extern "C" fn(*mut RetroSystemAvInfo)>,
    serialize_size: Option<unsafe extern "C" fn() -> usize>,
    serialize: Option<unsafe extern "C" fn(*mut c_void, usize) -> bool>,
    unserialize: Option<unsafe extern "C" fn(*const c_void, usize) -> bool>,
    cheat_reset: Option<unsafe extern "C" fn()>,
    cheat_set: Option<unsafe extern "C" fn(u32, bool, *const c_char)>,
}

enum LoadedCore {
    Standard(StandardCore),
    Saturn(SaturnCore),
    Spectrum(SpectrumCore),
    Windos(WindosCore),
    StormDs(StormDsCore),
    Libretro3ds(LibretroCore),
}

impl Drop for LoadedCore {
    fn drop(&mut self) {
        unsafe {
            match self {
                LoadedCore::Standard(c) => {
                    if let Some(d) = c.destroy { d(c.ctx); }
                    if let Some(gs) = c.global_shutdown { gs(); }
                }
                LoadedCore::Saturn(c) => {
                    if let Some(d) = c.destroy { d(c.ctx); }
                }
                LoadedCore::Spectrum(c) => {
                    if let Some(d) = c.destroy { d(c.ctx); }
                }
                LoadedCore::Windos(c) => {
                    if let Some(d) = c.destroy { d(c.ctx); }
                }
                LoadedCore::StormDs(c) => {
                    if let Some(d) = c.destroy { d(c.handle); }
                }
                LoadedCore::Libretro3ds(c) => {
                    if let Some(u) = c.unload_game { u(); }
                    if let Some(d) = c.deinit { d(); }
                }
            }
        }
    }
}

struct EmuRunner {
    core: Option<LoadedCore>,
    frame_tx: watch::Sender<VideoPacket>,
    telemetry: Arc<Mutex<TelemetrySnapshot>>,
    input: Arc<InputManager>,
    audio: Arc<AudioEngine>,
    loaded_flag: Arc<AtomicBool>,
    running_flag: Arc<AtomicBool>,
    paused_flag: Arc<AtomicBool>,
    #[allow(dead_code)]
    frame_seq: Arc<AtomicU64>,
    exports_count: Arc<AtomicU32>,
    dll_path_str: Arc<Mutex<String>>,
    last_error: Arc<Mutex<String>>,
    loaded_ra_hash: Arc<Mutex<String>>,
    rewind_enabled: Arc<AtomicBool>,
    #[allow(dead_code)]
    rewind_limit_bytes: Arc<AtomicU64>,
    ra_events_out: Arc<Mutex<Vec<CoreRaEvent>>>,
    ra_rich_presence: Arc<Mutex<String>>,
    netplay_out_q: Arc<Mutex<Vec<(u32, u16, u8, u8, Vec<u8>)>>>,
    last_raw_frame: Arc<Mutex<Option<(u32, u32, Vec<u8>)>>>,
    hardcore_mode: Arc<AtomicBool>,
    hardcore: bool,
    sample_rate: u32,
    max_ds_rewind_frames: u32,
    core_options: BTreeMap<String, String>,
    rom_loaded: bool,
    game_id: String,
    game_title: String,
    current_sram_path: Option<PathBuf>,
    current_rom_path: Option<PathBuf>,
    saves_dir: PathBuf,
    bios_dir: PathBuf,
    auto_save_sram: bool,
    region: String,
    single_screen_mode: bool,
    swap_screens: bool,
    rewinding_hold: bool,
    rewind_frame_counter: u32,
    host_rewind: HostRewindRing,
    video_w: usize,
    video_h: usize,
    target_fps: f32,
    aspect: f32,
    fast_forward: f32,
    last_sram_flush: Instant,
    scratch_rgba: Vec<u32>,
    scratch_top: Vec<u32>,
    scratch_bot: Vec<u32>,
    scratch_audio: Vec<i16>,
    scratch_vmu: Vec<u32>,
    packet_buf: Vec<u8>,
    gz_rewind_buf: Vec<u8>,
    has_vmu_frame: bool,
}

impl EmuRunner {
    fn set_error(&self, msg: String) {
        if let Ok(mut g) = self.last_error.lock() {
            *g = msg;
        }
    }

    fn try_init_core(&mut self) {
        let Some(path) = find_dll_path(spec::SPEC.dll_name) else {
            self.set_error(format!("Core DLL not found: {}", spec::SPEC.dll_name));
            return;
        };
        if let Ok(mut p) = self.dll_path_str.lock() {
            *p = path.to_string_lossy().to_string();
        }
        let lib = match unsafe { Library::new(&path) } {
            Ok(l) => l,
            Err(e) => {
                self.set_error(format!("Failed to load {}: {e}", spec::SPEC.dll_name));
                return;
            }
        };

        let mut exp = 0u32;
        let prefix = spec::SPEC.symbol_prefix;
        let sys_c = to_cstr(&storage::bios_dir().to_string_lossy());
        let save_c = to_cstr(&storage::saves_dir().to_string_lossy());

        let loaded = match spec::SPEC.abi_kind {
            AbiKind::Standard => self.bind_standard(lib, prefix, &sys_c, &mut exp),
            AbiKind::Saturn => self.bind_saturn(lib, prefix, &sys_c, &mut exp),
            AbiKind::Spectrum => self.bind_spectrum(lib, prefix, &mut exp),
            AbiKind::Windos => self.bind_windos(lib, prefix, &sys_c, &save_c, &mut exp),
            AbiKind::StormDs => self.bind_storm_ds(lib, &storage::bios_dir(), &save_c, &mut exp),
            AbiKind::Libretro3ds => self.bind_libretro3ds(lib, &mut exp),
        };

        self.exports_count.store(exp, Ordering::Relaxed);
        match loaded {
            Ok(c) => {
                self.core = Some(c);
                self.loaded_flag.store(true, Ordering::Relaxed);
                self.set_error(String::new());
            }
            Err(e) => {
                self.set_error(e);
            }
        }
    }

    fn bind_standard(&self, lib: Library, pfx: &str, sys_c: &CString, exp: &mut u32) -> Result<LoadedCore, String> {
        let create: unsafe extern "C" fn() -> *mut c_void =
            load_opt(&lib, pfx, "create", exp).ok_or_else(|| format!("Missing {pfx}_create"))?;
        let load_rom_file: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int =
            load_opt(&lib, pfx, "load_rom_file", exp).ok_or_else(|| format!("Missing {pfx}_load_rom_file"))?;
        let run_frame: unsafe extern "C" fn(*mut c_void) -> c_int =
            load_opt(&lib, pfx, "run_frame", exp).ok_or_else(|| format!("Missing {pfx}_run_frame"))?;
        let copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int =
            load_opt(&lib, pfx, "copy_frame", exp).ok_or_else(|| format!("Missing {pfx}_copy_frame"))?;

        let ctx = unsafe { create() };
        if ctx.is_null() {
            return Err(format!("{pfx}_create returned null"));
        }
        let set_system_dir = load_opt::<unsafe extern "C" fn(*mut c_void, *const c_char)>(&lib, pfx, "set_system_dir", exp);
        if let Some(f) = set_system_dir {
            unsafe { f(ctx, sys_c.as_ptr()); }
        }

        Ok(LoadedCore::Standard(StandardCore {
            destroy: load_opt(&lib, pfx, "destroy", exp),
            global_shutdown: load_opt(&lib, pfx, "global_shutdown", exp),
            reset: load_opt(&lib, pfx, "reset", exp),
            load_rom_file,
            unload_rom: load_opt(&lib, pfx, "unload_rom", exp),
            set_keys: load_opt(&lib, pfx, "set_keys", exp),
            set_player_keys: load_opt_any(&lib, pfx, &["set_player_keys", "set_keys_port"], exp),
            run_frame,
            get_video_info: load_opt(&lib, pfx, "get_video_info", exp),
            copy_frame,
            read_audio: load_opt(&lib, pfx, "read_audio", exp),
            save_state_file: load_opt(&lib, pfx, "save_state_file", exp),
            load_state_file: load_opt(&lib, pfx, "load_state_file", exp),
            save_sram_file: load_opt(&lib, pfx, "save_sram_file", exp),
            load_sram_file: load_opt(&lib, pfx, "load_sram_file", exp),
            rewind_step: load_opt(&lib, pfx, "rewind_step", exp),
            rewind_available_frames: load_opt(&lib, pfx, "rewind_available_frames", exp),
            set_rewind_active: load_opt(&lib, pfx, "set_rewind_active", exp),
            set_rewind_config: load_opt(&lib, pfx, "set_rewind_config", exp),
            set_region: load_opt(&lib, pfx, "set_region", exp),
            cheats_clear: load_opt(&lib, pfx, "cheats_clear", exp),
            cheat_add: load_opt(&lib, pfx, "cheat_add", exp),
            set_audio_stereo_panorama: load_opt(&lib, pfx, "set_audio_stereo_panorama", exp),
            set_audio_latency_ms: load_opt(&lib, pfx, "set_audio_latency_ms", exp),
            set_compiler_config: load_opt(&lib, pfx, "set_compiler_config", exp),
            set_upscale: load_opt(&lib, pfx, "set_upscale", exp),
            set_fast_forward: load_opt(&lib, pfx, "set_fast_forward", exp),
            set_hardcore_mode: load_opt(&lib, pfx, "set_hardcore_mode", exp),
            compute_ra_hash: load_opt(&lib, pfx, "compute_ra_hash", exp),
            get_loaded_ra_hash: load_opt(&lib, pfx, "get_loaded_ra_hash", exp),
            flush_rewind_audio: load_opt(&lib, pfx, "flush_rewind_audio", exp),
            set_system_dir,
            set_mic: load_opt(&lib, pfx, "set_mic", exp),
            set_zapper: load_opt(&lib, pfx, "set_zapper", exp),
            set_lightgun: load_opt(&lib, pfx, "set_lightgun", exp),
            swap_disc_path: load_opt_any(&lib, pfx, &["swap_disc", "cd_swap_disc"], exp),
            swap_disc_idx: load_opt(&lib, pfx, "disc_swap", exp),
            swap_media: load_opt(&lib, pfx, "swap_media", exp),
            set_keypad: load_opt(&lib, pfx, "set_keypad", exp),
            load_amiibo_file: load_opt(&lib, pfx, "load_amiibo_file", exp),
            remove_amiibo: load_opt(&lib, pfx, "remove_amiibo", exp),
            get_rumble: load_opt(&lib, pfx, "get_rumble", exp),
            get_rumble_state_u32: load_opt(&lib, pfx, "get_rumble_state", exp),
            get_rumble_strength: load_opt(&lib, pfx, "get_rumble_strength", exp),
            set_player_analog: load_opt(&lib, pfx, "set_player_analog", exp),
            disc_swap_next: load_opt(&lib, pfx, "disc_swap_next", exp),
            set_disc_index: load_opt(&lib, pfx, "set_disc_index", exp),
            get_vmu_lcd: load_opt(&lib, pfx, "get_vmu_lcd", exp),
            vmu_set_buttons: load_opt(&lib, pfx, "vmu_set_buttons", exp),
            fds_flip_side: load_opt(&lib, pfx, "fds_flip_side", exp),
            set_mvs_service: load_opt(&lib, pfx, "set_mvs_service", exp),
            set_keyboard_key: load_opt_any(&lib, pfx, &["set_keyboard_key", "send_key"], exp),
            set_output_sample_rate: load_opt_any(&lib, pfx, &["set_output_sample_rate", "set_audio_sample_rate"], exp),
            get_audio_sample_rate: load_opt(&lib, pfx, "get_audio_sample_rate", exp),
            get_disc_count: load_opt(&lib, pfx, "get_disc_count", exp),
            ra_reset: load_opt(&lib, pfx, "ra_reset", exp),
            ra_clear_all: load_opt(&lib, pfx, "ra_clear_all", exp),
            ra_activate_achievement: load_opt(&lib, pfx, "ra_activate_achievement", exp),
            ra_activate_leaderboard: load_opt(&lib, pfx, "ra_activate_leaderboard", exp),
            ra_activate_rich_presence: load_opt(&lib, pfx, "ra_activate_rich_presence", exp),
            ra_poll_event: load_opt(&lib, pfx, "ra_poll_event", exp),
            ra_get_rich_presence: load_opt(&lib, pfx, "ra_get_rich_presence", exp),
            np_start_local: load_opt(&lib, pfx, "netplay_start_local", exp),
            np_start_lan_host: load_opt(&lib, pfx, "netplay_start_lan_host", exp),
            np_start_lan_client: load_opt(&lib, pfx, "netplay_start_lan_client", exp),
            np_start_internet: load_opt(&lib, pfx, "netplay_start_internet", exp),
            np_push_relay: load_opt(&lib, pfx, "netplay_push_relay_packet", exp),
            np_poll_outbound: load_opt(&lib, pfx, "netplay_poll_outbound_relay", exp),
            np_set_relay_info: load_opt(&lib, pfx, "netplay_set_relay_info", exp),
            np_stop: load_opt(&lib, pfx, "netplay_stop", exp),
            ctx,
            prefix: spec::SPEC.symbol_prefix,
            _lib: lib,
        }))
    }

    fn bind_saturn(&self, lib: Library, pfx: &str, sys_c: &CString, exp: &mut u32) -> Result<LoadedCore, String> {
        let create: unsafe extern "C" fn() -> *mut c_void =
            load_opt(&lib, pfx, "create", exp).ok_or_else(|| format!("Missing {pfx}_create"))?;
        let load_game: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int =
            load_opt(&lib, pfx, "load_game", exp).ok_or_else(|| format!("Missing {pfx}_load_game"))?;
        let run_frame: unsafe extern "C" fn(*mut c_void) -> c_int =
            load_opt(&lib, pfx, "run_frame", exp).ok_or_else(|| format!("Missing {pfx}_run_frame"))?;
        let copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int =
            load_opt(&lib, pfx, "copy_frame", exp).ok_or_else(|| format!("Missing {pfx}_copy_frame"))?;

        let ctx = unsafe { create() };
        if ctx.is_null() {
            return Err(format!("{pfx}_create returned null"));
        }
        Ok(LoadedCore::Saturn(SaturnCore {
            destroy: load_opt(&lib, pfx, "destroy", exp),
            reset: load_opt(&lib, pfx, "reset", exp),
            load_game,
            unload_game: load_opt(&lib, pfx, "unload_game", exp),
            set_keys: load_opt(&lib, pfx, "set_keys", exp),
            set_analog: load_opt(&lib, pfx, "set_analog", exp),
            run_frame,
            get_video_info: load_opt(&lib, pfx, "get_video_info", exp),
            copy_frame,
            read_audio: load_opt(&lib, pfx, "read_audio", exp),
            save_state_file: load_opt(&lib, pfx, "save_state_file", exp),
            load_state_file: load_opt(&lib, pfx, "load_state_file", exp),
            save_backup_ram: load_opt(&lib, pfx, "save_backup_ram", exp),
            load_backup_ram: load_opt(&lib, pfx, "load_backup_ram", exp),
            disc_swap: load_opt(&lib, pfx, "disc_swap", exp),
            disc_get_count: load_opt(&lib, pfx, "disc_get_count", exp),
            disc_get_index: load_opt(&lib, pfx, "disc_get_index", exp),
            set_fast_forward: load_opt(&lib, pfx, "set_fast_forward", exp),
            rewind_step: load_opt(&lib, pfx, "rewind_step", exp),
            rewind_available_frames: load_opt(&lib, pfx, "rewind_available_frames", exp),
            set_rewind_active: load_opt(&lib, pfx, "set_rewind_active", exp),
            set_rewind_config: load_opt(&lib, pfx, "set_rewind_config", exp),
            set_region: load_opt(&lib, pfx, "set_region", exp),
            cheats_clear: load_opt(&lib, pfx, "cheats_clear", exp),
            cheat_add: load_opt(&lib, pfx, "cheat_add", exp),
            set_audio_stereo_panorama: load_opt(&lib, pfx, "set_audio_stereo_panorama", exp),
            get_loaded_ra_hash: load_opt(&lib, pfx, "get_loaded_ra_hash", exp),
            set_hardcore_mode: load_opt(&lib, pfx, "set_hardcore_mode", exp),
            set_compiler_config: load_opt(&lib, pfx, "set_compiler_config", exp),
            set_compiler_options: load_opt(&lib, pfx, "set_compiler_options", exp),
            sync_bios_aliases: {
                let f = load_opt::<unsafe extern "C" fn(*const c_char) -> c_int>(&lib, pfx, "sync_bios_aliases", exp);
                if let Some(sf) = f { unsafe { let _ = sf(sys_c.as_ptr()); } }
                f
            },
            ctx,
            get_audio_sample_rate: load_opt(&lib, "storm_saturn", "get_audio_sample_rate", exp),
            _lib: lib,
        }))
    }

    fn bind_spectrum(&self, lib: Library, pfx: &str, exp: &mut u32) -> Result<LoadedCore, String> {
        let create: unsafe extern "C" fn() -> *mut c_void =
            load_opt(&lib, pfx, "create", exp).ok_or_else(|| format!("Missing {pfx}_create"))?;
        let load_file: unsafe extern "C" fn(*mut c_void, *const c_char) -> c_int =
            load_opt(&lib, pfx, "load_file", exp).ok_or_else(|| format!("Missing {pfx}_load_file"))?;
        let run_frame: unsafe extern "C" fn(*mut c_void) -> c_int =
            load_opt(&lib, pfx, "run_frame", exp).ok_or_else(|| format!("Missing {pfx}_run_frame"))?;
        let copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, c_int, c_int) -> c_int =
            load_opt(&lib, pfx, "copy_frame", exp).ok_or_else(|| format!("Missing {pfx}_copy_frame"))?;

        let ctx = unsafe { create() };
        if ctx.is_null() {
            return Err(format!("{pfx}_create returned null"));
        }
        Ok(LoadedCore::Spectrum(SpectrumCore {
            destroy: load_opt(&lib, pfx, "destroy", exp),
            reset: load_opt(&lib, pfx, "reset", exp),
            load_file,
            unload: load_opt(&lib, pfx, "unload", exp),
            set_joystick: load_opt(&lib, pfx, "set_joystick", exp),
            set_key: load_opt(&lib, pfx, "set_key", exp),
            run_frame,
            get_video_info: load_opt(&lib, pfx, "get_video_info", exp),
            copy_frame,
            read_audio: load_opt(&lib, pfx, "read_audio", exp),
            save_state_file: load_opt(&lib, pfx, "save_state_file", exp),
            load_state_file: load_opt(&lib, pfx, "load_state_file", exp),
            tape_play: load_opt(&lib, pfx, "tape_play", exp),
            tape_stop: load_opt(&lib, pfx, "tape_stop", exp),
            tape_rewind: load_opt(&lib, pfx, "tape_rewind", exp),
            insert_disk: load_opt(&lib, pfx, "insert_disk", exp),
            rewind_step: load_opt(&lib, pfx, "rewind_step", exp),
            rewind_available_frames: load_opt(&lib, pfx, "rewind_available_frames", exp),
            set_rewind_active: load_opt(&lib, pfx, "set_rewind_active", exp),
            set_rewind_config: load_opt(&lib, pfx, "set_rewind_config", exp),
            set_region: load_opt(&lib, pfx, "set_region", exp),
            cheats_clear: load_opt(&lib, pfx, "cheats_clear", exp),
            cheat_add: load_opt(&lib, pfx, "cheat_add", exp),
            set_audio_stereo_panorama: load_opt(&lib, pfx, "set_audio_stereo_panorama", exp),
            set_upscale: load_opt(&lib, pfx, "set_upscale", exp),
            set_fast_forward: load_opt(&lib, pfx, "set_fast_forward", exp),
            set_hardcore_mode: load_opt(&lib, pfx, "set_hardcore_mode", exp),
            get_loaded_ra_hash: load_opt(&lib, pfx, "get_loaded_ra_hash", exp),
            flush_rewind_audio: load_opt(&lib, pfx, "flush_rewind_audio", exp),
            set_compiler_mode: load_opt(&lib, pfx, "set_compiler_mode", exp),
            ctx,
            _lib: lib,
        }))
    }

    fn bind_windos(&self, lib: Library, pfx: &str, sys_c: &CString, save_c: &CString, exp: &mut u32) -> Result<LoadedCore, String> {
        let create: unsafe extern "C" fn() -> *mut c_void =
            load_opt(&lib, pfx, "create", exp).ok_or_else(|| format!("Missing {pfx}_create"))?;
        let load_game: unsafe extern "C" fn(*mut c_void, *const c_char, i32) -> i32 =
            load_opt(&lib, pfx, "load_game", exp).ok_or_else(|| format!("Missing {pfx}_load_game"))?;
        let run_frame: unsafe extern "C" fn(*mut c_void) =
            load_opt(&lib, pfx, "run_frame", exp).ok_or_else(|| format!("Missing {pfx}_run_frame"))?;
        let copy_frame: unsafe extern "C" fn(*mut c_void, *mut u32, i32, i32, *mut i32, *mut i32) -> i32 =
            load_opt(&lib, pfx, "copy_frame", exp).ok_or_else(|| format!("Missing {pfx}_copy_frame"))?;

        let ctx = unsafe { create() };
        if ctx.is_null() {
            return Err(format!("{pfx}_create returned null"));
        }
        let set_system_dir = load_opt::<unsafe extern "C" fn(*mut c_void, *const c_char)>(&lib, pfx, "set_system_dir", exp);
        let set_save_dir = load_opt::<unsafe extern "C" fn(*mut c_void, *const c_char)>(&lib, pfx, "set_save_dir", exp);
        unsafe {
            if let Some(f) = set_system_dir { f(ctx, sys_c.as_ptr()); }
            if let Some(f) = set_save_dir { f(ctx, save_c.as_ptr()); }
        }
        Ok(LoadedCore::Windos(WindosCore {
            destroy: load_opt(&lib, pfx, "destroy", exp),
            reset: load_opt(&lib, pfx, "reset", exp),
            set_system_dir,
            set_save_dir,
            load_game,
            unload_game: load_opt(&lib, pfx, "unload_game", exp),
            set_gamepad_state: load_opt(&lib, pfx, "set_gamepad_state", exp),
            send_key_event: load_opt(&lib, pfx, "send_key_event", exp),
            send_mouse_event: load_opt(&lib, pfx, "send_mouse_event", exp),
            run_frame,
            get_video_info: load_opt(&lib, pfx, "get_video_info", exp),
            copy_frame,
            get_audio_info: load_opt(&lib, pfx, "get_audio_info", exp),
            read_audio: load_opt(&lib, pfx, "read_audio", exp),
            get_state_size: load_opt(&lib, pfx, "get_state_size", exp),
            save_state: load_opt(&lib, pfx, "save_state", exp),
            load_state: load_opt(&lib, pfx, "load_state", exp),
            swap_disk: load_opt(&lib, pfx, "swap_disk", exp),
            get_disk_count: load_opt(&lib, pfx, "get_disk_count", exp),
            set_upscale: load_opt(&lib, pfx, "set_upscale", exp),
            set_compiler_mode: load_opt(&lib, pfx, "set_compiler_mode", exp),
            set_fast_forward: load_opt(&lib, pfx, "set_fast_forward", exp),
            set_core_option: load_opt(&lib, pfx, "set_core_option", exp),
            dbp_cheat_reset: unsafe { lib.get(b"dbp_retro_cheat_reset\0").ok().map(|s| { *exp += 1; *s }) },
            dbp_cheat_set: unsafe { lib.get(b"dbp_retro_cheat_set\0").ok().map(|s| { *exp += 1; *s }) },
            bmsx_cheat_reset: unsafe { lib.get(b"bmsx_retro_cheat_reset\0").ok().map(|s| { *exp += 1; *s }) },
            bmsx_cheat_set: unsafe { lib.get(b"bmsx_retro_cheat_set\0").ok().map(|s| { *exp += 1; *s }) },
            ctx,
            _lib: lib,
        }))
    }

    fn bind_storm_ds(&self, lib: Library, bios_root: &Path, save_c: &CString, exp: &mut u32) -> Result<LoadedCore, String> {
        let create: unsafe extern "C" fn(*const StormDsConfig) -> *mut c_void =
            load_opt(&lib, "storm_ds", "create", exp).ok_or_else(|| "Missing storm_ds_create".to_string())?;
        let load_rom: unsafe extern "C" fn(*mut c_void, *const u8, usize, *const c_char, *const c_char) -> i32 =
            load_opt(&lib, "storm_ds", "load_rom", exp).ok_or_else(|| "Missing storm_ds_load_rom".to_string())?;
        let run_frame: unsafe extern "C" fn(*mut c_void, *mut u32, *mut u32, i32, i32, *mut i16, i32, *mut StormDsFrameStats) -> i32 =
            load_opt(&lib, "storm_ds", "run_frame", exp).ok_or_else(|| "Missing storm_ds_run_frame".to_string())?;

        let mut cfg = StormDsConfig {
            console_type: 0,
            direct_boot: 1,
            renderer_backend: 3, // Software RGBA/BGRA readback path for zero-copy web viewport
            vulkan_tier_mode: 0,
            compositor_mode: 0,
            upscale_factor: 1,
            jit_enable: 1,
            arm9_overclock: 0,
            audio_interpolation: 1,
            dsp_bass_boost: 0,
            mic_mode: 0,
            bios9_path: [0; 512],
            bios7_path: [0; 512],
            firmware_path: [0; 512],
            dsi_bios9_path: [0; 512],
            dsi_bios7_path: [0; 512],
            dsi_firmware_path: [0; 512],
            dsi_nand_path: [0; 512],
            save_dir: [0; 512],
        };
        let resolve_bios = |cands: &[&str]| -> String {
            for rel in cands {
                let p = bios_root.join(rel);
                if p.exists() && p.is_file() {
                    return p.to_string_lossy().to_string();
                }
            }
            bios_root.join(cands[0]).to_string_lossy().to_string()
        };
        copy_fixed_str(&mut cfg.bios9_path, &resolve_bios(&["bios9.bin", "ds/bios9.bin"]));
        copy_fixed_str(&mut cfg.bios7_path, &resolve_bios(&["bios7.bin", "ds/bios7.bin"]));
        copy_fixed_str(&mut cfg.firmware_path, &resolve_bios(&["firmware.bin", "ds/firmware.bin"]));
        copy_fixed_str(&mut cfg.dsi_bios9_path, &resolve_bios(&["dsi_bios9.bin", "dsi/bios9.bin", "bios9i.bin"]));
        copy_fixed_str(&mut cfg.dsi_bios7_path, &resolve_bios(&["dsi_bios7.bin", "dsi/bios7.bin", "bios7i.bin"]));
        copy_fixed_str(&mut cfg.dsi_firmware_path, &resolve_bios(&["dsi_firmware.bin", "dsi/firmware.bin"]));
        copy_fixed_str(&mut cfg.dsi_nand_path, &resolve_bios(&["dsi_nand.bin", "dsi/nand.bin", "nand.bin"]));
        if let Ok(sd) = save_c.to_str() {
            copy_fixed_str(&mut cfg.save_dir, sd);
        }
        let handle = unsafe { create(&cfg) };
        if handle.is_null() {
            return Err("storm_ds_create returned null".to_string());
        }
        Ok(LoadedCore::StormDs(StormDsCore {
            destroy: load_opt(&lib, "storm_ds", "destroy", exp),
            reset: load_opt(&lib, "storm_ds", "reset", exp),
            load_rom,
            set_input: load_opt(&lib, "storm_ds", "set_input", exp),
            set_mic_state: load_opt(&lib, "storm_ds", "set_mic_state", exp),
            run_frame,
            save_state: load_opt(&lib, "storm_ds", "save_state", exp),
            load_state: load_opt(&lib, "storm_ds", "load_state", exp),
            rewind_push: load_opt(&lib, "storm_ds", "rewind_push", exp),
            rewind_pop: load_opt(&lib, "storm_ds", "rewind_pop", exp),
            set_cheats: load_opt(&lib, "storm_ds", "set_cheats", exp),
            set_fast_forward: load_opt(&lib, "storm_ds", "set_fast_forward", exp),
            set_compiler_block_size: load_opt(&lib, "storm_ds", "set_compiler_block_size", exp),
            handle,
            rewind_count: 0,
            _lib: lib,
        }))
    }

    fn bind_libretro3ds(&self, lib: Library, exp: &mut u32) -> Result<LoadedCore, String> {
        unsafe {
            let set_env: Symbol<unsafe extern "C" fn(unsafe extern "C" fn(u32, *mut c_void) -> bool)> =
                lib.get(b"retro_set_environment\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let set_vid: Symbol<unsafe extern "C" fn(unsafe extern "C" fn(*const c_void, u32, u32, usize))> =
                lib.get(b"retro_set_video_refresh\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let set_aud: Symbol<unsafe extern "C" fn(unsafe extern "C" fn(i16, i16))> =
                lib.get(b"retro_set_audio_sample\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let set_aud_b: Symbol<unsafe extern "C" fn(unsafe extern "C" fn(*const i16, usize) -> usize)> =
                lib.get(b"retro_set_audio_sample_batch\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let set_ipoll: Symbol<unsafe extern "C" fn(unsafe extern "C" fn())> =
                lib.get(b"retro_set_input_poll\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let set_istate: Symbol<unsafe extern "C" fn(unsafe extern "C" fn(u32, u32, u32, u32) -> i16)> =
                lib.get(b"retro_set_input_state\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let init: unsafe extern "C" fn() = *lib.get(b"retro_init\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let load_game: unsafe extern "C" fn(*const RetroGameInfo) -> bool =
                *lib.get(b"retro_load_game\0").map_err(|e| e.to_string())?;
            *exp += 1;
            let run: unsafe extern "C" fn() = *lib.get(b"retro_run\0").map_err(|e| e.to_string())?;
            *exp += 1;

            set_env(lr_env_cb);
            set_vid(lr_video_cb);
            set_aud(lr_audio_sample_cb);
            set_aud_b(lr_audio_batch_cb);
            set_ipoll(lr_input_poll_cb);
            set_istate(lr_input_state_cb);
            init();

            let deinit = lib.get(b"retro_deinit\0").ok().map(|s| { *exp += 1; *s });
            let unload_game = lib.get(b"retro_unload_game\0").ok().map(|s| { *exp += 1; *s });
            let reset = lib.get(b"retro_reset\0").ok().map(|s| { *exp += 1; *s });
            let get_av_info = lib.get(b"retro_get_system_av_info\0").ok().map(|s| { *exp += 1; *s });
            let serialize_size = lib.get(b"retro_serialize_size\0").ok().map(|s| { *exp += 1; *s });
            let serialize = lib.get(b"retro_serialize\0").ok().map(|s| { *exp += 1; *s });
            let unserialize = lib.get(b"retro_unserialize\0").ok().map(|s| { *exp += 1; *s });
            let cheat_reset = lib.get(b"retro_cheat_reset\0").ok().map(|s| { *exp += 1; *s });
            let cheat_set = lib.get(b"retro_cheat_set\0").ok().map(|s| { *exp += 1; *s });

            Ok(LoadedCore::Libretro3ds(LibretroCore {
                _lib: lib,
                init,
                deinit,
                load_game,
                unload_game,
                run,
                reset,
                get_av_info,
                serialize_size,
                serialize,
                unserialize,
                cheat_reset,
                cheat_set,
            }))
        }
    }

    fn run_loop(&mut self, cmd_rx: std::sync::mpsc::Receiver<EmuCmd>) {
        let timer = create_high_res_timer();
        let mut last_fps_tick = Instant::now();
        let mut fps_frames = 0u32;

        loop {
            // Drain all pending control commands first.
            while let Ok(cmd) = cmd_rx.try_recv() {
                if matches!(cmd, EmuCmd::Shutdown) {
                    if self.auto_save_sram {
                        self.flush_sram();
                    }
                    self.unload_rom();
                    close_timer(timer);
                    return;
                }
                self.handle_cmd(cmd);
            }

            if self.rom_loaded && self.rewinding_hold {
                if self.hardcore {
                    self.rewinding_hold = false;
                } else if self.rewind_enabled.load(Ordering::Relaxed) {
                    self.rewind_step_inner();
                    self.publish_frame();
                    self.update_telemetry(0.0, 16.0);
                }
                thread::sleep(Duration::from_millis(24));
                continue;
            }

            if !self.rom_loaded || self.paused_flag.load(Ordering::Relaxed) {
                if let Ok(cmd) = cmd_rx.recv_timeout(Duration::from_millis(16)) {
                    if matches!(cmd, EmuCmd::Shutdown) {
                        if self.auto_save_sram {
                            self.flush_sram();
                        }
                        self.unload_rom();
                        close_timer(timer);
                        return;
                    }
                    self.handle_cmd(cmd);
                }
                continue;
            }

            let t0 = Instant::now();
            let (steps, target_ns, is_unthrottled) = compute_speed_pacing(self.fast_forward, self.target_fps);
            let run_res = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                if is_unthrottled {
                    let mut ran = 0u32;
                    while ran == 0 || (ran < 32 && t0.elapsed() < Duration::from_millis(16)) {
                        self.step_one_frame();
                        ran += 1;
                    }
                } else {
                    for _ in 0..steps {
                        self.step_one_frame();
                    }
                }
            }));
            if run_res.is_err() {
                self.set_error("Core panicked during frame execution".to_string());
                self.paused_flag.store(true, Ordering::Relaxed);
                continue;
            }

            self.publish_frame();
            fps_frames += 1;
            let last_frame_ms = t0.elapsed().as_secs_f32() * 1000.0;

            if self.auto_save_sram && self.last_sram_flush.elapsed() >= Duration::from_secs(10) {
                self.flush_sram();
                self.last_sram_flush = Instant::now();
            }

            if last_fps_tick.elapsed() >= Duration::from_millis(250) {
                let dt = last_fps_tick.elapsed().as_secs_f32().max(0.001);
                let measured_fps = fps_frames as f32 / dt;
                fps_frames = 0;
                last_fps_tick = Instant::now();
                self.update_telemetry(measured_fps, last_frame_ms);
            }

            if !is_unthrottled && target_ns > 0 {
                let elapsed_ns = t0.elapsed().as_nanos() as i64;
                let remain_ns = target_ns.saturating_sub(elapsed_ns);
                if remain_ns > 500_000 {
                    wait_timer_ns(timer, remain_ns);
                }
            }
        }
    }

    fn handle_cmd(&mut self, cmd: EmuCmd) {
        match cmd {
            EmuCmd::LoadRom { path, game_id, title } => {
                if self.auto_save_sram {
                    self.flush_sram();
                }
                self.unload_rom();
                if self.core.is_none() {
                    self.try_init_core();
                }
                let sram_path = self.saves_dir.join(format!("{}.srm", storage::sanitize_id(&game_id)));
                let ok = self.load_rom_inner(&path, &sram_path);
                if ok {
                    self.rom_loaded = true;
                    self.game_id = game_id;
                    self.game_title = title;
                    let (plat, sc, _) = resolve_platform_and_screens(
                        spec::SLUG,
                        spec::SPEC.has_dual_screen,
                        Some(&path),
                        self.video_w,
                        self.video_h,
                        self.single_screen_mode,
                    );
                    if plat == "virtual_boy" {
                        self.aspect = 384.0 / 224.0;
                    } else if sc == 2 {
                        self.aspect = parse_aspect(spec::SPEC.default_aspect);
                    }
                    self.current_rom_path = Some(path);
                    self.current_sram_path = Some(sram_path);
                    self.host_rewind.clear();
                    self.rewind_frame_counter = 0;
                    self.rewinding_hold = false;
                    self.running_flag.store(true, Ordering::Relaxed);
                    self.paused_flag.store(false, Ordering::Relaxed);
                    self.last_sram_flush = Instant::now();
                    self.update_telemetry(self.target_fps, 0.0);
                }
            }
            EmuCmd::Unload => {
                if self.auto_save_sram {
                    self.flush_sram();
                }
                self.unload_rom();
                self.update_telemetry(0.0, 0.0);
            }
            EmuCmd::Reset { hard } => self.reset_core(hard),
            EmuCmd::SetPaused(p) => {
                self.paused_flag.store(p, Ordering::Relaxed);
                if p && self.auto_save_sram {
                    self.flush_sram();
                }
                self.update_telemetry(if p { 0.0 } else { self.target_fps }, 0.0);
            }
            EmuCmd::FrameAdvance => {
                if self.rom_loaded && !self.hardcore {
                    self.paused_flag.store(true, Ordering::Relaxed);
                    self.step_one_frame();
                    self.publish_frame();
                    self.update_telemetry(0.0, 16.6);
                }
            }
            EmuCmd::SaveState(p) => self.save_state_inner(&p),
            EmuCmd::SaveStateWithThumb { state_path, thumb_path, label, playtime_secs } => {
                self.save_state_inner(&state_path);
                crate::saves_mgr::write_state_meta(&state_path, &label, playtime_secs);
                if self.video_w > 0 && self.video_h > 0 {
                    let px_n = self.video_w * self.video_h;
                    if px_n <= self.scratch_rgba.len() {
                        let bytes = unsafe {
                            std::slice::from_raw_parts(self.scratch_rgba.as_ptr() as *const u8, px_n * 4)
                        };
                        if let Some(img) = image::RgbaImage::from_raw(self.video_w as u32, self.video_h as u32, bytes.to_vec()) {
                            let _ = img.save(&thumb_path);
                        }
                    }
                }
            }
            EmuCmd::LoadState(p) => {
                if !self.hardcore {
                    self.load_state_inner(&p);
                }
            }
            EmuCmd::RewindStep => {
                if !self.hardcore && self.rewind_enabled.load(Ordering::Relaxed) {
                    self.rewind_step_inner();
                    self.publish_frame();
                    self.update_telemetry(0.0, 16.0);
                }
            }
            EmuCmd::SetRewindHold(active) => {
                self.rewinding_hold = active && !self.hardcore;
                if !self.rewinding_hold {
                    self.audio.flush_rewind_audio();
                }
            }
            EmuCmd::SetRewindConfig { enabled, buffer_mb } => {
                self.max_ds_rewind_frames = (buffer_mb * 4).clamp(16, 240);
                if !enabled {
                    self.host_rewind.clear();
                }
                if let Some(ref mut c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => {
                                if let Some(f) = sc.set_rewind_config { f(sc.ctx, if enabled { 1 } else { 0 }, buffer_mb as c_int); }
                            }
                            LoadedCore::Saturn(sc) => {
                                if let Some(f) = sc.set_rewind_config { f(sc.ctx, if enabled { 1 } else { 0 }, buffer_mb as c_int); }
                            }
                            LoadedCore::Spectrum(sc) => {
                                if let Some(f) = sc.set_rewind_config { f(sc.ctx, if enabled { 1 } else { 0 }, buffer_mb as c_int); }
                            }
                            LoadedCore::StormDs(sc) => {
                                if !enabled {
                                    sc.rewind_count = 0;
                                    if let Some(pop_fn) = sc.rewind_pop {
                                        while pop_fn(sc.handle) != 0 {}
                                    }
                                }
                            }
                            LoadedCore::Windos(_) | LoadedCore::Libretro3ds(_) => {}
                        }
                    }
                }
            }
            EmuCmd::SetCheats(list) => self.apply_cheats(&list),
            EmuCmd::SetCoreOptions(opts) => {
                self.core_options = opts;
                if let Some(LoadedCore::Windos(ref sc)) = self.core {
                    if let Some(f) = sc.set_core_option {
                        for (k, v) in &self.core_options {
                            let kc = to_cstr(k);
                            let vc = to_cstr(v);
                            unsafe { f(sc.ctx, kc.as_ptr(), vc.as_ptr()); }
                        }
                    }
                }
                if let Ok(mut g) = libretro_state().lock() {
                    g.core_vars.clear();
                    for (k, v) in &self.core_options {
                        g.core_vars.insert(k.clone(), to_cstr(v));
                    }
                    g.var_updated = true;
                }
            }
            EmuCmd::SetCompilerMode(m) => self.set_compiler_inner(m),
            EmuCmd::SetUpscale(f) => self.set_upscale_inner(f),
            EmuCmd::SetFastForward(ff) => {
                let mut norm = normalize_speed_mult(ff);
                if self.hardcore && norm > 0.0 && norm < 0.99 {
                    norm = 1.0;
                }
                self.fast_forward = norm;
                self.audio.set_speed(self.fast_forward);
                let core_ff = if self.fast_forward == 0.0 { 16.0 } else { self.fast_forward };
                if let Some(ref c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => { if let Some(f) = sc.set_fast_forward { f(sc.ctx, core_ff); } }
                            LoadedCore::Saturn(sc) => { if let Some(f) = sc.set_fast_forward { f(sc.ctx, core_ff); } }
                            LoadedCore::Spectrum(sc) => { if let Some(f) = sc.set_fast_forward { f(sc.ctx, core_ff); } }
                            LoadedCore::Windos(sc) => { if let Some(f) = sc.set_fast_forward { f(sc.ctx, core_ff); } }
                            LoadedCore::StormDs(sc) => { if let Some(f) = sc.set_fast_forward { f(sc.handle, core_ff); } }
                            LoadedCore::Libretro3ds(_) => {}
                        }
                    }
                }
                self.update_telemetry(self.target_fps, 0.0);
            }
            EmuCmd::SetAutoSaveSram(en) => {
                self.auto_save_sram = en;
            }
            EmuCmd::SetRegion(reg) => {
                self.region = reg;
                let code = match self.region.to_ascii_lowercase().as_str() {
                    "ntsc" | "usa" | "us" | "u" | "ntsc-u" => 1,
                    "pal" | "eur" | "eu" | "e" => 2,
                    "jpn" | "jp" | "j" | "ntsc-j" => 3,
                    _ => 0,
                };
                if let Some(ref c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => { if let Some(f) = sc.set_region { f(sc.ctx, code); } }
                            LoadedCore::Saturn(sc) => { if let Some(f) = sc.set_region { f(sc.ctx, code); } }
                            LoadedCore::Spectrum(sc) => { if let Some(f) = sc.set_region { f(sc.ctx, code); } }
                            _ => {}
                        }
                    }
                }
            }
            EmuCmd::SetSingleScreenMode(en) => {
                self.single_screen_mode = en;
                self.update_telemetry(self.target_fps, 0.0);
            }
            EmuCmd::SwapScreens => {
                self.swap_screens = !self.swap_screens;
            }
            EmuCmd::SetAudioSampleRate(sr) => {
                let clean_sr = sr.clamp(22_050, 192_000);
                self.sample_rate = clean_sr;
                self.audio.set_target_sample_rate(clean_sr);
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.set_output_sample_rate {
                        unsafe { f(sc.ctx, clean_sr as c_int); }
                    }
                }
            }
            EmuCmd::SetRuntimePaths { saves_dir, bios_dir } => {
                self.saves_dir = saves_dir.clone();
                self.bios_dir = bios_dir.clone();
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.set_system_dir {
                        let c = to_cstr(&bios_dir.to_string_lossy());
                        unsafe { f(sc.ctx, c.as_ptr()); }
                    }
                }
                if let Some(LoadedCore::Saturn(ref sc)) = self.core {
                    if let Some(f) = sc.sync_bios_aliases {
                        let c = to_cstr(&bios_dir.to_string_lossy());
                        unsafe { let _ = f(c.as_ptr()); }
                    }
                }
                if let Some(LoadedCore::Windos(ref sc)) = self.core {
                    if let Some(f) = sc.set_system_dir {
                        let c = to_cstr(&bios_dir.to_string_lossy());
                        unsafe { f(sc.ctx, c.as_ptr()); }
                    }
                    if let Some(f) = sc.set_save_dir {
                        let c = to_cstr(&saves_dir.to_string_lossy());
                        unsafe { f(sc.ctx, c.as_ptr()); }
                    }
                }
                if let Ok(mut g) = libretro_state().lock() {
                    g.sys_dir = to_cstr(&bios_dir.to_string_lossy());
                    g.save_dir = to_cstr(&saves_dir.to_string_lossy());
                }
            }
            EmuCmd::SetStereoPanorama(lvl) => {
                if let Some(ref c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => { if let Some(f) = sc.set_audio_stereo_panorama { f(sc.ctx, lvl as c_int); } }
                            LoadedCore::Saturn(sc) => { if let Some(f) = sc.set_audio_stereo_panorama { f(sc.ctx, lvl as c_int); } }
                            LoadedCore::Spectrum(sc) => { if let Some(f) = sc.set_audio_stereo_panorama { f(sc.ctx, lvl as c_int); } }
                            _ => {}
                        }
                    }
                }
            }
            EmuCmd::SetAudioLatencyMs(ms) => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.set_audio_latency_ms {
                        unsafe { f(sc.ctx, ms as c_int); }
                    }
                }
            }
            EmuCmd::SetHardcoreMode(en) => {
                self.hardcore = en;
                self.hardcore_mode.store(en, Ordering::Relaxed);
                if en {
                    self.rewinding_hold = false;
                    self.host_rewind.clear();
                    if self.fast_forward > 0.0 && self.fast_forward < 0.99 {
                        self.fast_forward = 1.0;
                        self.audio.set_speed(1.0);
                    }
                }
                let v = if en { 1 } else { 0 };
                if let Some(ref c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => {
                                if en { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                                if let Some(f) = sc.set_hardcore_mode { let _ = f(sc.ctx, v); }
                            }
                            LoadedCore::Saturn(sc) => {
                                if en { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                                if let Some(f) = sc.set_hardcore_mode { let _ = f(sc.ctx, v); }
                            }
                            LoadedCore::Spectrum(sc) => {
                                if en { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                                if let Some(f) = sc.set_hardcore_mode { let _ = f(sc.ctx, v); }
                            }
                            LoadedCore::Windos(sc) => {
                                if en && self.rom_loaded {
                                    let is_msx = self.is_windos_msx_active();
                                    if !is_msx { if let Some(clr) = sc.dbp_cheat_reset { clr(); } }
                                    if is_msx { if let Some(clr) = sc.bmsx_cheat_reset { clr(); } }
                                }
                            }
                            LoadedCore::StormDs(sc) => {
                                if en && self.rom_loaded {
                                    if let Some(set_c) = sc.set_cheats { let _ = set_c(sc.handle, ptr::null(), 0); }
                                }
                            }
                            LoadedCore::Libretro3ds(lc) => {
                                if en && self.rom_loaded {
                                    if let Some(clr) = lc.cheat_reset { clr(); }
                                }
                            }
                        }
                    }
                }
                self.update_telemetry(self.target_fps, 0.0);
            }
            EmuCmd::SwapDisc(idx, path_opt) => {
                if let Some(ref c) = self.core {
                    unsafe {
                        match c {
                            LoadedCore::Standard(sc) => {
                                if let (Some(f), Some(p)) = (sc.swap_disc_path, path_opt.as_ref()) {
                                    let cp = to_cstr(&p.to_string_lossy());
                                    let _ = f(sc.ctx, cp.as_ptr());
                                } else if let (Some(f), Some(p)) = (sc.swap_media, path_opt.as_ref()) {
                                    let cp = to_cstr(&p.to_string_lossy());
                                    let _ = f(sc.ctx, idx, cp.as_ptr());
                                } else if let Some(f) = sc.set_disc_index {
                                    let _ = f(sc.ctx, idx);
                                } else if let Some(f) = sc.swap_disc_idx {
                                    let _ = f(sc.ctx, idx);
                                } else if let Some(f) = sc.disc_swap_next {
                                    let _ = f(sc.ctx);
                                }
                            }
                            LoadedCore::Saturn(sc) => {
                                if let Some(f) = sc.disc_swap { let _ = f(sc.ctx, idx); }
                            }
                            LoadedCore::Spectrum(sc) => {
                                if let (Some(f), Some(p)) = (sc.insert_disk, path_opt.as_ref()) {
                                    let cp = to_cstr(&p.to_string_lossy());
                                    let _ = f(sc.ctx, idx, cp.as_ptr());
                                }
                            }
                            LoadedCore::Windos(sc) => {
                                if let Some(f) = sc.swap_disk { let _ = f(sc.ctx, idx); }
                            }
                            _ => {}
                        }
                    }
                }
            }
            EmuCmd::FdsFlipSide => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.fds_flip_side {
                        unsafe { f(sc.ctx); }
                    }
                }
            }
            EmuCmd::LoadAmiibo(p) => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.load_amiibo_file {
                        let cp = to_cstr(&p.to_string_lossy());
                        unsafe { let _ = f(sc.ctx, cp.as_ptr()); }
                    }
                }
                if let Ok(mut g) = libretro_state().lock() {
                    g.amiibo_path = Some(p.clone());
                    g.core_vars.insert("citra_amiibo_path".to_string(), to_cstr(&p.to_string_lossy()));
                    g.var_updated = true;
                }
            }
            EmuCmd::RemoveAmiibo => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.remove_amiibo {
                        unsafe { f(sc.ctx); }
                    }
                }
                if let Ok(mut g) = libretro_state().lock() {
                    g.amiibo_path = None;
                    g.core_vars.remove("citra_amiibo_path");
                    g.var_updated = true;
                }
            }
            EmuCmd::TapeAction(act) => {
                if let Some(LoadedCore::Spectrum(ref sc)) = self.core {
                    unsafe {
                        match act {
                            "play" => { if let Some(f) = sc.tape_play { let _ = f(sc.ctx); } }
                            "stop" => { if let Some(f) = sc.tape_stop { let _ = f(sc.ctx); } }
                            "rewind" => { if let Some(f) = sc.tape_rewind { let _ = f(sc.ctx); } }
                            _ => {}
                        }
                    }
                }
            }
            EmuCmd::RaReset => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.ra_clear_all { unsafe { f(sc.ctx); } }
                    if let Some(f) = sc.ra_reset { unsafe { f(sc.ctx); } }
                }
            }
            EmuCmd::RaActivateSession { achs, lbs, rp } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    unsafe {
                        if let Some(f) = sc.ra_clear_all { f(sc.ctx); }
                        if let Some(f) = sc.ra_activate_achievement {
                            for (id, mem) in achs {
                                let mc = to_cstr(&mem);
                                let _ = f(sc.ctx, id, mc.as_ptr());
                            }
                        }
                        if let Some(f) = sc.ra_activate_leaderboard {
                            for (id, mem, fmt) in lbs {
                                let mc = to_cstr(&mem);
                                let fc = to_cstr(&fmt);
                                let _ = f(sc.ctx, id, mc.as_ptr(), fc.as_ptr());
                            }
                        }
                        if !rp.is_empty() {
                            if let Some(f) = sc.ra_activate_rich_presence {
                                let rc = to_cstr(&rp);
                                let _ = f(sc.ctx, rc.as_ptr());
                            }
                        }
                    }
                }
            }
            EmuCmd::NetplayStartLocal(title) => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_start_local {
                        let tc = to_cstr(&title);
                        unsafe { let _ = f(sc.ctx, tc.as_ptr()); }
                    }
                }
            }
            EmuCmd::NetplayStartLanHost { title, room_name, port } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_start_lan_host {
                        let tc = to_cstr(&title);
                        let rc = to_cstr(&room_name);
                        unsafe { let _ = f(sc.ctx, tc.as_ptr(), rc.as_ptr(), port); }
                    }
                }
            }
            EmuCmd::NetplayStartLanClient { host_ip, port } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_start_lan_client {
                        let hc = to_cstr(&host_ip);
                        unsafe { let _ = f(sc.ctx, hc.as_ptr(), port); }
                    }
                }
            }
            EmuCmd::NetplayStartInternet { mode, room_code, slot, title } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_start_internet {
                        let rc = to_cstr(&room_code);
                        let tc = to_cstr(&title);
                        unsafe { let _ = f(sc.ctx, mode, rc.as_ptr(), slot, tc.as_ptr(), ptr::null(), ptr::null_mut()); }
                    }
                }
            }
            EmuCmd::NetplayStop => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_stop { unsafe { f(sc.ctx); } }
                }
            }
            EmuCmd::NetplayPushRelay { frame, channel, slot, flags, payload } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_push_relay {
                        unsafe { let _ = f(sc.ctx, frame, channel, slot, flags, payload.as_ptr(), payload.len().min(u16::MAX as usize) as u16); }
                    }
                }
            }
            EmuCmd::NetplaySetRelayInfo { player_count, ping_ms } => {
                if let Some(LoadedCore::Standard(ref sc)) = self.core {
                    if let Some(f) = sc.np_set_relay_info { unsafe { let _ = f(sc.ctx, player_count, ping_ms); } }
                }
            }
            EmuCmd::Shutdown => {}
        }
    }

    fn load_rom_inner(&mut self, path: &Path, sram_path: &Path) -> bool {
        let Some(ref core) = self.core else {
            self.set_error(format!("Core {} is not loaded", spec::SPEC.dll_name));
            return false;
        };
        let p_c = to_cstr(&path.to_string_lossy());
        let s_c = to_cstr(&sram_path.to_string_lossy());
        let mut ra_buf = [0 as c_char; 33];

        let mut err_msg: Option<String> = None;
        let ok = unsafe {
            match core {
                LoadedCore::Standard(sc) => {
                    let rc = (sc.load_rom_file)(sc.ctx, p_c.as_ptr());
                    if rc == 0 {
                        if let Some(f) = sc.load_sram_file {
                            let _ = f(sc.ctx, s_c.as_ptr());
                        }
                        if let Some(f) = sc.get_loaded_ra_hash {
                            let _ = f(sc.ctx, ra_buf.as_mut_ptr());
                        } else if let Some(f) = sc.compute_ra_hash {
                            let _ = f(p_c.as_ptr(), 0, ra_buf.as_mut_ptr());
                        }
                    }
                    rc == 0
                }
                LoadedCore::Saturn(sc) => {
                    let rc = (sc.load_game)(sc.ctx, p_c.as_ptr());
                    if rc == 0 {
                        if let Some(f) = sc.load_backup_ram { let _ = f(sc.ctx, s_c.as_ptr()); }
                        if let Some(f) = sc.get_loaded_ra_hash { let _ = f(sc.ctx, ra_buf.as_mut_ptr()); }
                    }
                    rc == 0
                }
                LoadedCore::Spectrum(sc) => {
                    let rc = (sc.load_file)(sc.ctx, p_c.as_ptr());
                    if rc == 1 {
                        if let Some(f) = sc.get_loaded_ra_hash { let _ = f(sc.ctx, ra_buf.as_mut_ptr()); }
                    }
                    rc == 1
                }
                LoadedCore::Windos(sc) => (sc.load_game)(sc.ctx, p_c.as_ptr(), 0) == 0,
                LoadedCore::StormDs(sc) => match std::fs::read(path) {
                    Ok(bytes) => {
                        (sc.load_rom)(sc.handle, bytes.as_ptr(), bytes.len(), p_c.as_ptr(), s_c.as_ptr()) != 0
                    }
                    Err(e) => {
                        err_msg = Some(format!("Failed reading ROM: {e}"));
                        false
                    }
                },
                LoadedCore::Libretro3ds(lc) => {
                    let info = RetroGameInfo {
                        path: p_c.as_ptr(),
                        data: ptr::null(),
                        size: 0,
                        meta: ptr::null(),
                    };
                    let loaded = (lc.load_game)(&info);
                    if loaded {
                        if let Some(av_fn) = lc.get_av_info {
                            let mut av = RetroSystemAvInfo::default();
                            av_fn(&mut av);
                            if av.timing.fps > 10.0 {
                                self.target_fps = av.timing.fps as f32;
                            }
                            if av.geometry.aspect_ratio > 0.1 {
                                self.aspect = av.geometry.aspect_ratio;
                            }
                            if let Ok(mut g) = libretro_state().lock() {
                                if av.timing.sample_rate > 1000.0 {
                                    g.sample_rate = av.timing.sample_rate as u32;
                                }
                            }
                        }
                    }
                    loaded
                }
            }
        };

        if let Some(em) = err_msg {
            self.set_error(em);
        }
        if ok {
            let h = unsafe { CStr::from_ptr(ra_buf.as_ptr()) }.to_string_lossy().to_string();
            if let Ok(mut g) = self.loaded_ra_hash.lock() {
                *g = h;
            }
            self.set_error(String::new());
        } else if self.last_error.lock().map(|g| g.is_empty()).unwrap_or(true) {
            self.set_error(format!("Core failed to load {}", path.display()));
        }
        ok
    }

    fn unload_rom(&mut self) {
        if !self.rom_loaded {
            return;
        }
        if let Some(ref mut c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => { if let Some(f) = sc.unload_rom { f(sc.ctx); } }
                    LoadedCore::Saturn(sc) => { if let Some(f) = sc.unload_game { f(sc.ctx); } }
                    LoadedCore::Spectrum(sc) => { if let Some(f) = sc.unload { f(sc.ctx); } }
                    LoadedCore::Windos(sc) => { if let Some(f) = sc.unload_game { f(sc.ctx); } }
                    LoadedCore::Libretro3ds(lc) => { if let Some(f) = lc.unload_game { f(); } }
                    LoadedCore::StormDs(sc) => { sc.rewind_count = 0; }
                }
            }
        }
        self.rom_loaded = false;
        self.current_rom_path = None;
        self.host_rewind.clear();
        self.rewind_frame_counter = 0;
        self.rewinding_hold = false;
        self.running_flag.store(false, Ordering::Relaxed);
        self.paused_flag.store(false, Ordering::Relaxed);
        self.input.set_rumble(0.0);
        self.audio.flush_rewind_audio();
    }

    fn reset_core(&mut self, hard: bool) {
        self.host_rewind.clear();
        self.rewind_frame_counter = 0;
        if let Some(ref mut c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => { if let Some(f) = sc.reset { f(sc.ctx); } }
                    LoadedCore::Saturn(sc) => { if let Some(f) = sc.reset { f(sc.ctx); } }
                    LoadedCore::Spectrum(sc) => { if let Some(f) = sc.reset { f(sc.ctx, if hard { 1 } else { 0 }); } }
                    LoadedCore::Windos(sc) => { if let Some(f) = sc.reset { f(sc.ctx); } }
                    LoadedCore::StormDs(sc) => {
                        sc.rewind_count = 0;
                        if let Some(f) = sc.reset { f(sc.handle); }
                    }
                    LoadedCore::Libretro3ds(lc) => { if let Some(f) = lc.reset { f(); } }
                }
            }
        }
    }

    fn step_one_frame(&mut self) {
        let ports = self.input.poll_all_ports();
        let (px, py, pdown, prdown, poff) = self.input.pointer();
        let analog = self.input.last_analog();
        let k_events = self.input.drain_keyboard_events();
        let mic = self.input.mic_active();
        let lid = self.input.lid_closed();
        let vmu_k = self.input.vmu_keys();
        let mut rumble = 0.0f32;
        self.has_vmu_frame = false;

        let speed_now = self.fast_forward;
        let rewinding_now = self.rewinding_hold;
        let rewind_on = self.rewind_enabled.load(Ordering::Relaxed);
        let rewind_limit = self.rewind_limit_bytes.load(Ordering::Relaxed) as usize;
        self.rewind_frame_counter = self.rewind_frame_counter.wrapping_add(1);
        let capture_host_rewind = rewind_on && !rewinding_now && (self.rewind_frame_counter % 15 == 0);
        let swap_ds = self.swap_screens;

        let Some(ref mut core) = self.core else {
            return;
        };

        unsafe {
            match core {
                LoadedCore::Standard(sc) => {
                    if let Some(fp) = sc.set_player_keys {
                        for p in 0..4 {
                            fp(sc.ctx, p as c_int, remap_keys_for_prefix(ports[p], sc.prefix));
                        }
                    } else if let Some(fk) = sc.set_keys {
                        fk(sc.ctx, remap_keys_for_prefix(ports[0], sc.prefix));
                    }
                    if let Some(fpa) = sc.set_player_analog {
                        fpa(sc.ctx, 0, analog.lx, analog.ly);
                    }
                    if let Some(fm) = sc.set_mic { fm(sc.ctx, if mic { 1 } else { 0 }); }
                    if let Some(fz) = sc.set_zapper { fz(sc.ctx, px, py, if pdown { 1 } else { 0 }, if poff { 1 } else { 0 }); }
                    if let Some(fl) = sc.set_lightgun { fl(sc.ctx, px, py, if pdown { 1 } else { 0 }, if poff { 1 } else { 0 }); }
                    if let Some(fkp) = sc.set_keypad { fkp(sc.ctx, 0, (ports[0] >> 20) | vmu_k); }
                    if let Some(fvb) = sc.vmu_set_buttons { fvb(sc.ctx, vmu_k); }
                    if let Some(fsvc) = sc.set_mvs_service { fsvc(sc.ctx, if (ports[0] & input::HKEY_MODE) != 0 { 1 } else { 0 }); }
                    if let Some(fkb) = sc.set_keyboard_key {
                        for (code, down) in k_events {
                            fkb(sc.ctx, code as c_int, if down { 1 } else { 0 });
                        }
                    }

                    let _ = (sc.run_frame)(sc.ctx);

                    let mut w: c_int = DEFAULT_FRAME_W as c_int;
                    let mut h: c_int = DEFAULT_FRAME_H as c_int;
                    let mut fps: f32 = 60.0;
                    if let Some(gv) = sc.get_video_info {
                        let _ = gv(sc.ctx, &mut w, &mut h, &mut fps);
                    }
                    let uw = (w.max(1) as usize).min(MAX_VIDEO_W);
                    let uh = (h.max(1) as usize).min(MAX_VIDEO_H);
                    if (sc.copy_frame)(sc.ctx, self.scratch_rgba.as_mut_ptr(), uw as c_int, PIXEL_FMT_RGBA8888) == 1 {
                        self.video_w = uw;
                        self.video_h = uh;
                        if fps > 15.0 && fps < 145.0 { self.target_fps = fps; }
                    }
                    if let Some(ra) = sc.read_audio {
                        let max_f = (self.scratch_audio.len() / 2) as c_int;
                        let n = ra(sc.ctx, self.scratch_audio.as_mut_ptr(), max_f);
                        if n > 0 {
                            let sr = sc.get_audio_sample_rate
                                .map(|f| f(sc.ctx))
                                .filter(|&r| (8000..=192000).contains(&r))
                                .map(|r| r as u32)
                                .unwrap_or_else(|| if sc.set_output_sample_rate.is_some() { self.sample_rate } else { 48000 });
                            self.audio.push_interleaved_for_speed(&self.scratch_audio[..(n as usize * 2)], sr, speed_now, false);
                        }
                    }
                    if let Some(fr) = sc.get_rumble_strength {
                        rumble = fr(sc.ctx, 0).clamp(0.0, 1.0);
                    } else if let Some(fr) = sc.get_rumble_state_u32 {
                        rumble = if fr(sc.ctx, 0) != 0 { 1.0 } else { 0.0 };
                    } else if let Some(fr) = sc.get_rumble {
                        rumble = fr(sc.ctx).clamp(0.0, 1.0);
                    }
                    if let Some(fv) = sc.get_vmu_lcd {
                        if fv(sc.ctx, self.scratch_vmu.as_mut_ptr(), 0) == 1 {
                            self.has_vmu_frame = true;
                        }
                    }
                }
                LoadedCore::Saturn(sc) => {
                    if let Some(fk) = sc.set_keys {
                        fk(sc.ctx, 0, remap_keys_for_prefix(ports[0], "saturn"));
                        fk(sc.ctx, 1, remap_keys_for_prefix(ports[1], "saturn"));
                    }
                    if let Some(fa) = sc.set_analog {
                        fa(sc.ctx, 0, analog.lx, analog.ly, analog.lt as u16 * 257, analog.rt as u16 * 257);
                    }
                    let _ = (sc.run_frame)(sc.ctx);
                    let mut w: c_int = 320;
                    let mut h: c_int = 224;
                    let mut fps: f32 = 60.0;
                    let mut aspect: f32 = 4.0 / 3.0;
                    if let Some(gv) = sc.get_video_info {
                        let _ = gv(sc.ctx, &mut w, &mut h, &mut fps, &mut aspect);
                    }
                    let uw = (w.max(1) as usize).min(MAX_VIDEO_W);
                    let uh = (h.max(1) as usize).min(MAX_VIDEO_H);
                    if (sc.copy_frame)(sc.ctx, self.scratch_rgba.as_mut_ptr(), uw as c_int, PIXEL_FMT_RGBA8888) == 0 {
                        self.video_w = uw;
                        self.video_h = uh;
                        if fps > 15.0 && fps < 145.0 { self.target_fps = fps; }
                        if aspect > 0.2 { self.aspect = aspect; }
                    }
                    if let Some(ra) = sc.read_audio {
                        let max_f = (self.scratch_audio.len() / 2) as c_int;
                        let n = ra(sc.ctx, self.scratch_audio.as_mut_ptr(), max_f);
                        if n > 0 {
                            let sr = sc.get_audio_sample_rate.map(|f| f(sc.ctx)).filter(|&r| r >= 8000 && r <= 192000).unwrap_or(44100) as u32;
                            self.audio.push_interleaved_for_speed(&self.scratch_audio[..(n as usize * 2)], sr, speed_now, false);
                        }
                    }
                }
                LoadedCore::Spectrum(sc) => {
                    if let Some(fj) = sc.set_joystick {
                        fj(sc.ctx, 0, remap_keys_for_prefix(ports[0], "spectrum"));
                    }
                    if let Some(fk) = sc.set_key {
                        for (code, down) in k_events {
                            fk(sc.ctx, code as c_int, if down { 1 } else { 0 });
                        }
                    }
                    let _ = (sc.run_frame)(sc.ctx);
                    let mut w: c_int = 320;
                    let mut h: c_int = 240;
                    let mut fps: f32 = 50.0;
                    if let Some(gv) = sc.get_video_info {
                        let _ = gv(sc.ctx, &mut w, &mut h, &mut fps);
                    }
                    let uw = (w.max(1) as usize).min(MAX_VIDEO_W);
                    let uh = (h.max(1) as usize).min(MAX_VIDEO_H);
                    if (sc.copy_frame)(sc.ctx, self.scratch_rgba.as_mut_ptr(), uw as c_int, PIXEL_FMT_RGBA8888) == 1 {
                        self.video_w = uw;
                        self.video_h = uh;
                        if fps > 15.0 && fps < 145.0 { self.target_fps = fps; }
                    }
                    if let Some(ra) = sc.read_audio {
                        let max_f = (self.scratch_audio.len() / 2) as c_int;
                        let n = ra(sc.ctx, self.scratch_audio.as_mut_ptr(), max_f);
                        if n > 0 {
                            self.audio.push_interleaved_for_speed(&self.scratch_audio[..(n as usize * 2)], 48000, speed_now, false);
                        }
                    }
                }
                LoadedCore::Windos(sc) => {
                    if let Some(fg) = sc.set_gamepad_state {
                        fg(sc.ctx, 0, ports[0], analog.lx, analog.ly, analog.rx, analog.ry);
                    }
                    if let Some(fk) = sc.send_key_event {
                        for (code, down) in k_events {
                            fk(sc.ctx, code, if down { 1 } else { 0 }, 0, 0);
                        }
                    }
                    if let Some(fm) = sc.send_mouse_event {
                        let mb = (if pdown { 1u32 } else { 0 }) | (if prdown { 2u32 } else { 0 });
                        let abs_x = (px * 65535.0) as i32;
                        let abs_y = (py * 65535.0) as i32;
                        fm(sc.ctx, 0, 0, abs_x, abs_y, 1, mb, 0);
                    }
                    (sc.run_frame)(sc.ctx);
                    let mut vi = StormWindosVideoInfo::default();
                    if let Some(gv) = sc.get_video_info {
                        gv(sc.ctx, &mut vi);
                        if vi.fps > 15.0 && vi.fps < 145.0 { self.target_fps = vi.fps as f32; }
                        if vi.aspect_ratio > 0.2 { self.aspect = vi.aspect_ratio; }
                    }
                    let mut ow: i32 = 0;
                    let mut oh: i32 = 0;
                    let max_px = self.scratch_rgba.len() as i32;
                    if (sc.copy_frame)(sc.ctx, self.scratch_rgba.as_mut_ptr(), max_px, PIXEL_FMT_RGBA8888, &mut ow, &mut oh) > 0
                        && ow > 0 && oh > 0
                    {
                        self.video_w = (ow as usize).min(MAX_VIDEO_W);
                        self.video_h = (oh as usize).min(MAX_VIDEO_H);
                    }
                    if let Some(ra) = sc.read_audio {
                        let mut ai = StormWindosAudioInfo::default();
                        if let Some(ga) = sc.get_audio_info { ga(sc.ctx, &mut ai); }
                        let sr = if ai.sample_rate > 8000 { ai.sample_rate as u32 } else { 48000 };
                        let n = ra(sc.ctx, self.scratch_audio.as_mut_ptr(), (self.scratch_audio.len() / 2) as i32);
                        if n > 0 {
                            self.audio.push_interleaved_for_speed(&self.scratch_audio[..(n as usize * 2)], sr, speed_now, true);
                        }
                    }
                    if capture_host_rewind {
                        if let (Some(gsz), Some(sv)) = (sc.get_state_size, sc.save_state) {
                            let sz = gsz(sc.ctx);
                            if sz > 0 && sz < 128 * 1024 * 1024 {
                                let mut raw = vec![0u8; sz];
                                if sv(sc.ctx, raw.as_mut_ptr() as *mut c_void, sz) > 0 {
                                    self.host_rewind.push(&raw, rewind_limit);
                                }
                            }
                        }
                    }
                }
                LoadedCore::StormDs(sc) => {
                    if let Some(fi) = sc.set_input {
                        // DS touch coordinates are mapped against bottom half of 256x384 stacked frame.
                        let tx = (px * 255.0).clamp(0.0, 255.0) as i32;
                        let ty_raw = (py - 0.5).max(0.0) * 2.0;
                        let ty = (ty_raw * 191.0).clamp(0.0, 191.0) as i32;
                        let touching = if pdown && py >= 0.5 { 1 } else { 0 };
                        // melonDS SetKeyMask uses active-low 12-bit mask (0xFFF = all released).
                        let mut ds = 0u32;
                        let hm = ports[0];
                        if (hm & input::HKEY_A) != 0 { ds |= 1 << 0; }
                        if (hm & input::HKEY_B) != 0 { ds |= 1 << 1; }
                        if (hm & input::HKEY_SELECT) != 0 { ds |= 1 << 2; }
                        if (hm & input::HKEY_START) != 0 { ds |= 1 << 3; }
                        if (hm & input::HKEY_RIGHT) != 0 { ds |= 1 << 4; }
                        if (hm & input::HKEY_LEFT) != 0 { ds |= 1 << 5; }
                        if (hm & input::HKEY_UP) != 0 { ds |= 1 << 6; }
                        if (hm & input::HKEY_DOWN) != 0 { ds |= 1 << 7; }
                        if (hm & input::HKEY_R) != 0 { ds |= 1 << 8; }
                        if (hm & input::HKEY_L) != 0 { ds |= 1 << 9; }
                        if (hm & input::HKEY_X) != 0 { ds |= 1 << 10; }
                        if (hm & input::HKEY_Y) != 0 { ds |= 1 << 11; }
                        let active_low = (!ds) & 0xFFF;
                        fi(sc.handle, active_low, tx, ty, touching, if lid { 1 } else { 0 });
                    }
                    if let Some(fm) = sc.set_mic_state {
                        fm(sc.handle, if mic { 1 } else { 0 }, ptr::null(), 0);
                    }
                    let mut stats = StormDsFrameStats::default();
                    let _ = (sc.run_frame)(
                        sc.handle,
                        self.scratch_top.as_mut_ptr(),
                        self.scratch_bot.as_mut_ptr(),
                        256,
                        192,
                        self.scratch_audio.as_mut_ptr(),
                        (self.scratch_audio.len() / 2) as i32,
                        &mut stats,
                    );
                    // Pack top+bottom 256x192 BGRA -> 256x384 RGBA with zero per-frame allocs.
                    let px_half = 256 * 192;
                    for i in 0..px_half {
                        let (t, b) = if swap_ds {
                            (self.scratch_bot[i], self.scratch_top[i])
                        } else {
                            (self.scratch_top[i], self.scratch_bot[i])
                        };
                        self.scratch_rgba[i] = (t & 0xFF00_FF00) | ((t & 0xFF) << 16) | ((t >> 16) & 0xFF);
                        self.scratch_rgba[px_half + i] = (b & 0xFF00_FF00) | ((b & 0xFF) << 16) | ((b >> 16) & 0xFF);
                    }
                    self.video_w = 256;
                    self.video_h = 384;
                    self.aspect = if self.single_screen_mode { 256.0 / 192.0 } else { 256.0 / 384.0 };
                    if stats.audio_frames_written > 0 {
                        let n = (stats.audio_frames_written as usize * 2).min(self.scratch_audio.len());
                        self.audio.push_interleaved_for_speed(&self.scratch_audio[..n], 32768, speed_now, true);
                    }
                    if capture_host_rewind {
                        if let Some(rp) = sc.rewind_push {
                            if rp(sc.handle) != 0 {
                                sc.rewind_count = sc.rewind_count.saturating_add(1).min(self.max_ds_rewind_frames);
                            }
                        }
                    }
                }
                LoadedCore::Libretro3ds(lc) => {
                    if let Ok(mut g) = libretro_state().lock() {
                        g.keys_p1 = ports[0];
                        g.ptr_x = ((px * 2.0 - 1.0) * 32767.0).clamp(-32767.0, 32767.0) as i16;
                        g.ptr_y = ((py * 2.0 - 1.0) * 32767.0).clamp(-32767.0, 32767.0) as i16;
                        g.ptr_down = pdown;
                        g.mic_active = mic;
                        g.lid_closed = lid;
                        g.audio_buf.clear();
                    }
                    (lc.run)();
                    if let Ok(mut g) = libretro_state().lock() {
                        let count = (g.frame_w * g.frame_h).min(self.scratch_rgba.len());
                        self.scratch_rgba[..count].copy_from_slice(&g.frame_rgba[..count]);
                        self.video_w = g.frame_w.max(1);
                        self.video_h = g.frame_h.max(1);
                        if !g.audio_buf.is_empty() {
                            self.audio.push_interleaved_for_speed(&g.audio_buf, g.sample_rate, speed_now, true);
                            g.audio_buf.clear();
                        }
                    }
                    if capture_host_rewind {
                        if let (Some(gsz), Some(sv)) = (lc.serialize_size, lc.serialize) {
                            let sz = gsz();
                            if sz > 0 && sz < 128 * 1024 * 1024 {
                                let mut raw = vec![0u8; sz];
                                if sv(raw.as_mut_ptr() as *mut c_void, sz) {
                                    self.host_rewind.push(&raw, rewind_limit);
                                }
                            }
                        }
                    }
                }
            }
        }
        self.input.set_rumble(rumble);
    }

    fn publish_frame(&mut self) {
        let w = self.video_w.max(1) as u32;
        let h = self.video_h.max(1) as u32;
        let px_bytes = (w as usize) * (h as usize) * 4;
        let seq = self.frame_seq.fetch_add(1, Ordering::Relaxed).wrapping_add(1) as u32;

        let (plat, _sc, dual_stacked) = resolve_platform_and_screens(
            spec::SLUG,
            spec::SPEC.has_dual_screen,
            self.current_rom_path.as_deref(),
            self.video_w,
            self.video_h,
            self.single_screen_mode,
        );
        if plat == "virtual_boy" && self.video_w == 384 && self.video_h == 224 {
            self.aspect = 384.0 / 224.0;
        }

        let mut flags = 0u32;
        if dual_stacked { flags |= FRAME_FLAG_DUAL_STACKED; }
        if self.has_vmu_frame { flags |= FRAME_FLAG_VMU_ATTACHED; }
        if self.paused_flag.load(Ordering::Relaxed) { flags |= FRAME_FLAG_PAUSED; }
        if spec::SPEC.has_rumble { flags |= FRAME_FLAG_HAS_RUMBLE; }

        let vmu_extra = if self.has_vmu_frame { 8 + self.scratch_vmu.len() * 4 } else { 0 };
        self.packet_buf.clear();
        self.packet_buf.reserve(16 + px_bytes + vmu_extra);
        self.packet_buf.extend_from_slice(&w.to_le_bytes());
        self.packet_buf.extend_from_slice(&h.to_le_bytes());
        self.packet_buf.extend_from_slice(&flags.to_le_bytes());
        self.packet_buf.extend_from_slice(&seq.to_le_bytes());

        let src_u8 = unsafe {
            std::slice::from_raw_parts(self.scratch_rgba.as_ptr() as *const u8, px_bytes)
        };
        if seq % 4 == 0 {
            if let Ok(mut raw_g) = self.last_raw_frame.try_lock() {
                *raw_g = Some((w, h, src_u8.to_vec()));
            }
        }
        // Poll optional native RA events & netplay outbound relay packets at low overhead.
        if let Some(LoadedCore::Standard(ref sc)) = self.core {
            if let Some(poll_ev) = sc.ra_poll_event {
                let mut ev = StormRaEventC::default();
                for _ in 0..8 {
                    let got = unsafe { poll_ev(sc.ctx, &mut ev) };
                    if got <= 0 || ev.event_type == 0 {
                        break;
                    }
                    let fmt_s = unsafe { CStr::from_ptr(ev.formatted.as_ptr()) }.to_string_lossy().to_string();
                    if let Ok(mut q) = self.ra_events_out.try_lock() {
                        q.push(CoreRaEvent {
                            event_type: ev.event_type,
                            id: ev.id,
                            value: ev.value,
                            target: ev.target,
                            formatted: fmt_s,
                        });
                    }
                }
            }
            if seq % 60 == 0 {
                if let Some(grp) = sc.ra_get_rich_presence {
                    let mut buf = [0 as c_char; 256];
                    let rc = unsafe { grp(sc.ctx, buf.as_mut_ptr(), 256) };
                    if rc >= 0 {
                        let s = unsafe { CStr::from_ptr(buf.as_ptr()) }.to_string_lossy().to_string();
                        if let Ok(mut g) = self.ra_rich_presence.try_lock() {
                            *g = s;
                        }
                    }
                }
            }
            if let Some(poll_np) = sc.np_poll_outbound {
                let mut out_fr = 0u32;
                let mut out_ch = 0u16;
                let mut out_sl = 0u8;
                let mut out_fl = 0u8;
                let mut out_buf = [0u8; 512];
                for _ in 0..4 {
                    let n = unsafe { poll_np(sc.ctx, &mut out_fr, &mut out_ch, &mut out_sl, &mut out_fl, out_buf.as_mut_ptr(), out_buf.len() as c_int) };
                    if n <= 0 {
                        break;
                    }
                    if let Ok(mut q) = self.netplay_out_q.try_lock() {
                        if q.len() < 64 {
                            q.push((out_fr, out_ch, out_sl, out_fl, out_buf[..(n as usize)].to_vec()));
                        }
                    }
                }
            }
        }
        self.packet_buf.extend_from_slice(src_u8);

        if self.has_vmu_frame {
            self.packet_buf.extend_from_slice(&48u32.to_le_bytes());
            self.packet_buf.extend_from_slice(&32u32.to_le_bytes());
            let vmu_u8 = unsafe {
                std::slice::from_raw_parts(self.scratch_vmu.as_ptr() as *const u8, self.scratch_vmu.len() * 4)
            };
            self.packet_buf.extend_from_slice(vmu_u8);
        }

        let _ = self.frame_tx.send(VideoPacket {
            bytes: Arc::new(self.packet_buf.clone()),
        });
    }

    fn flush_sram(&self) {
        if !self.rom_loaded {
            return;
        }
        let Some(ref sram_path) = self.current_sram_path else {
            return;
        };
        let tmp = sram_path.with_extension(format!("srm.tmp.{}", std::process::id()));
        let tmp_c = to_cstr(&tmp.to_string_lossy());
        let saved = if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => sc.save_sram_file.map(|f| f(sc.ctx, tmp_c.as_ptr()) == 0).unwrap_or(false),
                    LoadedCore::Saturn(sc) => sc.save_backup_ram.map(|f| f(sc.ctx, tmp_c.as_ptr()) == 0).unwrap_or(false),
                    _ => false,
                }
            }
        } else {
            false
        };
        if saved && tmp.exists() {
            if sram_path.exists() {
                let _ = std::fs::remove_file(sram_path);
            }
            let _ = std::fs::rename(&tmp, sram_path);
        } else {
            let _ = std::fs::remove_file(&tmp);
        }
    }

    fn save_state_inner(&mut self, path: &Path) {
        let tmp = path.with_extension(format!("state.tmp.{}", std::process::id()));
        let tmp_c = to_cstr(&tmp.to_string_lossy());
        let ok = if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => sc.save_state_file.map(|f| f(sc.ctx, tmp_c.as_ptr()) == 0).unwrap_or(false),
                    LoadedCore::Saturn(sc) => sc.save_state_file.map(|f| f(sc.ctx, tmp_c.as_ptr()) == 0).unwrap_or(false),
                    LoadedCore::Spectrum(sc) => sc.save_state_file.map(|f| f(sc.ctx, tmp_c.as_ptr()) == 1).unwrap_or(false),
                    LoadedCore::StormDs(sc) => sc.save_state.map(|f| f(sc.handle, tmp_c.as_ptr()) != 0).unwrap_or(false),
                    LoadedCore::Windos(sc) => {
                        if let (Some(gsz), Some(sv)) = (sc.get_state_size, sc.save_state) {
                            let sz = gsz(sc.ctx);
                            if sz > 0 && sz < 256 * 1024 * 1024 {
                                let mut buf = vec![0u8; sz];
                                if sv(sc.ctx, buf.as_mut_ptr() as *mut c_void, sz) > 0 {
                                    storage::write_atomic_bytes(&tmp, &buf).is_ok()
                                } else { false }
                            } else { false }
                        } else { false }
                    }
                    LoadedCore::Libretro3ds(lc) => {
                        if let (Some(gsz), Some(sv)) = (lc.serialize_size, lc.serialize) {
                            let sz = gsz();
                            if sz > 0 && sz < 256 * 1024 * 1024 {
                                let mut buf = vec![0u8; sz];
                                if sv(buf.as_mut_ptr() as *mut c_void, sz) {
                                    // Compress savestate snapshot via flate2 gzip if helpful.
                                    self.gz_rewind_buf.clear();
                                    let mut enc = GzEncoder::new(&mut self.gz_rewind_buf, Compression::fast());
                                    if enc.write_all(&buf).is_ok() && enc.finish().is_ok() {
                                        storage::write_atomic_bytes(&tmp, &self.gz_rewind_buf).is_ok()
                                    } else {
                                        storage::write_atomic_bytes(&tmp, &buf).is_ok()
                                    }
                                } else { false }
                            } else { false }
                        } else { false }
                    }
                }
            }
        } else {
            false
        };
        if ok && tmp.exists() {
            if path.exists() {
                let _ = std::fs::remove_file(path);
            }
            let _ = std::fs::rename(&tmp, path);
        } else {
            let _ = std::fs::remove_file(&tmp);
        }
    }

    fn load_state_inner(&self, path: &Path) {
        if self.hardcore || !path.exists() {
            return;
        }
        let pc = to_cstr(&path.to_string_lossy());
        if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => { if let Some(f) = sc.load_state_file { let _ = f(sc.ctx, pc.as_ptr()); } }
                    LoadedCore::Saturn(sc) => { if let Some(f) = sc.load_state_file { let _ = f(sc.ctx, pc.as_ptr()); } }
                    LoadedCore::Spectrum(sc) => { if let Some(f) = sc.load_state_file { let _ = f(sc.ctx, pc.as_ptr()); } }
                    LoadedCore::StormDs(sc) => { if let Some(f) = sc.load_state { let _ = f(sc.handle, pc.as_ptr()); } }
                    LoadedCore::Windos(sc) => {
                        if let (Some(ld), Ok(buf)) = (sc.load_state, std::fs::read(path)) {
                            let _ = ld(sc.ctx, buf.as_ptr() as *const c_void, buf.len());
                        }
                    }
                    LoadedCore::Libretro3ds(lc) => {
                        if let (Some(ld), Ok(raw)) = (lc.unserialize, std::fs::read(path)) {
                            let payload = if raw.len() >= 2 && raw[0] == 0x1F && raw[1] == 0x8B {
                                use std::io::Read;
                                let mut dec = flate2::read::GzDecoder::new(raw.as_slice());
                                let mut out = Vec::new();
                                if dec.read_to_end(&mut out).is_ok() { out } else { raw }
                            } else {
                                raw
                            };
                            let _ = ld(payload.as_ptr() as *const c_void, payload.len());
                        }
                    }
                }
            }
        }
    }

    fn rewind_step_inner(&mut self) {
        if self.hardcore || !self.rewind_enabled.load(Ordering::Relaxed) {
            return;
        }
        let host_snap = self.host_rewind.pop();
        if let Some(ref mut c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => {
                        if let Some(f) = sc.flush_rewind_audio { f(sc.ctx); }
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 1); }
                        if let Some(f) = sc.rewind_step { let _ = f(sc.ctx); }
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 0); }
                    }
                    LoadedCore::Saturn(sc) => {
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 1); }
                        if let Some(f) = sc.rewind_step { let _ = f(sc.ctx); }
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 0); }
                    }
                    LoadedCore::Spectrum(sc) => {
                        if let Some(f) = sc.flush_rewind_audio { f(sc.ctx); }
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 1); }
                        if let Some(f) = sc.rewind_step { let _ = f(sc.ctx); }
                        if let Some(f) = sc.set_rewind_active { f(sc.ctx, 0); }
                    }
                    LoadedCore::StormDs(sc) => {
                        if let Some(f) = sc.rewind_pop {
                            if f(sc.handle) != 0 {
                                sc.rewind_count = sc.rewind_count.saturating_sub(1);
                            }
                        }
                    }
                    LoadedCore::Windos(sc) => {
                        if let (Some(ld), Some(buf)) = (sc.load_state, host_snap.as_ref()) {
                            let _ = ld(sc.ctx, buf.as_ptr() as *const c_void, buf.len());
                        }
                    }
                    LoadedCore::Libretro3ds(lc) => {
                        if let (Some(ld), Some(buf)) = (lc.unserialize, host_snap.as_ref()) {
                            let _ = ld(buf.as_ptr() as *const c_void, buf.len());
                        }
                    }
                }
            }
        }
    }

    fn is_windos_msx_active(&self) -> bool {
        let ext = self.current_rom_path.as_deref()
            .and_then(|p| p.extension())
            .and_then(|e| e.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        matches!(ext.as_str(), "rom" | "mx1" | "mx2" | "dsk" | "cas" | "ri" | "sc" | "sg" | "col" | "m3u")
    }

    fn apply_cheats(&self, cheats: &[CheatEntry]) {
        if self.hardcore {
            if let Some(ref c) = self.core {
                unsafe {
                    match c {
                        LoadedCore::Standard(sc) => { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                        LoadedCore::Saturn(sc) => { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                        LoadedCore::Spectrum(sc) => { if let Some(clr) = sc.cheats_clear { clr(sc.ctx); } }
                        LoadedCore::StormDs(sc) => { if self.rom_loaded { if let Some(set_c) = sc.set_cheats { let _ = set_c(sc.handle, ptr::null(), 0); } } }
                        LoadedCore::Windos(sc) => {
                            if self.rom_loaded {
                                let is_msx = self.is_windos_msx_active();
                                if !is_msx { if let Some(clr) = sc.dbp_cheat_reset { clr(); } }
                                if is_msx { if let Some(clr) = sc.bmsx_cheat_reset { clr(); } }
                            }
                        }
                        LoadedCore::Libretro3ds(lc) => { if self.rom_loaded { if let Some(clr) = lc.cheat_reset { clr(); } } }
                    }
                }
            }
            return;
        }
        if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => {
                        if let Some(clr) = sc.cheats_clear { clr(sc.ctx); }
                        if let Some(add) = sc.cheat_add {
                            for ch in cheats {
                                let n = to_cstr(&ch.name);
                                let cd = to_cstr(&ch.code);
                                let _ = add(sc.ctx, n.as_ptr(), cd.as_ptr(), if ch.enabled { 1 } else { 0 });
                            }
                        }
                    }
                    LoadedCore::Saturn(sc) => {
                        if let Some(clr) = sc.cheats_clear { clr(sc.ctx); }
                        if let Some(add) = sc.cheat_add {
                            for ch in cheats {
                                let n = to_cstr(&ch.name);
                                let cd = to_cstr(&ch.code);
                                let _ = add(sc.ctx, n.as_ptr(), cd.as_ptr(), if ch.enabled { 1 } else { 0 });
                            }
                        }
                    }
                    LoadedCore::Spectrum(sc) => {
                        if let Some(clr) = sc.cheats_clear { clr(sc.ctx); }
                        if let Some(add) = sc.cheat_add {
                            for ch in cheats {
                                let n = to_cstr(&ch.name);
                                let cd = to_cstr(&ch.code);
                                let _ = add(sc.ctx, n.as_ptr(), cd.as_ptr(), if ch.enabled { 1 } else { 0 });
                            }
                        }
                    }
                    LoadedCore::StormDs(sc) => {
                        if let Some(set_c) = sc.set_cheats {
                            let mut native = Vec::with_capacity(cheats.len());
                            for ch in cheats {
                                let mut entry = StormDsCheatEntry {
                                    name: [0; 64],
                                    enabled: if ch.enabled { 1 } else { 0 },
                                    code_words: [0; 64],
                                    code_word_count: 0,
                                };
                                copy_fixed_str(&mut entry.name, &ch.name);
                                let mut cnt = 0usize;
                                for tok in ch.code.split(|x: char| x.is_whitespace() || x == ':' || x == '-') {
                                    if cnt >= 64 { break; }
                                    if let Ok(w) = u32::from_str_radix(tok.trim(), 16) {
                                        entry.code_words[cnt] = w;
                                        cnt += 1;
                                    }
                                }
                                entry.code_word_count = cnt as i32;
                                native.push(entry);
                            }
                            let _ = set_c(sc.handle, native.as_ptr(), native.len() as i32);
                        }
                    }
                    LoadedCore::Windos(sc) => {
                        if !self.rom_loaded { return; }
                        let is_msx = self.is_windos_msx_active();
                        if !is_msx { if let Some(clr) = sc.dbp_cheat_reset { clr(); } }
                        if is_msx { if let Some(clr) = sc.bmsx_cheat_reset { clr(); } }
                        if !self.hardcore {
                            for (idx, ch) in cheats.iter().enumerate() {
                                if !ch.enabled { continue; }
                                let cd = to_cstr(&ch.code);
                                if !is_msx { if let Some(set_c) = sc.dbp_cheat_set { set_c(idx as u32, ch.enabled, cd.as_ptr()); } }
                                if is_msx { if let Some(set_c) = sc.bmsx_cheat_set { set_c(idx as u32, ch.enabled, cd.as_ptr()); } }
                            }
                        }
                    }
                    LoadedCore::Libretro3ds(lc) => {
                        if !self.rom_loaded { return; }
                        if let Some(clr) = lc.cheat_reset { clr(); }
                        if !self.hardcore {
                            if let Some(set_c) = lc.cheat_set {
                                for (idx, ch) in cheats.iter().enumerate() {
                                    if !ch.enabled { continue; }
                                    let cd = to_cstr(&ch.code);
                                    set_c(idx as u32, ch.enabled, cd.as_ptr());
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fn set_compiler_inner(&self, mode: u32) {
        if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => { if let Some(f) = sc.set_compiler_config { f(sc.ctx, 1, mode as c_int); } }
                    LoadedCore::Saturn(sc) => {
                        if let Some(f) = sc.set_compiler_config {
                            let _ = f(sc.ctx, mode as c_int, 64, 100, 1, 1, 1, 1, 0);
                        } else if let Some(f) = sc.set_compiler_options {
                            let _ = f(sc.ctx, 1, mode as c_int, 100);
                        }
                    }
                    LoadedCore::Spectrum(sc) => { if let Some(f) = sc.set_compiler_mode { f(sc.ctx, mode as c_int); } }
                    LoadedCore::Windos(sc) => { if let Some(f) = sc.set_compiler_mode { f(sc.ctx, mode as i32); } }
                    LoadedCore::StormDs(sc) => {
                        if let Some(f) = sc.set_compiler_block_size {
                            let bs = match mode { 0 => 1, 1 => 8, 2 => 16, _ => 32 };
                            f(sc.handle, bs);
                        }
                    }
                    LoadedCore::Libretro3ds(_) => {}
                }
            }
        }
    }

    fn set_upscale_inner(&self, factor: u32) {
        let clamped = factor.clamp(1, 4) as c_int;
        if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => { if let Some(f) = sc.set_upscale { f(sc.ctx, clamped, if clamped > 1 { 1 } else { 0 }); } }
                    LoadedCore::Spectrum(sc) => { if let Some(f) = sc.set_upscale { f(sc.ctx, clamped, if clamped > 1 { 1 } else { 0 }); } }
                    LoadedCore::Windos(sc) => { if let Some(f) = sc.set_upscale { f(sc.ctx, clamped, if clamped > 1 { 1 } else { 0 }); } }
                    _ => {}
                }
            }
        }
    }

    fn update_telemetry(&self, fps: f32, frame_ms: f32) {
        let (disc_idx, disc_cnt, rewind_f) = if let Some(ref c) = self.core {
            unsafe {
                match c {
                    LoadedCore::Standard(sc) => (
                        0u32,
                        sc.get_disc_count.map(|f| f(sc.ctx).max(1) as u32).unwrap_or(1),
                        sc.rewind_available_frames.map(|f| f(sc.ctx).max(0) as u32).unwrap_or(0),
                    ),
                    LoadedCore::Saturn(sc) => (
                        sc.disc_get_index.map(|f| f(sc.ctx).max(0) as u32).unwrap_or(0),
                        sc.disc_get_count.map(|f| f(sc.ctx).max(1) as u32).unwrap_or(1),
                        sc.rewind_available_frames.map(|f| f(sc.ctx).max(0) as u32).unwrap_or(0),
                    ),
                    LoadedCore::Spectrum(sc) => (0u32, 1u32, sc.rewind_available_frames.map(|f| f(sc.ctx).max(0) as u32).unwrap_or(0)),
                    LoadedCore::Windos(sc) => (0u32, sc.get_disk_count.map(|f| f(sc.ctx).max(1) as u32).unwrap_or(1), self.host_rewind.len()),
                    LoadedCore::StormDs(sc) => (0u32, 1u32, sc.rewind_count),
                    LoadedCore::Libretro3ds(_) => (0u32, 1u32, self.host_rewind.len()),
                }
            }
        } else {
            (0, 1, 0)
        };
        let (plat, sc_cnt, _) = resolve_platform_and_screens(
            spec::SLUG,
            spec::SPEC.has_dual_screen,
            self.current_rom_path.as_deref(),
            self.video_w,
            self.video_h,
            self.single_screen_mode,
        );
        let err = self.last_error.lock().unwrap_or_else(|e| e.into_inner()).clone();
        if let Ok(mut t) = self.telemetry.lock() {
            t.running = self.running_flag.load(Ordering::Relaxed);
            t.paused = self.paused_flag.load(Ordering::Relaxed);
            t.core_loaded = self.loaded_flag.load(Ordering::Relaxed);
            t.active_platform = plat.to_string();
            t.screen_count = sc_cnt;
            t.game_id = self.game_id.clone();
            t.game_title = self.game_title.clone();
            t.fps = fps;
            t.frame_time_ms = frame_ms;
            t.frame_seq = self.frame_seq.load(Ordering::Relaxed);
            t.width = self.video_w as u32;
            t.height = self.video_h as u32;
            t.aspect = self.aspect;
            t.disc_index = disc_idx;
            t.disc_count = disc_cnt;
            t.ra_hardcore = self.hardcore;
            t.rewind_frames = rewind_f;
            t.fast_forward = self.fast_forward;
            t.speed_multiplier = self.fast_forward;
            t.speed_label = format_speed_label(self.fast_forward);
            t.audio_underruns = self.audio.underruns();
            t.audio_fill_ratio = self.audio.fill_ratio();
            t.xinput_connected = self.input.connected_mask();
            t.last_error = err;
        }
    }
}

#[cfg(target_os = "windows")]
fn create_high_res_timer() -> *mut c_void {
    use windows_sys::Win32::System::Threading::{
        CreateWaitableTimerExW, CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS,
    };
    unsafe { CreateWaitableTimerExW(ptr::null(), ptr::null(), CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS) }
}

#[cfg(target_os = "windows")]
fn wait_timer_ns(timer: *mut c_void, remain_ns: i64) {
    use windows_sys::Win32::System::Threading::{SetWaitableTimer, WaitForSingleObject};
    if timer.is_null() {
        thread::sleep(Duration::from_nanos(remain_ns.max(0) as u64));
        return;
    }
    let due_100ns = -(remain_ns / 100).max(1);
    unsafe {
        if SetWaitableTimer(timer, &due_100ns, 0, None, ptr::null(), 0) != 0 {
            let _ = WaitForSingleObject(timer, 50);
        } else {
            thread::sleep(Duration::from_nanos(remain_ns.max(0) as u64));
        }
    }
}

#[cfg(target_os = "windows")]
fn close_timer(timer: *mut c_void) {
    use windows_sys::Win32::Foundation::CloseHandle;
    if !timer.is_null() {
        unsafe { let _ = CloseHandle(timer); }
    }
}

#[cfg(not(target_os = "windows"))]
fn create_high_res_timer() -> *mut c_void { ptr::null_mut() }
#[cfg(not(target_os = "windows"))]
fn wait_timer_ns(_timer: *mut c_void, remain_ns: i64) { thread::sleep(Duration::from_nanos(remain_ns.max(0) as u64)); }
#[cfg(not(target_os = "windows"))]
fn close_timer(_timer: *mut c_void) {}


#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keymap_gcw_includes_plus_and_r3() {
        let mask = remap_keys_for_prefix(input::HKEY_START | input::HKEY_R3, "storm_gcw");
        assert_ne!(mask & (1 << 5), 0);
        assert_ne!(mask & (1 << 15), 0);
        assert_ne!(mask & (1 << 29), 0);
    }

    #[test]
    fn keymap_n64_includes_c_left_and_c_right() {
        let m = remap_keys_for_prefix(input::HKEY_L3 | input::HKEY_L2 | input::HKEY_R2, "storm_n64");
        assert_ne!(m & (1 << 8), 0);
        assert_ne!(m & (1 << 9), 0);
        let m_cleft_only = remap_keys_for_prefix(input::HKEY_R2, "storm_n64");
        assert_ne!(m_cleft_only & (1 << 9), 0);
    }

    #[test]
    fn keymap_gcw_separates_r3_and_z_and_saturn_select_stv() {
        let gcw_r3 = remap_keys_for_prefix(input::HKEY_R3, "storm_gcw");
        assert_ne!(gcw_r3 & (1 << 29), 0);
        assert_eq!(gcw_r3 & (1 << 4), 0);
        let sat = remap_keys_for_prefix(input::HKEY_SELECT | input::HKEY_L2 | input::HKEY_R2, "storm_saturn");
        assert_ne!(sat & (1 << 13), 0);
        assert_ne!(sat & (1 << 10), 0);
        assert_ne!(sat & (1 << 11), 0);
        let (plat, sc, _) = resolve_platform_and_screens("SATURN", false, Some(Path::new("vfremix.zip")), 320, 224, false);
        assert_eq!(plat, "stv");
        assert_eq!(sc, 1);
    }

    #[test]
    fn vb_single_screen_yields_one_screen_and_no_dual_flag() {
        for rom in ["WarioLand.vb", "RedAlarm.vboy"] {
            let (plat, sc, dual_flag) =
                resolve_platform_and_screens("3DS", true, Some(Path::new(rom)), 384, 224, false);
            assert_eq!(plat, "virtual_boy");
            assert_eq!(sc, 1);
            assert!(!dual_flag, "FRAME_FLAG_DUAL_STACKED must not be set for {rom}");
        }
        let (plat_3ds, sc_3ds, dual_3ds) =
            resolve_platform_and_screens("3DS", true, Some(Path::new("Game.3ds")), 400, 480, false);
        assert_eq!(plat_3ds, "3ds");
        assert_eq!(sc_3ds, 2);
        assert!(dual_3ds);
    }

    #[test]
    fn speed_pacing_covers_half_to_max() {
        let presets: &[(f32, &str, u32, bool)] = &[
            (0.5, "0.5X", 1, false),
            (1.0, "1X", 1, false),
            (2.0, "2X", 2, false),
            (3.0, "3X", 3, false),
            (4.0, "4X", 4, false),
            (5.0, "5X", 5, false),
            (6.0, "6X", 6, false),
            (0.0, "MAX", 1, true),
            (16.0, "MAX", 1, true),
        ];
        let base_ns = (1_000_000_000.0 / 60.0f64) as i64;
        for &(raw, label, exp_steps, exp_unthrottled) in presets {
            assert_eq!(format_speed_label(raw), label);
            let (steps, target_ns, unthrottled) = compute_speed_pacing(raw, 60.0);
            assert_eq!(steps, exp_steps);
            assert_eq!(unthrottled, exp_unthrottled);
            if (raw - 0.5).abs() < 0.01 {
                assert!((target_ns - base_ns * 2).abs() <= 2);
            } else if exp_unthrottled {
                assert_eq!(target_ns, 0);
            } else {
                assert_eq!(target_ns, base_ns);
            }
        }
    }
}
