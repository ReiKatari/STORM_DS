// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Services;
using StormDs.Core.Configuration;
using StormDs.Core.Localization;
using StormDs.Core.Subsystems;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Emulation;

/// <summary>
/// Interactive Nintendo Pokewalker (NTR-032 / WEARABLES) floating widget for Windows desktop.
/// </summary>
public class PokewalkerWearablePanel : Border
{
    public event Action? DismissRequested;

    private readonly Border _shellTop;
    private readonly Border _shellBottom;
    private readonly Border _irLed;
    private readonly TextBlock _modeText;
    private readonly TextBlock _irStateText;
    private readonly TextBlock _stepsText;
    private readonly TextBlock _wattsText;
    private readonly TextBlock _telemetryText;
    private readonly Button _irToggleBtn;
    private readonly TextBlock _editionBtnText;
    private readonly DispatcherTimer _pollTimer;

    public PokewalkerWearablePanel()
    {
        Width = 310;
        HorizontalAlignment = HorizontalAlignment.Right;
        VerticalAlignment = VerticalAlignment.Bottom;
        Margin = new Thickness(0, 0, 16, 16);
        CornerRadius = new CornerRadius(20);
        Background = new SolidColorBrush(Color.FromArgb(238, 12, 17, 26));
        BorderBrush = new SolidColorBrush(Color.Parse("#FF3B5C"));
        BorderThickness = new Thickness(1.2);
        Padding = new Thickness(12);
        IsVisible = false;

        var root = new StackPanel { Spacing = 8 };

        // Header
        var header = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };
        var badge = new Border
        {
            CornerRadius = new CornerRadius(5),
            Padding = new Thickness(6, 2),
            Background = new SolidColorBrush(Color.FromArgb(45, 255, 59, 92)),
            BorderBrush = new SolidColorBrush(Color.Parse("#FF3B5C")),
            BorderThickness = new Thickness(1),
            Child = new TextBlock
            {
                Text = StormDsLoc.T("PokewalkerWearablesBadge"),
                FontSize = 9,
                FontWeight = FontWeight.Bold,
                Foreground = new SolidColorBrush(Color.Parse("#FF3B5C"))
            }
        };
        header.Children.Add(badge);

        var title = new TextBlock
        {
            Text = $"{StormDsLoc.T("PokewalkerTitle")} ({StormDsLoc.T("PokewalkerModelCode")})",
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = Brushes.White,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(8, 0, 6, 0)
        };
        header.Children.Add(title);
        Grid.SetColumn(title, 1);

        var closeBtn = new Button
        {
            Width = 24,
            Height = 24,
            Padding = new Thickness(0),
            CornerRadius = new CornerRadius(12),
            Background = new SolidColorBrush(Color.Parse("#1A2230")),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock { Text = "x", FontSize = 12, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(Color.Parse("#94A3B8")), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
        };
        closeBtn.Click += (_, _) => DismissRequested?.Invoke();
        header.Children.Add(closeBtn);
        Grid.SetColumn(closeBtn, 2);
        root.Children.Add(header);

        // Round Pokeball Pokewalker unit
        var bodyContainer = new Border
        {
            Width = 198,
            Height = 198,
            CornerRadius = new CornerRadius(99),
            ClipToBounds = true,
            BorderBrush = new SolidColorBrush(Color.Parse("#11161F")),
            BorderThickness = new Thickness(3),
            HorizontalAlignment = HorizontalAlignment.Center
        };

        var bodyGrid = new Grid { RowDefinitions = new RowDefinitions("*,*") };
        _shellTop = new Border { Background = new SolidColorBrush(Color.Parse("#D92B2B")) };
        _shellBottom = new Border { Background = new SolidColorBrush(Color.Parse("#F2F4F8")) };
        bodyGrid.Children.Add(_shellTop);
        Grid.SetRow(_shellTop, 0);
        bodyGrid.Children.Add(_shellBottom);
        Grid.SetRow(_shellBottom, 1);

        var equStripe = new Border
        {
            Height = 14,
            VerticalAlignment = VerticalAlignment.Center,
            Background = new SolidColorBrush(Color.Parse("#1C2028"))
        };
        Grid.SetRowSpan(equStripe, 2);
        bodyGrid.Children.Add(equStripe);

        // Top dark ruby IR transceiver window
        var irWindow = new Border
        {
            Width = 42,
            Height = 10,
            CornerRadius = new CornerRadius(5),
            Background = new SolidColorBrush(Color.Parse("#280610")),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 7, 0, 0)
        };
        _irLed = new Border
        {
            Width = 6,
            Height = 6,
            CornerRadius = new CornerRadius(3),
            Background = new SolidColorBrush(Color.Parse("#5A1624")),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        irWindow.Child = _irLed;
        Grid.SetRowSpan(irWindow, 2);
        bodyGrid.Children.Add(irWindow);

        // Center 96x64 Sage LCD screen
        var lcdBezel = new Border
        {
            Width = 128,
            Height = 82,
            CornerRadius = new CornerRadius(10),
            Background = new SolidColorBrush(Color.Parse("#141922")),
            Padding = new Thickness(4),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, -14, 0, 0)
        };
        var lcdGlass = new Border
        {
            CornerRadius = new CornerRadius(6),
            Background = new SolidColorBrush(Color.Parse("#A7B892")),
            Padding = new Thickness(7, 5)
        };
        var lcdStack = new Grid { RowDefinitions = new RowDefinitions("Auto,*,Auto") };
        var lcdTopRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        _modeText = new TextBlock { Text = "HOME", FontSize = 9, FontWeight = FontWeight.ExtraBold, Foreground = new SolidColorBrush(Color.Parse("#1E2B1A")) };
        _irStateText = new TextBlock { Text = "IR READY", FontSize = 8.5, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(Color.Parse("#33442C")) };
        lcdTopRow.Children.Add(_modeText);
        lcdTopRow.Children.Add(_irStateText);
        Grid.SetColumn(_irStateText, 1);
        lcdStack.Children.Add(lcdTopRow);

        var spriteIcon = new Border
        {
            Width = 22,
            Height = 20,
            CornerRadius = new CornerRadius(4),
            Background = new SolidColorBrush(Color.Parse("#1E2B1A")),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            Child = new TextBlock
            {
                Text = "PW",
                FontSize = 9,
                FontWeight = FontWeight.ExtraBold,
                Foreground = new SolidColorBrush(Color.Parse("#A7B892")),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        lcdStack.Children.Add(spriteIcon);
        Grid.SetRow(spriteIcon, 1);

        var lcdStatsRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        _stepsText = new TextBlock { Text = "0 steps", FontSize = 10, FontWeight = FontWeight.ExtraBold, Foreground = new SolidColorBrush(Color.Parse("#1E2B1A")) };
        _wattsText = new TextBlock { Text = "0 W", FontSize = 10, FontWeight = FontWeight.ExtraBold, Foreground = new SolidColorBrush(Color.Parse("#2F3F29")) };
        lcdStatsRow.Children.Add(_stepsText);
        lcdStatsRow.Children.Add(_wattsText);
        Grid.SetColumn(_wattsText, 1);
        lcdStack.Children.Add(lcdStatsRow);
        Grid.SetRow(lcdStatsRow, 2);

        lcdGlass.Child = lcdStack;
        lcdBezel.Child = lcdGlass;
        Grid.SetRowSpan(lcdBezel, 2);
        bodyGrid.Children.Add(lcdBezel);

        // 3 Tactile physical buttons (<, O, >)
        var btnRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Bottom,
            Margin = new Thickness(0, 0, 0, 14)
        };
        btnRow.Children.Add(CreatePhysicalBtn("<", 28, () => PressHardwareBtn(0)));
        btnRow.Children.Add(CreatePhysicalBtn("O", 34, () => PressHardwareBtn(1)));
        btnRow.Children.Add(CreatePhysicalBtn(">", 28, () => PressHardwareBtn(2)));
        Grid.SetRowSpan(btnRow, 2);
        bodyGrid.Children.Add(btnRow);

        bodyContainer.Child = bodyGrid;
        root.Children.Add(bodyContainer);

        _telemetryText = new TextBlock
        {
            Text = "Caught: 0 · Items: 0 · IR: 0",
            FontSize = 10.5,
            Foreground = new SolidColorBrush(Color.Parse("#94A3B8")),
            HorizontalAlignment = HorizontalAlignment.Center
        };
        root.Children.Add(_telemetryText);

        // Controls row 1: IR + Step increments
        var row1 = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto,Auto"), ColumnSpacing = 5 };
        _irToggleBtn = CreateMiniChip(StormDsLoc.T("PokewalkerIrConnect"), Color.Parse("#FF3B5C"), () =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormDsUiState.Instance.PokewalkerService.ToggleIrLink();
            RefreshView();
        });
        row1.Children.Add(_irToggleBtn);
        var b100 = CreateMiniChip("+100", Color.Parse("#10B981"), () => { StormDsUiState.Instance.PokewalkerService.AddSteps(100); RefreshView(); });
        var b500 = CreateMiniChip("+500", Color.Parse("#10B981"), () => { StormDsUiState.Instance.PokewalkerService.AddSteps(500); RefreshView(); });
        var b1000 = CreateMiniChip("+1000", Color.Parse("#10B981"), () => { StormDsUiState.Instance.PokewalkerService.AddSteps(1000); RefreshView(); });
        row1.Children.Add(b100); Grid.SetColumn(b100, 1);
        row1.Children.Add(b500); Grid.SetColumn(b500, 2);
        row1.Children.Add(b1000); Grid.SetColumn(b1000, 3);
        root.Children.Add(row1);

        // Controls row 2: Cycle skin edition + 1-click Official Profile
        var editionBtn = CreateMiniChip("Classic", Color.Parse("#38BDF8"), () =>
        {
            var cfg = StormDsUiState.Instance.AppConfig;
            cfg.PokewalkerSkin = (PokewalkerSkinVariant)(((int)cfg.PokewalkerSkin + 1) % 3);
            StormDsUiState.Instance.SaveConfig();
            RefreshView();
        });
        _editionBtnText = (TextBlock)editionBtn.Content!;

        var profileBtn = new AuroraVolumetricButton { IsHero = true, Height = 30 };
        profileBtn.Content = new TextBlock
        {
            Text = StormDsLoc.T("PokewalkerApplyProfile"),
            FontSize = 10.5,
            FontWeight = FontWeight.SemiBold,
            Foreground = Brushes.White,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        profileBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayAchievementChime();
            StormDsUiState.Instance.ApplyOfficialPokewalkerProfile(StormDsUiState.Instance.AppConfig.PokewalkerSkin);
            RefreshView();
        };

        var row2 = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*"), ColumnSpacing = 6 };
        row2.Children.Add(editionBtn);
        row2.Children.Add(profileBtn);
        Grid.SetColumn(profileBtn, 1);
        root.Children.Add(row2);

        Child = root;

        _pollTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
        _pollTimer.Tick += (_, _) =>
        {
            if (IsVisible) RefreshView();
        };
        _pollTimer.Start();
    }

    private void PressHardwareBtn(int buttonIndex)
    {
        AuroraTactileFeedbackService.Instance.PlayClick();
        StormDsUiState.Instance.PokewalkerService.PressButton(buttonIndex);
        RefreshView();
    }

    private static Button CreatePhysicalBtn(string label, double size, Action onClick)
    {
        var btn = new Button
        {
            Width = size,
            Height = size,
            Padding = new Thickness(0),
            CornerRadius = new CornerRadius(size / 2.0),
            Background = new SolidColorBrush(Color.Parse("#232833")),
            BorderBrush = new SolidColorBrush(Color.Parse("#0F131A")),
            BorderThickness = new Thickness(1.5),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock
            {
                Text = label,
                FontSize = size >= 34 ? 12 : 11,
                FontWeight = FontWeight.ExtraBold,
                Foreground = new SolidColorBrush(Color.Parse("#FF3B5C")),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        btn.Click += (_, _) => onClick();
        return btn;
    }

    private static Button CreateMiniChip(string text, Color accent, Action onClick)
    {
        var btn = new Button
        {
            Height = 28,
            Padding = new Thickness(8, 2),
            CornerRadius = new CornerRadius(8),
            Background = new SolidColorBrush(Color.FromArgb(40, accent.R, accent.G, accent.B)),
            BorderBrush = new SolidColorBrush(accent),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock
            {
                Text = text,
                FontSize = 10.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = Brushes.White,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        btn.Click += (_, _) => onClick();
        return btn;
    }

    public void RefreshView()
    {
        var skin = StormDsUiState.Instance.AppConfig.PokewalkerSkin;
        var (topHex, botHex, eqHex, accentHex, edLabel) = skin switch
        {
            PokewalkerSkinVariant.HeartGold => ("#D4A017", "#F8F1E1", "#1A1713", "#F59E0B", "HeartGold"),
            PokewalkerSkinVariant.SoulSilver => ("#9BA8B8", "#EEF4FA", "#172235", "#38BDF8", "SoulSilver"),
            _ => ("#D92B2B", "#F2F4F8", "#1C2028", "#FF3B5C", "Classic")
        };

        _shellTop.Background = new SolidColorBrush(Color.Parse(topHex));
        _shellBottom.Background = new SolidColorBrush(Color.Parse(botHex));
        BorderBrush = new SolidColorBrush(Color.Parse(accentHex));
        _editionBtnText.Text = edLabel;

        var snap = StormDsUiState.Instance.PokewalkerService.GetSnapshot();
        _modeText.Text = snap.ScreenMode.ToString().ToUpperInvariant();
        _irStateText.Text = snap.IrLinkState.ToString().ToUpperInvariant();
        _stepsText.Text = $"{snap.Steps} steps";
        _wattsText.Text = $"{snap.Watts} W";
        _telemetryText.Text = $"Caught: {snap.CaughtCount} · Items: {snap.ItemsFound} · IR: {snap.PacketCount}";

        bool irLive = snap.IrLinkState is PokewalkerIrLinkState.Advertising
            or PokewalkerIrLinkState.Connected
            or PokewalkerIrLinkState.Synced;
        _irLed.Background = new SolidColorBrush(Color.Parse(irLive ? accentHex : "#5A1624"));
        if (_irToggleBtn.Content is TextBlock irTb)
        {
            irTb.Text = StormDsLoc.T(irLive ? "PokewalkerIrStop" : "PokewalkerIrConnect");
        }
    }
}
