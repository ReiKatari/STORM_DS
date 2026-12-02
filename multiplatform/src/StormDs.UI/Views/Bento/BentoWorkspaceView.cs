// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormDs.Core.Library;
using StormDs.Core.Localization;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Bento;

/// <summary>
/// Center Aurora Bento Command Workspace.
/// Features Filter Chips row (0% duplicate icons), View Mode Toggle,
/// Hero Featured Game Card + Vulkan Hardware Card, and Responsive Bento ROM Grid / Collector Table.
/// </summary>
public class BentoWorkspaceView : Grid
{
    private readonly WrapPanel _chipsPanel;
    private readonly WrapPanel _modChipsPanel;
    private readonly WrapPanel _romsWrapPanel;
    private readonly ScrollViewer _cardsScrollViewer;
    private readonly CollectorTableView _collectorTable;
    private readonly List<(RomFilter Filter, Border Chip, TextBlock LabelText)> _chips = [];
    private readonly List<(string ModFilter, Border Chip, TextBlock LabelText)> _modChips = [];
    private string _lastModChipsKey = string.Empty;
    private readonly List<TextBlock> _actionLabels = [];
    private readonly Border _viewModeToggle;
    private readonly Border _scanFolderBtn;
    private readonly AuroraVectorIcon _viewModeIcon;
    private string _lastRenderKey = string.Empty;

    public BentoWorkspaceView()
    {
        Margin = new Thickness(16, 0, 16, 0);
        RowDefinitions = new RowDefinitions("Auto,Auto,Auto,*");

        // 1. Controls Bar: Wrapping Filter Chips + View Toggle + ROM Folder
        var controlsBar = new Grid
        {
            Margin = new Thickness(0, 8, 0, 6),
            ColumnDefinitions = new ColumnDefinitions("*,Auto")
        };

        _chipsPanel = new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center
        };

        AddChip(RomFilter.All, AuroraIconKind.FilterFunnel, "Все игры", Color.Parse("#38BDF8"));
        AddChip(RomFilter.NdsOnly, AuroraIconKind.RomCartridge, "Nintendo DS", Color.Parse("#10B981"));
        AddChip(RomFilter.DsiEnhanced, AuroraIconKind.DsiWareBadge, "Nintendo DSi Enhanced", Color.Parse("#F59E0B"));
        AddChip(RomFilter.DsiWare, AuroraIconKind.ImportBox, "Nintendo DSiWare", Color.Parse("#A855F7"));
        AddChip(RomFilter.Pokewalker, AuroraIconKind.Slot2Pedometer, StormDsLoc.T("FilterPokewalker"), Color.Parse("#14B8A6"));
        AddChip(RomFilter.Favorites, AuroraIconKind.ShieldVerified, "Избранное", Color.Parse("#EF4444"));
        AddChip(RomFilter.WithAchievements, AuroraIconKind.SpeedGauge, "С достижениями", Color.Parse("#06B6D4"));

        controlsBar.Children.Add(_chipsPanel);
        Grid.SetColumn(_chipsPanel, 0);

        var rightStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center
        };

        // View Mode Toggle (Bento Cards <-> Collector Table)
        _viewModeToggle = new Border
        {
            Height = 32,
            Padding = new Thickness(10, 4),
            CornerRadius = new CornerRadius(8),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var vmStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };
        _viewModeIcon = new AuroraVectorIcon
        {
            Kind = AuroraIconKind.LibraryGrid,
            Size = 14,
            VerticalAlignment = VerticalAlignment.Center
        };
        vmStack.Children.Add(_viewModeIcon);
        var vmLabel = new TextBlock
        {
            Text = "Вид",
            FontSize = 11.5,
            FontWeight = FontWeight.Medium,
            VerticalAlignment = VerticalAlignment.Center
        };
        _actionLabels.Add(vmLabel);
        vmStack.Children.Add(vmLabel);
        _viewModeToggle.Child = vmStack;
        _viewModeToggle.PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            var next = StormDsUiState.Instance.ActiveViewMode == BentoViewMode.BentoCards
                ? BentoViewMode.CollectorTable
                : BentoViewMode.BentoCards;
            StormDsUiState.Instance.SetViewMode(next);
            UpdateViewModeVisual();
        };
        rightStack.Children.Add(_viewModeToggle);

        // Scan Folder Button
        _scanFolderBtn = new Border
        {
            Height = 32,
            Padding = new Thickness(10, 4),
            CornerRadius = new CornerRadius(8),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var sfStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };
        sfStack.Children.Add(new AuroraVectorIcon
        {
            Kind = AuroraIconKind.FolderVault,
            Size = 14,
            VerticalAlignment = VerticalAlignment.Center
        });
        var sfLabel = new TextBlock
        {
            Text = "Папка ROM",
            FontSize = 11.5,
            FontWeight = FontWeight.Medium,
            VerticalAlignment = VerticalAlignment.Center
        };
        _actionLabels.Add(sfLabel);
        sfStack.Children.Add(sfLabel);
        _scanFolderBtn.Child = sfStack;
        _scanFolderBtn.PointerPressed += async (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider != null)
            {
                var folders = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions
                {
                    Title = StormDs.Core.Localization.StormDsLoc.T("RomFolderBtn"),
                    AllowMultiple = false
                });
                string? folderPath = folders.Count > 0 ? folders[0].TryGetLocalPath() : null;
                if (!string.IsNullOrWhiteSpace(folderPath))
                {
                    if (!StormDsUiState.Instance.AppConfig.RomDirectories.Contains(folderPath))
                    {
                        StormDsUiState.Instance.AppConfig.RomDirectories.Add(folderPath);
                        StormDsUiState.Instance.SaveConfig();
                    }
                    await StormDsUiState.Instance.LibraryService.ScanDirectoriesAsync(new[] { folderPath });
                    StormDsUiState.Instance.NotifyStatus(folderPath);
                    return;
                }
            }
            await StormDsUiState.Instance.LibraryService.ScanDirectoriesAsync();
        };
        rightStack.Children.Add(_scanFolderBtn);

        controlsBar.Children.Add(rightStack);
        Grid.SetColumn(rightStack, 1);

        Children.Add(controlsBar);
        Grid.SetRow(controlsBar, 0);

        // 1b. Dynamic Quick MOD Filter Chips Bar
        _modChipsPanel = new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 0, 4),
            IsVisible = false
        };
        Children.Add(_modChipsPanel);
        Grid.SetRow(_modChipsPanel, 1);

        // 2. Top Bento Cards Row: Hero Card + Hardware Card (stacks responsively below 800 DIP)
        var topBentoGrid = new Grid
        {
            Margin = new Thickness(0, 0, 0, 10),
            ColumnDefinitions = new ColumnDefinitions("*,320"),
            RowDefinitions = new RowDefinitions("Auto")
        };

        var heroCard = new BentoHeroCard();
        topBentoGrid.Children.Add(heroCard);
        Grid.SetColumn(heroCard, 0);
        Grid.SetRow(heroCard, 0);

        var hwCard = new BentoHardwareCard();
        topBentoGrid.Children.Add(hwCard);
        Grid.SetColumn(hwCard, 1);
        Grid.SetRow(hwCard, 0);

        PropertyChanged += (_, ch) =>
        {
            if (ch.Property == BoundsProperty)
            {
                double w = Bounds.Width;
                if (w <= 0) return;
                if (w < 800)
                {
                    topBentoGrid.ColumnDefinitions = new ColumnDefinitions("*");
                    topBentoGrid.RowDefinitions = new RowDefinitions("Auto,Auto");
                    Grid.SetColumn(heroCard, 0);
                    Grid.SetRow(heroCard, 0);
                    heroCard.Margin = new Thickness(0, 0, 0, 8);
                    Grid.SetColumn(hwCard, 0);
                    Grid.SetRow(hwCard, 1);
                }
                else
                {
                    topBentoGrid.ColumnDefinitions = new ColumnDefinitions("*,320");
                    topBentoGrid.RowDefinitions = new RowDefinitions("Auto");
                    Grid.SetColumn(heroCard, 0);
                    Grid.SetRow(heroCard, 0);
                    heroCard.Margin = new Thickness(0, 0, 8, 8);
                    Grid.SetColumn(hwCard, 1);
                    Grid.SetRow(hwCard, 0);
                }
            }
        };

        Children.Add(topBentoGrid);
        Grid.SetRow(topBentoGrid, 2);

        // 3. Lower Content: Bento ROM Grid OR Collector Table
        // Notice Law 12: ScrollViewer with right clearance Padding="0,0,18,0"
        _cardsScrollViewer = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 18, 0),
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled,
            VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto
        };

        _romsWrapPanel = new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            HorizontalAlignment = HorizontalAlignment.Left
        };
        _cardsScrollViewer.Content = _romsWrapPanel;

        _collectorTable = new CollectorTableView
        {
            IsVisible = false
        };

        var contentContainer = new Grid();
        contentContainer.Children.Add(_cardsScrollViewer);
        contentContainer.Children.Add(_collectorTable);

        Children.Add(contentContainer);
        Grid.SetRow(contentContainer, 3);

        StormDsUiState.Instance.FilterChanged += RefreshGrid;
        StormDsUiState.Instance.StateChanged += RefreshGrid;
        StormThemeBrushes.BindTheme(this, UpdateChipStyles);

        UpdateChipStyles();
        RefreshGrid();
    }

    private void AddChip(RomFilter filter, AuroraIconKind icon, string label, Color accent)
    {
        var chip = new Border
        {
            Height = 32,
            Padding = new Thickness(10, 4),
            Margin = new Thickness(0, 0, 8, 6),
            CornerRadius = new CornerRadius(16),
            Background = Brushes.Transparent,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };

        var stack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };

        stack.Children.Add(new AuroraVectorIcon
        {
            Kind = icon,
            Size = 14,
            VerticalAlignment = VerticalAlignment.Center
        });

        var labelText = new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            FontWeight = FontWeight.Medium,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center
        };
        stack.Children.Add(labelText);

        chip.Child = stack;

        chip.PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormDsUiState.Instance.SetFilter(filter);
            UpdateChipStyles();
        };

        _chipsPanel.Children.Add(chip);
        _chips.Add((filter, chip, labelText));
    }

    private void UpdateChipStyles()
    {
        var active = StormDsUiState.Instance.ActiveFilter;
        var theme = AuroraThemeManager.Instance.CurrentTheme;
        var (primary, _) = AuroraThemeManager.ResolveAccentColors(theme, AuroraThemeManager.Instance.CurrentAccentOverride);

        _viewModeToggle.Background = StormThemeBrushes.CardSurface;
        _viewModeToggle.BorderBrush = StormThemeBrushes.StrongBorder;
        _scanFolderBtn.Background = StormThemeBrushes.CardSurface;
        _scanFolderBtn.BorderBrush = StormThemeBrushes.StrongBorder;
        foreach (var al in _actionLabels)
        {
            al.Foreground = StormThemeBrushes.PrimaryText;
        }

        foreach (var item in _chips)
        {
            bool isSelected = item.Filter == active && (item.Filter != RomFilter.All || string.IsNullOrEmpty(StormDsUiState.Instance.ActiveModFilter));
            item.LabelText.Foreground = isSelected
                ? StormThemeBrushes.PrimaryText
                : StormThemeBrushes.BodyText;
            if (isSelected)
            {
                item.Chip.Background = new SolidColorBrush(Color.FromArgb(theme.IsDark ? (byte)80 : (byte)42, primary.R, primary.G, primary.B));
                item.Chip.BorderBrush = new SolidColorBrush(primary);
            }
            else
            {
                item.Chip.Background = StormThemeBrushes.CardSurface;
                item.Chip.BorderBrush = StormThemeBrushes.SubtleBorder;
            }
        }

        string? activeMod = StormDsUiState.Instance.ActiveModFilter;
        foreach (var item in _modChips)
        {
            bool isSelected = string.Equals(item.ModFilter, activeMod, StringComparison.OrdinalIgnoreCase);
            bool isRus = item.ModFilter == RomModTagExtractor.AnyModSentinel || RomModTagExtractor.IsRussianModTag(item.ModFilter);
            Color modAccent = isRus ? Color.Parse("#10B981") : Color.Parse("#F59E0B");
            item.LabelText.Foreground = isSelected
                ? StormThemeBrushes.PrimaryText
                : StormThemeBrushes.BodyText;
            if (isSelected)
            {
                item.Chip.Background = new SolidColorBrush(Color.FromArgb(theme.IsDark ? (byte)80 : (byte)42, modAccent.R, modAccent.G, modAccent.B));
                item.Chip.BorderBrush = new SolidColorBrush(modAccent);
            }
            else
            {
                item.Chip.Background = StormThemeBrushes.CardSurface;
                item.Chip.BorderBrush = new SolidColorBrush(Color.FromArgb(100, modAccent.R, modAccent.G, modAccent.B));
            }
        }
    }

    private void RebuildModChipsIfNeeded()
    {
        var (totalModCount, options) = StormDsUiState.Instance.LibraryService.GetAvailableModOptions();
        string key = $"{totalModCount}|{string.Join(",", options.Select(o => $"{o.Tag}:{o.Count}"))}";
        if (key == _lastModChipsKey) return;
        _lastModChipsKey = key;

        _modChipsPanel.Children.Clear();
        _modChips.Clear();

        if (options.Count == 0)
        {
            _modChipsPanel.IsVisible = false;
            return;
        }

        _modChipsPanel.IsVisible = true;
        AddModChip(RomModTagExtractor.AnyModSentinel, $"Все MOD ({totalModCount})");
        foreach (var (tag, count) in options)
        {
            AddModChip(tag, $"{tag} ({count})");
        }
    }

    private void AddModChip(string modFilter, string label)
    {
        var chip = new Border
        {
            Height = 28,
            Padding = new Thickness(10, 3),
            Margin = new Thickness(0, 0, 8, 4),
            CornerRadius = new CornerRadius(14),
            Background = Brushes.Transparent,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };

        var labelText = new TextBlock
        {
            Text = label,
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center
        };
        chip.Child = labelText;

        chip.PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormDsUiState.Instance.SetModFilter(modFilter);
            UpdateChipStyles();
        };

        _modChipsPanel.Children.Add(chip);
        _modChips.Add((modFilter, chip, labelText));
    }

    private void UpdateViewModeVisual()
    {
        bool isTable = StormDsUiState.Instance.ActiveViewMode == BentoViewMode.CollectorTable;
        _cardsScrollViewer.IsVisible = !isTable;
        _collectorTable.IsVisible = isTable;
        if (isTable) _collectorTable.RefreshRows();
    }

    private void RefreshGrid()
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(RefreshGrid);
            return;
        }

        RebuildModChipsIfNeeded();
        UpdateChipStyles();
        UpdateViewModeVisual();

        if (StormDsUiState.Instance.ActiveViewMode == BentoViewMode.BentoCards)
        {
            var roms = StormDsUiState.Instance.GetFilteredRoms();
            string renderKey = string.Join("|", roms.Select(r => $"{r.FilePath}:{r.IsFavorite}"));
            if (renderKey == _lastRenderKey && _romsWrapPanel.Children.Count == roms.Count)
            {
                return;
            }
            _lastRenderKey = renderKey;
            _romsWrapPanel.Children.Clear();

            foreach (var rom in roms)
            {
                var card = new BentoRomCard(rom);
                _romsWrapPanel.Children.Add(card);
            }
        }
        else
        {
            _collectorTable.RefreshRows();
        }
    }
}
