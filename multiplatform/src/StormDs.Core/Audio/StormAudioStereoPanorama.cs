// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;

namespace StormDs.Core.Audio;

/// <summary>
/// Dual-Stage Stereo Panorama DSP (E308) matching StormAudioStereoPanorama.hpp:
/// - level 0: bit-exact passthrough
/// - level 1..12: Stage 1 M/S widener (1.14x..2.68x) with ~140 Hz mono-bass anchor
///   + Stage 2 mono-compatible pseudo-stereo decorrelator (HP >220 Hz, rate-scaled delay,
///   2-stage first-order all-pass, +x/-x side injection)
///   + tanh soft-knee limiter above 0.85 (-1.4 dBFS).
/// Zero heap allocations per frame.
/// </summary>
public sealed class StormAudioStereoPanorama
{
    private const int DelayBufferSize = 64;
    private const int DelayBufferMask = DelayBufferSize - 1;
    private const float Ap1Coeff = 0.62f;
    private const float Ap2Coeff = -0.51f;

    private float _lpSide;
    private float _lpMid;
    private float _ap1X;
    private float _ap1Y;
    private float _ap2X;
    private float _ap2Y;
    private readonly float[] _delayBuf = new float[DelayBufferSize];
    private int _delayPos;
    private float _sampleRateHz = 48000f;
    private bool _initialized;

    public void Reset()
    {
        _lpSide = 0f;
        _lpMid = 0f;
        _ap1X = 0f;
        _ap1Y = 0f;
        _ap2X = 0f;
        _ap2Y = 0f;
        Array.Clear(_delayBuf, 0, _delayBuf.Length);
        _delayPos = 0;
        _initialized = false;
    }

    public void SetSampleRate(float sampleRateHz)
    {
        float clamped = (sampleRateHz > 8000f && sampleRateHz <= 384000f) ? sampleRateHz : 48000f;
        if (MathF.Abs(clamped - _sampleRateHz) > 1f)
        {
            _sampleRateHz = clamped;
            Reset();
        }
    }

    private static float SoftKneeLimit(float x)
    {
        float absX = MathF.Abs(x);
        if (absX <= 0.85f) return x;
        float sign = x < 0f ? -1f : 1f;
        float excess = (absX - 0.85f) / 0.15f;
        float compressed = 0.85f + 0.15f * MathF.Tanh(excess);
        return sign * MathF.Min(compressed, 0.9999f);
    }

    public void ApplyS16(Span<short> interleavedStereo, int frameCount, int level0To12, bool monoBassAnchor = true)
    {
        if (frameCount <= 0 || level0To12 <= 0) return;
        int clamped = Math.Min(level0To12, 12);
        float width = 1.0f + clamped * 0.14f;
        float pseudoGain = clamped * 0.045f;
        float sr = _sampleRateHz;
        float alphaBass = 1.0f - MathF.Exp(-6.2831853f * 140.0f / sr);
        float alphaMidHp = 1.0f - MathF.Exp(-6.2831853f * 220.0f / sr);
        float bassSideScale = 1.0f - 0.25f * (clamped / 12.0f);
        int delaySamples = Math.Clamp((int)MathF.Round(12.0f * (sr / 48000.0f)), 4, DelayBufferSize - 4);

        if (!_initialized && interleavedStereo.Length >= 2)
        {
            float l0 = interleavedStereo[0] / 32768.0f;
            float r0 = interleavedStereo[1] / 32768.0f;
            _lpSide = 0.5f * (l0 - r0);
            _lpMid = 0.5f * (l0 + r0);
            _initialized = true;
        }

        int maxFrames = Math.Min(frameCount, interleavedStereo.Length / 2);
        for (int i = 0; i < maxFrames; i++)
        {
            int idx = i * 2;
            float l = interleavedStereo[idx] / 32768.0f;
            float r = interleavedStereo[idx + 1] / 32768.0f;

            float mid = 0.5f * (l + r);
            float side = 0.5f * (l - r);

            float widenedSide;
            if (monoBassAnchor)
            {
                _lpSide += alphaBass * (side - _lpSide);
                float highSide = side - _lpSide;
                widenedSide = _lpSide * bassSideScale + highSide * width;
            }
            else
            {
                widenedSide = side * width;
            }

            _lpMid += alphaMidHp * (mid - _lpMid);
            float midHigh = mid - _lpMid;

            int wpos = _delayPos;
            int rpos = (wpos + DelayBufferSize - delaySamples) & DelayBufferMask;
            float delayed = _delayBuf[rpos];
            _delayBuf[wpos] = midHigh;
            _delayPos = (wpos + 1) & DelayBufferMask;

            float ap1Out = -Ap1Coeff * delayed + _ap1X + Ap1Coeff * _ap1Y;
            _ap1X = delayed;
            _ap1Y = ap1Out;

            float ap2Out = -Ap2Coeff * ap1Out + _ap2X + Ap2Coeff * _ap2Y;
            _ap2X = ap1Out;
            _ap2Y = ap2Out;

            float totalSide = widenedSide + ap2Out * pseudoGain;
            float outL = SoftKneeLimit(mid + totalSide);
            float outR = SoftKneeLimit(mid - totalSide);

            interleavedStereo[idx] = (short)Math.Clamp((int)MathF.Round(outL * 32767.0f), -32767, 32767);
            interleavedStereo[idx + 1] = (short)Math.Clamp((int)MathF.Round(outR * 32767.0f), -32767, 32767);
        }
    }
}
