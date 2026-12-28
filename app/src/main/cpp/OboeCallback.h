#ifndef MELONDS_OBOECALLBACK_H
#define MELONDS_OBOECALLBACK_H

#include "AudioOutputCapture.h"
#include "MelonInstance.h"
#include "StormAudioStereoPanorama.hpp"

#include <oboe/Oboe.h>
#include <atomic>
#include <cstdint>
#include <memory>

int32_t storm_ds_take_pending_buffer_frames();

class OboeCallback : public oboe::AudioStreamCallback {
private:
    int _volume;
    void (*onErrorCallback)(oboe::AudioStream*, std::uint64_t);
    std::uint64_t streamGeneration;
    std::shared_ptr<MelonDSAndroid::AudioOutputCapture> audioOutputCapture;

    float bassFilterStateL = 0.0f;
    float bassFilterStateR = 0.0f;
    float drcEnvelope = 0.0f;
    float drcGainSmooth = 1.0f;
    float reverbBufferL[1024]{};
    float reverbBufferR[1024]{};
    int reverbHead = 0;
    float outputMuteGain = 1.0f;
    melonDS::s16 lastOutputSampleL = 0;
    melonDS::s16 lastOutputSampleR = 0;
    storm::audio::StormStereoPanoramaState stereoPanoramaState{};
    storm::audio::StormOboeUnderrunGuard underrunGuard{};
    std::uint64_t callbackTick = 0;

    static inline melonDS::s16 applySoftLimit(melonDS::s32 sample, bool softLimiter);

public:
    std::weak_ptr<MelonDSAndroid::MelonInstance> activeInstance;

    std::atomic<bool> softLimiterEnabled{true};
    std::atomic<bool> bassBoostEnabled{false};
    std::atomic<int> bassBoostStrength{5};
    std::atomic<bool> spatialAudioEnabled{false};
    std::atomic<bool> reverbEnabled{false};
    std::atomic<int> stereoPanoramaLevel{0};
    std::atomic<int> audioLatencyMs{24};

    OboeCallback(
        int volume,
        void (*onErrorCallback)(oboe::AudioStream*, std::uint64_t),
        std::uint64_t streamGeneration,
        std::shared_ptr<MelonDSAndroid::AudioOutputCapture> audioOutputCapture
    );
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result result) override;
};

#endif //MELONDS_OBOECALLBACK_H
