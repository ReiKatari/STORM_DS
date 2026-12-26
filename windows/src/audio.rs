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
    WAVE_FORMAT_PCM,
};
use windows_sys::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoUninitialize, CLSCTX_ALL, COINIT_MULTITHREADED,
};

pub const TARGET_SAMPLE_RATE: u32 = 48_000;
const RING_CAP_FRAMES: usize = 48_000 / 2; // 500ms stereo ring buffer
const HAAS_DELAY_SAMPLES: usize = 512;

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

struct RingState {
    samples: VecDeque<i16>, // interleaved stereo L,R
    dsp: StereoPanoramaDsp,
    resample_phase: f64,
    last_l: f32,
    last_r: f32,
}

pub struct AudioEngine {
    ring: Arc<Mutex<RingState>>,
    stop_flag: Arc<AtomicBool>,
    volume_bits: Arc<AtomicU32>,
    muted: Arc<AtomicBool>,
    panorama_level: Arc<AtomicU8>,
    latency_ms: Arc<AtomicU32>,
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
            resample_phase: 0.0,
            last_l: 0.0,
            last_r: 0.0,
        }));
        let stop_flag = Arc::new(AtomicBool::new(false));
        let volume_bits = Arc::new(AtomicU32::new(volume.clamp(0.0, 2.0).to_bits()));
        let muted_flag = Arc::new(AtomicBool::new(muted));
        let pano = Arc::new(AtomicU8::new(panorama_level.min(12)));
        let lat = Arc::new(AtomicU32::new(latency_ms.clamp(16, 200)));
        let underruns = Arc::new(AtomicU64::new(0));
        let silent_sink = Arc::new(AtomicBool::new(false));

        let r_clone = Arc::clone(&ring);
        let stop_c = Arc::clone(&stop_flag);
        let vol_c = Arc::clone(&volume_bits);
        let mute_c = Arc::clone(&muted_flag);
        let pano_c = Arc::clone(&pano);
        let lat_c = Arc::clone(&lat);
        let ur_c = Arc::clone(&underruns);
        let sink_c = Arc::clone(&silent_sink);

        let jh = thread::Builder::new()
            .name("storm-wasapi-audio".to_string())
            .spawn(move || {
                let res = run_wasapi_loop(r_clone.clone(), stop_c.clone(), vol_c, mute_c, pano_c, lat_c, ur_c);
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
            panorama_level: pano,
            latency_ms: lat,
            underruns,
            silent_sink,
            tap_tx,
            thread: Mutex::new(jh),
        }
    }

    pub fn subscribe_tap(&self) -> tokio::sync::broadcast::Receiver<Arc<Vec<i16>>> {
        self.tap_tx.subscribe()
    }

    pub fn push_interleaved(&self, stereo: &[i16], src_rate: u32) {
        if stereo.is_empty() {
            return;
        }
        if self.tap_tx.receiver_count() > 0 {
            let _ = self.tap_tx.send(Arc::new(stereo.to_vec()));
        }
        let mut g = self.ring.lock().unwrap_or_else(|e| e.into_inner());
        let max_samples = RING_CAP_FRAMES * 2;
        if src_rate == 0 || src_rate == TARGET_SAMPLE_RATE {
            let overflow = (g.samples.len() + stereo.len()).saturating_sub(max_samples);
            if overflow > 0 {
                let aligned = (overflow + 1) & !1;
                let n = aligned.min(g.samples.len());
                g.samples.drain(..n);
            }
            g.samples.extend(stereo.iter().copied());
        } else {
            let in_frames = stereo.len() / 2;
            if in_frames == 0 {
                return;
            }
            let step = src_rate as f64 / TARGET_SAMPLE_RATE as f64;
            let mut pos = g.resample_phase;
            let max_pos = in_frames as f64;
            let est_out = ((max_pos - pos).max(0.0) / step).ceil() as usize + 1;
            let overflow = (g.samples.len() + est_out * 2).saturating_sub(max_samples);
            if overflow > 0 {
                let aligned = (overflow + 1) & !1;
                let n = aligned.min(g.samples.len());
                g.samples.drain(..n);
            }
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
                g.samples.push_back((l0 + (l1 - l0) * frac) as i16);
                g.samples.push_back((r0 + (r1 - r0) * frac) as i16);
                pos += step;
            }
            g.resample_phase = (pos - max_pos).clamp(-1.0, step);
            g.last_l = stereo[(in_frames - 1) * 2] as f32;
            g.last_r = stereo[(in_frames - 1) * 2 + 1] as f32;
        }
    }

    pub fn flush_rewind_audio(&self) {
        let mut g = self.ring.lock().unwrap_or_else(|e| e.into_inner());
        g.samples.clear();
        g.dsp.reset();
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
        (frames as f32 / (RING_CAP_FRAMES as f32 * 0.25)).clamp(0.0, 1.0)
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

fn run_wasapi_loop(
    ring: Arc<Mutex<RingState>>,
    stop_flag: Arc<AtomicBool>,
    volume_bits: Arc<AtomicU32>,
    muted: Arc<AtomicBool>,
    panorama: Arc<AtomicU8>,
    latency_ms: Arc<AtomicU32>,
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

        let fmt = WAVEFORMATEX {
            wFormatTag: WAVE_FORMAT_PCM as u16,
            nChannels: 2,
            nSamplesPerSec: TARGET_SAMPLE_RATE,
            nAvgBytesPerSec: TARGET_SAMPLE_RATE * 4,
            nBlockAlign: 4,
            wBitsPerSample: 16,
            cbSize: 0,
        };
        let req_ms = latency_ms.load(Ordering::Relaxed).max(20) as i64;
        let hns_duration: i64 = req_ms * 10_000;
        let flags = AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;

        let init: unsafe extern "system" fn(*mut c_void, i32, u32, i64, i64, *const WAVEFORMATEX, *const GUID) -> HRESULT =
            std::mem::transmute(*(*(audio_client as *mut ComObj)).vtbl.add(3));
        let hr = init(
            audio_client,
            AUDCLNT_SHAREMODE_SHARED,
            flags,
            hns_duration,
            0,
            &fmt,
            ptr::null(),
        );
        if hr < 0 {
            com_release(audio_client);
            CoUninitialize();
            return Err(());
        }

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

            let is_muted = muted.load(Ordering::Relaxed);
            let vol = f32::from_bits(volume_bits.load(Ordering::Relaxed));
            let pano_lvl = panorama.load(Ordering::Relaxed);
            let out_slice = std::slice::from_raw_parts_mut(data_ptr as *mut i16, avail as usize * 2);

            let mut wrote_any = false;
            let mut had_under = false;
            {
                let mut g = ring.lock().unwrap_or_else(|e| e.into_inner());
                for i in 0..avail as usize {
                    if let (Some(l), Some(r)) = (g.samples.pop_front(), g.samples.pop_front()) {
                        wrote_any = true;
                        if is_muted || vol <= 0.0001 {
                            out_slice[i * 2] = 0;
                            out_slice[i * 2 + 1] = 0;
                        } else {
                            let (pl, pr) = g.dsp.process_frame(l as f32, r as f32, pano_lvl);
                            out_slice[i * 2] = (pl * vol).clamp(i16::MIN as f32, i16::MAX as f32) as i16;
                            out_slice[i * 2 + 1] = (pr * vol).clamp(i16::MIN as f32, i16::MAX as f32) as i16;
                        }
                    } else {
                        out_slice[i * 2] = 0;
                        out_slice[i * 2 + 1] = 0;
                        had_under = true;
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
