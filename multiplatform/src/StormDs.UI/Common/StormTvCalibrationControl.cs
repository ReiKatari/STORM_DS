// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.IO;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;
using StormDs.Core.Localization;

namespace StormDs.UI.Common;

/// <summary>
/// Authentic TV calibration test cards and animated CRT white noise layer for Windows desktop (E302, E307).
/// Opacity: 0.52 dark / 0.38 light; scrim: 0.22 dark / 0.30 light. Zero invented STORM labels.
/// </summary>
public sealed class StormTvCalibrationControl : Control
{
    public static readonly string[] AllModes =
    {
        "white_snow", "ueit", "tit_0249", "smpte", "pm5544", "ebu", "fubk", "indian_head"
    };

    private string _mode = "off";
    private bool _backgroundMode;
    private bool _isDarkTheme = true;
    private uint _rngState = 0x9E3779B9u;
    private DispatcherTimer? _snowTimer;
    private WriteableBitmap? _snowBitmap;
    private Bitmap? _indianHeadBitmap;

    public string Mode
    {
        get => _mode;
        set
        {
            _mode = string.IsNullOrWhiteSpace(value) ? "off" : value.Trim().ToLowerInvariant();
            UpdateTimerState();
            InvalidateVisual();
        }
    }

    public bool BackgroundMode
    {
        get => _backgroundMode;
        set
        {
            _backgroundMode = value;
            IsHitTestVisible = !value;
            UpdateTimerState();
            InvalidateVisual();
        }
    }

    public bool IsDarkTheme
    {
        get => _isDarkTheme;
        set
        {
            _isDarkTheme = value;
            InvalidateVisual();
        }
    }

    public StormTvCalibrationControl()
    {
        IsHitTestVisible = false;
        LoadIndianHeadAsset();
    }

    private void LoadIndianHeadAsset()
    {
        try
        {
            var uri = new Uri("avares://StormDs.UI/Assets/tv_card_indian_head.png");
            if (AssetLoader.Exists(uri))
            {
                using Stream stream = AssetLoader.Open(uri);
                _indianHeadBitmap = new Bitmap(stream);
            }
        }
        catch
        {
            _indianHeadBitmap = null;
        }
    }

    protected override void OnAttachedToVisualTree(VisualTreeAttachmentEventArgs e)
    {
        base.OnAttachedToVisualTree(e);
        UpdateTimerState();
    }

    protected override void OnDetachedFromVisualTree(VisualTreeAttachmentEventArgs e)
    {
        StopTimer();
        base.OnDetachedFromVisualTree(e);
    }

    private void UpdateTimerState()
    {
        if (IsVisible && _mode == "white_snow")
        {
            if (_snowTimer == null)
            {
                _snowTimer = new DispatcherTimer(TimeSpan.FromMilliseconds(40), DispatcherPriority.Background, (_, _) =>
                {
                    RegenerateSnow();
                    InvalidateVisual();
                });
            }
            if (!_snowTimer.IsEnabled)
            {
                RegenerateSnow();
                _snowTimer.Start();
            }
        }
        else
        {
            StopTimer();
        }
    }

    private void StopTimer()
    {
        _snowTimer?.Stop();
    }

    private unsafe void RegenerateSnow()
    {
        const int w = 256;
        const int h = 144;
        _snowBitmap ??= new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Opaque);
        using var fb = _snowBitmap.Lock();
        uint s = _rngState;
        uint* ptr = (uint*)fb.Address;
        int count = w * h;
        for (int i = 0; i < count; i++)
        {
            s ^= s << 13;
            s ^= s >> 17;
            s ^= s << 5;
            byte luma = (byte)(28 + ((s >> 24) * 208 / 255));
            byte r = (byte)Math.Min(255, luma + 6);
            byte g = luma;
            byte b = (byte)Math.Max(0, luma - 4);
            ptr[i] = 0xFF000000u | ((uint)r << 16) | ((uint)g << 8) | b;
        }
        _rngState = s;
    }

    public override void Render(DrawingContext context)
    {
        base.Render(context);
        if (_mode == "off" || Bounds.Width < 4 || Bounds.Height < 4) return;

        double w = Bounds.Width;
        double h = Bounds.Height;
        double opacity = _backgroundMode ? (_isDarkTheme ? 0.52 : 0.38) : 1.0;

        using (context.PushOpacity(opacity))
        {
            context.FillRectangle(Brushes.Black, new Rect(0, 0, w, h));
            double frameW = Math.Min(w, h * (4.0 / 3.0));
            double frameH = frameW * (3.0 / 4.0);
            Rect frame = _mode is "white_snow" or "ebu"
                ? new Rect(0, 0, w, h)
                : new Rect((w - frameW) * 0.5, (h - frameH) * 0.5, frameW, frameH);

            switch (_mode)
            {
                case "white_snow":
                    if (_snowBitmap == null) RegenerateSnow();
                    if (_snowBitmap != null)
                        context.DrawImage(_snowBitmap, new Rect(0, 0, _snowBitmap.PixelSize.Width, _snowBitmap.PixelSize.Height), frame);
                    break;
                case "ebu":
                    DrawBars(context, frame, new[] { "#FFFFFF", "#FFFF00", "#00FFFF", "#00FF00", "#FF00FF", "#FF0000", "#0000FF", "#000000" });
                    break;
                case "smpte":
                    DrawSmpte(context, frame);
                    break;
                case "pm5544":
                    DrawPm5544(context, frame);
                    break;
                case "ueit":
                    DrawUeit(context, frame);
                    break;
                case "tit_0249":
                    DrawTit0249(context, frame);
                    break;
                case "fubk":
                    DrawFubk(context, frame);
                    break;
                case "indian_head":
                    if (_indianHeadBitmap != null)
                        context.DrawImage(_indianHeadBitmap, new Rect(0, 0, _indianHeadBitmap.PixelSize.Width, _indianHeadBitmap.PixelSize.Height), frame);
                    else
                        DrawMonochromeTarget(context, frame);
                    break;
            }
        }

        if (_backgroundMode)
        {
            byte scrimAlpha = (byte)(_isDarkTheme ? 56 : 77); // 0.22 dark / 0.30 light
            Color scrim = _isDarkTheme ? Color.FromArgb(scrimAlpha, 10, 12, 18) : Color.FromArgb(scrimAlpha, 246, 247, 250);
            context.FillRectangle(new SolidColorBrush(scrim), new Rect(0, 0, w, h));
        }
    }

    private static void DrawBars(DrawingContext ctx, Rect r, string[] hexColors)
    {
        double bw = r.Width / hexColors.Length;
        for (int i = 0; i < hexColors.Length; i++)
        {
            ctx.FillRectangle(new SolidColorBrush(Color.Parse(hexColors[i])), new Rect(r.X + i * bw, r.Y, bw + 0.5, r.Height));
        }
    }

    private static void DrawSmpte(DrawingContext ctx, Rect r)
    {
        DrawBars(ctx, new Rect(r.X, r.Y, r.Width, r.Height * 0.67), new[] { "#C0C0C0", "#C0C000", "#00C0C0", "#00C000", "#C000C0", "#C00000", "#0000C0" });
        DrawBars(ctx, new Rect(r.X, r.Y + r.Height * 0.67, r.Width, r.Height * 0.08), new[] { "#0000C0", "#131313", "#C000C0", "#131313", "#00C0C0", "#131313", "#C0C0C0" });
        double y = r.Y + r.Height * 0.75;
        double h = r.Height * 0.25;
        double w7 = r.Width / 7.0;
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#00214C")), new Rect(r.X, y, w7 * 1.25, h));
        ctx.FillRectangle(Brushes.White, new Rect(r.X + w7 * 1.25, y, w7 * 1.25, h));
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#32006A")), new Rect(r.X + w7 * 2.5, y, w7 * 1.25, h));
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#131313")), new Rect(r.X + w7 * 3.75, y, r.Width - w7 * 3.75, h));
    }

    private static void DrawPm5544(DrawingContext ctx, Rect r)
    {
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#7F7F7F")), r);
        var whitePen = new Pen(Brushes.White, 1.5);
        for (int i = 0; i <= 16; i++)
            ctx.DrawLine(whitePen, new Point(r.X + r.Width * i / 16.0, r.Y), new Point(r.X + r.Width * i / 16.0, r.Bottom));
        for (int j = 0; j <= 12; j++)
            ctx.DrawLine(whitePen, new Point(r.X, r.Y + r.Height * j / 12.0), new Point(r.Right, r.Y + r.Height * j / 12.0));
        double rad = r.Height * 0.42;
        Point c = r.Center;
        ctx.DrawEllipse(Brushes.Black, whitePen, c, rad, rad);
        Rect barArea = new Rect(c.X - rad * 0.85, c.Y - rad * 0.22, rad * 1.7, rad * 0.34);
        DrawBars(ctx, barArea, new[] { "#FFFF00", "#00FFFF", "#00FF00", "#FF00FF", "#FF0000", "#0000FF" });
        ctx.FillRectangle(Brushes.Black, new Rect(c.X - rad * 0.45, c.Y - rad * 0.72, rad * 0.9, rad * 0.16));
        ctx.FillRectangle(Brushes.Yellow, new Rect(c.X - rad * 0.36, c.Y + rad * 0.56, rad * 0.72, rad * 0.22));
        ctx.FillRectangle(Brushes.Red, new Rect(c.X - rad * 0.1, c.Y + rad * 0.56, rad * 0.2, rad * 0.22));
    }

    private static void DrawUeit(DrawingContext ctx, Rect r)
    {
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#6E6E6E")), r);
        var whitePen = new Pen(Brushes.White, 1.4);
        for (int i = 0; i <= 16; i++)
            ctx.DrawLine(whitePen, new Point(r.X + r.Width * i / 16.0, r.Y), new Point(r.X + r.Width * i / 16.0, r.Bottom));
        for (int j = 0; j <= 12; j++)
            ctx.DrawLine(whitePen, new Point(r.X, r.Y + r.Height * j / 12.0), new Point(r.Right, r.Y + r.Height * j / 12.0));
        double rad = r.Height * 0.41;
        Point c = r.Center;
        ctx.DrawEllipse(new SolidColorBrush(Color.Parse("#555555")), whitePen, c, rad, rad);
        DrawBars(ctx, new Rect(c.X - rad * 0.85, c.Y - rad * 0.40, rad * 1.7, rad * 0.22), new[] { "#C0C0C0", "#E8E870", "#70E8E8", "#70E870", "#E870E8", "#E87070", "#7070E8" });
        DrawBars(ctx, new Rect(c.X - rad * 0.85, c.Y + rad * 0.20, rad * 1.7, rad * 0.22), new[] { "#BFBFBF", "#BFBF00", "#00BFBF", "#00BF00", "#BF00BF", "#BF0000", "#0000BF" });
        DrawBars(ctx, new Rect(c.X - rad * 0.82, c.Y - rad * 0.14, rad * 1.64, rad * 0.14), new[] { "#000000", "#1C1C1C", "#383838", "#555555", "#717171", "#8E8E8E", "#AAAAAA", "#C6C6C6", "#E3E3E3", "#FFFFFF" });
    }

    private static void DrawTit0249(DrawingContext ctx, Rect r)
    {
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#808080")), r);
        var blackPen = new Pen(Brushes.Black, 1.5);
        Point c = r.Center;
        double rad = r.Height * 0.36;
        ctx.DrawEllipse(Brushes.White, blackPen, c, rad, rad);
        ctx.DrawEllipse(Brushes.Transparent, blackPen, c, rad * 0.3, rad * 0.3);
        double cr = r.Height * 0.118;
        ctx.DrawEllipse(Brushes.White, blackPen, new Point(r.X + r.Width * 0.14, r.Y + r.Height * 0.152), cr, cr);
        ctx.DrawEllipse(Brushes.White, blackPen, new Point(r.X + r.Width * 0.86, r.Y + r.Height * 0.152), cr, cr);
        ctx.DrawEllipse(Brushes.White, blackPen, new Point(r.X + r.Width * 0.14, r.Y + r.Height * 0.848), cr, cr);
        ctx.DrawEllipse(Brushes.White, blackPen, new Point(r.X + r.Width * 0.86, r.Y + r.Height * 0.848), cr, cr);
    }

    private static void DrawFubk(DrawingContext ctx, Rect r)
    {
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#3D3D3D")), r);
        var whitePen = new Pen(Brushes.White, 1.2);
        for (int i = 0; i <= 16; i++)
            ctx.DrawLine(whitePen, new Point(r.X + r.Width * i / 16.0, r.Y), new Point(r.X + r.Width * i / 16.0, r.Bottom));
        for (int j = 0; j <= 12; j++)
            ctx.DrawLine(whitePen, new Point(r.X, r.Y + r.Height * j / 12.0), new Point(r.Right, r.Y + r.Height * j / 12.0));
        double rad = r.Height * 0.44;
        ctx.DrawEllipse(Brushes.Transparent, new Pen(Brushes.White, 2.0), r.Center, rad, rad);
        Rect inner = new Rect(r.Center.X - rad * 0.72, r.Center.Y - rad * 0.56, rad * 1.44, rad * 0.34);
        DrawBars(ctx, inner, new[] { "#BFBFBF", "#BFBF00", "#00BFBF", "#00BF00", "#BF00BF", "#BF0000", "#0000BF", "#000000" });
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#B57C00")), new Rect(r.Center.X - rad * 0.72, r.Center.Y + rad * 0.02, rad * 1.44, rad * 0.12));
    }

    private static void DrawMonochromeTarget(DrawingContext ctx, Rect r)
    {
        ctx.FillRectangle(new SolidColorBrush(Color.Parse("#727272")), r);
        var pen = new Pen(Brushes.White, 2.0);
        ctx.DrawEllipse(Brushes.Black, pen, r.Center, r.Height * 0.44, r.Height * 0.44);
        ctx.DrawEllipse(new SolidColorBrush(Color.Parse("#555555")), pen, r.Center, r.Height * 0.30, r.Height * 0.30);
        ctx.DrawEllipse(Brushes.White, pen, r.Center, r.Height * 0.14, r.Height * 0.14);
    }

    public static string GetModeLabel(string mode) => mode switch
    {
        "white_snow" => StormDsLoc.T("TvCalWhiteSnow"),
        "ueit" => StormDsLoc.T("TvCalUeit"),
        "tit_0249" => StormDsLoc.T("TvCalTit0249"),
        "smpte" => "SMPTE",
        "pm5544" => "Philips PM5544",
        "ebu" => "EBU Color Bars",
        "fubk" => "Telefunken FuBK",
        "indian_head" => "Indian Head",
        _ => StormDsLoc.T("CommonOffState")
    };
}

/// <summary>
/// Fullscreen TV Calibration Viewer modal for Windows desktop (E302, E307).
/// </summary>
public sealed class StormTvCalibrationModal : Border
{
    public event Action? CloseRequested;

    public StormTvCalibrationModal()
    {
        Background = Brushes.Black;
        var cfg = StormDsUiState.Instance.AppConfig;
        string current = cfg.TvCalibrationMode is "off" or "" ? "white_snow" : cfg.TvCalibrationMode;

        var viewer = new StormTvCalibrationControl
        {
            Mode = current,
            BackgroundMode = false,
            IsDarkTheme = true
        };

        var modeText = new TextBlock
        {
            Text = StormTvCalibrationControl.GetModeLabel(current),
            Foreground = Brushes.White,
            FontSize = 14,
            FontWeight = Avalonia.Media.FontWeight.Bold,
            VerticalAlignment = VerticalAlignment.Center
        };

        var bgCheck = new CheckBox
        {
            Content = StormDsLoc.T("TvCalUseAsBackground"),
            IsChecked = cfg.TvCalibrationAsBackground,
            Foreground = Brushes.White,
            VerticalAlignment = VerticalAlignment.Center
        };
        bgCheck.IsCheckedChanged += (_, _) =>
        {
            bool on = bgCheck.IsChecked == true;
            cfg.TvCalibrationAsBackground = on;
            if (on) cfg.TvCalibrationMode = viewer.Mode;
            StormDsUiState.Instance.NotifyTvCalibrationChanged();
            StormDsUiState.Instance.SaveConfig();
        };

        void SetMode(string m)
        {
            viewer.Mode = m;
            modeText.Text = StormTvCalibrationControl.GetModeLabel(m);
            cfg.TvCalibrationMode = m;
            if (cfg.TvCalibrationAsBackground)
            {
                StormDsUiState.Instance.NotifyTvCalibrationChanged();
            }
            StormDsUiState.Instance.SaveConfig();
        }

        var selectorRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
        foreach (string m in StormTvCalibrationControl.AllModes)
        {
            string cap = m;
            var btn = new Button
            {
                Content = StormTvCalibrationControl.GetModeLabel(cap),
                Padding = new Thickness(8, 4),
                CornerRadius = new CornerRadius(6)
            };
            btn.Click += (_, _) => SetMode(cap);
            selectorRow.Children.Add(btn);
        }

        var closeBtn = new Button
        {
            Content = StormDsLoc.T("ActionClose"),
            Padding = new Thickness(12, 4),
            CornerRadius = new CornerRadius(6)
        };
        closeBtn.Click += (_, _) => CloseRequested?.Invoke();

        var hud = new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(196, 12, 16, 26)),
            Padding = new Thickness(12, 8),
            VerticalAlignment = VerticalAlignment.Bottom,
            Child = new ScrollViewer
            {
                HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto,
                VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled,
                Content = new StackPanel
                {
                    Orientation = Orientation.Horizontal,
                    Spacing = 12,
                    Children = { modeText, selectorRow, bgCheck, closeBtn }
                }
            }
        };

        Child = new Grid { Children = { viewer, hud } };
    }
}
