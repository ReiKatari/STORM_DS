// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.Linq;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormDs.Core.Library;
using StormDs.Core.Localization;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Sections;

/// <summary>
/// 3-Tab Player Statistics View (Overview, Analytics Bar Chart, By Game).
/// Tracks total games, play time, launch count, favorite count, and per-ROM breakdowns.
/// </summary>
public class PlayerStatsView : Grid
{
    private readonly StackPanel _tabRow;
    private readonly ScrollViewer _contentScroll;
    private readonly TextBlock _headerTitle;
    private readonly List<(int Index, Border Btn, TextBlock Label)> _tabButtons = [];
    private int _activeTab;

    public PlayerStatsView()
    {
        Margin = new Thickness(16, 8, 16, 8);
        RowDefinitions = new RowDefinitions("Auto,Auto,*");

        // Header
        var headerStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            Margin = new Thickness(0, 0, 0, 10)
        };
        headerStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.TimelineFilm, Size = 22, VerticalAlignment = VerticalAlignment.Center });
        _headerTitle = new TextBlock
        {
            Text = StormDsLoc.T("MenuStats"),
            FontSize = 18,
            FontWeight = FontWeight.Bold,
            VerticalAlignment = VerticalAlignment.Center
        };
        headerStack.Children.Add(_headerTitle);
        Children.Add(headerStack);
        Grid.SetRow(headerStack, 0);

        // Tabs
        _tabRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            Margin = new Thickness(0, 0, 0, 12)
        };
        AddTab(0, "StatsTabOverview");
        AddTab(1, "StatsTabAnalytics");
        AddTab(2, "StatsTabByGame");
        Children.Add(_tabRow);
        Grid.SetRow(_tabRow, 1);

        // Content
        _contentScroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 16, 0),
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled
        };
        Children.Add(_contentScroll);
        Grid.SetRow(_contentScroll, 2);

        StormDsUiState.Instance.LibraryService.LibraryChanged += RefreshData;
        StormDsUiState.Instance.EmulationStopped += RefreshData;
        StormDsLoc.LanguageChanged += _ => RefreshData();
        StormThemeBrushes.BindTheme(this, RefreshData);
        RefreshData();
    }

    private void AddTab(int idx, string locKey)
    {
        var btn = new Border
        {
            Height = 32,
            Padding = new Thickness(14, 4),
            CornerRadius = new CornerRadius(10),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var tb = new TextBlock
        {
            Text = StormDsLoc.T(locKey),
            FontSize = 12,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center
        };
        btn.Tag = locKey;
        btn.Child = tb;
        btn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            _activeTab = idx;
            RefreshData();
        };
        _tabRow.Children.Add(btn);
        _tabButtons.Add((idx, btn, tb));
    }

    public void RefreshData()
    {
        if (!Avalonia.Threading.Dispatcher.UIThread.CheckAccess())
        {
            Avalonia.Threading.Dispatcher.UIThread.Post(RefreshData);
            return;
        }

        _headerTitle.Text = StormDsLoc.T("MenuStats");
        _headerTitle.Foreground = StormThemeBrushes.Accent;

        var primary = StormThemeBrushes.AccentPrimaryColor;
        foreach (var (idx, btn, tb) in _tabButtons)
        {
            if (btn.Tag is string key) tb.Text = StormDsLoc.T(key);
            bool sel = idx == _activeTab;
            btn.Background = sel
                ? new SolidColorBrush(Color.FromArgb(60, primary.R, primary.G, primary.B))
                : StormThemeBrushes.CardSurface;
            btn.BorderBrush = sel ? new SolidColorBrush(primary) : StormThemeBrushes.SubtleBorder;
            tb.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        }

        var roms = StormDsUiState.Instance.LibraryService.AllRoms;
        var panel = new StackPanel { Spacing = 14 };

        switch (_activeTab)
        {
            case 0:
                BuildOverview(panel, roms);
                break;
            case 1:
                BuildAnalytics(panel, roms);
                break;
            default:
                BuildByGame(panel, roms);
                break;
        }

        _contentScroll.Content = panel;
    }

    private static void BuildOverview(StackPanel panel, IReadOnlyList<RomMetadataRecord> roms)
    {
        long totalSeconds = roms.Sum(r => r.TotalPlayTimeSeconds);
        int totalLaunches = roms.Sum(r => r.PlayCount);
        int favorites = roms.Count(r => r.IsFavorite);
        var topGame = roms.OrderByDescending(r => r.TotalPlayTimeSeconds)
            .ThenByDescending(r => r.PlayCount)
            .FirstOrDefault(r => r.PlayCount > 0 || r.TotalPlayTimeSeconds > 0);

        var cardsGrid = new UniformGrid { Columns = 4, Margin = new Thickness(0, 0, 0, 4) };
        cardsGrid.Children.Add(BuildStatCard(StormDsLoc.T("StatsTotalGames"), roms.Count.ToString(), Color.Parse("#38BDF8")));
        cardsGrid.Children.Add(BuildStatCard(StormDsLoc.T("StatsTotalTime"), FormatDuration(totalSeconds), Color.Parse("#10B981")));
        cardsGrid.Children.Add(BuildStatCard(StormDsLoc.T("StatsTotalLaunches"), totalLaunches.ToString(), Color.Parse("#A855F7")));
        cardsGrid.Children.Add(BuildStatCard(StormDsLoc.T("StatsFavorites"), favorites.ToString(), Color.Parse("#EF4444")));
        panel.Children.Add(cardsGrid);

        if (topGame != null)
        {
            var topCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
            var ts = new StackPanel { Spacing = 4 };
            ts.Children.Add(new TextBlock
            {
                Text = StormDsLoc.T("StatsMostPlayed").ToUpperInvariant(),
                FontSize = 10.5,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent
            });
            ts.Children.Add(new TextBlock
            {
                Text = topGame.GetDisplayTitle(StormDsUiState.Instance.AppConfig.Language),
                FontSize = 16,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.PrimaryText
            });
            ts.Children.Add(new TextBlock
            {
                Text = $"{FormatDuration(topGame.TotalPlayTimeSeconds)} | {topGame.PlayCount}x | {topGame.GameCode}",
                FontSize = 12,
                Foreground = StormThemeBrushes.SecondaryText
            });
            topCard.Content = ts;
            panel.Children.Add(topCard);
        }
    }

    private static void BuildAnalytics(StackPanel panel, IReadOnlyList<RomMetadataRecord> roms)
    {
        var played = roms.Where(r => r.TotalPlayTimeSeconds > 0 || r.PlayCount > 0)
            .OrderByDescending(r => r.TotalPlayTimeSeconds > 0 ? r.TotalPlayTimeSeconds : r.PlayCount * 60)
            .Take(10)
            .ToList();

        var card = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var stack = new StackPanel { Spacing = 10 };
        stack.Children.Add(new TextBlock
        {
            Text = StormDsLoc.T("StatsTabAnalytics").ToUpperInvariant(),
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        if (played.Count == 0)
        {
            stack.Children.Add(new TextBlock
            {
                Text = "-",
                FontSize = 12,
                Foreground = StormThemeBrushes.SecondaryText
            });
        }
        else
        {
            double maxVal = Math.Max(1.0, played.Max(r => r.TotalPlayTimeSeconds > 0 ? (double)r.TotalPlayTimeSeconds : r.PlayCount * 60.0));
            var accent = StormThemeBrushes.AccentPrimaryColor;

            foreach (var rom in played)
            {
                double val = rom.TotalPlayTimeSeconds > 0 ? rom.TotalPlayTimeSeconds : rom.PlayCount * 60.0;
                double ratio = Math.Clamp(val / maxVal, 0.04, 1.0);

                var row = new Grid
                {
                    ColumnDefinitions = new ColumnDefinitions("220,*,90"),
                    ColumnSpacing = 10
                };
                row.Children.Add(new TextBlock
                {
                    Text = rom.GetDisplayTitle(StormDsUiState.Instance.AppConfig.Language),
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.PrimaryText,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    VerticalAlignment = VerticalAlignment.Center
                });

                var track = new Border
                {
                    Height = 14,
                    CornerRadius = new CornerRadius(7),
                    Background = StormThemeBrushes.RowSurface,
                    VerticalAlignment = VerticalAlignment.Center,
                    ClipToBounds = true
                };
                var barGrid = new Grid();
                var fill = new Border
                {
                    HorizontalAlignment = HorizontalAlignment.Left,
                    Width = Math.Max(16, 360 * ratio),
                    CornerRadius = new CornerRadius(7),
                    Background = new SolidColorBrush(accent)
                };
                barGrid.Children.Add(fill);
                track.Child = barGrid;
                row.Children.Add(track);
                Grid.SetColumn(track, 1);

                var lbl = new TextBlock
                {
                    Text = rom.TotalPlayTimeSeconds > 0 ? FormatDuration(rom.TotalPlayTimeSeconds) : $"{rom.PlayCount}x",
                    FontSize = 11,
                    Foreground = StormThemeBrushes.SecondaryText,
                    HorizontalAlignment = HorizontalAlignment.Right,
                    VerticalAlignment = VerticalAlignment.Center
                };
                row.Children.Add(lbl);
                Grid.SetColumn(lbl, 2);

                stack.Children.Add(row);
            }
        }

        card.Content = stack;
        panel.Children.Add(card);
    }

    private static void BuildByGame(StackPanel panel, IReadOnlyList<RomMetadataRecord> roms)
    {
        var sorted = roms.OrderByDescending(r => r.TotalPlayTimeSeconds)
            .ThenByDescending(r => r.PlayCount)
            .ThenBy(r => r.GetDisplayTitle(StormDsUiState.Instance.AppConfig.Language), StringComparer.OrdinalIgnoreCase)
            .ToList();

        foreach (var rom in sorted)
        {
            var row = new Border
            {
                Padding = new Thickness(12, 8),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.CardSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto"), ColumnSpacing = 12 };
            var left = new StackPanel { Spacing = 2 };
            left.Children.Add(new TextBlock
            {
                Text = rom.GetDisplayTitle(StormDsUiState.Instance.AppConfig.Language),
                FontSize = 12.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = StormThemeBrushes.PrimaryText,
                TextTrimming = TextTrimming.CharacterEllipsis
            });
            left.Children.Add(new TextBlock
            {
                Text = $"{rom.GameCode} | {rom.UnitCode}",
                FontSize = 10.5,
                Foreground = StormThemeBrushes.SecondaryText
            });
            g.Children.Add(left);

            var timeText = new TextBlock
            {
                Text = FormatDuration(rom.TotalPlayTimeSeconds),
                FontSize = 11.5,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent,
                VerticalAlignment = VerticalAlignment.Center
            };
            g.Children.Add(timeText);
            Grid.SetColumn(timeText, 1);

            var launchText = new TextBlock
            {
                Text = $"{rom.PlayCount}x",
                FontSize = 11,
                Foreground = StormThemeBrushes.SecondaryText,
                VerticalAlignment = VerticalAlignment.Center
            };
            g.Children.Add(launchText);
            Grid.SetColumn(launchText, 2);

            row.Child = g;
            row.PointerPressed += (_, _) =>
            {
                StormDsUiState.Instance.SelectRom(rom);
                StormDsUiState.Instance.StartEmulation(rom);
            };
            panel.Children.Add(row);
        }
    }

    private static AuroraGlassCard BuildStatCard(string title, string value, Color accent)
    {
        var card = new AuroraGlassCard
        {
            Margin = new Thickness(0, 0, 8, 8),
            Padding = new Thickness(14, 12),
            SpotlightEnabled = true
        };
        var s = new StackPanel { Spacing = 4 };
        s.Children.Add(new TextBlock
        {
            Text = title,
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextTrimming = TextTrimming.CharacterEllipsis
        });
        s.Children.Add(new TextBlock
        {
            Text = value,
            FontSize = 20,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(accent)
        });
        card.Content = s;
        return card;
    }

    private static string FormatDuration(long totalSeconds)
    {
        if (totalSeconds <= 0) return "0m";
        long hours = totalSeconds / 3600;
        long mins = (totalSeconds % 3600) / 60;
        long secs = totalSeconds % 60;
        if (hours > 0) return $"{hours}h {mins}m";
        if (mins > 0) return $"{mins}m {secs}s";
        return $"{secs}s";
    }
}
