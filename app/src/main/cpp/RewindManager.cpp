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
            Entries.clear();
            std::vector<u8>().swap(LastRawState);
            StagingBuffer.reset();
            StagingScreenshot.reset();
            StagingState = {};
            CapturesSinceKeyframe = 0;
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
    if (!Enabled || RewindWindowSize() <= 0 || SavestateBufferSize == 0)
        return nullptr;

    if (!StagingBuffer)
        StagingBuffer = std::make_unique<u8[]>(SavestateBufferSize);
    if (!StagingScreenshot && ScreenshotBufferSize > 0)
        StagingScreenshot = std::make_unique<u8[]>(ScreenshotBufferSize);

    StagingState.buffer = StagingBuffer.get();
    StagingState.bufferSize = SavestateBufferSize;
    StagingState.bufferContentSize = 0;
    StagingState.screenshot = StagingScreenshot.get();
    StagingState.screenshotSize = ScreenshotBufferSize;
    StagingState.frame = currentFrame;
    return &StagingState;
}

void RewindManager::CommitCurrentRewindState()
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    const int windowSize = RewindWindowSize();
    if (!Enabled || windowSize <= 0 || !StagingBuffer || StagingState.bufferContentSize == 0)
        return;

    const u32 contentSize = std::min(StagingState.bufferContentSize, SavestateBufferSize);
    const u8* curr = StagingBuffer.get();

    RewindCompressedEntry entry;
    entry.frame = StagingState.frame;
    entry.rawSize = contentSize;
    if (StagingScreenshot && ScreenshotBufferSize > 0)
    {
        entry.screenshot.assign(StagingScreenshot.get(), StagingScreenshot.get() + ScreenshotBufferSize);
    }

    const bool canDelta = !Entries.empty()
        && LastRawState.size() == contentSize
        && CapturesSinceKeyframe < kKeyframeInterval;

    if (!canDelta)
    {
        entry.isKeyframe = true;
        entry.payload.assign(curr, curr + contentSize);
        CapturesSinceKeyframe = 0;
    }
    else
    {
        entry.isKeyframe = false;
        constexpr u32 kChunkBytes = 64u;
        const u8* prev = LastRawState.data();
        for (u32 offset = 0; offset < contentSize; offset += kChunkBytes)
        {
            const u32 len = std::min(kChunkBytes, contentSize - offset);
            if (diff_segment_64(prev + offset, curr + offset, len, true) > 0)
            {
                if (!entry.chunks.empty() && entry.chunks.back().offset + entry.chunks.back().length == offset)
                {
                    entry.chunks.back().length += len;
                }
                else
                {
                    entry.chunks.push_back(RewindDeltaBlock{offset, len});
                }
                const size_t baseOut = entry.payload.size();
                entry.payload.resize(baseOut + len);
                for (u32 j = 0; j < len; ++j)
                {
                    entry.payload[baseOut + j] = static_cast<u8>(prev[offset + j] ^ curr[offset + j]);
                }
            }
        }
        ++CapturesSinceKeyframe;
    }

    LastRawState.assign(curr, curr + contentSize);
    Entries.push_back(std::move(entry));
    TrimRewindWindowIfRequired();
}

std::list<RewindSaveState> RewindManager::GetRewindWindow()
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    std::list<RewindSaveState> snapshot;
    std::vector<u8> reconstructBuf;

    for (const auto& entry : Entries)
    {
        if (entry.rawSize == 0)
            continue;

        if (entry.isKeyframe)
        {
            reconstructBuf = entry.payload;
        }
        else
        {
            if (reconstructBuf.size() != entry.rawSize)
                continue;
            size_t payloadOffset = 0;
            for (const auto& chunk : entry.chunks)
            {
                if (chunk.offset + chunk.length > reconstructBuf.size() ||
                    payloadOffset + chunk.length > entry.payload.size())
                    break;
                xor_update_segment_64(
                    reconstructBuf.data() + chunk.offset,
                    entry.payload.data() + payloadOffset,
                    chunk.length,
                    true);
                payloadOffset += chunk.length;
            }
        }

        const u32 copySize = static_cast<u32>(reconstructBuf.size());
        std::shared_ptr<u8[]> copiedBuffer(new u8[copySize]);
        std::memcpy(copiedBuffer.get(), reconstructBuf.data(), copySize);

        const u32 ssSize = static_cast<u32>(entry.screenshot.size());
        std::shared_ptr<u8[]> copiedScreenshot;
        if (ssSize > 0)
        {
            copiedScreenshot.reset(new u8[ssSize]);
            std::memcpy(copiedScreenshot.get(), entry.screenshot.data(), ssSize);
        }

        // Preserve newest-first ordering expected by Android rewind carousel
        snapshot.push_front(RewindSaveState {
            .buffer = copiedBuffer.get(),
            .bufferSize = copySize,
            .bufferContentSize = copySize,
            .screenshot = copiedScreenshot ? copiedScreenshot.get() : nullptr,
            .screenshotSize = ssSize,
            .frame = entry.frame,
            .ownedBuffer = std::move(copiedBuffer),
            .ownedScreenshot = std::move(copiedScreenshot),
        });
    }
    return snapshot;
}

void RewindManager::OnRewindFromState(RewindSaveState state)
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    while (!Entries.empty() && Entries.back().frame > state.frame)
    {
        Entries.pop_back();
    }
    RebuildLastRawStateLocked();
}

void RewindManager::TrimRewindWindowIfRequired()
{
    const size_t windowSize = static_cast<size_t>(std::max(0, RewindWindowSize()));
    while (Entries.size() > windowSize)
    {
        if (Entries.size() > 1 && !Entries[1].isKeyframe && Entries[0].isKeyframe)
        {
            std::vector<u8> promoted = std::move(Entries[0].payload);
            const auto& delta = Entries[1];
            if (promoted.size() == delta.rawSize)
            {
                size_t payloadOffset = 0;
                for (const auto& chunk : delta.chunks)
                {
                    if (chunk.offset + chunk.length <= promoted.size() &&
                        payloadOffset + chunk.length <= delta.payload.size())
                    {
                        xor_update_segment_64(
                            promoted.data() + chunk.offset,
                            delta.payload.data() + payloadOffset,
                            chunk.length,
                            true);
                    }
                    payloadOffset += chunk.length;
                }
                Entries[1].payload = std::move(promoted);
                Entries[1].chunks.clear();
                Entries[1].isKeyframe = true;
            }
        }
        Entries.pop_front();
    }
}

void RewindManager::RebuildLastRawStateLocked()
{
    std::vector<u8> reconstructBuf;
    int sinceKeyframe = 0;
    for (const auto& entry : Entries)
    {
        if (entry.isKeyframe)
        {
            reconstructBuf = entry.payload;
            sinceKeyframe = 0;
        }
        else if (reconstructBuf.size() == entry.rawSize)
        {
            size_t payloadOffset = 0;
            for (const auto& chunk : entry.chunks)
            {
                if (chunk.offset + chunk.length <= reconstructBuf.size() &&
                    payloadOffset + chunk.length <= entry.payload.size())
                {
                    xor_update_segment_64(
                        reconstructBuf.data() + chunk.offset,
                        entry.payload.data() + payloadOffset,
                        chunk.length,
                        true);
                }
                payloadOffset += chunk.length;
            }
            ++sinceKeyframe;
        }
    }
    LastRawState = std::move(reconstructBuf);
    CapturesSinceKeyframe = sinceKeyframe;
}

void RewindManager::Reset()
{
    std::lock_guard<std::mutex> lock(RewindMutex);
    Entries.clear();
    std::vector<u8>().swap(LastRawState);
    StagingBuffer.reset();
    StagingScreenshot.reset();
    StagingState = {};
    CapturesSinceKeyframe = 0;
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
