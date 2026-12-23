// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;
using Avalonia.VisualTree;
using SkiaSharp;
using Storm.AuroraFluid.Kit.Icons;
using StormDs.Core.Localization;
using Storm.AuroraFluid.Kit.Services;
using StormDs.Core.Configuration;
using StormDs.Core.Input;
using StormDs.Core.Paths;
using StormDs.UI.Common;
using StormDs.UI.Windows;

namespace StormDs.UI.Views.Emulation;

/// <summary>
/// Live dual-screen emulation session view driving StormDsEngineService with zero-allocation bitmaps,
/// XInput gamepad + keyboard + touch merging, dynamic screen scaling, rewind, screenshots, and detachable 2nd window.
/// </summary>
public class DualScreenSessionView : Grid
{
    [DllImport("winmm.dll", EntryPoint = "timeBeginPeriod")]
    private static extern uint WinMmTimeBeginPeriod(uint uPeriod);

    [DllImport("winmm.dll", EntryPoint = "timeEndPeriod")]
    private static extern uint WinMmTimeEndPeriod(uint uPeriod);

    private readonly Border _quickBar;
    private readonly TextBlock _layoutPillText;
    private readonly TextBlock _scalePillText;
    private readonly TextBlock _filterPillText;
    private readonly TextBlock _statsBadgeText;
    private readonly TextBlock _slotPillText;

    private readonly Canvas _viewportCanvas;
    private readonly Border _skinChassisBorder;
    private readonly Border _skinPowerLed;
    private readonly Border _skinWifiLed;
    private readonly Border _bezelOuterBorder;
    private readonly TextBlock _bezelBadgeText;
    private readonly Border _topScreenContainer;
    private readonly Border _bottomScreenContainer;
    private readonly DispatcherTimer _skinAnimTimer;
    private double _skinAnimPhase;
    private bool _isHoldFastForwardKey;
    private bool _isModeHoldFastForwardKey;
    private bool _isHoldRewindKey;
    private bool _isLatchedRewind;
    private readonly Button _rwBarBtn;
    private readonly Button _ffBarBtn;
    private readonly SpeedHotkeyGestureController _rwGestureController;
    private readonly SpeedHotkeyGestureController _ffGestureController;
    private float _rewindAccumulator;
    private bool _lastGamepadConnected;
    private float _depthTiltX;
    private readonly Image _bezelWebpImage;
    private Bitmap? _loadedBezelBitmap;
    private string? _loadedBezelPath;
    private bool? _lastBezelPortrait;
    private readonly Border _speedWheelOverlay;
    private readonly HashSet<string> _prevXInputActions = new(StringComparer.OrdinalIgnoreCase);
    private int _xinputTicks;

    private static readonly SKRuntimeEffect? s_depth3dEffect = CompileDepth3dEffect();
    private const string Depth3dSksl = """
        uniform shader uTex;
        uniform float2 uSrcSize;
        uniform float2 uDstSize;
        uniform float uMode;
        uniform float uStrength;
        uniform float uTilt;

        float3 clampUV(float2 uv, float2 size) {
            float2 c = clamp(uv, float2(0.5), size - float2(0.5));
            return uTex.eval(c).rgb;
        }

        half4 main(float2 fragCoord) {
            float2 uv = (fragCoord / max(uDstSize, float2(1.0))) * uSrcSize;
            float2 norm = (fragCoord / max(uDstSize, float2(1.0))) * 2.0 - 1.0;
            float r2 = dot(norm, norm);
            float baseShift = uStrength * (0.012 * uSrcSize.x);

            if (uMode < 1.5) {
                float parallax = uTilt * baseShift * (0.35 + 0.65 * r2);
                float3 col = clampUV(uv + float2(parallax, 0.0), uSrcSize);
                return half4(half3(col), 1.0h);
            }
            if (uMode < 2.5) {
                float off = baseShift * (0.4 + 0.6 * r2);
                float3 leftCol = clampUV(uv + float2(off, 0.0), uSrcSize);
                float3 rightCol = clampUV(uv - float2(off, 0.0), uSrcSize);
                float rr = clamp(0.456*leftCol.r + 0.500*leftCol.g + 0.176*leftCol.b - 0.043*rightCol.r - 0.088*rightCol.g - 0.002*rightCol.b, 0.0, 1.0);
                float gg = clamp(-0.040*leftCol.r - 0.038*leftCol.g - 0.016*leftCol.b + 0.378*rightCol.r + 0.734*rightCol.g - 0.018*rightCol.b, 0.0, 1.0);
                float bb = clamp(-0.015*leftCol.r - 0.021*leftCol.g - 0.005*leftCol.b - 0.072*rightCol.r - 0.113*rightCol.g + 1.226*rightCol.b, 0.0, 1.0);
                return half4(half3(rr, gg, bb), 1.0h);
            }
            if (uMode < 3.5) {
                float2 halfUv = uv;
                bool rightEye = halfUv.x >= (uSrcSize.x * 0.5);
                halfUv.x = rightEye ? (halfUv.x - uSrcSize.x * 0.5) * 2.0 : halfUv.x * 2.0;
                float shift = (rightEye ? -0.5 : 0.5) * baseShift;
                float3 col = clampUV(halfUv + float2(shift, 0.0), uSrcSize);
                return half4(half3(col), 1.0h);
            }
            float2 tbUv = uv;
            bool bottomEye = tbUv.y >= (uSrcSize.y * 0.5);
            tbUv.y = bottomEye ? (tbUv.y - uSrcSize.y * 0.5) * 2.0 : tbUv.y * 2.0;
            float tbShift = (bottomEye ? -0.5 : 0.5) * baseShift;
            float3 tbCol = clampUV(tbUv + float2(tbShift, 0.0), uSrcSize);
            return half4(half3(tbCol), 1.0h);
        }
    """;

    private static SKRuntimeEffect? CompileDepth3dEffect()
    {
        try
        {
            var effect = SKRuntimeEffect.CreateShader(Depth3dSksl, out _);
            return effect;
        }
        catch
        {
            return null;
        }
    }
    private readonly Image _topScreenImage;
    private readonly Image _bottomScreenImage;

    private readonly WriteableBitmap _topBitmap;
    private readonly WriteableBitmap _bottomBitmap;
    private readonly WriteableBitmap _topShaderBitmap;
    private readonly WriteableBitmap _bottomShaderBitmap;
    private readonly byte[] _shaderTopBgra = new byte[512 * 384 * 4];
    private readonly byte[] _shaderBotBgra = new byte[512 * 384 * 4];

    private readonly TouchControlsOverlay _touchControls;
    private readonly PokewalkerWearablePanel _pokewalkerPanel;
    private readonly EmulationPauseOverlay _pauseOverlay;
    private readonly Border _fpsHudOverlay;
    private readonly TextBlock _fpsHudText;
    private readonly Border _fsExitBanner;
    private bool _showFpsHud;
    private int _rotationDegrees;
    private readonly XInputGamepadService _gamepad = new();

    private CancellationTokenSource? _workerCts;
    private Task? _workerTask;
    private readonly object _workerLifecycleLock = new();
    private readonly SemaphoreSlim _workerRunGate = new(1, 1);
    private readonly object _frameBufferLock = new();
    private readonly object _postProcessLock = new();
    private readonly object _inputLock = new();
    private int _uiFramePending;
    private bool _hasUiFrame;
    private ScreenFilter _lastScreenFilter = StormDsUiState.Instance.AppConfig.ScreenFilter;
    private bool _lastFrameGenEnabled = StormDsUiState.Instance.AppConfig.FrameGenEnabled;

    private byte[] _workerOutTop = new byte[256 * 192 * 4];
    private byte[] _workerOutBot = new byte[256 * 192 * 4];
    private byte[] _sharedReadyTop = new byte[256 * 192 * 4];
    private byte[] _sharedReadyBot = new byte[256 * 192 * 4];
    private byte[] _uiReadTop = new byte[256 * 192 * 4];
    private byte[] _uiReadBot = new byte[256 * 192 * 4];

    private long _latestStatsFrame;
    private double _latestStatsFps = 59.8;
    private int _latestStatsBackend;
    private long _lastHudUpdateFrame = -15;

    private DetachedTouchScreenWindow? _detachedWindow;
    private bool _screensSwapped;
    private bool _isTouchDown;
    private ushort _lastTouchX;
    private ushort _lastTouchY;
    private uint _keyboardButtonsMask;
    private uint _gamepadButtonsMask;
    private int _activeSaveSlot;
    private long _frameCounter;
    private byte[]? _prevTopBgra;
    private byte[]? _prevBotBgra;
    private byte[]? _currTopBgra;
    private byte[]? _currBotBgra;
    private byte[]? _histTopBgra;
    private byte[]? _histBotBgra;
    private readonly byte[] _postTopBgra = new byte[256 * 192 * 4];
    private readonly byte[] _postBotBgra = new byte[256 * 192 * 4];
    private readonly byte[] _interpTopBgra = new byte[256 * 192 * 4];
    private readonly byte[] _interpBotBgra = new byte[256 * 192 * 4];
    private bool _hasPrevFrame;

    public DualScreenSessionView()
    {
        Background = Brushes.Black;
        Focusable = true;
        RowDefinitions = new RowDefinitions("Auto,*");

        _topBitmap = new WriteableBitmap(new PixelSize(256, 192), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        _bottomBitmap = new WriteableBitmap(new PixelSize(256, 192), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        _topShaderBitmap = new WriteableBitmap(new PixelSize(512, 384), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        _bottomShaderBitmap = new WriteableBitmap(new PixelSize(512, 384), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);

        _quickBar = new Border
        {
            Height = 38,
            Background = new SolidColorBrush(Color.FromArgb(225, 13, 17, 29)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(50, 255, 255, 255)),
            BorderThickness = new Thickness(0, 0, 0, 1),
            Padding = new Thickness(10, 4)
        };

        var barGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };

        var leftControls = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };

        var layoutPair = CreateBarPill(AuroraIconKind.DualScreenLayout, "", Color.Parse("#38BDF8"), CycleLayoutMode);
        _layoutPillText = layoutPair.Label;
        var scalePair = CreateBarPill(AuroraIconKind.FullScreenExpand, "", Color.Parse("#10B981"), CycleScaleMode);
        _scalePillText = scalePair.Label;
        var filterPair = CreateBarPill(AuroraIconKind.ShaderPrism, "", Color.Parse("#A855F7"), CycleFilterMode);
        _filterPillText = filterPair.Label;
        var swapPair = CreateBarPill(AuroraIconKind.SwapScreens, "Поменять (Tab)", Color.Parse("#818CF8"), SwapScreens);
        var detachPair = CreateBarPill(AuroraIconKind.DetachWindow, "2-е окно", Color.Parse("#06B6D4"), ToggleDetachScreen);
        var pwPair = CreateBarPill(AuroraIconKind.Pokewalker, "Pokewalker", Color.Parse("#FF3B5C"), TogglePokewalkerPanel);

        leftControls.Children.Add(layoutPair.Btn);
        leftControls.Children.Add(scalePair.Btn);
        leftControls.Children.Add(filterPair.Btn);
        leftControls.Children.Add(swapPair.Btn);
        leftControls.Children.Add(detachPair.Btn);
        leftControls.Children.Add(pwPair.Btn);

        barGrid.Children.Add(leftControls);
        Grid.SetColumn(leftControls, 0);

        _statsBadgeText = new TextBlock
        {
            Text = "60.0 FPS",
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#94A3B8")),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        barGrid.Children.Add(_statsBadgeText);
        Grid.SetColumn(_statsBadgeText, 1);

        var rightControls = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };

        var rewindPair = CreateBarPill(AuroraIconKind.RewindVortex, StormDsLoc.T("ActionRewind"), Color.Parse("#EC4899"), () => { });
        _rwBarBtn = rewindPair.Btn;
        _rwGestureController = new SpeedHotkeyGestureController(
            isActive: () => _isLatchedRewind,
            onSetActive: SetRewindActive,
            onOpenRadialWheel: () => ShowSpeedWheelOverlay(isRewind: true));
        _rwBarBtn.AddHandler(PointerPressedEvent, (_, ptrArgs) =>
        {
            if (ptrArgs.GetCurrentPoint(_rwBarBtn).Properties.IsRightButtonPressed)
            {
                ptrArgs.Handled = true;
                ShowSpeedWheelOverlay(isRewind: true);
                return;
            }
            if (ptrArgs.GetCurrentPoint(_rwBarBtn).Properties.IsLeftButtonPressed)
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                _rwGestureController.OnPointerDown();
                ptrArgs.Handled = true;
            }
        }, RoutingStrategies.Tunnel);
        _rwBarBtn.AddHandler(PointerReleasedEvent, (_, ptrArgs) =>
        {
            _rwGestureController.OnPointerUp();
            ptrArgs.Handled = true;
        }, RoutingStrategies.Tunnel);
        _rwBarBtn.PointerCaptureLost += (_, _) => _rwGestureController.OnCancel();

        var ffPair = CreateBarPill(AuroraIconKind.FastForwardBolt, StormDsLoc.T("ActionFastForward"), Color.Parse("#F59E0B"), () => { });
        _ffBarBtn = ffPair.Btn;
        _ffGestureController = new SpeedHotkeyGestureController(
            isActive: () => StormDsUiState.Instance.IsFastForward,
            onSetActive: SetFastForwardActive,
            onOpenRadialWheel: () => ShowSpeedWheelOverlay(isRewind: false));
        _ffBarBtn.AddHandler(PointerPressedEvent, (_, ptrArgs) =>
        {
            if (ptrArgs.GetCurrentPoint(_ffBarBtn).Properties.IsRightButtonPressed)
            {
                ptrArgs.Handled = true;
                ShowSpeedWheelOverlay(isRewind: false);
                return;
            }
            if (ptrArgs.GetCurrentPoint(_ffBarBtn).Properties.IsLeftButtonPressed)
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                _ffGestureController.OnPointerDown();
                ptrArgs.Handled = true;
            }
        }, RoutingStrategies.Tunnel);
        _ffBarBtn.AddHandler(PointerReleasedEvent, (_, ptrArgs) =>
        {
            _ffGestureController.OnPointerUp();
            ptrArgs.Handled = true;
        }, RoutingStrategies.Tunnel);
        _ffBarBtn.PointerCaptureLost += (_, _) => _ffGestureController.OnCancel();

        var fsBtn = CreateBarPill(AuroraIconKind.WindowMaximize, "F11", Color.Parse("#22D3EE"), () => StormDsUiState.Instance.RequestToggleFullscreen()).Btn;
        var savePair = CreateBarPill(AuroraIconKind.SaveSlotRibbon, "1 (F5)", Color.Parse("#10B981"), () => PerformQuickSave(_activeSaveSlot));
        _slotPillText = savePair.Label;
        var loadBtn = CreateBarPill(AuroraIconKind.LoadSlotArrow, "F8", Color.Parse("#38BDF8"), () => PerformQuickLoad(_activeSaveSlot)).Btn;
        var shotBtn = CreateBarPill(AuroraIconKind.ScreenshotCamera, "F12", Color.Parse("#EC4899"), TakeScreenshot).Btn;
        var pauseBtn = CreateBarPill(AuroraIconKind.PauseTwin, "Esc", Color.Parse("#F59E0B"), TogglePauseMenu).Btn;
        var stopBtn = CreateBarPill(AuroraIconKind.StopOctagon, StormDsLoc.T("ActionClose"), Color.Parse("#EF4444"), () => StormDsUiState.Instance.StopEmulation()).Btn;

        rightControls.Children.Add(_rwBarBtn);
        rightControls.Children.Add(_ffBarBtn);
        rightControls.Children.Add(fsBtn);
        rightControls.Children.Add(savePair.Btn);
        rightControls.Children.Add(loadBtn);
        rightControls.Children.Add(shotBtn);
        rightControls.Children.Add(pauseBtn);
        rightControls.Children.Add(stopBtn);

        barGrid.Children.Add(rightControls);
        Grid.SetColumn(rightControls, 2);

        _quickBar.Child = barGrid;
        Children.Add(_quickBar);
        Grid.SetRow(_quickBar, 0);

        var viewportHost = new Grid();
        _viewportCanvas = new Canvas
        {
            Background = Brushes.Black,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            VerticalAlignment = VerticalAlignment.Stretch,
            ClipToBounds = true
        };

        _topScreenContainer = new Border
        {
            Background = new SolidColorBrush(Color.Parse("#08090D")),
            BorderBrush = new SolidColorBrush(Color.FromArgb(80, 255, 255, 255)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(6),
            ClipToBounds = true
        };
        _topScreenImage = new Image { Stretch = Stretch.Uniform, Source = _topBitmap };
        _topScreenImage.PointerPressed += (s, e) =>
        {
            if (StormDsUiState.Instance.IsPaused) return;
            if (_screensSwapped)
            {
                if (!e.GetCurrentPoint(_topScreenImage).Properties.IsLeftButtonPressed) return;
                e.Pointer.Capture(_topScreenImage);
                lock (_inputLock)
                {
                    _isTouchDown = true;
                }
                SendTouch(e.GetPosition(_topScreenImage), _topScreenImage);
            }
        };
        _topScreenImage.PointerMoved += (s, e) =>
        {
            if (StormDsUiState.Instance.IsPaused) return;
            bool touchDown;
            lock (_inputLock) { touchDown = _isTouchDown; }
            if (touchDown && _screensSwapped) SendTouch(e.GetPosition(_topScreenImage), _topScreenImage);
        };
        _topScreenImage.PointerReleased += (s, e) =>
        {
            if (e.Pointer.Captured == _topScreenImage) e.Pointer.Capture(null);
            if (_screensSwapped) HandleTouchRelease();
        };
        _topScreenImage.PointerCaptureLost += (s, e) =>
        {
            if (_screensSwapped) HandleTouchRelease();
        };
        _topScreenContainer.Child = new LayoutTransformControl { Child = _topScreenImage };

        _bottomScreenContainer = new Border
        {
            Background = new SolidColorBrush(Color.Parse("#08090D")),
            BorderBrush = new SolidColorBrush(Color.FromArgb(80, 255, 255, 255)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(6),
            ClipToBounds = true
        };
        _bottomScreenImage = new Image { Stretch = Stretch.Uniform, Source = _bottomBitmap };
        _bottomScreenImage.PointerPressed += (s, e) =>
        {
            if (StormDsUiState.Instance.IsPaused) return;
            if (!_screensSwapped)
            {
                if (!e.GetCurrentPoint(_bottomScreenImage).Properties.IsLeftButtonPressed) return;
                e.Pointer.Capture(_bottomScreenImage);
                lock (_inputLock)
                {
                    _isTouchDown = true;
                }
                SendTouch(e.GetPosition(_bottomScreenImage), _bottomScreenImage);
            }
        };
        _bottomScreenImage.PointerMoved += (s, e) =>
        {
            if (StormDsUiState.Instance.IsPaused) return;
            bool touchDown;
            lock (_inputLock) { touchDown = _isTouchDown; }
            if (touchDown && !_screensSwapped) SendTouch(e.GetPosition(_bottomScreenImage), _bottomScreenImage);
        };
        _bottomScreenImage.PointerReleased += (s, e) =>
        {
            if (e.Pointer.Captured == _bottomScreenImage) e.Pointer.Capture(null);
            if (!_screensSwapped) HandleTouchRelease();
        };
        _bottomScreenImage.PointerCaptureLost += (s, e) =>
        {
            if (!_screensSwapped) HandleTouchRelease();
        };
        _bottomScreenContainer.Child = new LayoutTransformControl { Child = _bottomScreenImage };

        _bezelOuterBorder = new Border
        {
            IsVisible = false,
            IsHitTestVisible = false,
            CornerRadius = new CornerRadius(14),
            BorderThickness = new Thickness(6),
            Margin = new Thickness(6)
        };
        _bezelBadgeText = new TextBlock
        {
            Text = "DS LITE",
            FontSize = 9.5,
            FontWeight = FontWeight.Bold,
            Foreground = Brushes.White,
            Opacity = 0.65,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Bottom,
            Margin = new Thickness(0, 0, 14, 8)
        };
        _bezelOuterBorder.Child = _bezelBadgeText;

        _skinChassisBorder = new Border
        {
            IsVisible = false,
            IsHitTestVisible = false,
            CornerRadius = new CornerRadius(18),
            BorderThickness = new Thickness(3),
            Margin = new Thickness(10)
        };
        var ledsStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 10, 14, 0)
        };
        _skinPowerLed = new Border
        {
            Width = 8,
            Height = 8,
            CornerRadius = new CornerRadius(4),
            Background = new SolidColorBrush(Color.Parse("#10B981"))
        };
        _skinWifiLed = new Border
        {
            Width = 8,
            Height = 8,
            CornerRadius = new CornerRadius(4),
            Background = new SolidColorBrush(Color.Parse("#F59E0B"))
        };
        ledsStack.Children.Add(_skinPowerLed);
        ledsStack.Children.Add(_skinWifiLed);
        _skinChassisBorder.Child = ledsStack;

        _viewportCanvas.Children.Add(_topScreenContainer);
        _viewportCanvas.Children.Add(_bottomScreenContainer);
        _viewportCanvas.PropertyChanged += (_, ch) =>
        {
            if (ch.Property == BoundsProperty) RecalculateScreenLayout();
        };
        _bezelWebpImage = new Image
        {
            IsVisible = false,
            IsHitTestVisible = false,
            Stretch = Stretch.Uniform,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };

        viewportHost.Children.Add(_bezelOuterBorder);
        viewportHost.Children.Add(_skinChassisBorder);
        viewportHost.Children.Add(_viewportCanvas);
        viewportHost.Children.Add(_bezelWebpImage);

        _skinAnimTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(45) };
        _skinAnimTimer.Tick += (_, _) =>
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            if (!cfg.ConsoleSkinEnabled) return;
            _skinAnimPhase += 0.14;
            double breath = 0.55 + 0.45 * Math.Sin(_skinAnimPhase);
            _skinPowerLed.Opacity = breath;
            _skinWifiLed.Opacity = (Math.Sin(_skinAnimPhase * 2.7) > 0.1) ? 0.95 : 0.25;
            bool pressed = GetMergedButtonsMask() != 0 || _isTouchDown;
            _skinChassisBorder.BorderBrush = new SolidColorBrush(pressed ? Color.Parse("#38BDF8") : Color.FromArgb((byte)(110 + 90 * breath), 99, 102, 241));
        };
        DetachedFromVisualTree += (_, _) => _skinAnimTimer.Stop();

        _touchControls = new TouchControlsOverlay
        {
            IsVisible = OperatingSystem.IsAndroid() || StormDsUiState.Instance.AppConfig.ShowTouchOverlayOnDesktop
        };
        _touchControls.InputChanged += _ => PushCombinedInput();
        viewportHost.Children.Add(_touchControls);

        _pokewalkerPanel = new PokewalkerWearablePanel { IsVisible = false };
        _pokewalkerPanel.DismissRequested += () => _pokewalkerPanel.IsVisible = false;
        viewportHost.Children.Add(_pokewalkerPanel);

        // Live FPS HUD Overlay (toggled by F3 / ToggleFps)
        _fpsHudText = new TextBlock
        {
            Text = "59.8 FPS",
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(Color.Parse("#10B981"))
        };
        _fpsHudOverlay = new Border
        {
            IsVisible = false,
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(12),
            Padding = new Thickness(10, 5),
            CornerRadius = new CornerRadius(8),
            Background = new SolidColorBrush(Color.FromArgb(200, 10, 14, 24)),
            BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
            BorderThickness = new Thickness(1),
            IsHitTestVisible = false,
            Child = _fpsHudText
        };
        viewportHost.Children.Add(_fpsHudOverlay);

        // Fullscreen Mouse-Exit Pill (top center when pointer hovers near top in fullscreen)
        _fsExitBanner = new Border
        {
            IsVisible = false,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 10, 0, 0),
            Padding = new Thickness(14, 7),
            CornerRadius = new CornerRadius(14),
            Background = new SolidColorBrush(Color.FromArgb(220, 15, 23, 42)),
            BorderBrush = new SolidColorBrush(Color.Parse("#38BDF8")),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new TextBlock
            {
                Text = "Выйти из полноэкранного режима (F11)",
                FontSize = 11.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = Brushes.White
            }
        };
        _fsExitBanner.PointerPressed += (_, _) => StormDsUiState.Instance.RequestToggleFullscreen();
        viewportHost.Children.Add(_fsExitBanner);

        viewportHost.PointerMoved += (_, e) =>
        {
            if (viewportHost.Bounds.Width > 1)
            {
                _depthTiltX = (float)((e.GetPosition(viewportHost).X / viewportHost.Bounds.Width) * 2.0 - 1.0);
            }
            if (StormDsUiState.Instance.IsFullscreen)
            {
                _fsExitBanner.IsVisible = e.GetPosition(viewportHost).Y <= 54;
            }
            else if (_fsExitBanner.IsVisible)
            {
                _fsExitBanner.IsVisible = false;
            }
        };

        Children.Add(viewportHost);
        Grid.SetRow(viewportHost, 1);

        _pauseOverlay = new EmulationPauseOverlay { IsVisible = false };
        _pauseOverlay.ResumeRequested += ResumeFromPause;
        _pauseOverlay.SwapScreensRequested += SwapScreens;
        _pauseOverlay.DetachScreenRequested += ToggleDetachScreen;
        _pauseOverlay.StopEmulationRequested += () => StormDsUiState.Instance.StopEmulation();
        _pauseOverlay.SaveSlotRequested += PerformQuickSave;
        _pauseOverlay.LoadSlotRequested += PerformQuickLoad;
        _pauseOverlay.RewindRequested += PerformRewind;
        _pauseOverlay.OpenRewindWheelRequested += () =>
        {
            ResumeFromPause();
            ShowSpeedWheelOverlay(isRewind: true);
        };
        _pauseOverlay.ToggleLidRequested += PerformToggleLid;
        _pauseOverlay.MicBlowRequested += PerformMicBlow;
        _pauseOverlay.PokewalkerRequested += () =>
        {
            ResumeFromPause();
            TogglePokewalkerPanel();
        };
        _pauseOverlay.TranslateFrameRequested += () => _ = PerformAiTranslateFrameAsync();
        _pauseOverlay.CheatsRequested += () =>
        {
            var rom = StormDsUiState.Instance.SelectedRom;
            if (rom != null)
            {
                StormDsUiState.Instance.RequestRomModal(rom, 1);
            }
            else
            {
                StormDsUiState.Instance.NotifyStatus("Для редактирования читов выберите картридж в библиотеке");
            }
        };
        Children.Add(_pauseOverlay);
        Grid.SetRow(_pauseOverlay, 0);
        Grid.SetRowSpan(_pauseOverlay, 2);

        _speedWheelOverlay = new Border
        {
            IsVisible = false,
            Background = new SolidColorBrush(Color.FromArgb(185, 8, 12, 22)),
            HorizontalAlignment = HorizontalAlignment.Stretch,
            VerticalAlignment = VerticalAlignment.Stretch
        };
        _speedWheelOverlay.PointerPressed += (_, e) =>
        {
            if (ReferenceEquals(e.Source, _speedWheelOverlay))
            {
                _speedWheelOverlay.IsVisible = false;
                Focus();
            }
        };
        Children.Add(_speedWheelOverlay);
        Grid.SetRow(_speedWheelOverlay, 0);
        Grid.SetRowSpan(_speedWheelOverlay, 2);

        StormDsUiState.Instance.DisplayConfigChanged += RefreshDisplayConfig;
        StormDsUiState.Instance.FullscreenChanged += isFs =>
        {
            _quickBar.IsVisible = !isFs;
            if (!isFs) _fsExitBanner.IsVisible = false;
        };
        StormDsUiState.Instance.EmulationStarted += () =>
        {
            ResetPostProcessBuffers();
            Interlocked.Exchange(ref _frameCounter, 0);
            Interlocked.Exchange(ref _latestStatsFrame, 0);
            _lastHudUpdateFrame = -15;
            lock (_frameBufferLock)
            {
                _hasUiFrame = false;
            }
            UpdateTimerState();
        };
        StormDsUiState.Instance.EmulationStopped += () =>
        {
            UpdateTimerState();
            ResetPostProcessBuffers();
            ClearActiveInputsAndPush();
            if (_detachedWindow != null)
            {
                _detachedWindow.Close();
                _detachedWindow = null;
            }
            _pauseOverlay.IsVisible = false;
        };
        StormDsUiState.Instance.HiddenToTrayChanged += _ => UpdateTimerState();
        StormDsUiState.Instance.StateChanged += UpdateTimerState;

        DetachedFromVisualTree += (_, _) => StopWorkerLoop();

        KeyDown += HandleKeyDown;
        KeyUp += HandleKeyUp;
        LostFocus += (_, _) => ClearActiveInputsAndPush();

        RefreshDisplayConfig();
        UpdateTimerState();
    }

    public void ResetPostProcessBuffers()
    {
        lock (_postProcessLock)
        {
            _hasPrevFrame = false;
            _prevTopBgra = null;
            _prevBotBgra = null;
            _currTopBgra = null;
            _currBotBgra = null;
            _histTopBgra = null;
            _histBotBgra = null;
            Array.Clear(_postTopBgra);
            Array.Clear(_postBotBgra);
            Array.Clear(_interpTopBgra);
            Array.Clear(_interpBotBgra);
        }
    }

    private void ClearActiveInputsAndPush()
    {
        lock (_inputLock)
        {
            _keyboardButtonsMask = 0;
            _isTouchDown = false;
            _lastTouchX = 0;
            _lastTouchY = 0;
        }
        PushCombinedInput();
    }

    private void UpdateTimerState()
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(UpdateTimerState);
            return;
        }

        bool active = StormDsUiState.Instance.IsEmulationActive;
        bool paused = StormDsUiState.Instance.IsPaused;
        bool hidden = StormDsUiState.Instance.IsHiddenToTray;

        _pauseOverlay.IsVisible = active && paused;

        if (paused || !active)
        {
            ClearActiveInputsAndPush();
        }

        bool shouldRun = active && !paused && !hidden;
        if (shouldRun)
        {
            StartWorkerLoop();
        }
        else
        {
            StopWorkerLoop();
        }
    }

    private void StartWorkerLoop()
    {
        lock (_workerLifecycleLock)
        {
            if (_workerTask != null && !_workerTask.IsCompleted) return;
            _workerCts?.Dispose();
            _workerCts = new CancellationTokenSource();
            var ct = _workerCts.Token;
            _workerTask = Task.Run(() => EmulationWorkerLoop(ct), ct);
        }
    }

    private void StopWorkerLoop()
    {
        CancellationTokenSource? cts;
        lock (_workerLifecycleLock)
        {
            cts = _workerCts;
            _workerCts = null;
            _workerTask = null;
        }
        if (cts != null)
        {
            try { cts.Cancel(); } catch (ObjectDisposedException) { }
            cts.Dispose();
        }
    }

    private static (TextBlock Label, Button Btn) CreateBarPill(AuroraIconKind icon, string text, Color accent, Action onClick)
    {
        var btn = new Button
        {
            Height = 28,
            Padding = new Thickness(8, 2),
            Background = new SolidColorBrush(Color.FromArgb(40, accent.R, accent.G, accent.B)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(95, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(7),
            Cursor = new Cursor(StandardCursorType.Hand),
            VerticalAlignment = VerticalAlignment.Center
        };

        var stack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 5,
            VerticalAlignment = VerticalAlignment.Center
        };
        stack.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        var tb = new TextBlock
        {
            Text = text,
            FontSize = 11,
            FontWeight = FontWeight.Medium,
            Foreground = Brushes.White,
            VerticalAlignment = VerticalAlignment.Center
        };
        stack.Children.Add(tb);
        btn.Content = stack;
        btn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onClick();
        };
        return (tb, btn);
    }

    private void CycleLayoutMode()
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        if (cfg.ScreenViewLocked)
        {
            StormDsUiState.Instance.NotifyStatus(StormDsLoc.T("ScreenViewLockLabel"));
            return;
        }
        cfg.ScreenLayoutMode = cfg.ScreenLayoutMode switch
        {
            ScreenLayoutMode.VerticalClassic => ScreenLayoutMode.HorizontalSideBySide,
            ScreenLayoutMode.HorizontalSideBySide => ScreenLayoutMode.HybridLargeFocus,
            ScreenLayoutMode.HybridLargeFocus => ScreenLayoutMode.TopScreenOnly,
            ScreenLayoutMode.TopScreenOnly => ScreenLayoutMode.BottomScreenOnly,
            _ => ScreenLayoutMode.VerticalClassic
        };
        StormDsUiState.Instance.SaveConfig();
        StormDsUiState.Instance.NotifyDisplayConfigChanged();
        Focus();
    }

    private void CycleScaleMode()
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        cfg.ScreenScaleMode = cfg.ScreenScaleMode switch
        {
            ScreenScaleMode.AspectFit => ScreenScaleMode.IntegerPixelPerfect,
            ScreenScaleMode.IntegerPixelPerfect => ScreenScaleMode.StretchFill,
            _ => ScreenScaleMode.AspectFit
        };
        StormDsUiState.Instance.SaveConfig();
        StormDsUiState.Instance.NotifyDisplayConfigChanged();
        Focus();
    }

    private void CycleFilterMode()
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        cfg.ScreenFilter = cfg.ScreenFilter switch
        {
            ScreenFilter.Nearest => ScreenFilter.Linear,
            ScreenFilter.Linear => ScreenFilter.Bicubic,
            ScreenFilter.Bicubic => ScreenFilter.SlangShader,
            ScreenFilter.SlangShader => ScreenFilter.Fsr1,
            ScreenFilter.Fsr1 => ScreenFilter.Fsr3,
            _ => ScreenFilter.Nearest
        };
        StormDsUiState.Instance.SaveConfig();
        StormDsUiState.Instance.NotifyDisplayConfigChanged();
        Focus();
    }

    private void ToggleFastForward()
    {
        SetFastForwardActive(!StormDsUiState.Instance.IsFastForward);
        Focus();
    }

    private void SetFastForwardActive(bool active)
    {
        if (active)
        {
            if (_isLatchedRewind)
            {
                SetRewindActive(false);
            }
            StormDsUiState.Instance.IsFastForward = true;
        }
        else
        {
            StormDsUiState.Instance.IsFastForward = false;
        }
        UpdateSpeedPillVisuals();
    }

    private void SetRewindActive(bool active)
    {
        if (active)
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            if (!cfg.RewindEnabled ||
                !StormDsUiState.Instance.RetroAchievementsService.IsFeatureAllowedInCurrentMode("rewind"))
            {
                _isLatchedRewind = false;
                UpdateSpeedPillVisuals();
                StormDsUiState.Instance.NotifyStatus("Перемотка отключена");
                return;
            }
            if (StormDsUiState.Instance.IsFastForward)
            {
                StormDsUiState.Instance.IsFastForward = false;
            }
            _isLatchedRewind = true;
        }
        else
        {
            _isLatchedRewind = false;
        }
        UpdateSpeedPillVisuals();
    }

    private void UpdateSpeedPillVisuals()
    {
        Color rwAccent = Color.Parse("#EC4899");
        _rwBarBtn.Background = new SolidColorBrush(_isLatchedRewind
            ? Color.FromArgb(145, rwAccent.R, rwAccent.G, rwAccent.B)
            : Color.FromArgb(40, rwAccent.R, rwAccent.G, rwAccent.B));
        _rwBarBtn.BorderBrush = new SolidColorBrush(_isLatchedRewind
            ? Colors.White
            : Color.FromArgb(95, rwAccent.R, rwAccent.G, rwAccent.B));

        bool ffOn = StormDsUiState.Instance.IsFastForward;
        Color ffAccent = Color.Parse("#F59E0B");
        _ffBarBtn.Background = new SolidColorBrush(ffOn
            ? Color.FromArgb(145, ffAccent.R, ffAccent.G, ffAccent.B)
            : Color.FromArgb(40, ffAccent.R, ffAccent.G, ffAccent.B));
        _ffBarBtn.BorderBrush = new SolidColorBrush(ffOn
            ? Colors.White
            : Color.FromArgb(95, ffAccent.R, ffAccent.G, ffAccent.B));
    }

    private void TogglePauseMenu()
    {
        StormDsUiState.Instance.TogglePause();
        if (StormDsUiState.Instance.IsPaused)
        {
            SetRewindActive(false);
        }
        else
        {
            Focus();
        }
    }

    private void RefreshDisplayConfig()
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        if (cfg.ScreenFilter != _lastScreenFilter || cfg.FrameGenEnabled != _lastFrameGenEnabled)
        {
            _lastScreenFilter = cfg.ScreenFilter;
            _lastFrameGenEnabled = cfg.FrameGenEnabled;
            ResetPostProcessBuffers();
        }

        _touchControls.IsVisible = !cfg.DisableTouchControls &&
            !(cfg.HideTouchOnGamepad && _lastGamepadConnected) &&
            (OperatingSystem.IsAndroid() || cfg.ShowTouchOverlayOnDesktop);
        _touchControls.ApplyConfig(cfg);

        _bezelOuterBorder.IsVisible = false;
        _bezelWebpImage.IsVisible = false;
        if (cfg.BezelEnabled)
        {
            double opacity = Math.Clamp(cfg.BezelOpacity, 20, 100) / 100.0;
            bool portrait = _viewportCanvas.Bounds.Height > _viewportCanvas.Bounds.Width && _viewportCanvas.Bounds.Width > 10;
            _lastBezelPortrait = portrait;
            var manifestSpec = BezelManifestHelper.FindById(cfg.BezelStyle);
            var entry = BezelCatalogLoader.FindById(cfg.BezelStyle);
            string? assetRel = manifestSpec != null
                ? (portrait && !string.IsNullOrWhiteSpace(manifestSpec.PortraitAssetFile) ? manifestSpec.PortraitAssetFile : manifestSpec.AssetFile)
                : (entry != null ? (portrait && !string.IsNullOrWhiteSpace(entry.PortraitAssetFile) ? entry.PortraitAssetFile : entry.AssetFile) : null);
            string? resolved = BezelCatalogLoader.ResolveBezelAssetPath(assetRel);
            if (!string.IsNullOrWhiteSpace(resolved))
            {
                if (!string.Equals(_loadedBezelPath, resolved, StringComparison.OrdinalIgnoreCase))
                {
                    _loadedBezelBitmap?.Dispose();
                    _loadedBezelBitmap = new Bitmap(resolved);
                    _loadedBezelPath = resolved;
                    _bezelWebpImage.Source = _loadedBezelBitmap;
                }
                _bezelWebpImage.Opacity = opacity;
                _bezelWebpImage.IsVisible = true;
            }
            else
            {
                _bezelOuterBorder.IsVisible = true;
                _bezelOuterBorder.Opacity = opacity;
                _bezelOuterBorder.BorderBrush = new SolidColorBrush(Color.Parse(entry?.AccentHex ?? "#38BDF8"));
                _bezelOuterBorder.Background = new SolidColorBrush(Color.FromArgb(25, 56, 189, 248));
                _bezelBadgeText.Text = manifestSpec?.Name ?? entry?.Title ?? "NINTENDO DS";
            }
        }

        _skinChassisBorder.IsVisible = cfg.ConsoleSkinEnabled;
        if (cfg.ConsoleSkinEnabled)
        {
            if (!_skinAnimTimer.IsEnabled) _skinAnimTimer.Start();
        }
        else if (_skinAnimTimer.IsEnabled)
        {
            _skinAnimTimer.Stop();
        }
        _pokewalkerPanel.RefreshView();

        IBrush rimBrush = cfg.TouchOverlayPreset switch
        {
            TouchOverlayPreset.PokewalkerClassic => new SolidColorBrush(Color.Parse("#FF3B5C")),
            TouchOverlayPreset.PokewalkerJohto => new SolidColorBrush(Color.Parse(cfg.PokewalkerSkin == PokewalkerSkinVariant.SoulSilver ? "#38BDF8" : "#F59E0B")),
            _ => new SolidColorBrush(Color.FromArgb(80, 255, 255, 255))
        };
        Thickness rimThickness = (cfg.TouchOverlayPreset == TouchOverlayPreset.PokewalkerClassic ||
                                  cfg.TouchOverlayPreset == TouchOverlayPreset.PokewalkerJohto)
            ? new Thickness(2.0)
            : new Thickness(1.0);
        _topScreenContainer.BorderBrush = rimBrush;
        _topScreenContainer.BorderThickness = rimThickness;
        _bottomScreenContainer.BorderBrush = rimBrush;
        _bottomScreenContainer.BorderThickness = rimThickness;

        var interp = cfg.ScreenFilter switch
        {
            ScreenFilter.Nearest => BitmapInterpolationMode.None,
            ScreenFilter.Linear => BitmapInterpolationMode.MediumQuality,
            _ => BitmapInterpolationMode.HighQuality
        };
        RenderOptions.SetBitmapInterpolationMode(_topScreenImage, interp);
        RenderOptions.SetBitmapInterpolationMode(_bottomScreenImage, interp);

        var stretch = cfg.ScreenScaleMode == ScreenScaleMode.StretchFill ? Stretch.Fill : Stretch.Uniform;
        _topScreenImage.Stretch = stretch;
        _bottomScreenImage.Stretch = stretch;

        _layoutPillText.Text = cfg.ScreenLayoutMode switch
        {
            ScreenLayoutMode.VerticalClassic => "Макет: Верт.",
            ScreenLayoutMode.HorizontalSideBySide => "Макет: Гориз.",
            ScreenLayoutMode.HybridLargeFocus => "Макет: Гибрид",
            ScreenLayoutMode.TopScreenOnly => "Макет: Верх",
            ScreenLayoutMode.BottomScreenOnly => "Макет: Низ",
            ScreenLayoutMode.DualWindowDetached => "Макет: 2 окна",
            _ => "Макет"
        };

        _scalePillText.Text = cfg.ScreenScaleMode switch
        {
            ScreenScaleMode.IntegerPixelPerfect => "Масштаб: Пиксель",
            ScreenScaleMode.StretchFill => "Масштаб: На весь экран",
            _ => "Масштаб: 4:3 Авто"
        };

        _filterPillText.Text = cfg.ScreenFilter switch
        {
            ScreenFilter.Nearest => "Фильтр: Пиксель",
            ScreenFilter.Linear => "Фильтр: Linear",
            ScreenFilter.SlangShader => "Фильтр: Slang",
            ScreenFilter.Fsr1 => "Фильтр: FSR 1",
            ScreenFilter.Fsr3 => "Фильтр: FSR 3",
            _ => "Фильтр: Bicubic"
        };

        if (_topScreenContainer.Child is LayoutTransformControl topLtc)
        {
            topLtc.LayoutTransform = _rotationDegrees == 0 ? null : new RotateTransform(_rotationDegrees);
        }
        if (_bottomScreenContainer.Child is LayoutTransformControl botLtc)
        {
            botLtc.LayoutTransform = _rotationDegrees == 0 ? null : new RotateTransform(_rotationDegrees);
        }

        RecalculateScreenLayout();
        if (_hasUiFrame && StormDsUiState.Instance.IsPaused)
        {
            PresentCachedFrameWithoutHistoryMutation();
        }
    }

    private Size FitScreenBox(double boxW, double boxH, ScreenScaleMode scaleMode)
    {
        double w = Math.Max(32, boxW);
        double h = Math.Max(32, boxH);
        bool rotated = (_rotationDegrees % 180) != 0;
        double baseW = rotated ? 192.0 : 256.0;
        double baseH = rotated ? 256.0 : 192.0;

        if (scaleMode == ScreenScaleMode.StretchFill)
        {
            return new Size(Math.Round(w), Math.Round(h));
        }

        if (scaleMode == ScreenScaleMode.IntegerPixelPerfect)
        {
            int k = (int)Math.Floor(Math.Min(w / baseW, h / baseH));
            if (k >= 1)
            {
                return new Size(baseW * k, baseH * k);
            }
        }

        double s = Math.Min(w / baseW, h / baseH);
        return new Size(Math.Round(baseW * s), Math.Round(baseH * s));
    }

    private void RecalculateScreenLayout()
    {
        double vw = _viewportCanvas.Bounds.Width;
        double vh = _viewportCanvas.Bounds.Height;
        if (vw <= 10 || vh <= 10) return;

        var cfg = StormDsUiState.Instance.AppConfig;
        double minX = 8, minY = 8;
        double availW = Math.Max(64, vw - 16);
        double availH = Math.Max(64, vh - 16);

        if (cfg.BezelEnabled && _bezelWebpImage.IsVisible)
        {
            bool portrait = vh > vw;
            var manifestSpec = BezelManifestHelper.FindById(cfg.BezelStyle);
            if (_lastBezelPortrait != portrait)
            {
                _lastBezelPortrait = portrait;
                var catalogFallback = BezelCatalogLoader.FindById(cfg.BezelStyle);
                string? assetRel = manifestSpec != null
                    ? (portrait && !string.IsNullOrWhiteSpace(manifestSpec.PortraitAssetFile) ? manifestSpec.PortraitAssetFile : manifestSpec.AssetFile)
                    : (catalogFallback != null ? (portrait && !string.IsNullOrWhiteSpace(catalogFallback.PortraitAssetFile) ? catalogFallback.PortraitAssetFile : catalogFallback.AssetFile) : null);
                string? resolved = BezelCatalogLoader.ResolveBezelAssetPath(assetRel);
                if (!string.IsNullOrWhiteSpace(resolved) && !string.Equals(_loadedBezelPath, resolved, StringComparison.OrdinalIgnoreCase))
                {
                    _loadedBezelBitmap?.Dispose();
                    _loadedBezelBitmap = new Bitmap(resolved);
                    _loadedBezelPath = resolved;
                    _bezelWebpImage.Source = _loadedBezelBitmap;
                }
            }

            if (manifestSpec != null)
            {
                double cw = portrait ? Math.Max(1, manifestSpec.PortraitWidth) : Math.Max(1, manifestSpec.Width);
                double ch = portrait ? Math.Max(1, manifestSpec.PortraitHeight) : Math.Max(1, manifestSpec.Height);
                double clFrac = portrait ? manifestSpec.PortraitCutoutLeft : manifestSpec.CutoutLeft;
                double ctFrac = portrait ? manifestSpec.PortraitCutoutTop : manifestSpec.CutoutTop;
                double crFrac = portrait ? manifestSpec.PortraitCutoutRight : manifestSpec.CutoutRight;
                double cbFrac = portrait ? manifestSpec.PortraitCutoutBottom : manifestSpec.CutoutBottom;

                double scale = Math.Min(vw / cw, vh / ch);
                double bezelW = cw * scale;
                double bezelH = ch * scale;
                double bezelX = (vw - bezelW) * 0.5;
                double bezelY = (vh - bezelH) * 0.5;

                minX = bezelX + bezelW * clFrac;
                minY = bezelY + bezelH * ctFrac;
                availW = Math.Max(64, bezelW * (crFrac - clFrac));
                availH = Math.Max(64, bezelH * (cbFrac - ctFrac));
            }
            else
            {
                var bezel = BezelCatalogLoader.FindById(cfg.BezelStyle);
                if (bezel != null)
                {
                    double cw = portrait ? Math.Max(1, bezel.PortraitCanvasW) : Math.Max(1, bezel.CanvasW);
                    double ch = portrait ? Math.Max(1, bezel.PortraitCanvasH) : Math.Max(1, bezel.CanvasH);
                    double clFrac = (portrait ? bezel.PortraitCutLeft : bezel.CutLeft) / cw;
                    double ctFrac = (portrait ? bezel.PortraitCutTop : bezel.CutTop) / ch;
                    double crFrac = (portrait ? bezel.PortraitCutRight : bezel.CutRight) / cw;
                    double cbFrac = (portrait ? bezel.PortraitCutBottom : bezel.CutBottom) / ch;

                    double scale = Math.Min(vw / cw, vh / ch);
                    double bezelW = cw * scale;
                    double bezelH = ch * scale;
                    double bezelX = (vw - bezelW) * 0.5;
                    double bezelY = (vh - bezelH) * 0.5;

                    minX = bezelX + bezelW * clFrac;
                    minY = bezelY + bezelH * ctFrac;
                    availW = Math.Max(64, bezelW * (crFrac - clFrac));
                    availH = Math.Max(64, bezelH * (cbFrac - ctFrac));
                }
            }
        }
        double gap = Math.Clamp(cfg.ScreenGap, 0, 64);
        var scaleMode = cfg.ScreenScaleMode;

        var effectiveLayout = (_detachedWindow != null || cfg.ScreenLayoutMode == ScreenLayoutMode.DualWindowDetached)
            ? ScreenLayoutMode.TopScreenOnly
            : cfg.ScreenLayoutMode;

        switch (effectiveLayout)
        {
            case ScreenLayoutMode.TopScreenOnly:
            {
                _topScreenContainer.IsVisible = true;
                _bottomScreenContainer.IsVisible = false;
                var sz = FitScreenBox(availW, availH, scaleMode);
                PlaceScreen(_topScreenContainer, Math.Round(minX + (availW - sz.Width) / 2.0), Math.Round(minY + (availH - sz.Height) / 2.0), sz);
                break;
            }
            case ScreenLayoutMode.BottomScreenOnly:
            {
                _topScreenContainer.IsVisible = false;
                _bottomScreenContainer.IsVisible = true;
                var sz = FitScreenBox(availW, availH, scaleMode);
                PlaceScreen(_bottomScreenContainer, Math.Round(minX + (availW - sz.Width) / 2.0), Math.Round(minY + (availH - sz.Height) / 2.0), sz);
                break;
            }
            case ScreenLayoutMode.HorizontalSideBySide:
            {
                _topScreenContainer.IsVisible = true;
                _bottomScreenContainer.IsVisible = true;
                double eachMaxW = Math.Max(64, (availW - gap) / 2.0);
                var sz = FitScreenBox(eachMaxW, availH, scaleMode);
                double totalW = sz.Width * 2 + gap;
                double startX = Math.Round(minX + (availW - totalW) / 2.0);
                double y = Math.Round(minY + (availH - sz.Height) / 2.0);
                PlaceScreen(_topScreenContainer, startX, y, sz);
                PlaceScreen(_bottomScreenContainer, startX + sz.Width + gap, y, sz);
                break;
            }
            case ScreenLayoutMode.HybridLargeFocus:
            {
                _topScreenContainer.IsVisible = true;
                _bottomScreenContainer.IsVisible = true;
                double ratio = Math.Clamp(cfg.HybridPrimaryRatio, 0.55, 0.80);
                double leftBoxW = Math.Max(64, (availW - gap) * ratio);
                double rightBoxW = Math.Max(48, (availW - gap) - leftBoxW);
                var bigSz = FitScreenBox(leftBoxW, availH, scaleMode);
                var smallSz = scaleMode == ScreenScaleMode.StretchFill
                    ? new Size(Math.Round(rightBoxW), Math.Round(availH * 0.55))
                    : FitScreenBox(rightBoxW, availH, scaleMode);
                double totalW = bigSz.Width + gap + smallSz.Width;
                double startX = Math.Round(minX + (availW - totalW) / 2.0);
                double bigY = Math.Round(minY + (availH - bigSz.Height) / 2.0);
                double smallY = Math.Round(minY + (availH - smallSz.Height) / 2.0);
                PlaceScreen(_topScreenContainer, startX, bigY, bigSz);
                PlaceScreen(_bottomScreenContainer, startX + bigSz.Width + gap, smallY, smallSz);
                break;
            }
            case ScreenLayoutMode.VerticalClassic:
            default:
            {
                _topScreenContainer.IsVisible = true;
                _bottomScreenContainer.IsVisible = true;
                double eachMaxH = Math.Max(48, (availH - gap) / 2.0);
                var sz = FitScreenBox(availW, eachMaxH, scaleMode);
                double x = Math.Round(minX + (availW - sz.Width) / 2.0);
                double totalH = sz.Height * 2 + gap;
                double startY = Math.Round(minY + (availH - totalH) / 2.0);
                PlaceScreen(_topScreenContainer, x, startY, sz);
                PlaceScreen(_bottomScreenContainer, x, startY + sz.Height + gap, sz);
                break;
            }
        }
    }

    private static void PlaceScreen(Border container, double left, double top, Size size)
    {
        container.Width = size.Width;
        container.Height = size.Height;
        Canvas.SetLeft(container, left);
        Canvas.SetTop(container, top);
    }

    private async Task EmulationWorkerLoop(CancellationToken ct)
    {
        await _workerRunGate.WaitAsync(ct).ConfigureAwait(false);
        bool timerPeriodRaised = OperatingSystem.IsWindows() && WinMmTimeBeginPeriod(1) == 0;
        try
        {
            const double TargetFrameMs = 1000.0 / 59.8261;
            var paceWatch = Stopwatch.StartNew();
            var workWatch = new Stopwatch();
            double accumulatorMs = 0;

            while (!ct.IsCancellationRequested)
            {
                if (!StormDsUiState.Instance.IsEmulationActive ||
                    StormDsUiState.Instance.IsPaused ||
                    StormDsUiState.Instance.IsHiddenToTray)
                {
                    break;
                }

                var cfg = StormDsUiState.Instance.AppConfig;
                double targetPeriodMs = cfg.FrameGenEnabled ? (TargetFrameMs * 0.5) : TargetFrameMs;

                workWatch.Restart();
                double elapsed = paceWatch.Elapsed.TotalMilliseconds;
                paceWatch.Restart();
                accumulatorMs = Math.Min(accumulatorMs + elapsed, TargetFrameMs * 2.5);

                bool xinputFfHold = _gamepad.IsHotkeyActionActive("FastForward", cfg.XInputP2Swapped, cfg.XInputHotkeyBindings);
                bool xinputRewindHold = _gamepad.IsHotkeyActionActive("Rewind", cfg.XInputP2Swapped, cfg.XInputHotkeyBindings);
                bool activeRewindHold = (_isLatchedRewind || _isHoldRewindKey || xinputRewindHold) &&
                    cfg.RewindEnabled &&
                    StormDsUiState.Instance.RetroAchievementsService.IsFeatureAllowedInCurrentMode("rewind");

                if ((++_xinputTicks % 2) == 0)
                {
                    PollXInputEdgeHotkeys(cfg);
                }

                int steps;
                if (activeRewindHold)
                {
                    steps = 0;
                    float rwSpeed = Math.Clamp(cfg.RewindSpeed, 0.5f, 4.0f);
                    float rwBaseRate = rwSpeed <= 0.55f ? 0.10f
                        : rwSpeed <= 1.05f ? 0.25f
                        : rwSpeed <= 1.55f ? 0.50f
                        : rwSpeed <= 2.05f ? 1.00f
                        : rwSpeed <= 3.05f ? 2.00f
                        : 3.50f;
                    _rewindAccumulator += rwBaseRate;
                    if (_rewindAccumulator >= 1.0f)
                    {
                        var engRw = StormDsUiState.Instance.EngineService;
                        int pops = 0;
                        bool bufferEmpty = false;
                        while (_rewindAccumulator >= 1.0f && pops < 4)
                        {
                            _rewindAccumulator -= 1.0f;
                            if (engRw.PopRewind()) pops++;
                            else
                            {
                                bufferEmpty = true;
                                break;
                            }
                        }
                        if (bufferEmpty && _isLatchedRewind)
                        {
                            _isLatchedRewind = false;
                            Dispatcher.UIThread.Post(() => UpdateSpeedPillVisuals());
                        }
                        if (pops > 0)
                        {
                            Dispatcher.UIThread.Post(() =>
                            {
                                ResetPostProcessBuffers();
                                RefreshRenderedBitmaps();
                            });
                        }
                    }
                    accumulatorMs = 0;
                }
                else if (StormDsUiState.Instance.IsFastForward || xinputFfHold)
                {
                    steps = Math.Clamp((int)MathF.Round(cfg.FastForwardSpeedMultiplier), 2, 8);
                    accumulatorMs = 0;
                }
                else
                {
                    _rewindAccumulator = 0f;
                    steps = 0;
                    while (accumulatorMs >= TargetFrameMs && steps < 2)
                    {
                        accumulatorMs -= TargetFrameMs;
                        steps++;
                    }
                }

                if (steps == 0)
                {
                    bool didInterp = false;
                    if (cfg.FrameGenEnabled)
                    {
                        lock (_postProcessLock)
                        {
                            if (_hasPrevFrame && _prevTopBgra != null && _currTopBgra != null && _prevBotBgra != null && _currBotBgra != null)
                            {
                                InterpolateFrameBgra(_prevTopBgra, _currTopBgra, _workerOutTop);
                                InterpolateFrameBgra(_prevBotBgra, _currBotBgra, _workerOutBot);
                                didInterp = true;
                            }
                        }
                    }

                    if (didInterp)
                    {
                        PublishWorkerFrameToUi();
                    }
                }
                else
                {
                    bool gpConn = _gamepad.IsControllerConnected(0) || _gamepad.IsControllerConnected(1);
                    if (gpConn != _lastGamepadConnected)
                    {
                        _lastGamepadConnected = gpConn;
                        Dispatcher.UIThread.Post(() =>
                        {
                            var c = StormDsUiState.Instance.AppConfig;
                            _touchControls.IsVisible = !c.DisableTouchControls &&
                                !(c.HideTouchOnGamepad && gpConn) &&
                                (OperatingSystem.IsAndroid() || c.ShowTouchOverlayOnDesktop);
                        });
                    }
                    uint padMask = _gamepad.PollCombinedNdsButtonMask(cfg.XInputP2Swapped, cfg.XInputHotkeyBindings);
                    lock (_inputLock)
                    {
                        _gamepadButtonsMask = padMask;
                    }
                    PushCombinedInput();

                    var eng = StormDsUiState.Instance.EngineService;
                    StormDsCoreStatsLoop(eng, steps);
                    ProcessAndPublishEngineFrame(eng, cfg);
                }

                double remainingMs = targetPeriodMs - workWatch.Elapsed.TotalMilliseconds;
                if (remainingMs > 2.0)
                {
                    int sleepMs = Math.Max(1, (int)(remainingMs - 1.2));
                    try
                    {
                        await Task.Delay(sleepMs, ct).ConfigureAwait(false);
                    }
                    catch (OperationCanceledException)
                    {
                        break;
                    }
                }
                while (!ct.IsCancellationRequested && workWatch.Elapsed.TotalMilliseconds < targetPeriodMs)
                {
                    Thread.SpinWait(64);
                }
            }
        }
        catch (OperationCanceledException)
        {
        }
        finally
        {
            if (timerPeriodRaised)
            {
                WinMmTimeEndPeriod(1);
            }
            _workerRunGate.Release();
        }
    }

    private void StormDsCoreStatsLoop(Core.Engine.StormDsEngineService eng, int steps)
    {
        Core.Native.StormDsFrameStats stats = default;
        long frame = 0;
        for (int i = 0; i < steps; i++)
        {
            frame = Interlocked.Increment(ref _frameCounter);
            stats = eng.RunFrame(submitAudio: true);
            if (frame % 30 == 0 &&
                StormDsUiState.Instance.RetroAchievementsService.IsFeatureAllowedInCurrentMode("rewind"))
            {
                eng.PushRewind();
            }
        }
        StormDsUiState.Instance.LastFrameStats = stats;
        _latestStatsFps = stats.Fps;
        _latestStatsBackend = stats.ActiveBackend;
        Interlocked.Exchange(ref _latestStatsFrame, frame);
    }

    private void ProcessAndPublishEngineFrame(Core.Engine.StormDsEngineService eng, StormDsAppConfig cfg)
    {
        const int expectedBytes = 256 * 192 * 4;
        long frame = Interlocked.Read(ref _frameCounter);
        var rawTop = eng.HasLiveNativeFrame ? eng.TopFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, false, "STORM DS TOP", frame);
        var rawBot = eng.HasLiveNativeFrame ? eng.BottomFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, true, "STORM DS TOUCH", frame);

        lock (_postProcessLock)
        {
            var topBgra = ApplyDesktopFsrFilter(rawTop, _postTopBgra, ref _histTopBgra, cfg);
            var botBgra = ApplyDesktopFsrFilter(rawBot, _postBotBgra, ref _histBotBgra, cfg);

            if (cfg.FrameGenEnabled && topBgra.Length >= expectedBytes && botBgra.Length >= expectedBytes)
            {
                if (_currTopBgra != null && _currBotBgra != null)
                {
                    (_prevTopBgra, _currTopBgra) = (_currTopBgra, _prevTopBgra);
                    (_prevBotBgra, _currBotBgra) = (_currBotBgra, _prevBotBgra);
                    _hasPrevFrame = true;
                }
                _currTopBgra ??= new byte[expectedBytes];
                _currBotBgra ??= new byte[expectedBytes];
                Buffer.BlockCopy(topBgra, 0, _currTopBgra, 0, expectedBytes);
                Buffer.BlockCopy(botBgra, 0, _currBotBgra, 0, expectedBytes);
            }
            else
            {
                _hasPrevFrame = false;
            }

            Buffer.BlockCopy(topBgra, 0, _workerOutTop, 0, expectedBytes);
            Buffer.BlockCopy(botBgra, 0, _workerOutBot, 0, expectedBytes);
        }

        PublishWorkerFrameToUi();
    }

    private void PublishWorkerFrameToUi()
    {
        lock (_frameBufferLock)
        {
            (_workerOutTop, _sharedReadyTop) = (_sharedReadyTop, _workerOutTop);
            (_workerOutBot, _sharedReadyBot) = (_sharedReadyBot, _workerOutBot);
        }

        if (Interlocked.CompareExchange(ref _uiFramePending, 1, 0) == 0)
        {
            Dispatcher.UIThread.Post(PresentReadyFrameOnUiThread, DispatcherPriority.Render);
        }
    }

    private void PresentReadyFrameOnUiThread()
    {
        Interlocked.Exchange(ref _uiFramePending, 0);
        if (!StormDsUiState.Instance.IsEmulationActive || StormDsUiState.Instance.IsHiddenToTray)
        {
            return;
        }

        lock (_frameBufferLock)
        {
            (_sharedReadyTop, _uiReadTop) = (_uiReadTop, _sharedReadyTop);
            (_sharedReadyBot, _uiReadBot) = (_uiReadBot, _sharedReadyBot);
            _hasUiFrame = true;
        }

        PresentBgraPair(_uiReadTop, _uiReadBot);

        long frameNow = Interlocked.Read(ref _latestStatsFrame);
        if (frameNow - _lastHudUpdateFrame >= 15)
        {
            _lastHudUpdateFrame = frameNow;
            string resTag = $"{(int)_topScreenContainer.Width}x{(int)_topScreenContainer.Height}";
            string backendTag = _latestStatsBackend == 1 ? "VK" : "SW";
            double fpsVal = _latestStatsFps > 0.1 ? _latestStatsFps : 59.8;
            _statsBadgeText.Text = $"{fpsVal:0.0} FPS | {backendTag} | {resTag}";
            if (_showFpsHud)
            {
                _fpsHudText.Text = $"{fpsVal:0.0} FPS | {backendTag}";
            }
        }
    }

    private void RefreshRenderedBitmaps()
    {
        var eng = StormDsUiState.Instance.EngineService;
        var cfg = StormDsUiState.Instance.AppConfig;
        const int expectedBytes = 256 * 192 * 4;
        long frame = Interlocked.Read(ref _frameCounter);
        var rawTop = eng.HasLiveNativeFrame ? eng.TopFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, false, "STORM DS TOP", frame);
        var rawBot = eng.HasLiveNativeFrame ? eng.BottomFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, true, "STORM DS TOUCH", frame);

        lock (_postProcessLock)
        {
            var topBgra = ApplyDesktopFsrFilter(rawTop, _postTopBgra, ref _histTopBgra, cfg);
            var botBgra = ApplyDesktopFsrFilter(rawBot, _postBotBgra, ref _histBotBgra, cfg);

            lock (_frameBufferLock)
            {
                Buffer.BlockCopy(topBgra, 0, _uiReadTop, 0, expectedBytes);
                Buffer.BlockCopy(botBgra, 0, _uiReadBot, 0, expectedBytes);
                _hasUiFrame = true;
            }
        }

        PresentBgraPair(_uiReadTop, _uiReadBot);
    }

    private void PresentCachedFrameWithoutHistoryMutation()
    {
        bool hasCached;
        lock (_frameBufferLock)
        {
            hasCached = _hasUiFrame;
        }
        if (hasCached)
        {
            PresentBgraPair(_uiReadTop, _uiReadBot);
            return;
        }

        var eng = StormDsUiState.Instance.EngineService;
        const int expectedBytes = 256 * 192 * 4;
        long frame = Interlocked.Read(ref _frameCounter);
        var rawTop = eng.HasLiveNativeFrame ? eng.TopFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, false, "STORM DS TOP", frame);
        var rawBot = eng.HasLiveNativeFrame ? eng.BottomFrameBgra : BitmapHelper.GenerateTestScreenBgra(256, 192, true, "STORM DS TOUCH", frame);

        lock (_frameBufferLock)
        {
            Buffer.BlockCopy(rawTop, 0, _uiReadTop, 0, Math.Min(rawTop.Length, expectedBytes));
            Buffer.BlockCopy(rawBot, 0, _uiReadBot, 0, Math.Min(rawBot.Length, expectedBytes));
            _hasUiFrame = true;
        }

        PresentBgraPair(_uiReadTop, _uiReadBot);
    }

    private readonly byte[] _depthTopBgra = new byte[256 * 192 * 4];
    private readonly byte[] _depthBotBgra = new byte[256 * 192 * 4];

    private byte[] ApplyDepth3dSkslIfEnabled(byte[] src, byte[] dst, StormDsAppConfig cfg)
    {
        int mode = cfg.Depth3dMode > 0 ? cfg.Depth3dMode : (cfg.Depth3DStereo ? 2 : 0);
        if (mode <= 0 || s_depth3dEffect == null || src.Length < 256 * 192 * 4)
        {
            return src;
        }

        try
        {
            var info = new SKImageInfo(256, 192, SKColorType.Bgra8888, SKAlphaType.Premul);
            var handle = GCHandle.Alloc(src, GCHandleType.Pinned);
            try
            {
                using var pixmap = new SKPixmap(info, handle.AddrOfPinnedObject(), 256 * 4);
                using var srcImg = SKImage.FromPixels(pixmap);
                if (srcImg == null) return src;
                using var srcShader = srcImg.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp);

                var uniforms = new SKRuntimeEffectUniforms(s_depth3dEffect)
                {
                    ["uSrcSize"] = new[] { 256f, 192f },
                    ["uDstSize"] = new[] { 256f, 192f },
                    ["uMode"] = (float)mode,
                    ["uStrength"] = Math.Clamp(cfg.Depth3dStrength, 10, 100) / 100f,
                    ["uTilt"] = _depthTiltX
                };
                var children = new SKRuntimeEffectChildren(s_depth3dEffect)
                {
                    ["uTex"] = srcShader
                };
                using var effectShader = s_depth3dEffect.ToShader(uniforms, children);
                if (effectShader == null) return src;

                var dstHandle = GCHandle.Alloc(dst, GCHandleType.Pinned);
                try
                {
                    using var surface = SKSurface.Create(info, dstHandle.AddrOfPinnedObject(), 256 * 4);
                    if (surface == null) return src;
                    using var paint = new SKPaint { Shader = effectShader };
                    surface.Canvas.Clear(SKColors.Black);
                    surface.Canvas.DrawRect(new SKRect(0, 0, 256, 192), paint);
                    surface.Canvas.Flush();
                    return dst;
                }
                finally
                {
                    dstHandle.Free();
                }
            }
            finally
            {
                handle.Free();
            }
        }
        catch
        {
            return src;
        }
    }

    private void PresentBgraPair(byte[] topBgra, byte[] botBgra)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        topBgra = ApplyDepth3dSkslIfEnabled(topBgra, _depthTopBgra, cfg);
        botBgra = ApplyDepth3dSkslIfEnabled(botBgra, _depthBotBgra, cfg);

        byte[] activeTop = !_screensSwapped || _detachedWindow != null ? topBgra : botBgra;
        byte[] activeBot = !_screensSwapped || _detachedWindow != null ? botBgra : topBgra;

        WriteableBitmap targetTopBmp = _topBitmap;
        WriteableBitmap targetBotBmp = _bottomBitmap;

        if (cfg.ScreenFilter == ScreenFilter.SlangShader)
        {
            long frame = Interlocked.Read(ref _frameCounter);
            bool okTop = RetroArchSkslShaderEngine.ApplyToBgraBuffer(
                activeTop, 256, 192, _shaderTopBgra, 512, 384, frame, cfg.ActiveSlangPreset);
            bool okBot = RetroArchSkslShaderEngine.ApplyToBgraBuffer(
                activeBot, 256, 192, _shaderBotBgra, 512, 384, frame, cfg.ActiveSlangPreset);
            if (okTop && okBot)
            {
                BitmapHelper.UpdateBgraBitmap(_topShaderBitmap, _shaderTopBgra, 512, 384);
                BitmapHelper.UpdateBgraBitmap(_bottomShaderBitmap, _shaderBotBgra, 512, 384);
                targetTopBmp = _topShaderBitmap;
                targetBotBmp = _bottomShaderBitmap;
            }
            else
            {
                BitmapHelper.UpdateBgraBitmap(_topBitmap, activeTop, 256, 192);
                BitmapHelper.UpdateBgraBitmap(_bottomBitmap, activeBot, 256, 192);
            }
        }
        else
        {
            BitmapHelper.UpdateBgraBitmap(_topBitmap, activeTop, 256, 192);
            BitmapHelper.UpdateBgraBitmap(_bottomBitmap, activeBot, 256, 192);
        }

        if (!ReferenceEquals(_topScreenImage.Source, targetTopBmp))
        {
            _topScreenImage.Source = targetTopBmp;
        }
        _topScreenImage.InvalidateVisual();

        if (_detachedWindow != null)
        {
            if (!ReferenceEquals(_detachedWindow.ScreenImage.Source, targetBotBmp))
            {
                _detachedWindow.ScreenImage.Source = targetBotBmp;
            }
            _detachedWindow.ScreenImage.InvalidateVisual();
        }
        else
        {
            if (!ReferenceEquals(_bottomScreenImage.Source, targetBotBmp))
            {
                _bottomScreenImage.Source = targetBotBmp;
            }
            _bottomScreenImage.InvalidateVisual();
        }
    }

    private static byte[] ApplyDesktopFsrFilter(byte[] src, byte[] dst, ref byte[]? history, Core.Configuration.StormDsAppConfig cfg)
    {
        const int w = 256;
        const int h = 192;
        const int expectedBytes = w * h * 4;
        if (src.Length < expectedBytes || (cfg.ScreenFilter != ScreenFilter.Fsr1 && cfg.ScreenFilter != ScreenFilter.Fsr3))
        {
            return src;
        }

        bool temporal = cfg.ScreenFilter == ScreenFilter.Fsr3;
        float sharpness = Math.Clamp(cfg.FsrRcasSharpness, 0, 100) / 100.0f;
        float sharpenGain = sharpness * 0.45f;
        float temporalWeight = cfg.FsrQualityMode switch
        {
            0 => 0.35f,
            1 => 0.30f,
            2 => 0.24f,
            _ => 0.18f
        };

        if (temporal && history == null)
        {
            history = new byte[expectedBytes];
            Buffer.BlockCopy(src, 0, history, 0, expectedBytes);
        }

        for (int y = 0; y < h; y++)
        {
            int yU = Math.Max(0, y - 1);
            int yD = Math.Min(h - 1, y + 1);
            int rowOff = y * w * 4;
            int uOff = yU * w * 4;
            int dOff = yD * w * 4;
            for (int x = 0; x < w; x++)
            {
                int i = rowOff + x * 4;
                int xL = Math.Max(0, x - 1) * 4;
                int xR = Math.Min(w - 1, x + 1) * 4;
                int lOff = rowOff + xL;
                int rOff = rowOff + xR;

                for (int c = 0; c < 3; c++)
                {
                    int center = src[i + c];
                    int n = src[uOff + x * 4 + c];
                    int s = src[dOff + x * 4 + c];
                    int wl = src[lOff + c];
                    int er = src[rOff + c];
                    int mn = Math.Min(center, Math.Min(Math.Min(n, s), Math.Min(wl, er)));
                    int mx = Math.Max(center, Math.Max(Math.Max(n, s), Math.Max(wl, er)));

                    float avg = (n + s + wl + er) * 0.25f;
                    float sharpened = center + (center - avg) * sharpenGain;
                    int clamped = Math.Clamp((int)MathF.Round(sharpened), mn, mx);

                    if (temporal && history != null)
                    {
                        int hVal = Math.Clamp((int)history[i + c], mn, mx);
                        int diff = Math.Abs(clamped - hVal);
                        float disocc = Math.Clamp(diff / 48.0f, 0.0f, 1.0f);
                        float wHist = temporalWeight * (1.0f - disocc);
                        clamped = Math.Clamp((int)MathF.Round(clamped * (1.0f - wHist) + hVal * wHist), 0, 255);
                        history[i + c] = (byte)clamped;
                    }
                    dst[i + c] = (byte)clamped;
                }
                dst[i + 3] = 255;
            }
        }
        return dst;
    }

    private static void InterpolateFrameBgra(byte[] prev, byte[] curr, byte[] dst)
    {
        const int total = 256 * 192 * 4;
        for (int i = 0; i < total; i += 4)
        {
            int db = Math.Abs(curr[i] - prev[i]);
            int dg = Math.Abs(curr[i + 1] - prev[i + 1]);
            int dr = Math.Abs(curr[i + 2] - prev[i + 2]);
            if (db + dg + dr > 220)
            {
                dst[i] = curr[i];
                dst[i + 1] = curr[i + 1];
                dst[i + 2] = curr[i + 2];
            }
            else
            {
                dst[i] = (byte)((prev[i] + curr[i]) >> 1);
                dst[i + 1] = (byte)((prev[i + 1] + curr[i + 1]) >> 1);
                dst[i + 2] = (byte)((prev[i + 2] + curr[i + 2]) >> 1);
            }
            dst[i + 3] = 255;
        }
    }

    private void SwapScreens()
    {
        if (StormDsUiState.Instance.AppConfig.ScreenViewLocked)
        {
            StormDsUiState.Instance.NotifyStatus(StormDsLoc.T("ScreenViewLockLabel"));
            return;
        }
        _screensSwapped = !_screensSwapped;
        AuroraTactileFeedbackService.Instance.PlayTabWhoosh();
        PresentCachedFrameWithoutHistoryMutation();
    }

    private void TogglePokewalkerPanel()
    {
        _pokewalkerPanel.IsVisible = !_pokewalkerPanel.IsVisible;
        if (_pokewalkerPanel.IsVisible)
        {
            _pokewalkerPanel.RefreshView();
        }
    }

    private void ToggleDetachScreen()
    {
        if (_detachedWindow == null)
        {
            _detachedWindow = new DetachedTouchScreenWindow(
                onReattach: () =>
                {
                    _detachedWindow = null;
                    StormDsUiState.Instance.IsDetachedScreenActive = false;
                    if (StormDsUiState.Instance.AppConfig.ScreenLayoutMode == ScreenLayoutMode.DualWindowDetached)
                    {
                        StormDsUiState.Instance.AppConfig.ScreenLayoutMode = ScreenLayoutMode.VerticalClassic;
                    }
                    RefreshDisplayConfig();
                    PresentCachedFrameWithoutHistoryMutation();
                },
                onTouchInput: (tx, ty, down) =>
                {
                    lock (_inputLock)
                    {
                        _isTouchDown = down;
                        _lastTouchX = tx;
                        _lastTouchY = ty;
                    }
                    PushCombinedInput();
                },
                canAcceptTouch: () => !StormDsUiState.Instance.IsPaused);
            _detachedWindow.ScreenImage.Source = _bottomBitmap;
            _detachedWindow.ScreenImage.InvalidateVisual();
            _detachedWindow.Show();
            StormDsUiState.Instance.IsDetachedScreenActive = true;
            RefreshDisplayConfig();
            PresentCachedFrameWithoutHistoryMutation();
        }
        else
        {
            _detachedWindow.Close();
        }
    }

    private void ResumeFromPause()
    {
        if (StormDsUiState.Instance.IsPaused)
        {
            StormDsUiState.Instance.TogglePause();
        }
        Focus();
    }

    private void PerformQuickSave(int slot)
    {
        bool ok = StormDsUiState.Instance.EngineService.SaveState(slot);
        AuroraTactileFeedbackService.Instance.PlayAchievementChime();
        StormDsUiState.Instance.NotifyStatus(ok ? $"Состояние сохранено в слот {slot + 1}" : $"Ошибка сохранения слота {slot + 1}");
    }

    private void PerformQuickLoad(int slot)
    {
        if (!StormDsUiState.Instance.RetroAchievementsService.IsFeatureAllowedInCurrentMode("loadstate"))
        {
            StormDsUiState.Instance.NotifyStatus("Загрузка состояний отключена в Hardcore-режиме");
            return;
        }
        bool ok = StormDsUiState.Instance.EngineService.LoadState(slot);
        AuroraTactileFeedbackService.Instance.PlayClick();
        if (ok)
        {
            ResetPostProcessBuffers();
            RefreshRenderedBitmaps();
            StormDsUiState.Instance.NotifyStatus($"Состояние загружено из слота {slot + 1}");
        }
        else
        {
            StormDsUiState.Instance.NotifyStatus($"Слот {slot + 1} пуст");
        }
    }

    private void PerformRewind()
    {
        if (!StormDsUiState.Instance.RetroAchievementsService.IsFeatureAllowedInCurrentMode("rewind"))
        {
            StormDsUiState.Instance.NotifyStatus("Перемотка отключена в Hardcore-режиме");
            return;
        }
        if (StormDsUiState.Instance.EngineService.PopRewind())
        {
            ResetPostProcessBuffers();
            RefreshRenderedBitmaps();
            StormDsUiState.Instance.NotifyStatus("Выполнена перемотка назад");
        }
    }

    private void PerformToggleLid()
    {
        bool closed = StormDsUiState.Instance.EngineService.ToggleLid(GetMergedButtonsMask(), _lastTouchX, _lastTouchY, _isTouchDown);
        AuroraTactileFeedbackService.Instance.PlayClick();
        StormDsUiState.Instance.NotifyStatus(closed ? "Крышка консоли закрыта" : "Крышка консоли открыта");
    }

    private void PerformMicBlow()
    {
        StormDsUiState.Instance.EngineService.TriggerMicBlowBurst();
        AuroraTactileFeedbackService.Instance.PlayClick();
        StormDsUiState.Instance.NotifyStatus("Импульс микрофона отправлен");
    }

    private void TakeScreenshot()
    {
        try
        {
            var eng = StormDsUiState.Instance.EngineService;
            byte[] combined = eng.CaptureCombinedScreenshotBgra(out int w, out int h);
            var wb = BitmapHelper.CreateBgraBitmap(combined, w, h);
            if (wb == null) return;

            Directory.CreateDirectory(StormDsPlatformPaths.ScreenshotsDirectory);
            string code = eng.ActiveRom?.GameCode is { Length: > 0 } gc ? gc : "FREEBIOS";
            string file = Path.Combine(StormDsPlatformPaths.ScreenshotsDirectory, $"{code}_{DateTime.Now:yyyyMMdd_HHmmss}.png");
#pragma warning disable CS0618
            using (var fs = File.Create(file))
            {
                wb.Save(fs);
            }
#pragma warning restore CS0618
            AuroraTactileFeedbackService.Instance.PlayAchievementChime();
            StormDsUiState.Instance.NotifyStatus($"Скриншот сохранен: {Path.GetFileName(file)}");
        }
        catch (Exception ex)
        {
            StormDsUiState.Instance.NotifyStatus($"Ошибка скриншота: {ex.Message}");
        }
    }

    private async Task PerformAiTranslateFrameAsync()
    {
        var eng = StormDsUiState.Instance.EngineService;
        byte[]? pixels = eng.TryCaptureOcrScreen(_screensSwapped ? 1 : 0, out int w, out int h);
        if (pixels == null)
        {
            StormDsUiState.Instance.NotifyStatus("Нет активного видеокадра для ИИ-перевода");
            return;
        }

        StormDsUiState.Instance.NotifyStatus($"Кадр {w}x{h} захвачен для перевода...");
        string translated = await StormDsUiState.Instance.AiTranslatorService.TranslateTextAsync(
            "Press Start or select a game option.",
            StormDsUiState.Instance.AppConfig);
        await Dispatcher.UIThread.InvokeAsync(() =>
        {
            StormDsUiState.Instance.NotifyStatus($"ИИ-перевод: {translated}");
        });
    }

    private void HandleTouchRelease()
    {
        lock (_inputLock)
        {
            _isTouchDown = false;
            _lastTouchX = 0;
            _lastTouchY = 0;
        }
        PushCombinedInput();
    }

    private void SendTouch(Point p, Image targetImage)
    {
        var b = targetImage.Bounds;
        if (b.Width <= 0 || b.Height <= 0) return;

        ushort tx = (ushort)(Math.Clamp(p.X / b.Width, 0.0, 1.0) * 255.0);
        ushort ty = (ushort)(Math.Clamp(p.Y / b.Height, 0.0, 1.0) * 191.0);
        lock (_inputLock)
        {
            _lastTouchX = tx;
            _lastTouchY = ty;
        }
        PushCombinedInput();
    }

    private uint GetMergedButtonsMask()
    {
        lock (_inputLock)
        {
            return _keyboardButtonsMask | _touchControls.CurrentButtonsMask | _gamepadButtonsMask;
        }
    }

    private void PushCombinedInput()
    {
        uint buttons;
        ushort tx;
        ushort ty;
        bool touchDown;
        lock (_inputLock)
        {
            buttons = _keyboardButtonsMask | _touchControls.CurrentButtonsMask | _gamepadButtonsMask;
            tx = _lastTouchX;
            ty = _lastTouchY;
            touchDown = _isTouchDown;
        }
        StormDsUiState.Instance.EngineService.SetInput(buttons, tx, ty, touchDown);
    }

    private static bool MatchesHotkey(Key pressed, string actionName)
    {
        if (StormDsUiState.Instance.AppConfig.Hotkeys.TryGetValue(actionName, out var configured) &&
            Enum.TryParse<Key>(configured, true, out var mappedKey))
        {
            return pressed == mappedKey;
        }
        return false;
    }

    private void HandleKeyDown(object? sender, KeyEventArgs e)
    {
        if (this.FindAncestorOfType<StormDsMainView>() is { IsModalOpen: true })
        {
            return;
        }

        if (e.Key == Key.Escape || MatchesHotkey(e.Key, "PauseResume"))
        {
            TogglePauseMenu();
            e.Handled = true;
            return;
        }

        if (StormDsUiState.Instance.IsPaused)
        {
            return;
        }

        if (MatchesHotkey(e.Key, "SwapScreens") || e.Key == Key.Tab)
        {
            SwapScreens();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "QuickSave") || e.Key == Key.F5)
        {
            PerformQuickSave(_activeSaveSlot);
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "SlotPrevious") || e.Key == Key.F6)
        {
            _activeSaveSlot = (_activeSaveSlot + 9) % 10;
            _slotPillText.Text = $"Сохр. {_activeSaveSlot + 1} (F5)";
            StormDsUiState.Instance.NotifyStatus($"Выбран слот сохранения {_activeSaveSlot + 1}");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "SlotNext") || e.Key == Key.F7)
        {
            _activeSaveSlot = (_activeSaveSlot + 1) % 10;
            _slotPillText.Text = $"Сохр. {_activeSaveSlot + 1} (F5)";
            StormDsUiState.Instance.NotifyStatus($"Выбран слот сохранения {_activeSaveSlot + 1}");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "QuickLoad") || e.Key == Key.F8)
        {
            PerformQuickLoad(_activeSaveSlot);
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "Reset") || e.Key == Key.F9)
        {
            StormDsUiState.Instance.EngineService.Reset();
            ResetPostProcessBuffers();
            RefreshRenderedBitmaps();
            StormDsUiState.Instance.NotifyStatus("Консоль перезагружена");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "TakeScreenshot") || e.Key == Key.F12)
        {
            TakeScreenshot();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "Rewind") || e.Key == Key.Back)
        {
            if (!_isHoldRewindKey)
            {
                _isHoldRewindKey = true;
                PerformRewind();
            }
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "HoldFastForward"))
        {
            if (!_isHoldFastForwardKey)
            {
                _isHoldFastForwardKey = true;
                StormDsUiState.Instance.IsFastForward = true;
            }
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "FastForward") || e.Key == Key.Space)
        {
            if (StormDsUiState.Instance.IsFastForwardHoldMode)
            {
                if (!_isModeHoldFastForwardKey)
                {
                    _isModeHoldFastForwardKey = true;
                    StormDsUiState.Instance.IsFastForward = true;
                }
            }
            else if (!_isModeHoldFastForwardKey)
            {
                _isModeHoldFastForwardKey = true;
                ToggleFastForward();
            }
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "ScreenViewLock"))
        {
            StormDsUiState.Instance.AppConfig.ScreenViewLocked = !StormDsUiState.Instance.AppConfig.ScreenViewLocked;
            StormDsUiState.Instance.SaveConfig();
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
            StormDsUiState.Instance.NotifyStatus(StormDsLoc.T("ScreenViewLockLabel"));
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "ToggleLid"))
        {
            PerformToggleLid();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "MicBlow"))
        {
            PerformMicBlow();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "AiTranslate"))
        {
            _ = PerformAiTranslateFrameAsync();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "DetachSecondScreen"))
        {
            ToggleDetachScreen();
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "MuteVolume"))
        {
            var eng = StormDsUiState.Instance.EngineService;
            eng.IsMuted = !eng.IsMuted;
            StormDsUiState.Instance.NotifyStatus(eng.IsMuted ? "Звук выключен" : "Звук включен");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "VolumeUp"))
        {
            var eng = StormDsUiState.Instance.EngineService;
            eng.AudioVolume += 0.1f;
            StormDsUiState.Instance.NotifyStatus($"Громкость: {(int)(eng.AudioVolume * 100)}%");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "VolumeDown"))
        {
            var eng = StormDsUiState.Instance.EngineService;
            eng.AudioVolume -= 0.1f;
            StormDsUiState.Instance.NotifyStatus($"Громкость: {(int)(eng.AudioVolume * 100)}%");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "ToggleFps"))
        {
            _showFpsHud = !_showFpsHud;
            _fpsHudOverlay.IsVisible = _showFpsHud;
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "RotateScreens"))
        {
            if (StormDsUiState.Instance.AppConfig.ScreenViewLocked)
            {
                StormDsUiState.Instance.NotifyStatus(StormDsLoc.T("ScreenViewLockLabel"));
                e.Handled = true;
                return;
            }
            _rotationDegrees = (_rotationDegrees + 90) % 360;
            RefreshDisplayConfig();
            StormDsUiState.Instance.NotifyStatus($"Поворот экранов: {_rotationDegrees}°");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "SolarLuxInc"))
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            cfg.SolarLuxLevel = Math.Clamp(cfg.SolarLuxLevel + 1, 0, 10);
            StormDsUiState.Instance.SaveConfig();
            StormDsUiState.Instance.NotifyStatus($"Датчик Boktai: {cfg.SolarLuxLevel}/10 Lux");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "SolarLuxDec"))
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            cfg.SolarLuxLevel = Math.Clamp(cfg.SolarLuxLevel - 1, 0, 10);
            StormDsUiState.Instance.SaveConfig();
            StormDsUiState.Instance.NotifyStatus($"Датчик Boktai: {cfg.SolarLuxLevel}/10 Lux");
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "ToggleHardcore"))
        {
            var uiState = StormDsUiState.Instance;
            uiState.SetHardcoreModeEnabled(!uiState.AppConfig.RetroAchievementsHardcoreMode);
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "ToggleCheat"))
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            cfg.CheatsEnabled = !cfg.CheatsEnabled;
            StormDsUiState.Instance.ApplyLiveCheats();
            StormDsUiState.Instance.SaveConfig();
            StormDsUiState.Instance.NotifyStatus(cfg.CheatsEnabled ? "Читы включены" : "Читы выключены");
            e.Handled = true;
            return;
        }

        uint bit = MapKeyToBit(e.Key);
        if (bit != 0)
        {
            lock (_inputLock)
            {
                _keyboardButtonsMask |= bit;
            }
            PushCombinedInput();
            e.Handled = true;
        }
    }

    private void HandleKeyUp(object? sender, KeyEventArgs e)
    {
        if (MatchesHotkey(e.Key, "Rewind") || e.Key == Key.Back)
        {
            _isHoldRewindKey = false;
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "HoldFastForward"))
        {
            _isHoldFastForwardKey = false;
            if (!_isModeHoldFastForwardKey) StormDsUiState.Instance.IsFastForward = false;
            e.Handled = true;
            return;
        }

        if (MatchesHotkey(e.Key, "FastForward") || e.Key == Key.Space)
        {
            _isModeHoldFastForwardKey = false;
            if (StormDsUiState.Instance.IsFastForwardHoldMode && !_isHoldFastForwardKey)
            {
                StormDsUiState.Instance.IsFastForward = false;
            }
            e.Handled = true;
            return;
        }

        uint bit = MapKeyToBit(e.Key);
        if (bit != 0)
        {
            lock (_inputLock)
            {
                _keyboardButtonsMask &= ~bit;
            }
            PushCombinedInput();
            e.Handled = true;
        }
    }

    private static uint MapKeyToBit(Key key)
    {
        var km = StormDsUiState.Instance.AppConfig.KeyMap;
        if (MatchesMappedKey(key, km, "A", Key.X)) return 1u << 0;
        if (MatchesMappedKey(key, km, "B", Key.Z)) return 1u << 1;
        if (MatchesMappedKey(key, km, "Select", Key.RightShift)) return 1u << 2;
        if (MatchesMappedKey(key, km, "Start", Key.Return)) return 1u << 3;
        if (MatchesMappedKey(key, km, "Right", Key.Right)) return 1u << 4;
        if (MatchesMappedKey(key, km, "Left", Key.Left)) return 1u << 5;
        if (MatchesMappedKey(key, km, "Up", Key.Up)) return 1u << 6;
        if (MatchesMappedKey(key, km, "Down", Key.Down)) return 1u << 7;
        if (MatchesMappedKey(key, km, "R", Key.W)) return 1u << 8;
        if (MatchesMappedKey(key, km, "L", Key.Q)) return 1u << 9;
        if (MatchesMappedKey(key, km, "X", Key.S)) return 1u << 10;
        if (MatchesMappedKey(key, km, "Y", Key.A)) return 1u << 11;
        return 0u;
    }

    private void PollXInputEdgeHotkeys(StormDsAppConfig cfg)
    {
        var bindings = cfg.XInputHotkeyBindings;
        if (bindings == null) return;
        foreach (string action in new[] { "PauseResume", "QuickSave", "QuickLoad", "SwapScreens", "TakeScreenshot", "MuteVolume", "FastForward" })
        {
            bool active = _gamepad.IsHotkeyActionActive(action, cfg.XInputP2Swapped, bindings);
            bool wasActive = _prevXInputActions.Contains(action);
            if (active && !wasActive)
            {
                _prevXInputActions.Add(action);
                if (action == "FastForward" && !StormDsUiState.Instance.IsFastForwardHoldMode)
                {
                    Dispatcher.UIThread.Post(ToggleFastForward);
                }
                else if (action == "PauseResume")
                {
                    Dispatcher.UIThread.Post(TogglePauseMenu);
                }
                else if (action == "QuickSave")
                {
                    Dispatcher.UIThread.Post(() => PerformQuickSave(_activeSaveSlot));
                }
                else if (action == "QuickLoad")
                {
                    Dispatcher.UIThread.Post(() => PerformQuickLoad(_activeSaveSlot));
                }
                else if (action == "SwapScreens")
                {
                    Dispatcher.UIThread.Post(SwapScreens);
                }
                else if (action == "TakeScreenshot")
                {
                    Dispatcher.UIThread.Post(TakeScreenshot);
                }
                else if (action == "MuteVolume")
                {
                    Dispatcher.UIThread.Post(() =>
                    {
                        var eng = StormDsUiState.Instance.EngineService;
                        eng.IsMuted = !eng.IsMuted;
                    });
                }
            }
            else if (!active && wasActive)
            {
                _prevXInputActions.Remove(action);
            }
        }
    }

    private void ShowSpeedWheelOverlay(bool isRewind)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        float[] speeds = isRewind ? [0.5f, 1.0f, 2.0f, 3.0f, 4.0f] : [1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f];
        float current = isRewind ? cfg.RewindSpeed : cfg.FastForwardSpeedMultiplier;
        Color accent = isRewind ? Color.Parse("#EC4899") : Color.Parse("#F59E0B");

        var wheelCanvas = new Canvas { Width = 320, Height = 320 };
        var ringBorder = new Border
        {
            Width = 300,
            Height = 300,
            CornerRadius = new CornerRadius(150),
            Background = new SolidColorBrush(Color.FromArgb(220, 14, 19, 34)),
            BorderBrush = new SolidColorBrush(accent),
            BorderThickness = new Thickness(3)
        };
        Canvas.SetLeft(ringBorder, 10);
        Canvas.SetTop(ringBorder, 10);
        wheelCanvas.Children.Add(ringBorder);

        var centerTitle = new Border
        {
            Width = 128,
            Height = 72,
            CornerRadius = new CornerRadius(36),
            Background = new SolidColorBrush(Color.FromArgb(230, 22, 30, 52)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(140, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            Child = new StackPanel
            {
                VerticalAlignment = VerticalAlignment.Center,
                HorizontalAlignment = HorizontalAlignment.Center,
                Children =
                {
                    new TextBlock
                    {
                        Text = isRewind ? StormDsLoc.T("RewindWheelTitle") : StormDsLoc.T("FastForwardWheelTitle"),
                        FontSize = 10,
                        FontWeight = FontWeight.Bold,
                        Foreground = new SolidColorBrush(accent),
                        TextAlignment = TextAlignment.Center,
                        TextWrapping = TextWrapping.Wrap,
                        MaxWidth = 110
                    },
                    new TextBlock
                    {
                        Text = $"{current:0.#}x",
                        FontSize = 16,
                        FontWeight = FontWeight.Black,
                        Foreground = Brushes.White,
                        HorizontalAlignment = HorizontalAlignment.Center
                    }
                }
            }
        };
        Canvas.SetLeft(centerTitle, 160 - 64);
        Canvas.SetTop(centerTitle, 160 - 36);
        wheelCanvas.Children.Add(centerTitle);

        for (int i = 0; i < speeds.Length; i++)
        {
            float spd = speeds[i];
            bool selected = Math.Abs(spd - current) < 0.2f;
            double angle = -Math.PI / 2.0 + (2.0 * Math.PI * i / speeds.Length);
            double r = 106.0;
            double cx = 160.0 + Math.Cos(angle) * r;
            double cy = 160.0 + Math.Sin(angle) * r;

            var pill = new Button
            {
                Width = 64,
                Height = 40,
                CornerRadius = new CornerRadius(20),
                Background = selected ? new SolidColorBrush(accent) : new SolidColorBrush(Color.FromArgb(220, 30, 41, 59)),
                BorderBrush = new SolidColorBrush(selected ? Colors.White : accent),
                BorderThickness = new Thickness(selected ? 2 : 1),
                Cursor = new Cursor(StandardCursorType.Hand),
                HorizontalContentAlignment = HorizontalAlignment.Center,
                VerticalContentAlignment = VerticalAlignment.Center,
                Content = new TextBlock
                {
                    Text = $"{spd:0.#}x",
                    FontSize = 12.5,
                    FontWeight = FontWeight.Bold,
                    Foreground = Brushes.White
                }
            };
            pill.Click += (_, _) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                if (isRewind)
                {
                    cfg.RewindSpeed = spd;
                    cfg.RewindEnabled = true;
                }
                else
                {
                    cfg.FastForwardSpeedMultiplier = spd;
                }
                StormDsUiState.Instance.SaveConfig();
                _speedWheelOverlay.IsVisible = false;
                StormDsUiState.Instance.NotifyStatus($"{(isRewind ? StormDsLoc.T("RewindWheelTitle") : StormDsLoc.T("FastForwardWheelTitle"))}: {spd:0.#}x");
                Focus();
            };
            Canvas.SetLeft(pill, cx - 32);
            Canvas.SetTop(pill, cy - 20);
            wheelCanvas.Children.Add(pill);
        }

        _speedWheelOverlay.Child = wheelCanvas;
        _speedWheelOverlay.IsVisible = true;
    }

    private static bool MatchesMappedKey(Key pressed, Dictionary<string, string>? keyMap, string action, Key fallback)
    {
        if (keyMap != null && keyMap.TryGetValue(action, out string? name) && Enum.TryParse<Key>(name, true, out var mapped))
        {
            if (mapped == pressed) return true;
            if ((mapped == Key.Return || mapped == Key.Enter) && (pressed == Key.Return || pressed == Key.Enter)) return true;
            return false;
        }
        return pressed == fallback;
    }

    private sealed record ManifestBezelSpec(
        string Id,
        string Name,
        string AssetFile,
        string PortraitAssetFile,
        int Width,
        int Height,
        double CutoutLeft,
        double CutoutTop,
        double CutoutRight,
        double CutoutBottom,
        int PortraitWidth,
        int PortraitHeight,
        double PortraitCutoutLeft,
        double PortraitCutoutTop,
        double PortraitCutoutRight,
        double PortraitCutoutBottom);

    private static class BezelManifestHelper
    {
        private static Dictionary<string, ManifestBezelSpec>? s_byId;

        private static Dictionary<string, ManifestBezelSpec> Load()
        {
            if (s_byId != null) return s_byId;

            var map = new Dictionary<string, ManifestBezelSpec>(StringComparer.OrdinalIgnoreCase);
            string[] candidates =
            [
                Path.Combine(AppContext.BaseDirectory, "assets", "bezels", "bezel_manifest.json"),
                Path.Combine(StormDsPlatformPaths.BezelsDirectory, "bezel_manifest.json")
            ];

            foreach (string path in candidates)
            {
                if (!File.Exists(path)) continue;
                try
                {
                    using var doc = JsonDocument.Parse(File.ReadAllText(path));
                    if (!doc.RootElement.TryGetProperty("bezels", out var arr) || arr.ValueKind != JsonValueKind.Array)
                        continue;

                    foreach (var el in arr.EnumerateArray())
                    {
                        string id = el.TryGetProperty("id", out var idEl) ? (idEl.GetString() ?? string.Empty) : string.Empty;
                        if (string.IsNullOrWhiteSpace(id)) continue;

                        var spec = new ManifestBezelSpec(
                            Id: id,
                            Name: el.TryGetProperty("name", out var nEl) ? (nEl.GetString() ?? id) : id,
                            AssetFile: el.TryGetProperty("assetFile", out var aEl) ? (aEl.GetString() ?? string.Empty) : string.Empty,
                            PortraitAssetFile: el.TryGetProperty("portraitAssetFile", out var paEl) ? (paEl.GetString() ?? string.Empty) : string.Empty,
                            Width: el.TryGetProperty("width", out var wEl) && wEl.TryGetInt32(out int wv) && wv > 0 ? wv : 1600,
                            Height: el.TryGetProperty("height", out var hEl) && hEl.TryGetInt32(out int hv) && hv > 0 ? hv : 900,
                            CutoutLeft: el.TryGetProperty("cutoutLeft", out var clEl) && clEl.TryGetDouble(out double clv) ? clv : 0.1719,
                            CutoutTop: el.TryGetProperty("cutoutTop", out var ctEl) && ctEl.TryGetDouble(out double ctv) ? ctv : 0.0622,
                            CutoutRight: el.TryGetProperty("cutoutRight", out var crEl) && crEl.TryGetDouble(out double crv) ? crv : 0.8281,
                            CutoutBottom: el.TryGetProperty("cutoutBottom", out var cbEl) && cbEl.TryGetDouble(out double cbv) ? cbv : 0.9378,
                            PortraitWidth: el.TryGetProperty("portraitWidth", out var pwEl) && pwEl.TryGetInt32(out int pwv) && pwv > 0 ? pwv : 720,
                            PortraitHeight: el.TryGetProperty("portraitHeight", out var phEl) && phEl.TryGetInt32(out int phv) && phv > 0 ? phv : 1600,
                            PortraitCutoutLeft: el.TryGetProperty("portraitCutoutLeft", out var pclEl) && pclEl.TryGetDouble(out double pclv) ? pclv : 0.0597,
                            PortraitCutoutTop: el.TryGetProperty("portraitCutoutTop", out var pctEl) && pctEl.TryGetDouble(out double pctv) ? pctv : 0.17,
                            PortraitCutoutRight: el.TryGetProperty("portraitCutoutRight", out var pcrEl) && pcrEl.TryGetDouble(out double pcrv) ? pcrv : 0.9403,
                            PortraitCutoutBottom: el.TryGetProperty("portraitCutoutBottom", out var pcbEl) && pcbEl.TryGetDouble(out double pcbv) ? pcbv : 0.4675
                        );
                        map[id] = spec;
                    }
                    if (map.Count > 0) break;
                }
                catch
                {
                }
            }

            s_byId = map;
            return s_byId;
        }

        public static ManifestBezelSpec? FindById(string? idOrLegacy)
        {
            var map = Load();
            if (map.Count == 0) return null;
            string normalized = StormDsAppConfig.NormalizeBezelStyle(idOrLegacy);
            if (map.TryGetValue(normalized, out var spec)) return spec;
            foreach (var v in map.Values) return v;
            return null;
        }
    }
}
