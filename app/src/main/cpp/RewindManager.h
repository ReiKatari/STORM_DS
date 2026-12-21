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

#ifndef REWINDMANAGER_H
#define REWINDMANAGER_H

#include <list>
#include <memory>
#include <mutex>
#include "types.h"

namespace melonDS
{

struct RewindSaveState {
    u8* buffer;
    u32 bufferSize;
    u32 bufferContentSize;
    u8* screenshot;
    u32 screenshotSize;
    int frame;
    std::shared_ptr<u8[]> ownedBuffer{};
    std::shared_ptr<u8[]> ownedScreenshot{};
};

typedef struct {
    int currentFrame;
    std::list<melonDS::RewindSaveState> rewindStates;
} RewindWindow;

class RewindManager
{
public:
    RewindManager(bool enabled, int rewindLengthSeconds, int rewindCapturingIntervalSeconds, size_t rewindBufferSize, size_t screenshotBufferSize);
    ~RewindManager();
    void UpdateRewindSettings(bool enabled, int rewindLengthSeconds, int rewindCapturingIntervalSeconds);
    bool ShouldCaptureState(int currentFrame);
    RewindSaveState* GetNextRewindSaveState(int currentFrame);
    std::list<RewindSaveState> GetRewindWindow();
    void OnRewindFromState(RewindSaveState state);
    void Reset();
    static size_t diff_segment_64(const u8* prev, const u8* curr, size_t len, bool use_simd = true);
    static void xor_update_segment_64(u8* dst, const u8* delta, size_t len, bool use_simd = true);

private:
    RewindSaveState CreateRewindSaveState(int frame);
    void TrimRewindWindowIfRequired();
    void DeleteRewindSaveState(RewindSaveState state);
    int RewindWindowSize() const
    {
        if (RewindCapturingIntervalSeconds <= 0 || RewindLengthSeconds <= 0)
            return 0;
        return RewindLengthSeconds / RewindCapturingIntervalSeconds;
    }

private:
    mutable std::mutex RewindMutex;
    bool Enabled;
    std::list<RewindSaveState> RewindWindow = std::list<RewindSaveState>();
    int RewindLengthSeconds;
    int RewindCapturingIntervalSeconds;
    u32 SavestateBufferSize;
    u32 ScreenshotBufferSize;
};

}

#endif // REWINDMANAGER_H
