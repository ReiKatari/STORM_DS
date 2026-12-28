use std::collections::VecDeque;
use std::ffi::c_void;
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, AtomicU8, Ordering};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;

use windows_sys::core::{GUID, HRESULT};
use windows_sys::Win32::Media::Audio::{
    eConsole, eRender, AUDCLNT_BUFFERFLAGS_SILENT, AUDCLNT_SHAREMODE_SHARED,
    AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM, AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY, WAVEFORMATEX,
    WAVEFORMATEXTENSIBLE, WAVE_FORMAT_PCM,
};
use windows_sys::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_ALL,
    COINIT_MULTITHREADED,
};

pub const TARGET_SAMPLE_RATE: u32 = 48_000;
const RING_CAP_FRAMES: usize = 48_000 / 2; // 500ms stereo ring buffer ceiling
const HAAS_DELAY_SAMPLES: usize = 512;
const WAVE_FORMAT_IEEE_FLOAT: u16 = 0x0003;
const WAVE_FORMAT_EXTENSIBLE: u16 = 0xFFFE;

// KSDATAFORMAT_SUBTYPE_PCM: {00000001-0000-0010-8000-00AA00389B71}
const KSDATAFORMAT_SUBTYPE_PCM: GUID = GUID {
    data1: 0x00000001,
    data2: 0x0000,
    data3: 0x0010,
    data4: [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71],
};

// KSDATAFORMAT_SUBTYPE_IEEE_FLOAT: {00000003-0000-0010-8000-00AA00389B71}
const KSDATAFORMAT_SUBTYPE_IEEE_FLOAT: GUID = GUID {
    data1: 0x00000003,
    data2: 0x0000,
    data3: 0x0010,
    data4: [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71],
};

// {BCDE0395-E52F-467C-8E3D-C4579291692E}
const CLSID_MM_DEVICE_ENUMERATOR: GUID = GUID {
    data1: 0xBCDE0395,
    data2: 0xE52F,
    data3: 0x467C,
    data4: [0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E],
};

// {A95664D2-9614-4F35-A746-DE8DB63617E6}
const IID_IMM_DEVICE_ENUMERATOR: GUID = GUID {
    data1: 0xA95664D2,
    data2: 0x9614,
    data3: 0x4F35,
    data4: [0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6],
};

// {1CB9AD4C-DBFA-4C32-B178-C2F568A703B2}
const IID_IAUDIO_CLIENT: GUID = GUID {
    data1: 0x1CB9AD4C,
    data2: 0xDBFA,
    data3: 0x4C32,
    data4: [0xB1, 0x78, 0xC2, 0xF5, 0x68, 0xA7, 0x03, 0xB2],
};

// {F294ACFC-3146-4483-A7BF-ADDCA7C260E2}
const IID_IAUDIO_RENDER_CLIENT: GUID = GUID {
    data1: 0xF294ACFC,
    data2: 0x3146,
    data3: 0x4483,
    data4: [0xA7, 0xBF, 0xAD, 0xDC, 0xA7, 0xC2, 0x60, 0xE2],
};

#[repr(C)]
struct ComObj {
    vtbl: *const *const c_void,
}

unsafe fn com_release(ptr: *mut c_void) {
    if !ptr.is_null() {
        let obj = ptr as *mut ComObj;
        let release: unsafe extern "system" fn(*mut c_void) -> u32 =
            std::mem::transmute(*(*obj).vtbl.add(2));
        let _ = release(ptr);
    }
}

fn guid_eq(a: &GUID, b: &GUID) -> bool {
    a.data1 == b.data1 && a.data2 == b.data2 && a.data3 == b.data3 && a.data4 == b.data4
}

struct StereoPanoramaDsp {
    haas_buf: [f32; HAAS_DELAY_SAMPLES],
    haas_pos: usize,
    ap_x1: f32,
    ap_y1: f32,
}

impl StereoPanoramaDsp {
    fn new() -> Self {
        Self {
            haas_buf: [0.0; HAAS_DELAY_SAMPLES],
            haas_pos: 0,
            ap_x1: 0.0,
            ap_y1: 0.0,
        }
    }

    fn reset(&mut self) {
        self.haas_buf.fill(0.0);
        self.haas_pos = 0;
        self.ap_x1 = 0.0;
        self.ap_y1 = 0.0;
    }

    // Dual-Stage Stereo Panorama DSP (E319):
    // pow(t, 0.68) width curve + 512-sample Haas delay + 1st-order all-pass decorrelator.
    fn process_frame(&mut self, l_in: f32, r_in: f32, level_0_to_12: u8) -> (f32, f32) {
        let level = level_0_to_12.min(12);
        if level == 0 {
            return (l_in, r_in);
        }
        let t = (level as f32 / 12.0).clamp(0.0, 1.0);
        let curve = t.powf(0.68);
        let mid = 0.5 * (l_in + r_in);
        let side = 0.5 * (l_in - r_in);

        let delayed = self.haas_buf[self.haas_pos];
        self.haas_buf[self.haas_pos] = side * (0.45 + 0.55 * curve) + mid * 0.14 * curve;
        self.haas_pos = (self.haas_pos + 1) % HAAS_DELAY_SAMPLES;

        let g = 0.42 * curve;
        let ap_out = -g * delayed + self.ap_x1 + g * self.ap_y1;
        self.ap_x1 = delayed;
        self.ap_y1 = ap_out;

        let side_gain = 1.0 + 0.95 * curve;
        let decorr = ap_out * (0.38 * curve);
        let out_l = mid + side * side_gain + decorr;
        let out_r = mid - side * side_gain - decorr;
        (out_l, out_r)
    }
}

const WSOLA_WIN: usize = 960;
const WSOLA_OVERLAP: usize = 240;
const WSOLA_STEP: usize = WSOLA_WIN - WSOLA_OVERLAP;
const WSOLA_SEARCH: usize = 160;

struct WsolaStretcher {
    in_buf: Vec<i16>,
    tail: Vec<i16>,
    in_pos: f64,
    has_tail: bool,
}

impl WsolaStretcher {
    fn new() -> Self {
        Self {
            in_buf: Vec::with_capacity(16384),
            tail: vec![0; WSOLA_OVERLAP * 2],
            in_pos: 0.0,
            has_tail: false,
        }
    }

    fn reset(&mut self) {
        self.in_buf.clear();
        self.tail.fill(0);
        self.in_pos = 0.0;
        self.has_tail = false;
    }

    fn process(&mut self, stereo_in: &[i16], speed: f32, out: &mut Vec<i16>) {
        out.clear();
        if stereo_in.is_empty() {
            return;
        }
        self.in_buf.extend_from_slice(stereo_in);
        let spd = (speed as f64).clamp(0.25, 6.5);
        let max_buf_frames = (WSOLA_WIN + WSOLA_SEARCH) * 10;
        if self.in_buf.len() / 2 > max_buf_frames {
            let excess = (self.in_buf.len() / 2) - max_buf_frames;
            self.in_buf.drain(..excess * 2);
            self.in_pos = (self.in_pos - excess as f64).max(0.0);
        }

        loop {
            let total_frames = self.in_buf.len() / 2;
            let base = self.in_pos.floor() as usize;
            if base + WSOLA_WIN + WSOLA_SEARCH > total_frames {
                break;
            }
            let best_off = if self.has_tail {
                let mut best_idx = 0usize;
                let mut best_score = i64::MIN;
                for off in (0..=WSOLA_SEARCH).step_by(2) {
                    let mut score = 0i64;
                    let start = (base + off) * 2;
                    for k in (0..WSOLA_OVERLAP).step_by(4) {
                        let tl = self.tail[k * 2] as i64;
                        let cl = self.in_buf[start + k * 2] as i64;
                        let tr = self.tail[k * 2 + 1] as i64;
                        let cr = self.in_buf[start + k * 2 + 1] as i64;
                        score += tl * cl + tr * cr;
                    }
                    if score > best_score {
                        best_score = score;
                        best_idx = off;
                    }
                }
                best_idx
            } else {
                0
            };

            let src_frame = base + best_off;
            for k in 0..WSOLA_OVERLAP {
                let w_in = k as f32 / WSOLA_OVERLAP as f32;
                let w_prev = 1.0 - w_in;
                let si = (src_frame + k) * 2;
                let l = if self.has_tail {
                    self.tail[k * 2] as f32 * w_prev + self.in_buf[si] as f32 * w_in
                } else {
                    self.in_buf[si] as f32
                };
                let r = if self.has_tail {
                    self.tail[k * 2 + 1] as f32 * w_prev + self.in_buf[si + 1] as f32 * w_in
                } else {
                    self.in_buf[si + 1] as f32
                };
                out.push(l.clamp(i16::MIN as f32, i16::MAX as f32) as i16);
                out.push(r.clamp(i16::MIN as f32, i16::MAX as f32) as i16);
            }
            let body_start = (src_frame + WSOLA_OVERLAP) * 2;
            let body_end = (src_frame + WSOLA_STEP) * 2;
            out.extend_from_slice(&self.in_buf[body_start..body_end]);

            let tail_start = (src_frame + WSOLA_STEP) * 2;
            let tail_end = (src_frame + WSOLA_WIN) * 2;
            self.tail.copy_from_slice(&self.in_buf[tail_start..tail_end]);
            self.has_tail = true;

            self.in_pos += (WSOLA_STEP as f64) * spd;
            let drop_frames = self.in_pos.floor() as usize;
            if drop_frames > WSOLA_WIN {
                let d = drop_frames - WSOLA_OVERLAP;
                if d * 2 <= self.in_buf.len() {
                    self.in_buf.drain(..d * 2);
                    self.in_pos -= d as f64;
                }
            }
        }
    }
}

struct RingState {
    samples: VecDeque<i16>, // interleaved stereo L,R at active output rate
    dsp: StereoPanoramaDsp,
    wsola: WsolaStretcher,
    scratch_resamp: Vec<i16>,
    scratch_wsola: Vec<i16>,
    resample_phase: f64,
    last_l: f32,
    last_r: f32,
    prev_out_l: f32,
    prev_out_r: f32,
    fade_in_rem: u16,
}

pub struct AudioEngine {
    ring: Arc<Mutex<RingState>>,
    stop_flag: Arc<AtomicBool>,
    volume_bits: Arc<AtomicU32>,
    muted: Arc<AtomicBool>,
    rewinding: Arc<AtomicBool>,
    panorama_level: Arc<AtomicU8>,
    host_pano_enabled: Arc<AtomicBool>,
    latency_ms: Arc<AtomicU32>,
    target_rate: Arc<AtomicU32>,
    wasapi_rate: Arc<AtomicU32>,
    speed_bits: Arc<AtomicU32>,
    underruns: Arc<AtomicU64>,
    silent_sink: Arc<AtomicBool>,
    tap_tx: tokio::sync::broadcast::Sender<Arc<Vec<i16>>>,
    thread: Mutex<Option<thread::JoinHandle<()>>>,
}

impl AudioEngine {
    pub fn start(volume: f32, muted: bool, latency_ms: u32, panorama_level: u8) -> Self {
        let ring = Arc::new(Mutex::new(RingState {
            samples: VecDeque::with_capacity(RING_CAP_FRAMES * 2),
            dsp: StereoPanoramaDsp::new(),
            wsola: WsolaStretcher::new(),
            scratch_resamp: Vec::with_capacity(8192),
            scratch_wsola: Vec::with_capacity(8192),
            resample_phase: 0.0,
            last_l: 0.0,
            last_r: 0.0,
            prev_out_l: 0.0,
            prev_out_r: 0.0,
            fade_in_rem: 0,
        }));
        let stop_flag = Arc::new(AtomicBool::new(false));
        let volume_bits = Arc::new(AtomicU32::new(volume.clamp(0.0, 2.0).to_bits()));
        let muted_flag = Arc::new(AtomicBool::new(muted));
        let rewinding = Arc::new(AtomicBool::new(false));
        let pano = Arc::new(AtomicU8::new(panorama_level.min(12)));
        let host_pano_enabled = Arc::new(AtomicBool::new(false));
        let lat = Arc::new(AtomicU32::new(latency_ms.clamp(16, 200)));
        let target_rate = Arc::new(AtomicU32::new(TARGET_SAMPLE_RATE));
        let wasapi_rate = Arc::new(AtomicU32::new(TARGET_SAMPLE_RATE));
        let speed_bits = Arc::new(AtomicU32::new(1.0f32.to_bits()));
        let underruns = Arc::new(AtomicU64::new(0));
        let silent_sink = Arc::new(AtomicBool::new(false));

        let r_clone = Arc::clone(&ring);
        let stop_c = Arc::clone(&stop_flag);
        let vol_c = Arc::clone(&volume_bits);
        let mute_c = Arc::clone(&muted_flag);
        let rw_c = Arc::clone(&rewinding);
        let pano_c = Arc::clone(&pano);
        let hp_c = Arc::clone(&host_pano_enabled);
        let lat_c = Arc::clone(&lat);
        let tr_c = Arc::clone(&target_rate);
        let wr_c = Arc::clone(&wasapi_rate);
        let sp_c = Arc::clone(&speed_bits);
        let ur_c = Arc::clone(&underruns);
        let sink_c = Arc::clone(&silent_sink);

        let jh = thread::Builder::new()
            .name("storm-wasapi-audio".to_string())
            .spawn(move || {
                let res = run_wasapi_loop(
                    r_clone.clone(),
                    stop_c.clone(),
                    vol_c,
                    mute_c,
                    rw_c,
                    pano_c,
                    hp_c,
                    lat_c,
                    tr_c,
                    wr_c,
                    sp_c,
                    ur_c,
                );
                if res.is_err() {
                    sink_c.store(true, Ordering::Relaxed);
                    // Graceful headless / no-device silent sink fallback.
                    while !stop_c.load(Ordering::Relaxed) {
                        if let Ok(mut g) = r_clone.lock() {
                            let target = (TARGET_SAMPLE_RATE as usize / 20) * 2;
                            if g.samples.len() > target {
                                let drain = g.samples.len() - target;
                                g.samples.drain(..drain);
                            }
                        }
                        thread::sleep(Duration::from_millis(16));
                    }
                }
            })
            .ok();

        let (tap_tx, _) = tokio::sync::broadcast::channel::<Arc<Vec<i16>>>(64);
        Self {
            ring,
            stop_flag,
            volume_bits,
            muted: muted_flag,
            rewinding,
            panorama_level: pano,
            host_pano_enabled,
            latency_ms: lat,
            target_rate,
            wasapi_rate,
            speed_bits,
            underruns,
            silent_sink,
            tap_tx,
            thread: Mutex::new(jh),
        }
    }

    pub fn subscribe_tap(&self) -> tokio::sync::broadcast::Receiver<Arc<Vec<i16>>> {
        self.tap_tx.subscribe()
    }

    pub fn set_host_panorama_enabled(&self, enabled: bool) {
        self.host_pano_enabled.store(enabled, Ordering::Relaxed);
    }

    pub fn set_target_sample_rate(&self, rate: u32) {
        let valid = if rate == 44_100 { 44_100 } else { 48_000 };
        self.target_rate.store(valid, Ordering::Relaxed);
    }

    pub fn set_speed(&self, speed_mult: f32) {
        self.speed_bits.store(speed_mult.to_bits(), Ordering::Relaxed);
    }

    pub fn set_rewinding(&self, rw: bool) {
        let prev = self.rewinding.swap(rw, Ordering::Relaxed);
        if prev != rw {
            self.flush_rewind_audio();
        }
    }

    #[allow(dead_code)]
    pub fn push_interleaved(&self, stereo: &[i16], src_rate: u32) {
        let spd = f32::from_bits(self.speed_bits.load(Ordering::Relaxed));
        self.push_interleaved_for_speed(stereo, src_rate, spd, false);
    }

    pub fn push_interleaved_for_speed(
        &self,
        stereo: &[i16],
        src_rate: u32,
        speed: f32,
        host_stretch: bool,
    ) {
        if stereo.is_empty() || self.rewinding.load(Ordering::Relaxed) {
            return;
        }
        if self.tap_tx.receiver_count() > 0 {
            let _ = self.tap_tx.send(Arc::new(stereo.to_vec()));
        }
        let is_max = speed <= 0.01 || speed >= 10.0;
        let out_rate = self.wasapi_rate.load(Ordering::Relaxed).max(22_050);

        let mut g = self.ring.lock().unwrap_or_else(|e| e.into_inner());
        let cap_frames = if is_max {
            (out_rate as usize / 20).max(1024) // tight 50ms cap during MAX turbo
        } else {
            (out_rate as usize / 4).max(4096) // 250ms smooth ceiling
        };
        let max_samples = cap_frames * 2;

        // 1. Resample src_rate -> out_rate into scratch_resamp
        let effective_src = if src_rate == 0 { out_rate } else { src_rate };
        let resampled_len = if effective_src == out_rate {
            g.scratch_resamp.clear();
            g.scratch_resamp.extend_from_slice(stereo);
            g.scratch_resamp.len()
        } else {
            let in_frames = stereo.len() / 2;
            if in_frames == 0 {
                return;
            }
            let step = effective_src as f64 / out_rate as f64;
            let mut pos = g.resample_phase;
            let max_pos = in_frames as f64;
            g.scratch_resamp.clear();
            while pos < max_pos {
                let idx = pos.floor() as isize;
                let frac = (pos - pos.floor()) as f32;
                let (l0, r0) = if idx < 0 {
                    (g.last_l, g.last_r)
                } else {
                    let ui = (idx as usize).min(in_frames - 1);
                    (stereo[ui * 2] as f32, stereo[ui * 2 + 1] as f32)
                };
                let idx2 = ((idx + 1).max(0) as usize).min(in_frames - 1);
                let l1 = stereo[idx2 * 2] as f32;
                let r1 = stereo[idx2 * 2 + 1] as f32;
                g.scratch_resamp.push((l0 + (l1 - l0) * frac) as i16);
                g.scratch_resamp.push((r0 + (r1 - r0) * frac) as i16);
                pos += step;
            }
            g.resample_phase = (pos - max_pos).clamp(-1.0, step);
            g.last_l = stereo[(in_frames - 1) * 2] as f32;
            g.last_r = stereo[(in_frames - 1) * 2 + 1] as f32;
            g.scratch_resamp.len()
        };

        if resampled_len == 0 {
            return;
        }

        // 2. Apply speed-aware WSOLA or MAX attenuation without harsh drops
        let RingState {
            ref mut samples,
            ref mut wsola,
            ref scratch_resamp,
            ref mut scratch_wsola,
            ..
        } = *g;

        let to_push: &[i16] = if is_max {
            // Attenuate/decimate cleanly during MAX so WASAPI never buzzes or stalls
            let frames = scratch_resamp.len() / 2;
            let stride = (frames / 256).max(1);
            scratch_wsola.clear();
            for i in (0..frames).step_by(stride) {
                scratch_wsola.push((scratch_resamp[i * 2] as i32 / 8) as i16);
                scratch_wsola.push((scratch_resamp[i * 2 + 1] as i32 / 8) as i16);
            }
            scratch_wsola.as_slice()
        } else if host_stretch && (speed < 0.97 || speed > 1.03) {
            wsola.process(scratch_resamp, speed, scratch_wsola);
            scratch_wsola.as_slice()
        } else {
            if !host_stretch {
                wsola.reset();
            }
            scratch_resamp.as_slice()
        };

        if to_push.is_empty() {
            return;
        }

        let overflow = (samples.len() + to_push.len()).saturating_sub(max_samples);
        if overflow > 0 {
            let aligned = ((overflow + 1) & !1).min(samples.len());
            samples.drain(..aligned);
            // Smooth 32-frame splice ramp on trim boundary to avoid click artifacts
            let ramp = (samples.len() / 2).min(32);
            for i in 0..ramp {
                let s = i as f32 / ramp as f32;
                samples[i * 2] = (samples[i * 2] as f32 * s) as i16;
                samples[i * 2 + 1] = (samples[i * 2 + 1] as f32 * s) as i16;
            }
        }
        samples.extend(to_push.iter().copied());
    }

    pub fn flush_rewind_audio(&self) {
        let mut g = self.ring.lock().unwrap_or_else(|e| e.into_inner());
        g.samples.clear();
        g.dsp.reset();
        g.wsola.reset();
        g.resample_phase = 0.0;
        g.last_l = 0.0;
        g.last_r = 0.0;
        g.prev_out_l = 0.0;
        g.prev_out_r = 0.0;
        g.fade_in_rem = 64;
    }

    pub fn set_volume(&self, vol: f32) {
        self.volume_bits.store(vol.clamp(0.0, 2.0).to_bits(), Ordering::Relaxed);
    }

    pub fn set_muted(&self, muted: bool) {
        self.muted.store(muted, Ordering::Relaxed);
    }

    pub fn set_panorama(&self, level: u8) {
        self.panorama_level.store(level.min(12), Ordering::Relaxed);
    }

    pub fn set_latency_ms(&self, ms: u32) {
        self.latency_ms.store(ms.clamp(16, 200), Ordering::Relaxed);
    }

    pub fn fill_ratio(&self) -> f32 {
        let g = self.ring.lock().unwrap_or_else(|e| e.into_inner());
        let frames = g.samples.len() / 2;
        let out_rate = self.wasapi_rate.load(Ordering::Relaxed).max(22_050);
        (frames as f32 / (out_rate as f32 * 0.125)).clamp(0.0, 1.0)
    }

    pub fn underruns(&self) -> u64 {
        self.underruns.load(Ordering::Relaxed)
    }

    pub fn is_silent_sink(&self) -> bool {
        self.silent_sink.load(Ordering::Relaxed)
    }

    pub fn shutdown(&self) {
        self.stop_flag.store(true, Ordering::Relaxed);
        if let Some(jh) = self.thread.lock().unwrap_or_else(|e| e.into_inner()).take() {
            let _ = jh.join();
        }
    }
}

impl Drop for AudioEngine {
    fn drop(&mut self) {
        self.shutdown();
    }
}

#[derive(Clone, Copy)]
enum WasapiSampleFormat {
    Pcm16,
    Float32,
}

#[allow(clippy::too_many_arguments)]
fn run_wasapi_loop(
    ring: Arc<Mutex<RingState>>,
    stop_flag: Arc<AtomicBool>,
    volume_bits: Arc<AtomicU32>,
    muted: Arc<AtomicBool>,
    rewinding: Arc<AtomicBool>,
    panorama: Arc<AtomicU8>,
    host_pano_enabled: Arc<AtomicBool>,
    latency_ms: Arc<AtomicU32>,
    target_rate: Arc<AtomicU32>,
    wasapi_rate: Arc<AtomicU32>,
    speed_bits: Arc<AtomicU32>,
    underruns: Arc<AtomicU64>,
) -> Result<(), ()> {
    if std::env::var("SDL_AUDIODRIVER").as_deref() == Ok("dummy")
        || std::env::var("STORM_QA_HIDDEN").as_deref() == Ok("1")
        || std::env::var("STORM_QA_SILENT_BG").as_deref() == Ok("1")
    {
        return Err(());
    }
    unsafe {
        let _ = CoInitializeEx(ptr::null(), COINIT_MULTITHREADED as u32);

        let mut enumerator: *mut c_void = ptr::null_mut();
        let hr = CoCreateInstance(
            &CLSID_MM_DEVICE_ENUMERATOR,
            ptr::null_mut(),
            CLSCTX_ALL,
            &IID_IMM_DEVICE_ENUMERATOR,
            &mut enumerator,
        );
        if hr < 0 || enumerator.is_null() {
            CoUninitialize();
            return Err(());
        }

        let get_default: unsafe extern "system" fn(*mut c_void, i32, i32, *mut *mut c_void) -> HRESULT =
            std::mem::transmute(*(*(enumerator as *mut ComObj)).vtbl.add(4));
        let mut device: *mut c_void = ptr::null_mut();
        let hr = get_default(enumerator, eRender, eConsole, &mut device);
        com_release(enumerator);
        if hr < 0 || device.is_null() {
            CoUninitialize();
            return Err(());
        }

        let activate: unsafe extern "system" fn(*mut c_void, *const GUID, u32, *mut c_void, *mut *mut c_void) -> HRESULT =
            std::mem::transmute(*(*(device as *mut ComObj)).vtbl.add(3));
        let mut audio_client: *mut c_void = ptr::null_mut();
        let hr = activate(device, &IID_IAUDIO_CLIENT, CLSCTX_ALL, ptr::null_mut(), &mut audio_client);
        com_release(device);
        if hr < 0 || audio_client.is_null() {
            CoUninitialize();
            return Err(());
        }

        let init: unsafe extern "system" fn(*mut c_void, i32, u32, i64, i64, *const WAVEFORMATEX, *const GUID) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(3));
        let get_mix_fmt: unsafe extern "system" fn(*mut c_void, *mut *mut WAVEFORMATEX) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(8));

        let req_ms = latency_ms.load(Ordering::Relaxed).max(20) as i64;
        let hns_duration: i64 = req_ms * 10_000;
        let pref_rate = target_rate.load(Ordering::Relaxed).clamp(22_050, 192_000);

        let mut chosen_fmt = WasapiSampleFormat::Pcm16;
        let mut chosen_channels: u16 = 2;
        let mut chosen_rate: u32 = pref_rate;
        let mut initialized = false;

        // P2-PF01: Query GetMixFormat first and negotiate native IEEE float or PCM
        let mut mix_ptr: *mut WAVEFORMATEX = ptr::null_mut();
        if get_mix_fmt(audio_client, &mut mix_ptr) >= 0 && !mix_ptr.is_null() {
            let mix = &*mix_ptr;
            let tag = mix.wFormatTag;
            let ch = mix.nChannels;
            let sr = mix.nSamplesPerSec;
            let bits = mix.wBitsPerSample;

            let mut mix_kind: Option<WasapiSampleFormat> = None;
            if tag == WAVE_FORMAT_IEEE_FLOAT && bits == 32 && ch >= 2 {
                mix_kind = Some(WasapiSampleFormat::Float32);
            } else if tag == WAVE_FORMAT_PCM as u16 && bits == 16 && ch >= 2 {
                mix_kind = Some(WasapiSampleFormat::Pcm16);
            } else if tag == WAVE_FORMAT_EXTENSIBLE && mix.cbSize >= 22 {
                let ext = &*(mix_ptr as *const WAVEFORMATEXTENSIBLE);
                let sub = std::ptr::addr_of!(ext.SubFormat).read_unaligned();
                if guid_eq(&sub, &KSDATAFORMAT_SUBTYPE_IEEE_FLOAT) && bits == 32 && ch >= 2 {
                    mix_kind = Some(WasapiSampleFormat::Float32);
                } else if guid_eq(&sub, &KSDATAFORMAT_SUBTYPE_PCM) && bits == 16 && ch >= 2 {
                    mix_kind = Some(WasapiSampleFormat::Pcm16);
                }
            }

            if let Some(kind) = mix_kind {
                if init(
                    audio_client,
                    AUDCLNT_SHAREMODE_SHARED,
                    0,
                    hns_duration,
                    0,
                    mix_ptr,
                    ptr::null(),
                ) >= 0
                {
                    chosen_fmt = kind;
                    chosen_channels = ch;
                    chosen_rate = sr;
                    initialized = true;
                }
            }
            CoTaskMemFree(mix_ptr as *const c_void);
        }

        // Fallback 1: Stereo IEEE Float 32-bit with autoconvert
        if !initialized {
            let float_fmt = WAVEFORMATEX {
                wFormatTag: WAVE_FORMAT_IEEE_FLOAT,
                nChannels: 2,
                nSamplesPerSec: pref_rate,
                nAvgBytesPerSec: pref_rate * 8,
                nBlockAlign: 8,
                wBitsPerSample: 32,
                cbSize: 0,
            };
            let flags = AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
            if init(
                audio_client,
                AUDCLNT_SHAREMODE_SHARED,
                flags,
                hns_duration,
                0,
                &float_fmt,
                ptr::null(),
            ) >= 0
            {
                chosen_fmt = WasapiSampleFormat::Float32;
                chosen_channels = 2;
                chosen_rate = pref_rate;
                initialized = true;
            }
        }

        // Fallback 2: Stereo PCM 16-bit with autoconvert
        if !initialized {
            let pcm_fmt = WAVEFORMATEX {
                wFormatTag: WAVE_FORMAT_PCM as u16,
                nChannels: 2,
                nSamplesPerSec: pref_rate,
                nAvgBytesPerSec: pref_rate * 4,
                nBlockAlign: 4,
                wBitsPerSample: 16,
                cbSize: 0,
            };
            let flags = AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
            if init(
                audio_client,
                AUDCLNT_SHAREMODE_SHARED,
                flags,
                hns_duration,
                0,
                &pcm_fmt,
                ptr::null(),
            ) < 0
            {
                com_release(audio_client);
                CoUninitialize();
                return Err(());
            }
            chosen_fmt = WasapiSampleFormat::Pcm16;
            chosen_channels = 2;
            chosen_rate = pref_rate;
        }

        wasapi_rate.store(chosen_rate.max(22_050), Ordering::Relaxed);

        let get_buf_size: unsafe extern "system" fn(*mut c_void, *mut u32) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(4));
        let mut buf_frames: u32 = 0;
        if get_buf_size(audio_client, &mut buf_frames) < 0 || buf_frames == 0 {
            com_release(audio_client);
            CoUninitialize();
            return Err(());
        }

        let get_service: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(14));
        let mut render_client: *mut c_void = ptr::null_mut();
        if get_service(audio_client, &IID_IAUDIO_RENDER_CLIENT, &mut render_client) < 0
            || render_client.is_null()
        {
            com_release(audio_client);
            CoUninitialize();
            return Err(());
        }

        let start: unsafe extern "system" fn(*mut c_void) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(10));
        let stop: unsafe extern "system" fn(*mut c_void) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(11));
        let get_padding: unsafe extern "system" fn(*mut c_void, *mut u32) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(6));
        let get_buffer: unsafe extern "system" fn(*mut c_void, u32, *mut *mut u8) -> HRESULT =
            std::mem::transmute(*(*(render_client as *mut ComObj)).vtbl.add(3));
        let release_buffer: unsafe extern "system" fn(*mut c_void, u32, u32) -> HRESULT =
            std::mem::transmute(*(*(render_client as *mut ComObj)).vtbl.add(4));

        if start(audio_client) < 0 {
            com_release(render_client);
            com_release(audio_client);
            CoUninitialize();
            return Err(());
        }

        while !stop_flag.load(Ordering::Relaxed) {
            let mut padding: u32 = 0;
            if get_padding(audio_client, &mut padding) < 0 {
                break;
            }
            let avail = buf_frames.saturating_sub(padding);
            if avail == 0 {
                thread::sleep(Duration::from_millis(2));
                continue;
            }

            let mut data_ptr: *mut u8 = ptr::null_mut();
            if get_buffer(render_client, avail, &mut data_ptr) < 0 || data_ptr.is_null() {
                thread::sleep(Duration::from_millis(2));
                continue;
            }

            let spd = f32::from_bits(speed_bits.load(Ordering::Relaxed));
            let is_max = spd <= 0.01 || spd >= 10.0;
            let is_muted = muted.load(Ordering::Relaxed) || rewinding.load(Ordering::Relaxed) || is_max;
            let vol = f32::from_bits(volume_bits.load(Ordering::Relaxed));
            let pano_lvl = if host_pano_enabled.load(Ordering::Relaxed) {
                panorama.load(Ordering::Relaxed)
            } else {
                0
            };
            let ch = chosen_channels.max(2) as usize;

            let mut wrote_any = false;
            let mut had_under = false;
            {
                let mut g = ring.lock().unwrap_or_else(|e| e.into_inner());
                for i in 0..avail as usize {
                    let (out_l, out_r) = if let (Some(l), Some(r)) = (g.samples.pop_front(), g.samples.pop_front()) {
                        wrote_any = true;
                        if is_muted || vol <= 0.0001 {
                            g.prev_out_l *= 0.85;
                            g.prev_out_r *= 0.85;
                            (g.prev_out_l, g.prev_out_r)
                        } else {
                            let (pl, pr) = if pano_lvl > 0 {
                                g.dsp.process_frame(l as f32, r as f32, pano_lvl)
                            } else {
                                (l as f32, r as f32)
                            };
                            let fade = if g.fade_in_rem > 0 {
                                let f = 1.0 - (g.fade_in_rem as f32 / 64.0);
                                g.fade_in_rem -= 1;
                                f
                            } else {
                                1.0
                            };
                            let sl = (pl * vol * fade).clamp(i16::MIN as f32, i16::MAX as f32);
                            let sr = (pr * vol * fade).clamp(i16::MIN as f32, i16::MAX as f32);
                            g.prev_out_l = sl;
                            g.prev_out_r = sr;
                            (sl, sr)
                        }
                    } else {
                        had_under = true;
                        g.prev_out_l *= 0.90;
                        g.prev_out_r *= 0.90;
                        (g.prev_out_l, g.prev_out_r)
                    };

                    match chosen_fmt {
                        WasapiSampleFormat::Float32 => {
                            let out_slice = std::slice::from_raw_parts_mut(data_ptr as *mut f32, avail as usize * ch);
                            let fl = (out_l / 32768.0).clamp(-1.0, 1.0);
                            let fr = (out_r / 32768.0).clamp(-1.0, 1.0);
                            out_slice[i * ch] = fl;
                            out_slice[i * ch + 1] = fr;
                            for extra in 2..ch {
                                out_slice[i * ch + extra] = 0.0;
                            }
                        }
                        WasapiSampleFormat::Pcm16 => {
                            let out_slice = std::slice::from_raw_parts_mut(data_ptr as *mut i16, avail as usize * ch);
                            out_slice[i * ch] = out_l.clamp(i16::MIN as f32, i16::MAX as f32) as i16;
                            out_slice[i * ch + 1] = out_r.clamp(i16::MIN as f32, i16::MAX as f32) as i16;
                            for extra in 2..ch {
                                out_slice[i * ch + extra] = 0;
                            }
                        }
                    }
                }
            }
            if had_under && wrote_any {
                underruns.fetch_add(1, Ordering::Relaxed);
            }
            let flag = if wrote_any && !is_muted {
                0
            } else {
                AUDCLNT_BUFFERFLAGS_SILENT as u32
            };
            let _ = release_buffer(render_client, avail, flag);
            thread::sleep(Duration::from_millis(3));
        }

        let _ = stop(audio_client);
        com_release(render_client);
        com_release(audio_client);
        CoUninitialize();
        Ok(())
    }
}
