#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace storm {
namespace audio {

struct StormStereoPanoramaState {
    float lp_side = 0.0f;
    bool initialized = false;
};

namespace detail {

inline float storm_soft_saturate_sample(float x) {
    // Linear pass-through below 0.85 (-1.4 dBFS) with smooth tanh soft-knee above it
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
    if (rounded < -32768L) return -32768;
    return static_cast<int16_t>(rounded);
}

} // namespace detail

/**
 * Returns calibrated stereo width multiplier for level 0..12:
 *   level 0  -> 1.00x (exact pass-through)
 *   level 1  -> 1.08x
 *   level 6  -> 1.48x
 *   level 12 -> 1.96x
 */
inline float storm_stereo_panorama_width(int level_0_to_12) {
    if (level_0_to_12 <= 0) {
        return 1.0f;
    }
    const int clamped = std::min(level_0_to_12, 12);
    return 1.0f + static_cast<float>(clamped) * 0.08f;
}

/**
 * Applies calibrated stereo width / separation with persistent state, low-frequency mono anchor,
 * and soft-clip knee saturation safety.
 * Level 0 is an exact 1:1 untouched pass-through.
 */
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

    const float width = storm_stereo_panorama_width(level_0_to_12);
    const float safe_sr = (sample_rate_hz > 8000.0f) ? sample_rate_hz : 48000.0f;
    // ~140 Hz one-pole crossover to anchor sub-bass in original stereo/mono center
    const float bass_cutoff_hz = 140.0f;
    const float alpha = 1.0f - std::exp(-6.2831853f * bass_cutoff_hz / safe_sr);

    // Subtle mid attenuation compensation at high levels prevents perceived level jump
    const float mid_gain = 1.0f - 0.03f * ((width - 1.0f) / 0.96f);

    if (!state.initialized && frame_count > 0) {
        const float l0 = static_cast<float>(interleaved_lr[0]) / 32768.0f;
        const float r0 = static_cast<float>(interleaved_lr[1]) / 32768.0f;
        state.lp_side = 0.5f * (l0 - r0);
        state.initialized = true;
    }

    float lp_side = state.lp_side;
    for (size_t i = 0; i < frame_count; ++i) {
        const size_t idx = i * 2;
        const float l = static_cast<float>(interleaved_lr[idx]) / 32768.0f;
        const float r = static_cast<float>(interleaved_lr[idx + 1]) / 32768.0f;

        const float mid = 0.5f * (l + r) * mid_gain;
        const float side = 0.5f * (l - r);

        float widened_side;
        if (mono_bass_anchor) {
            lp_side += alpha * (side - lp_side);
            const float high_side = side - lp_side;
            // Attenuate low-frequency side slightly at high width while widening mid/high band
            const float bass_side_scale = 1.0f - 0.25f * ((width - 1.0f) / 0.96f);
            widened_side = lp_side * bass_side_scale + high_side * width;
        } else {
            widened_side = side * width;
        }

        const float out_l = detail::storm_soft_saturate_sample(mid + widened_side);
        const float out_r = detail::storm_soft_saturate_sample(mid - widened_side);

        interleaved_lr[idx] = detail::storm_float_to_s16(out_l);
        interleaved_lr[idx + 1] = detail::storm_float_to_s16(out_r);
    }
    state.lp_side = lp_side;
}

/**
 * Stateless convenience overload matching the standard Block 22 signature:
 *   level == 0: exact 1:1 untouched audio
 *   level 1..12: 1.08x .. 1.96x calibrated width with mono-bass anchor & soft-clip safety
 */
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
