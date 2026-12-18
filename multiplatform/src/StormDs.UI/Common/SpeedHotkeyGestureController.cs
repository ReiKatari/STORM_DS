// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using Avalonia.Threading;

namespace StormDs.UI.Common;

/// <summary>
/// Unified 3-gesture controller for Fast Forward and Rewind hotkeys (Rule 27):
/// - Single short tap (&lt; 260ms): toggle ON / OFF
/// - Press-and-hold (&gt;= 260ms): momentary active while held, turns OFF on release (NO radial wheel)
/// - Fast double-tap (&lt;= 280ms): restores pre-tap state cleanly and opens Speed Radial Wheel
/// </summary>
public sealed class SpeedHotkeyGestureController
{
    public const int DefaultHoldThresholdMs = 260;
    public const int DefaultDoubleTapWindowMs = 450;

    private readonly int _holdThresholdMs;
    private readonly int _doubleTapWindowMs;
    private readonly Func<long> _nowMs;
    private readonly Func<bool> _isActive;
    private readonly Action<bool> _onSetActive;
    private readonly Action _onOpenRadialWheel;

    private bool _isPointerDown;
    private bool _isHoldActivated;
    private bool _ignoreUntilUp;
    private long _downTimestampMs;
    private bool _preTapActiveState;
    private long _lastShortTapUpMs = -1;
    private bool _lastTapPreState;
    private DispatcherTimer? _holdTimer;

    public SpeedHotkeyGestureController(
        Func<bool> isActive,
        Action<bool> onSetActive,
        Action onOpenRadialWheel,
        int holdThresholdMs = DefaultHoldThresholdMs,
        int doubleTapWindowMs = DefaultDoubleTapWindowMs,
        Func<long>? nowMs = null)
    {
        _isActive = isActive;
        _onSetActive = onSetActive;
        _onOpenRadialWheel = onOpenRadialWheel;
        _holdThresholdMs = holdThresholdMs;
        _doubleTapWindowMs = doubleTapWindowMs;
        _nowMs = nowMs ?? (() => Environment.TickCount64);
    }

    public void OnPointerDown()
    {
        long now = _nowMs();
        StopHoldTimer();

        if (_lastShortTapUpMs >= 0 && (now - _lastShortTapUpMs) <= _doubleTapWindowMs)
        {
            _lastShortTapUpMs = -1;
            _isPointerDown = true;
            _isHoldActivated = false;
            _ignoreUntilUp = true;
            if (_isActive() != _lastTapPreState)
            {
                _onSetActive(_lastTapPreState);
            }
            _onOpenRadialWheel();
            return;
        }

        _ignoreUntilUp = false;
        _isPointerDown = true;
        _isHoldActivated = false;
        _downTimestampMs = now;
        _preTapActiveState = _isActive();

        _holdTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(_holdThresholdMs) };
        _holdTimer.Tick += (_, _) =>
        {
            StopHoldTimer();
            OnHoldThresholdReached();
        };
        _holdTimer.Start();
    }

    public void OnPointerUp()
    {
        long now = _nowMs();
        StopHoldTimer();

        if (!_isPointerDown) return;
        _isPointerDown = false;

        if (_ignoreUntilUp)
        {
            _ignoreUntilUp = false;
            return;
        }

        long elapsed = now - _downTimestampMs;
        if (_isHoldActivated || elapsed >= _holdThresholdMs)
        {
            _isHoldActivated = false;
            _lastShortTapUpMs = -1;
            _onSetActive(false);
        }
        else
        {
            bool nextActive = !_preTapActiveState;
            _lastTapPreState = _preTapActiveState;
            _lastShortTapUpMs = now;
            _onSetActive(nextActive);
        }
    }

    public void OnCancel()
    {
        StopHoldTimer();
        bool wasHold = _isHoldActivated;
        _isPointerDown = false;
        _isHoldActivated = false;
        _ignoreUntilUp = false;
        _lastShortTapUpMs = -1;
        if (wasHold)
        {
            _onSetActive(false);
        }
    }

    private void OnHoldThresholdReached()
    {
        if (!_isPointerDown || _ignoreUntilUp) return;
        _isHoldActivated = true;
        _lastShortTapUpMs = -1;
        _onSetActive(true);
    }

    private void StopHoldTimer()
    {
        if (_holdTimer != null)
        {
            _holdTimer.Stop();
            _holdTimer = null;
        }
    }
}
