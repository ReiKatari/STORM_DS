// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System;

namespace StormDs.Core.Audio;

/// <summary>
/// Aggressive clip-free dual-stage Stereo Panorama DSP (E319) matching StormAudioStereoPanorama.hpp:
///   - level == 0: bit-exact passthrough
///   - level 1..12: concave curve pow(t, 0.68f), width 1.0..3.80x, mono-bass anchor 125 Hz,
///     dual-tap Haas decorrelator (512-sample ring, 86/211 @48kHz, 2-stage all-pass 0.65 / -0.54,
///     0.72 * ap2 - 0.42 * longTap), mid scaling 1 - 0.08 * e, tanh soft-knee limiter above 0.85.
/// Zero heap allocations per frame.
/// </summary>
public sealed class StormAudioStereoPanorama
{
    private const int DelayBufferSize = 512;
    private const int DelayBufferMask = DelayBufferSize - 1;
    private const float Ap1Coeff = 0.65f;
    private const float Ap2Coeff = -0.54f;

    private float _lpSide;
    private float _lpMid;
    private float _ap1X;
    private float _ap1Y;
    private float _ap2X;
    private float _ap2Y;
    private readonly float[] _delayBuf = new float[DelayBufferSize];
    private int _delayPos;
    private float _sampleRateHz = 48000f;
    private float _cachedSrHz = -1f;
    private float _cachedAlphaBass;
    private float _cachedAlphaMidHp;
    private int _cachedDelaySamples = 86;
    private int _cachedDelayLongSamples = 211;
    private bool _initialized;

    private void EnsureCoeffs(float safeSr)
    {
        if (MathF.Abs(safeSr - _cachedSrHz) > 0.5f || _cachedAlphaBass == 0f)
        {
            _cachedSrHz = safeSr;
            _sampleRateHz = safeSr;
            _cachedAlphaBass = 1.0f - MathF.Exp(-6.2831853f * 125.0f / safeSr);
            _cachedAlphaMidHp = 1.0f - MathF.Exp(-6.2831853f * 150.0f / safeSr);
            _cachedDelaySamples = Math.Clamp((int)MathF.Round(86.0f * (safeSr / 48000.0f)), 8, 220);
            _cachedDelayLongSamples = Math.Clamp((int)MathF.Round(211.0f * (safeSr / 48000.0f)), 16, 480);
        }
    }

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
        if (MathF.Abs(clamped - _sampleRateHz) > 1f || MathF.Abs(clamped - _cachedSrHz) > 0.5f)
        {
            Reset();
            EnsureCoeffs(clamped);
        }
    }

    public static float CurveForLevel(int level0To12) => level0To12 <= 0 ? 0.0f : MathF.Pow(Math.Min(level0To12, 12) / 12.0f, 0.68f);
    public static float WidthForLevel(int level0To12) => level0To12 <= 0 ? 1.0f : 1.0f + 2.80f * CurveForLevel(level0To12);
    public static float PseudoGainForLevel(int level0To12) => level0To12 <= 0 ? 0.0f : 0.96f * CurveForLevel(level0To12);
    public static float WidthMultiplier(int level0To12) => WidthForLevel(level0To12);
    public static float PseudoGain(int level0To12) => PseudoGainForLevel(level0To12);

    private static float SoftKneeLimit(float x)
    {
        float absX = MathF.Abs(x);
        if (absX <= 0.85f) return x;
        float sign = x < 0f ? -1f : 1f;
        float excess = (absX - 0.85f) / 0.15f;
        float compressed = 0.85f + 0.15f * MathF.Tanh(excess);
        return sign * MathF.Min(compressed, 0.9999f);
    }

    private static short FloatToS16(float x)
    {
        float clamped = Math.Clamp(x, -1.0f, 1.0f);
        int rounded = (int)MathF.Round(clamped * 32767.0f, MidpointRounding.AwayFromZero);
        return (short)Math.Clamp(rounded, -32767, 32767);
    }

    public void ApplyS16(Span<short> interleavedLr, int frameCount, int level0To12, bool monoBassAnchor = true)
    {
        if (frameCount <= 0 || level0To12 <= 0 || interleavedLr.Length < 2)
        {
            return;
        }
        float safeSr = _sampleRateHz; EnsureCoeffs(safeSr);
        EnsureCoeffs(safeSr);
        int clamped = Math.Min(level0To12, 12);
        float e = MathF.Pow(clamped / 12.0f, 0.68f);
        float width = 1.0f + 2.80f * e;
        float pseudoGain = 0.96f * e;
        float midScale = 1.0f - 0.08f * e;
        float alphaBass = _cachedAlphaBass;
        float alphaMidHp = _cachedAlphaMidHp;
        float bassSideScale = 1.0f - 0.45f * e;
        int delaySamples = _cachedDelaySamples;
        int delayLongSamples = _cachedDelayLongSamples;

        if (!_initialized)
        {
            float l0 = interleavedLr[0] / 32768.0f;
            float r0 = interleavedLr[1] / 32768.0f;
            _lpSide = 0.5f * (l0 - r0);
            _lpMid = 0.5f * (l0 + r0);
            _initialized = true;
        }

        int maxFrames = Math.Min(frameCount, interleavedLr.Length / 2);
        for (int i = 0; i < maxFrames; i++)
        {
            int idx = i * 2;
            float l = interleavedLr[idx] / 32768.0f;
            float r = interleavedLr[idx + 1] / 32768.0f;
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
            int rposShort = (wpos + DelayBufferSize - delaySamples) & DelayBufferMask;
            int rposLong = (wpos + DelayBufferSize - delayLongSamples) & DelayBufferMask;
            float delayedShort = _delayBuf[rposShort];
            float delayedLong = _delayBuf[rposLong];
            _delayBuf[wpos] = midHigh;
            _delayPos = (wpos + 1) & DelayBufferMask;

            float ap1Out = -Ap1Coeff * delayedShort + _ap1X + Ap1Coeff * _ap1Y;
            _ap1X = delayedShort;
            _ap1Y = ap1Out;

            float ap2Out = -Ap2Coeff * ap1Out + _ap2X + Ap2Coeff * _ap2Y;
            _ap2X = ap1Out;
            _ap2Y = ap2Out;

            float decorr = 0.72f * ap2Out - 0.42f * delayedLong;
            float midOut = mid * midScale;
            float totalSide = widenedSide + decorr * pseudoGain;
            interleavedLr[idx] = FloatToS16(SoftKneeLimit(midOut + totalSide));
            interleavedLr[idx + 1] = FloatToS16(SoftKneeLimit(midOut - totalSide));
        }
    }
}
