#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace storm {
namespace audio {

struct StormStereoPanoramaState {
    static constexpr size_t kDelayBufferSize = 512;
    static constexpr size_t kDelayBufferMask = kDelayBufferSize - 1;

    // Stage 1: mono-bass anchor LP state for M/S side channel (125 Hz)
    float lp_side = 0.0f;
    // Stage 2: dual-tap Haas pseudo-stereo decorrelator HP (150 Hz) + 2-stage all-pass + 512-sample delay
    float lp_mid = 0.0f;
    float ap1_x = 0.0f;
    float ap1_y = 0.0f;
    float ap2_x = 0.0f;
    float ap2_y = 0.0f;
    float delay_buf[kDelayBufferSize] = {};
    uint32_t delay_pos = 0;
    float sample_rate_hz = 48000.0f;
    float last_sample_rate = -1.0f;
    float cached_alpha_bass = 0.0f;
    float cached_alpha_mid_hp = 0.0f;
    int cached_delay_samples = 86;
    int cached_delay_long_samples = 211;
    bool initialized = false;

    inline void ensure_coeffs(float safe_sr) {
        if (std::fabs(safe_sr - last_sample_rate) > 0.5f || cached_alpha_bass == 0.0f) {
            last_sample_rate = safe_sr;
            sample_rate_hz = safe_sr;
            cached_alpha_bass = 1.0f - std::exp(-6.2831853f * 125.0f / safe_sr);
            cached_alpha_mid_hp = 1.0f - std::exp(-6.2831853f * 150.0f / safe_sr);
            const int short_tap = static_cast<int>(std::lround(86.0f * (safe_sr / 48000.0f)));
            const int long_tap = static_cast<int>(std::lround(211.0f * (safe_sr / 48000.0f)));
            cached_delay_samples = std::max(8, std::min(220, short_tap));
            cached_delay_long_samples = std::max(16, std::min(480, long_tap));
        }
    }

    inline void ensure_coefficients(float sr_hz) { ensure_coeffs(sr_hz); }
    inline void update_cached_coeffs(float sr_hz) { ensure_coeffs(sr_hz); }

    inline void reset() {
        lp_side = 0.0f;
        lp_mid = 0.0f;
        ap1_x = 0.0f;
        ap1_y = 0.0f;
        ap2_x = 0.0f;
        ap2_y = 0.0f;
        std::memset(delay_buf, 0, sizeof(delay_buf));
        delay_pos = 0;
        initialized = false;
    }

    inline void set_sample_rate(float sr_hz) {
        const float clamped = (sr_hz > 8000.0f && sr_hz <= 384000.0f) ? sr_hz : 48000.0f;
        if (std::fabs(clamped - sample_rate_hz) > 1.0f || std::fabs(clamped - last_sample_rate) > 0.5f) {
            reset();
            ensure_coeffs(clamped);
        }
    }
};

namespace detail {

inline float storm_soft_saturate_sample(float x) {
    // Soft-knee limiter: linear pass-through below 0.85 (-1.4 dBFS) with smooth tanh knee above it
    const float abs_x = std::fabs(x);
    if (abs_x <= 0.85f) {
        return x;
    }
    const float sign = (x < 0.0f) ? -1.0f : 1.0f;
    const float excess = (abs_x - 0.85f) / 0.15f;
    const float compressed = 0.85f + 0.15f * std::tanh(excess);
    return sign * std::min(compressed, 0.9999f);
}

inline int16_t storm_float_to_s16(float x) {
    const float clamped = std::max(-1.0f, std::min(1.0f, x));
    const long rounded = std::lround(clamped * 32767.0f);
    if (rounded > 32767L) return 32767;
    if (rounded < -32767L) return -32767;
    return static_cast<int16_t>(rounded);
}

inline int storm_stereo_delay_samples(float sample_rate_hz) {
    const int rounded = static_cast<int>(std::lround(86.0f * (sample_rate_hz / 48000.0f)));
    return std::max(8, std::min(220, rounded));
}

inline int storm_stereo_delay_long_samples(float sample_rate_hz) {
    const int rounded = static_cast<int>(std::lround(211.0f * (sample_rate_hz / 48000.0f)));
    return std::max(16, std::min(480, rounded));
}

inline void storm_process_dual_stage_frame(
    float l,
    float r,
    float width,
    float pseudo_gain,
    float mid_scale,
    float alpha_bass,
    float alpha_mid_hp,
    float bass_side_scale,
    int delay_samples,
    int delay_long_samples,
    bool mono_bass_anchor,
    StormStereoPanoramaState& state,
    float& out_l,
    float& out_r
) {
    const float mid = 0.5f * (l + r);
    const float side = 0.5f * (l - r);

    // Stage 1: Aggressive True-Stereo M/S widener with 125 Hz mono-bass anchor
    float widened_side;
    if (mono_bass_anchor) {
        state.lp_side += alpha_bass * (side - state.lp_side);
        const float high_side = side - state.lp_side;
        widened_side = state.lp_side * bass_side_scale + high_side * width;
    } else {
        widened_side = side * width;
    }

    // Stage 2: Mono-compatible dual-tap Haas pseudo-stereo decorrelator (HP >150 Hz + 2-stage all-pass)
    state.lp_mid += alpha_mid_hp * (mid - state.lp_mid);
    const float mid_high = mid - state.lp_mid;

    const uint32_t wpos = state.delay_pos;
    constexpr uint32_t kMask = static_cast<uint32_t>(StormStereoPanoramaState::kDelayBufferMask);
    constexpr uint32_t kSize = static_cast<uint32_t>(StormStereoPanoramaState::kDelayBufferSize);
    const uint32_t rpos_short = (wpos + kSize - static_cast<uint32_t>(delay_samples)) & kMask;
    const uint32_t rpos_long = (wpos + kSize - static_cast<uint32_t>(delay_long_samples)) & kMask;
    const float delayed_short = state.delay_buf[rpos_short];
    const float delayed_long = state.delay_buf[rpos_long];
    state.delay_buf[wpos] = mid_high;
    state.delay_pos = (wpos + 1u) & kMask;

    // Two cascaded first-order all-pass filters on short tap
    constexpr float kAp1 = 0.65f;
    constexpr float kAp2 = -0.54f;
    const float ap1_out = -kAp1 * delayed_short + state.ap1_x + kAp1 * state.ap1_y;
    state.ap1_x = delayed_short;
    state.ap1_y = ap1_out;

    const float ap2_out = -kAp2 * ap1_out + state.ap2_x + kAp2 * state.ap2_y;
    state.ap2_x = ap1_out;
    state.ap2_y = ap2_out;

    const float decorr = 0.72f * ap2_out - 0.42f * delayed_long;

    // Equal and opposite side injection (+total_side to L, -total_side to R) preserves mono compatibility
    const float mid_out = mid * mid_scale;
    const float total_side = widened_side + decorr * pseudo_gain;

    out_l = storm_soft_saturate_sample(mid_out + total_side);
    out_r = storm_soft_saturate_sample(mid_out - total_side);
}

} // namespace detail

inline float storm_stereo_panorama_curve(int level_0_to_12) {
    if (level_0_to_12 <= 0) {
        return 0.0f;
    }
    const float t = static_cast<float>(std::min(level_0_to_12, 12)) / 12.0f;
    return std::pow(t, 0.68f);
}

/**
 * Concave perceptual Stage-1 M/S high-band width multiplier (E319):
 *   level 0  -> 1.00x (bit-exact pass-through)
 *   level 1  -> 1.52x
 *   level 3  -> 2.09x
 *   level 6  -> 2.75x
 *   level 12 -> 3.80x
 */
inline float storm_stereo_panorama_width(int level_0_to_12) {
    if (level_0_to_12 <= 0) {
        return 1.0f;
    }
    return 1.0f + 2.80f * storm_stereo_panorama_curve(level_0_to_12);
}

/**
 * Concave perceptual Stage-2 dual-tap Haas decorrelator gain (E319):
 *   level 0  -> 0.000
 *   level 1  -> 0.177
 *   level 3  -> 0.374
 *   level 6  -> 0.600
 *   level 12 -> 0.960
 */
inline float storm_stereo_panorama_pseudo_gain(int level_0_to_12) {
    if (level_0_to_12 <= 0) {
        return 0.0f;
    }
    return 0.96f * storm_stereo_panorama_curve(level_0_to_12);
}

inline void storm_apply_stereo_panorama_f32(
    float* interleaved_lr,
    size_t frame_count,
    int level_0_to_12,
    StormStereoPanoramaState& state,
    float sample_rate_hz = 48000.0f,
    bool mono_bass_anchor = true
) {
    if (!interleaved_lr || frame_count == 0 || level_0_to_12 <= 0) {
        return;
    }

    const int clamped = std::min(level_0_to_12, 12);
    const float safe_sr = (sample_rate_hz > 8000.0f && sample_rate_hz <= 384000.0f) ? sample_rate_hz : 48000.0f;
    state.ensure_coeffs(safe_sr);

    const float e = storm_stereo_panorama_curve(clamped);
    const float width = 1.0f + 2.80f * e;
    const float pseudo_gain = 0.96f * e;
    const float mid_scale = 1.0f - 0.08f * e;
    const float alpha_bass = state.cached_alpha_bass;
    const float alpha_mid_hp = state.cached_alpha_mid_hp;
    const float bass_side_scale = 1.0f - 0.45f * e;
    const int delay_samples = state.cached_delay_samples;
    const int delay_long_samples = state.cached_delay_long_samples;

    if (!state.initialized) {
        const float l0 = interleaved_lr[0];
        const float r0 = interleaved_lr[1];
        state.lp_side = 0.5f * (l0 - r0);
        state.lp_mid = 0.5f * (l0 + r0);
        state.initialized = true;
    }

    for (size_t i = 0; i < frame_count; ++i) {
        const size_t idx = i * 2;
        float out_l = 0.0f;
        float out_r = 0.0f;
        detail::storm_process_dual_stage_frame(
            interleaved_lr[idx],
            interleaved_lr[idx + 1],
            width,
            pseudo_gain,
            mid_scale,
            alpha_bass,
            alpha_mid_hp,
            bass_side_scale,
            delay_samples,
            delay_long_samples,
            mono_bass_anchor,
            state,
            out_l,
            out_r
        );
        interleaved_lr[idx] = out_l;
        interleaved_lr[idx + 1] = out_r;
    }
}

inline void storm_apply_stereo_panorama_f32(
    float* interleaved_lr,
    size_t frame_count,
    int level_0_to_12
) {
    if (!interleaved_lr || frame_count == 0 || level_0_to_12 <= 0) {
        return;
    }
    StormStereoPanoramaState local_state;
    storm_apply_stereo_panorama_f32(interleaved_lr, frame_count, level_0_to_12, local_state, 48000.0f, true);
}

inline void storm_apply_stereo_panorama_s16(
    int16_t* interleaved_lr,
    size_t frame_count,
    int level_0_to_12,
    StormStereoPanoramaState& state,
    float sample_rate_hz = 48000.0f,
    bool mono_bass_anchor = true
) {
    if (!interleaved_lr || frame_count == 0 || level_0_to_12 <= 0) {
        return;
    }

    const int clamped = std::min(level_0_to_12, 12);
    const float safe_sr = (sample_rate_hz > 8000.0f && sample_rate_hz <= 384000.0f) ? sample_rate_hz : 48000.0f;
    state.ensure_coeffs(safe_sr);

    const float e = storm_stereo_panorama_curve(clamped);
    const float width = 1.0f + 2.80f * e;
    const float pseudo_gain = 0.96f * e;
    const float mid_scale = 1.0f - 0.08f * e;
    const float alpha_bass = state.cached_alpha_bass;
    const float alpha_mid_hp = state.cached_alpha_mid_hp;
    const float bass_side_scale = 1.0f - 0.45f * e;
    const int delay_samples = state.cached_delay_samples;
    const int delay_long_samples = state.cached_delay_long_samples;

    if (!state.initialized) {
        const float l0 = static_cast<float>(interleaved_lr[0]) / 32768.0f;
        const float r0 = static_cast<float>(interleaved_lr[1]) / 32768.0f;
        state.lp_side = 0.5f * (l0 - r0);
        state.lp_mid = 0.5f * (l0 + r0);
        state.initialized = true;
    }

    for (size_t i = 0; i < frame_count; ++i) {
        const size_t idx = i * 2;
        const float l = static_cast<float>(interleaved_lr[idx]) / 32768.0f;
        const float r = static_cast<float>(interleaved_lr[idx + 1]) / 32768.0f;
        float out_l = 0.0f;
        float out_r = 0.0f;
        detail::storm_process_dual_stage_frame(
            l,
            r,
            width,
            pseudo_gain,
            mid_scale,
            alpha_bass,
            alpha_mid_hp,
            bass_side_scale,
            delay_samples,
            delay_long_samples,
            mono_bass_anchor,
            state,
            out_l,
            out_r
        );
        interleaved_lr[idx] = detail::storm_float_to_s16(out_l);
        interleaved_lr[idx + 1] = detail::storm_float_to_s16(out_r);
    }
}

inline void storm_apply_stereo_panorama_s16(
    int16_t* interleaved_lr,
    size_t frame_count,
    int level_0_to_12
) {
    if (!interleaved_lr || frame_count == 0 || level_0_to_12 <= 0) {
        return;
    }
    StormStereoPanoramaState local_state;
    storm_apply_stereo_panorama_s16(
        interleaved_lr,
        frame_count,
        level_0_to_12,
        local_state,
        48000.0f,
        true
    );
}

/**
 * Computes safe Oboe buffer size in frames:
 *   6 ms @ 48kHz  -> 288 frames
 *   12 ms @ 48kHz -> 576 frames
 * Clamped to std::max(requested, frames_per_burst * 2) on normal/high-end devices,
 * and automatically bumped to frames_per_burst * 3 (or * 4 under sustained underruns)
 * when underrun counter spikes.
 */
inline int storm_compute_safe_oboe_buffer_frames(
    int latency_ms,
    int sample_rate,
    int frames_per_burst,
    bool is_low_end_or_mali,
    int recent_underrun_delta = 0
) {
    const int safe_rate = (sample_rate > 8000) ? sample_rate : 48000;
    const int safe_burst = (frames_per_burst > 0) ? frames_per_burst : 192;
    const int safe_ms = std::max(4, latency_ms);

    const int requested = static_cast<int>(
        (static_cast<int64_t>(safe_rate) * safe_ms + 999LL) / 1000LL
    );

    const bool underrun_spike =
        (recent_underrun_delta >= 2) || (is_low_end_or_mali && recent_underrun_delta >= 1);
    const int burst_mult = underrun_spike ? 3 : 2;
    const int extra_bump = (recent_underrun_delta >= 6) ? safe_burst : 0;

    const int floor_frames = safe_burst * burst_mult + extra_bump;
    return std::max(requested, floor_frames);
}

/**
 * Tracks live Oboe xRunCount deltas and provides automatic underrun bump protection.
 */
struct StormOboeUnderrunGuard {
    int last_xrun_count = 0;
    int active_bump_bursts = 0;
    int clean_callbacks = 0;

    inline int update_and_compute_frames(
        int latency_ms,
        int sample_rate,
        int frames_per_burst,
        bool is_low_end_or_mali,
        int current_xrun_count
    ) {
        const int delta = (current_xrun_count > last_xrun_count)
            ? (current_xrun_count - last_xrun_count)
            : 0;
        last_xrun_count = std::max(last_xrun_count, current_xrun_count);

        if (delta > 0) {
            active_bump_bursts = std::min(active_bump_bursts + delta, 3);
            clean_callbacks = 0;
        } else {
            ++clean_callbacks;
            if (clean_callbacks >= 240 && active_bump_bursts > 0) {
                --active_bump_bursts;
                clean_callbacks = 0;
            }
        }

        const int effective_delta = (active_bump_bursts > 0) ? std::max(delta, 2) : delta;
        return storm_compute_safe_oboe_buffer_frames(
            latency_ms,
            sample_rate,
            frames_per_burst,
            is_low_end_or_mali,
            effective_delta
        );
    }
};

/**
 * Computes how many oldest frames must be dropped from a ring buffer to keep queued
 * latency strictly bounded (default high watermark: 96 ms, trim target: 48 ms).
 */
inline size_t storm_compute_ring_overrun_drop_frames(
    size_t queued_frames,
    int sample_rate,
    int max_latency_ms = 96,
    int target_latency_ms = 48
) {
    const int safe_rate = (sample_rate > 8000) ? sample_rate : 48000;
    const int clamped_max_ms = std::max(60, std::min(120, max_latency_ms));
    const int clamped_target_ms = std::max(12, std::min(clamped_max_ms - 8, target_latency_ms));

    const size_t high_watermark = static_cast<size_t>(
        (static_cast<int64_t>(safe_rate) * clamped_max_ms) / 1000LL
    );
    if (queued_frames <= high_watermark) {
        return 0;
    }

    const size_t target_frames = static_cast<size_t>(
        (static_cast<int64_t>(safe_rate) * clamped_target_ms) / 1000LL
    );
    return (queued_frames > target_frames) ? (queued_frames - target_frames) : 0;
}

/**
 * Trims ring-buffer overrun using a custom advance callback: advance_read_frames(drop_frames).
 * Returns the number of dropped frames.
 */
template <typename AdvanceReadFn>
inline size_t storm_trim_ring_overrun(
    size_t queued_frames,
    int sample_rate,
    int max_latency_ms,
    int target_latency_ms,
    AdvanceReadFn&& advance_read_frames
) {
    const size_t drop = storm_compute_ring_overrun_drop_frames(
        queued_frames,
        sample_rate,
        max_latency_ms,
        target_latency_ms
    );
    if (drop > 0) {
        advance_read_frames(drop);
    }
    return drop;
}

/**
 * Trims ring-buffer overrun directly on modular [0, capacity_frames) read/write indices.
 * Returns the number of dropped frames.
 */
inline size_t storm_trim_ring_overrun(
    size_t& read_pos,
    size_t write_pos,
    size_t capacity_frames,
    int sample_rate,
    int max_latency_ms = 96,
    int target_latency_ms = 48
) {
    if (capacity_frames == 0) {
        return 0;
    }
    const size_t queued = (write_pos >= read_pos)
        ? (write_pos - read_pos)
        : (capacity_frames - read_pos + write_pos);
    const size_t drop = storm_compute_ring_overrun_drop_frames(
        queued,
        sample_rate,
        max_latency_ms,
        target_latency_ms
    );
    if (drop > 0) {
        read_pos = (read_pos + drop) % capacity_frames;
    }
    return drop;
}

/**
 * Atomic read-index overload for lock-free single-producer/single-consumer ring buffers.
 */
inline size_t storm_trim_ring_overrun(
    std::atomic<size_t>& read_pos,
    size_t write_pos,
    size_t capacity_frames,
    int sample_rate,
    int max_latency_ms = 96,
    int target_latency_ms = 48
) {
    if (capacity_frames == 0) {
        return 0;
    }
    const size_t cur_read = read_pos.load(std::memory_order_acquire);
    const size_t queued = (write_pos >= cur_read)
        ? (write_pos - cur_read)
        : (capacity_frames - cur_read + write_pos);
    const size_t drop = storm_compute_ring_overrun_drop_frames(
        queued,
        sample_rate,
        max_latency_ms,
        target_latency_ms
    );
    if (drop > 0) {
        read_pos.store((cur_read + drop) % capacity_frames, std::memory_order_release);
    }
    return drop;
}

} // namespace audio
} // namespace storm
