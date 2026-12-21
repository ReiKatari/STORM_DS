/*
    Copyright 2016-2025 Arisotura

    This file is part of melonDS.

    melonDS is free software: you can redistribute it and/or modify it under
    the terms of the GNU General Public License as published by the Free
    Software Foundation, either version 3 of the License, or (at your option)
    any later version.

    melonDS is distributed in the hope that it will be useful, but WITHOUT ANY
    WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
    FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

    You should have received a copy of the GNU General Public License along
    with melonDS. If not, see http://www.gnu.org/licenses/.
*/

#include "RewindManager.h"
#include <algorithm>
#include <cstring>
#include <list>
#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#elif defined(__x86_64__) || defined(_M_X64) || defined(__SSE2__)
#include <emmintrin.h>
#endif

namespace melonDS
{

const int FRAMES_PER_SECOND = 60;

RewindManager::RewindManager(bool enabled, int rewindLengthSeconds, int rewindCapturingIntervalSeconds, size_t rewindBufferSize, size_t screenshotBufferSize) :
    Enabled(enabled),
    RewindLengthSeconds(rewindLengthSeconds),
    RewindCapturingIntervalSeconds(rewindCapturingIntervalSeconds),
    SavestateBufferSize(static_cast<u32>(rewindBufferSize)),
    ScreenshotBufferSize(static_cast<u32>(screenshotBufferSize))
{
}

RewindManager::~RewindManager()
{
    Reset();
}

void RewindManager::UpdateRewindSettings(bool enabled, int rewindLengthSeconds, int rewindCapturingIntervalSeconds)
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    RewindLengthSeconds = rewindLengthSeconds;
    RewindCapturingIntervalSeconds = rewindCapturingIntervalSeconds;

    if (Enabled)
    {
        if (!enabled || RewindWindowSize() <= 0)
        {
            for (const auto& state : RewindWindow)
                DeleteRewindSaveState(state);
            RewindWindow.clear();
        }
        else
        {
            TrimRewindWindowIfRequired();
        }
    }

    Enabled = enabled;
}

bool RewindManager::ShouldCaptureState(int currentFrame)
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    if (!Enabled || RewindCapturingIntervalSeconds <= 0 || RewindWindowSize() <= 0)
    {
        return false;
    }

    return currentFrame % (RewindCapturingIntervalSeconds * FRAMES_PER_SECOND) == 0;
}

RewindSaveState* RewindManager::GetNextRewindSaveState(int currentFrame)
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    const int windowSize = RewindWindowSize();
    if (windowSize <= 0)
        return nullptr;

    if (RewindWindow.size() < static_cast<size_t>(windowSize))
    {
        // Window is not yet full. Create new savestate
        RewindSaveState newRewindSaveState = CreateRewindSaveState(currentFrame);
        RewindWindow.push_front(newRewindSaveState);
    }
    else
    {
        // Window is already full. Reuse the oldest savestate and move it to the front
        auto oldestState = RewindWindow.back();
        oldestState.frame = currentFrame;
        oldestState.bufferContentSize = 0;
        RewindWindow.pop_back();
        RewindWindow.push_front(oldestState);
    }

    return &*RewindWindow.begin();
}

std::list<RewindSaveState> RewindManager::GetRewindWindow()
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    std::list<RewindSaveState> snapshot;
    for (const auto& state : RewindWindow)
    {
        if (state.buffer == nullptr || state.bufferSize == 0 || state.bufferContentSize == 0 ||
            state.screenshot == nullptr || state.screenshotSize == 0)
        {
            continue;
        }

        const u32 copyBufferSize = std::min(state.bufferContentSize, state.bufferSize);
        std::shared_ptr<u8[]> copiedBuffer(new u8[copyBufferSize]);
        std::memcpy(copiedBuffer.get(), state.buffer, copyBufferSize);

        std::shared_ptr<u8[]> copiedScreenshot(new u8[state.screenshotSize]);
        std::memcpy(copiedScreenshot.get(), state.screenshot, state.screenshotSize);

        snapshot.push_back(RewindSaveState {
            .buffer = copiedBuffer.get(),
            .bufferSize = copyBufferSize,
            .bufferContentSize = copyBufferSize,
            .screenshot = copiedScreenshot.get(),
            .screenshotSize = state.screenshotSize,
            .frame = state.frame,
            .ownedBuffer = std::move(copiedBuffer),
            .ownedScreenshot = std::move(copiedScreenshot),
        });
    }
    return snapshot;
}

void RewindManager::OnRewindFromState(RewindSaveState state)
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    auto iterator = RewindWindow.begin();
    while (iterator != RewindWindow.end() && (*iterator).frame > state.frame)
    {
        RewindSaveState lastState = *iterator;
        DeleteRewindSaveState(lastState);
        iterator = RewindWindow.erase(iterator);
    }
}

RewindSaveState RewindManager::CreateRewindSaveState(int frame)
{
    return RewindSaveState {
        .buffer = new u8[SavestateBufferSize],
        .bufferSize = SavestateBufferSize,
        .bufferContentSize = 0,
        .screenshot = new u8[ScreenshotBufferSize],
        .screenshotSize = ScreenshotBufferSize,
        .frame = frame
    };
}

void RewindManager::TrimRewindWindowIfRequired()
{
    const size_t windowSize = static_cast<size_t>(std::max(0, RewindWindowSize()));
    while (RewindWindow.size() > windowSize)
    {
        auto lastState = RewindWindow.back();
        DeleteRewindSaveState(lastState);
        RewindWindow.pop_back();
    }
}

void RewindManager::Reset()
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    for (const auto& state : RewindWindow)
    {
        DeleteRewindSaveState(state);
    }

    RewindWindow.clear();
}

void RewindManager::DeleteRewindSaveState(RewindSaveState state)
{
    if (!state.ownedBuffer)
        delete[] state.buffer;
    if (!state.ownedScreenshot)
        delete[] state.screenshot;
}


size_t RewindManager::diff_segment_64(const u8* prev, const u8* curr, size_t len, bool use_simd)
{
    if (prev == nullptr || curr == nullptr || len == 0)
        return 0;
    size_t changed = 0;
    size_t i = 0;
#if defined(__ARM_NEON) || defined(__aarch64__)
    if (use_simd)
    {
        for (; i + 16 <= len; i += 16)
        {
            const uint8x16_t a = vld1q_u8(prev + i);
            const uint8x16_t b = vld1q_u8(curr + i);
            const uint8x16_t diff = veorq_u8(a, b);
            const uint64x2_t lanes = vreinterpretq_u64_u8(diff);
            if ((vgetq_lane_u64(lanes, 0) | vgetq_lane_u64(lanes, 1)) != 0)
                changed += 16;
        }
    }
#elif defined(__x86_64__) || defined(_M_X64) || defined(__SSE2__)
    if (use_simd)
    {
        for (; i + 16 <= len; i += 16)
        {
            const __m128i a = _mm_loadu_si128(reinterpret_cast<const __m128i*>(prev + i));
            const __m128i b = _mm_loadu_si128(reinterpret_cast<const __m128i*>(curr + i));
            const __m128i diff = _mm_xor_si128(a, b);
            const __m128i cmp = _mm_cmpeq_epi8(diff, _mm_setzero_si128());
            if (_mm_movemask_epi8(cmp) != 0xFFFF)
                changed += 16;
        }
    }
#else
    (void)use_simd;
#endif
    for (; i < len; ++i)
    {
        if (prev[i] != curr[i])
            ++changed;
    }
    return changed;
}

void RewindManager::xor_update_segment_64(u8* dst, const u8* delta, size_t len, bool use_simd)
{
    if (dst == nullptr || delta == nullptr || len == 0)
        return;
    size_t i = 0;
#if defined(__ARM_NEON) || defined(__aarch64__)
    if (use_simd)
    {
        for (; i + 16 <= len; i += 16)
        {
            const uint8x16_t a = vld1q_u8(dst + i);
            const uint8x16_t b = vld1q_u8(delta + i);
            vst1q_u8(dst + i, veorq_u8(a, b));
        }
    }
#elif defined(__x86_64__) || defined(_M_X64) || defined(__SSE2__)
    if (use_simd)
    {
        for (; i + 16 <= len; i += 16)
        {
            const __m128i a = _mm_loadu_si128(reinterpret_cast<const __m128i*>(dst + i));
            const __m128i b = _mm_loadu_si128(reinterpret_cast<const __m128i*>(delta + i));
            _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + i), _mm_xor_si128(a, b));
        }
    }
#else
    (void)use_simd;
#endif
    for (; i < len; ++i)
    {
        dst[i] ^= delta[i];
    }
}
}
