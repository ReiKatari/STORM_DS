#include "OboeCallback.h"
#include "MelonDS.h"
#include "StormAudioStereoPanorama.hpp"
#include "types.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <utility>

using namespace melonDS;

namespace {
std::atomic<int32_t> s_ds_pending_buf_frames{0};
} // namespace

int32_t storm_ds_take_pending_buffer_frames() {
    return s_ds_pending_buf_frames.exchange(0, std::memory_order_acq_rel);
}

OboeCallback::OboeCallback(
    int volume,
    void (*onErrorCallback)(oboe::AudioStream*, std::uint64_t),
    std::uint64_t streamGeneration,
    std::shared_ptr<MelonDSAndroid::AudioOutputCapture> capture
) : _volume(std::clamp(volume, 0, 256)),
    onErrorCallback(onErrorCallback),
    streamGeneration(streamGeneration),
    audioOutputCapture(std::move(capture)) {
}

oboe::DataCallbackResult
OboeCallback::onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) {
    if (audioData == nullptr || numFrames <= 0)
        return oboe::DataCallbackResult::Continue;

    const bool captureRequested =
        audioOutputCapture && audioOutputCapture->tryBeginCallback(streamGeneration);
    const auto callbackStartNs = captureRequested
        ? std::chrono::duration_cast<std::chrono::nanoseconds>(
              std::chrono::steady_clock::now().time_since_epoch()).count()
        : 0;
    auto currentInstance = activeInstance.lock();
    MelonDSAndroid::AudioOutputAdaptiveSnapshot before {};
    MelonDSAndroid::AudioOutputAdaptiveSnapshot after {};
    MelonDSAndroid::AudioOutputControllerSnapshot controller {};
    melonDS::AudioOutputDrainObservation drain {};
    int readFrames = 0;

    constexpr float kMuteRampStep = 1.0f / 128.0f;
    const bool rewindActive = MelonDSAndroid::isRewindActive();
    const bool fastForwardActive = MelonDSAndroid::isFastForwardActive();
    const float fastForwardSpeed = MelonDSAndroid::getFastForwardSpeedMultiplier();
    const bool fastForwardMuted = fastForwardActive && (
        MelonDSAndroid::isMuteOnFastForward() ||
        fastForwardSpeed <= 0.0f ||
        fastForwardSpeed > 4.0f
    );
    const float targetOutputGain = (rewindActive || fastForwardMuted) ? 0.0f : 1.0f;
    s16* samples = static_cast<s16*>(audioData);

    if (!currentInstance)
    {
        std::fill_n(samples, numFrames * 2, 0);
        outputMuteGain = targetOutputGain;
        lastOutputSampleL = 0;
        lastOutputSampleR = 0;
        drain.valid = true;
        drain.requestedFrames = static_cast<std::uint32_t>(numFrames);
        drain.returnedFrames = static_cast<std::uint32_t>(numFrames);
        drain.inactiveZeroFrames = static_cast<std::uint32_t>(numFrames);
    }
    else if (rewindActive)
    {
        if (captureRequested)
        {
            before = currentInstance->getAudioOutputAdaptiveSnapshot();
            after = before;
            controller = currentInstance->getAudioOutputControllerSnapshot();
        }
        drain.valid = true;
        drain.requestedFrames = static_cast<std::uint32_t>(numFrames);
        drain.returnedFrames = static_cast<std::uint32_t>(numFrames);
        drain.inactiveZeroFrames = static_cast<std::uint32_t>(numFrames);

        if (outputMuteGain <= 0.0f)
        {
            std::fill_n(samples, numFrames * 2, 0);
            lastOutputSampleL = 0;
            lastOutputSampleR = 0;
        }
        else
        {
            for (int i = 0; i < numFrames; ++i)
            {
                outputMuteGain = std::max(0.0f, outputMuteGain - kMuteRampStep);
                samples[i * 2] = static_cast<s16>(std::lround(
                    static_cast<float>(lastOutputSampleL) * outputMuteGain));
                samples[i * 2 + 1] = static_cast<s16>(std::lround(
                    static_cast<float>(lastOutputSampleR) * outputMuteGain));
            }
            if (outputMuteGain <= 0.0f)
            {
                lastOutputSampleL = 0;
                lastOutputSampleR = 0;
            }
        }
    }
    else
    {
        if (captureRequested)
            before = currentInstance->getAudioOutputAdaptiveSnapshot();
        readFrames = currentInstance->readAudioOutputAdaptivo(
            samples, numFrames, captureRequested ? &drain : nullptr);
        if (captureRequested)
        {
            after = currentInstance->getAudioOutputAdaptiveSnapshot();
            controller = currentInstance->getAudioOutputControllerSnapshot();
        }

        if (outputMuteGain <= 0.0f && targetOutputGain == 0.0f)
        {
            std::fill_n(samples, numFrames * 2, 0);
            lastOutputSampleL = 0;
            lastOutputSampleR = 0;
        }
        else
        {
            const bool useSoftLimit = softLimiterEnabled.load(std::memory_order_relaxed);
            const bool useBassBoost = bassBoostEnabled.load(std::memory_order_relaxed);
            const int bassStrength = bassBoostStrength.load(std::memory_order_relaxed);
            const bool useSpatialAudio = spatialAudioEnabled.load(std::memory_order_relaxed);
            const bool useReverb = reverbEnabled.load(std::memory_order_relaxed);
            const bool needsDsp = (_volume < 256) || useSoftLimit || useBassBoost || useSpatialAudio || useReverb;
            const bool needsRamp = (outputMuteGain != targetOutputGain) || (outputMuteGain < 1.0f);

            if (needsDsp || needsRamp)
            {
                for (int i = 0; i < numFrames; ++i)
                {
                    s32 sampleL = static_cast<s32>(samples[i * 2]);
                    s32 sampleR = static_cast<s32>(samples[i * 2 + 1]);

                    if (needsDsp)
                    {
                        if (_volume != 256)
                        {
                            sampleL = (sampleL * _volume) >> 8;
                            sampleR = (sampleR * _volume) >> 8;
                        }

                        if (useBassBoost)
                        {
                            constexpr float alpha = 0.08f;
                            bassFilterStateL += alpha * (static_cast<float>(sampleL) - bassFilterStateL);
                            bassFilterStateR += alpha * (static_cast<float>(sampleR) - bassFilterStateR);
                            const float boostFactor = static_cast<float>(bassStrength) * 0.25f;
                            sampleL += static_cast<s32>(bassFilterStateL * boostFactor);
                            sampleR += static_cast<s32>(bassFilterStateR * boostFactor);
                        }

                        if (useSpatialAudio)
                        {
                            const s32 mid = (sampleL + sampleR) / 2;
                            const s32 side = ((sampleL - sampleR) / 2 * 14) / 10;
                            sampleL = mid + side;
                            sampleR = mid - side;
                        }

                        if (useReverb)
                        {
                            const int delayTap = (reverbHead - 800 + 1024) % 1024;
                            const float delayedL = reverbBufferL[delayTap];
                            const float delayedR = reverbBufferR[delayTap];
                            reverbBufferL[reverbHead] = static_cast<float>(sampleL) + delayedL * 0.35f;
                            reverbBufferR[reverbHead] = static_cast<float>(sampleR) + delayedR * 0.35f;
                            reverbHead = (reverbHead + 1) % 1024;
                            sampleL += static_cast<s32>(delayedL * 0.25f);
                            sampleR += static_cast<s32>(delayedR * 0.25f);
                        }

                        if (useSoftLimit)
                        {
                            // Smooth Audio DRC (PI envelope follower + gentle knee compression)
                            const float absL = std::abs(static_cast<float>(sampleL)) / 32768.0f;
                            const float absR = std::abs(static_cast<float>(sampleR)) / 32768.0f;
                            const float peak = std::max(absL, absR);
                            const float envCoeff = (peak > drcEnvelope) ? 0.012f : 0.0008f;
                            drcEnvelope += envCoeff * (peak - drcEnvelope);

                            constexpr float kThreshold = 0.62f;
                            constexpr float kRatioInv = 0.28f;
                            float drcTargetGain = 1.0f;
                            if (drcEnvelope > kThreshold)
                            {
                                const float over = drcEnvelope - kThreshold;
                                const float compressed = kThreshold + over * kRatioInv;
                                drcTargetGain = compressed / std::max(drcEnvelope, 1e-5f);
                            }
                            drcGainSmooth += 0.015f * (drcTargetGain - drcGainSmooth);
                            sampleL = static_cast<s32>(static_cast<float>(sampleL) * drcGainSmooth);
                            sampleR = static_cast<s32>(static_cast<float>(sampleR) * drcGainSmooth);
                        }

                        sampleL = applySoftLimit(sampleL, useSoftLimit);
                        sampleR = applySoftLimit(sampleR, useSoftLimit);
                    }

                    if (needsRamp)
                    {
                        if (outputMuteGain > targetOutputGain)
                            outputMuteGain = std::max(targetOutputGain, outputMuteGain - kMuteRampStep);
                        else if (outputMuteGain < targetOutputGain)
                            outputMuteGain = std::min(targetOutputGain, outputMuteGain + kMuteRampStep);

                        sampleL = static_cast<s32>(std::lround(static_cast<float>(sampleL) * outputMuteGain));
                        sampleR = static_cast<s32>(std::lround(static_cast<float>(sampleR) * outputMuteGain));
                    }

                    samples[i * 2] = static_cast<s16>(std::clamp<s32>(sampleL, -32768, 32767));
                    samples[i * 2 + 1] = static_cast<s16>(std::clamp<s32>(sampleR, -32768, 32767));
                }
            }

            const int panoLevel = stereoPanoramaLevel.load(std::memory_order_relaxed);
            if (panoLevel > 0 && readFrames > 0)
            {
                const float sr = static_cast<float>(stream ? stream->getSampleRate() : 48000);
                stereoPanoramaState.set_sample_rate(sr);
                storm::audio::storm_apply_stereo_panorama_s16(
                    samples,
                    static_cast<size_t>(numFrames),
                    panoLevel,
                    stereoPanoramaState,
                    static_cast<float>(stream ? stream->getSampleRate() : 48000),
                    true
                );
            }

            lastOutputSampleL = samples[(numFrames - 1) * 2];
            lastOutputSampleR = samples[(numFrames - 1) * 2 + 1];
        }
    }

    if (stream && ((++callbackTick & 63ULL) == 0ULL) && stream->isXRunCountSupported())
    {
        const auto xruns = stream->getXRunCount();
        if (xruns)
        {
            const int prevBump = underrunGuard.active_bump_bursts;
            const int safeFrames = underrunGuard.update_and_compute_frames(
                audioLatencyMs.load(std::memory_order_relaxed),
                stream->getSampleRate(),
                stream->getFramesPerBurst(),
                false,
                xruns.value()
            );
            if (underrunGuard.active_bump_bursts > prevBump)
            {
                const int32_t cap = stream->getBufferCapacityInFrames();
                if (cap > 0) {
                    s_ds_pending_buf_frames.store(std::min(cap, safeFrames), std::memory_order_release);
                }
            }
        }
    }

    if (captureRequested) [[unlikely]]
    {
        const auto pcmReadyNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count();

        const oboe::ResultWithValue<int32_t> xruns = stream->getXRunCount();
        const std::int32_t xrunCount = xruns ? xruns.value() : -1;
        audioOutputCapture->appendAndEndCallback(
            static_cast<const std::int16_t*>(audioData),
            numFrames,
            readFrames,
            streamGeneration,
            _volume,
            currentInstance != nullptr,
            callbackStartNs,
            pcmReadyNs,
            before,
            after,
            controller,
            drain,
            xrunCount);
    }

    return oboe::DataCallbackResult::Continue;
}

inline melonDS::s16 OboeCallback::applySoftLimit(melonDS::s32 sample, bool softLimiter)
{
    if (!softLimiter)
        return static_cast<melonDS::s16>(std::clamp<melonDS::s32>(sample, -32768, 32767));
    if (sample > 24576) {
        float x = static_cast<float>(sample - 24576) / 8191.0f;
        float y = x / (1.0f + x);
        melonDS::s32 out = static_cast<melonDS::s32>(24576.0f + y * 8191.0f);
        return static_cast<melonDS::s16>(std::clamp<melonDS::s32>(out, -32768, 32767));
    } else if (sample < -24576) {
        float x = static_cast<float>(-sample - 24576) / 8192.0f;
        float y = x / (1.0f + x);
        melonDS::s32 out = static_cast<melonDS::s32>(-24576.0f - y * 8192.0f);
        return static_cast<melonDS::s16>(std::clamp<melonDS::s32>(out, -32768, 32767));
    }
    return static_cast<melonDS::s16>(std::clamp<melonDS::s32>(sample, -32768, 32767));
}

void OboeCallback::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result result)
{
    if (result == oboe::Result::ErrorDisconnected && onErrorCallback != nullptr) {
        onErrorCallback(stream, streamGeneration);
    }
}
