// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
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
/// Features 10 Filter Chips matching Android, Sort buttons (A-Z, Recent, Play Time),
/// Cards/List view toggle, EmptyLibraryCard with removable/USB drives, Hero + Hardware cards, and ROM Grid / Collector Table.
/// </summary>
public class BentoWorkspaceView : Grid
{
    private readonly StackPanel _dropdownsPanel;
    private readonly Border _platformDropdownHost;
    private readonly Border _categoryDropdownHost;
    private readonly WrapPanel _modChipsPanel;
    private readonly WrapPanel _romsWrapPanel;
    private readonly ScrollViewer _cardsScrollViewer;
    private readonly CollectorTableView _collectorTable;
    private readonly AuroraGlassCard _emptyLibraryCard;
    private readonly StackPanel _emptyDrivesPanel;
    private readonly List<(SortingMode Mode, string LocKey, Border Btn, TextBlock LabelText)> _sortButtons = [];
    private readonly List<(string ModFilter, Border Chip, TextBlock LabelText)> _modChips = [];
    private string _lastModChipsKey = string.Empty;
    private readonly List<TextBlock> _actionLabels = [];
    private readonly Border _viewModeToggle;
    private readonly TextBlock _viewModeLabel;
    private readonly Border _scanFolderBtn;
    private readonly TextBlock _scanFolderLabel;
    private readonly AuroraVectorIcon _viewModeIcon;
    private readonly TextBlock _emptyTitleText;
    private readonly TextBlock _emptyDescText;
    private readonly TextBlock _emptyAddFolderBtnText;
    private readonly TextBlock _emptyOpenRomBtnText;
    private readonly TextBlock _emptyDrivesHeaderText;
    private string _lastRenderKey = string.Empty;

    public BentoWorkspaceView()
    {
        Margin = new Thickness(16, 0, 16, 0);
        RowDefinitions = new RowDefinitions("Auto,Auto,Auto,*");

        // 1. Controls Bar: Wrapping Filter Chips + Sort Buttons + View Toggle + ROM Folder
        var controlsBar = new Grid
        {
            Margin = new Thickness(0, 8, 0, 6),
            ColumnDefinitions = new ColumnDefinitions("*,Auto")
        };

        _dropdownsPanel = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center
        };
        _platformDropdownHost = new Border();
        _categoryDropdownHost = new Border();
        _dropdownsPanel.Children.Add(_platformDropdownHost);
        _dropdownsPanel.Children.Add(_categoryDropdownHost);
        RebuildFilterDropdowns();

        controlsBar.Children.Add(_dropdownsPanel);
        Grid.SetColumn(_dropdownsPanel, 0);

        var rightStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            VerticalAlignment = VerticalAlignment.Center
        };

        // Sort Buttons (A-Z, Recent, Play Time)
        AddSortButton(rightStack, SortingMode.Title, "SortAz");
        AddSortButton(rightStack, SortingMode.RecentlyPlayed, "SortRecent");
        AddSortButton(rightStack, SortingMode.PlayTime, "SortPlayTime");

        // View Mode Toggle (Cards <-> List)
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
        _viewModeLabel = new TextBlock
        {
            Text = StormDsLoc.T("ViewCards"),
            FontSize = 11.5,
            FontWeight = FontWeight.Medium,
            VerticalAlignment = VerticalAlignment.Center
        };
        _actionLabels.Add(_viewModeLabel);
        vmStack.Children.Add(_viewModeLabel);
        _viewModeToggle.Child = vmStack;
        _viewModeToggle.PointerPressed += (_, _) =>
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
        _scanFolderLabel = new TextBlock
        {
            Text = StormDsLoc.T("RomFolderBtn"),
            FontSize = 11.5,
            FontWeight = FontWeight.Medium,
            VerticalAlignment = VerticalAlignment.Center
        };
        _actionLabels.Add(_scanFolderLabel);
        sfStack.Children.Add(_scanFolderLabel);
        _scanFolderBtn.Child = sfStack;
        _scanFolderBtn.PointerPressed += async (_, _) => await PickAndScanFolderAsync(null);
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

        // 2. Top Bento Cards Row: Hero Card + Hardware Card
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

        // 3. Lower Content: Bento ROM Grid OR Collector Table OR EmptyLibraryCard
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

        // Empty Library Card with Add Folder, Open ROM & Quick Storage Drives (DriveInfo.GetDrives)
        _emptyLibraryCard = new AuroraGlassCard
        {
            IsVisible = false,
            Padding = new Thickness(24),
            MaxWidth = 680,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 12, 0, 12),
            SpotlightEnabled = true
        };
        var emptyStack = new StackPanel { Spacing = 12 };
        var emptyHeader = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Center };
        emptyHeader.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.FolderVault, Size = 24, VerticalAlignment = VerticalAlignment.Center });
        _emptyTitleText = new TextBlock
        {
            Text = StormDsLoc.T("EmptyLibraryTitle"),
            FontSize = 18,
            FontWeight = FontWeight.Bold,
            VerticalAlignment = VerticalAlignment.Center
        };
        emptyHeader.Children.Add(_emptyTitleText);
        emptyStack.Children.Add(emptyHeader);

        _emptyDescText = new TextBlock
        {
            Text = StormDsLoc.T("EmptyLibraryDesc"),
            FontSize = 12.5,
            TextWrapping = TextWrapping.Wrap,
            TextAlignment = TextAlignment.Center
        };
        emptyStack.Children.Add(_emptyDescText);

        var emptyBtns = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            HorizontalAlignment = HorizontalAlignment.Center
        };
        var addFolderBtn = new AuroraVolumetricButton { IsHero = true, Height = 38, Padding = new Thickness(18, 0) };
        _emptyAddFolderBtnText = new TextBlock
        {
            Text = StormDsLoc.T("MenuScanFolder"),
            FontSize = 12.5,
            FontWeight = FontWeight.Bold,
            Foreground = Brushes.White,
            VerticalAlignment = VerticalAlignment.Center
        };
        addFolderBtn.Content = _emptyAddFolderBtnText;
        addFolderBtn.Click += async (_, _) => await PickAndScanFolderAsync(null);
        emptyBtns.Children.Add(addFolderBtn);

        var openRomBtn = new AuroraVolumetricButton { Height = 38, Padding = new Thickness(18, 0) };
        _emptyOpenRomBtnText = new TextBlock
        {
            Text = StormDsLoc.T("MenuOpenRom"),
            FontSize = 12.5,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center
        };
        openRomBtn.Content = _emptyOpenRomBtnText;
        openRomBtn.Click += async (_, _) => await PickAndOpenSingleRomAsync();
        emptyBtns.Children.Add(openRomBtn);
        emptyStack.Children.Add(emptyBtns);

        _emptyDrivesHeaderText = new TextBlock
        {
            Text = StormDsLoc.T("RemovableDrivesHeader"),
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            HorizontalAlignment = HorizontalAlignment.Center,
            Margin = new Thickness(0, 6, 0, 0)
        };
        emptyStack.Children.Add(_emptyDrivesHeaderText);

        _emptyDrivesPanel = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            HorizontalAlignment = HorizontalAlignment.Center
        };
        emptyStack.Children.Add(_emptyDrivesPanel);
        _emptyLibraryCard.Content = emptyStack;

        var contentContainer = new Grid();
        contentContainer.Children.Add(_cardsScrollViewer);
        contentContainer.Children.Add(_collectorTable);
        contentContainer.Children.Add(_emptyLibraryCard);

        Children.Add(contentContainer);
        Grid.SetRow(contentContainer, 3);

        StormDsUiState.Instance.FilterChanged += RefreshGrid;
        StormDsUiState.Instance.StateChanged += RefreshGrid;
        StormDsLoc.LanguageChanged += _ => ApplyLocalizedTexts();
        StormThemeBrushes.BindTheme(this, UpdateChipStyles);

        ApplyLocalizedTexts();
        UpdateChipStyles();
        RefreshGrid();
    }

    private void RebuildFilterDropdowns()
    {
        var uiState = StormDsUiState.Instance;
        var platformItems = new List<StormIconDropdownItem>
        {
            new("All", StormDsLoc.T("PlatformAllLabel"), "ic_plat_all.png"),
            new("NdsOnly", StormDsLoc.T("PlatformNdsLabel"), "ic_plat_nds.png"),
            new("DsiEnhanced", StormDsLoc.T("PlatformDsiEnhancedLabel"), "ic_plat_ndsi_enhanced.png"),
            new("DsiWare", StormDsLoc.T("PlatformDsiWareLabel"), "ic_plat_ndsiware.png")
        };
        int platIdx = uiState.ActivePlatformFilter switch
        {
            RomFilter.NdsOnly => 1,
            RomFilter.DsiEnhanced => 2,
            RomFilter.DsiWare => 3,
            _ => 0
        };
        _platformDropdownHost.Child = StormPlatformIconDropdown.CreateIconComboBox(platformItems, platIdx, sel =>
        {
            var pf = sel.Id switch
            {
                "NdsOnly" => RomFilter.NdsOnly,
                "DsiEnhanced" => RomFilter.DsiEnhanced,
                "DsiWare" => RomFilter.DsiWare,
                _ => RomFilter.All
            };
            StormDsUiState.Instance.SetPlatformFilter(pf);
        }, minWidth: 195);

        var categoryItems = new List<StormIconDropdownItem>
        {
            new("All", StormDsLoc.T("CatAllLabel"), "ic_cat_all_games.png"),
            new("Favorites", StormDsLoc.T("CatFavoritesLabel"), "ic_cat_favorites.png"),
            new("Pokewalker", StormDsLoc.T("CatPokewalkerLabel"), "ic_plat_nds.png"),
            new("WithAchievements", StormDsLoc.T("CatAchievementsLabel"), "ic_cat_achievements.png"),
            new("RecentlyPlayed", StormDsLoc.T("CatRecentLabel"), "ic_cat_recent.png"),
            new("Unplayed", StormDsLoc.T("CatUnplayedLabel"), "ic_cat_unplayed.png"),
            new("HasSaves", StormDsLoc.T("CatHasSavesLabel"), "ic_cat_saves.png")
        };
        int catIdx = uiState.ActiveCategoryFilter switch
        {
            RomFilter.Favorites => 1,
            RomFilter.Pokewalker => 2,
            RomFilter.WithAchievements => 3,
            RomFilter.RecentlyPlayed => 4,
            RomFilter.Unplayed => 5,
            RomFilter.HasSaves => 6,
            _ => 0
        };
        _categoryDropdownHost.Child = StormPlatformIconDropdown.CreateIconComboBox(categoryItems, catIdx, sel =>
        {
            var cf = sel.Id switch
            {
                "Favorites" => RomFilter.Favorites,
                "Pokewalker" => RomFilter.Pokewalker,
                "WithAchievements" => RomFilter.WithAchievements,
                "RecentlyPlayed" => RomFilter.RecentlyPlayed,
                "Unplayed" => RomFilter.Unplayed,
                "HasSaves" => RomFilter.HasSaves,
                _ => RomFilter.All
            };
            StormDsUiState.Instance.SetCategoryFilter(cf);
        }, minWidth: 185);
    }

    private void ApplyLocalizedTexts()
    {
        RebuildFilterDropdowns();
        foreach (var s in _sortButtons)
        {
            s.LabelText.Text = StormDsLoc.T(s.LocKey);
        }
        _scanFolderLabel.Text = StormDsLoc.T("RomFolderBtn");
        _emptyTitleText.Text = StormDsLoc.T("EmptyLibraryTitle");
        _emptyDescText.Text = StormDsLoc.T("EmptyLibraryDesc");
        _emptyAddFolderBtnText.Text = StormDsLoc.T("MenuScanFolder");
        _emptyOpenRomBtnText.Text = StormDsLoc.T("MenuOpenRom");
        _emptyDrivesHeaderText.Text = StormDsLoc.T("RemovableDrivesHeader");
        _lastModChipsKey = string.Empty;
        UpdateViewModeVisual();
        RebuildModChipsIfNeeded();
    }

    private void AddSortButton(StackPanel parent, SortingMode mode, string locKey)
    {
        var btn = new Border
        {
            Height = 32,
            Padding = new Thickness(9, 4),
            CornerRadius = new CornerRadius(8),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var tb = new TextBlock
        {
            Text = StormDsLoc.T(locKey),
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center
        };
        btn.Child = tb;
        btn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormDsUiState.Instance.SetSorting(mode);
            UpdateChipStyles();
        };
        parent.Children.Add(btn);
        _sortButtons.Add((mode, locKey, btn, tb));
    }

    private void PopulateDriveCards()
    {
        _emptyDrivesPanel.Children.Clear();
        try
        {
            var drives = DriveInfo.GetDrives()
                .Where(d => d.IsReady && (d.DriveType == DriveType.Removable || d.DriveType == DriveType.Fixed))
                .Take(6)
                .ToList();

            foreach (var drv in drives)
            {
                string root = drv.RootDirectory.FullName;
                string tag = drv.DriveType == DriveType.Removable ? "SD / USB" : "DRIVE";
                string label = string.IsNullOrWhiteSpace(drv.VolumeLabel) ? root.TrimEnd('\\') : $"{root.TrimEnd('\\')} ({drv.VolumeLabel})";

                var card = new Border
                {
                    Padding = new Thickness(10, 6),
                    CornerRadius = new CornerRadius(10),
                    Background = StormThemeBrushes.CardSurface,
                    BorderBrush = StormThemeBrushes.SubtleBorder,
                    BorderThickness = new Thickness(1),
                    Cursor = new Cursor(StandardCursorType.Hand)
                };
                var st = new StackPanel { Spacing = 2 };
                st.Children.Add(new TextBlock { Text = label, FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
                st.Children.Add(new TextBlock { Text = $"{tag} - {drv.TotalSize / (1024L * 1024 * 1024)} GB", FontSize = 10, Foreground = StormThemeBrushes.SecondaryText });
                card.Child = st;
                card.PointerPressed += async (_, _) => await PickAndScanFolderAsync(root);
                _emptyDrivesPanel.Children.Add(card);
            }
        }
        catch
        {
        }
    }

    private async Task PickAndScanFolderAsync(string? suggestedPath)
    {
        AuroraTactileFeedbackService.Instance.PlayClick();
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider != null)
        {
            IStorageFolder? startFolder = null;
            if (!string.IsNullOrWhiteSpace(suggestedPath) && Directory.Exists(suggestedPath))
            {
                try { startFolder = await top.StorageProvider.TryGetFolderFromPathAsync(suggestedPath); } catch { }
            }
            var folders = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions
            {
                Title = StormDsLoc.T("RomFolderBtn"),
                AllowMultiple = false,
                SuggestedStartLocation = startFolder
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
    }

    private async Task PickAndOpenSingleRomAsync()
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = StormDsLoc.T("MenuOpenRom"),
            AllowMultiple = false,
            FileTypeFilter = new[]
            {
                new FilePickerFileType("Nintendo DS ROMs") { Patterns = new[] { "*.nds", "*.dsi", "*.srl", "*.ids", "*.app", "*.ndz", "*.zip", "*.7z", "*.rar" } },
                FilePickerFileTypes.All
            }
        });
        string? localPath = files.Count > 0 ? files[0].TryGetLocalPath() : null;
        if (!string.IsNullOrWhiteSpace(localPath) && File.Exists(localPath))
        {
            StormDsUiState.Instance.StartRomEmulationFromPath(localPath);
            AuroraTactileFeedbackService.Instance.PlayLaunchChord();
        }
    }

    private void UpdateChipStyles()
    {
        var active = StormDsUiState.Instance.ActiveFilter;
        var activeSort = StormDsUiState.Instance.ActiveSorting;
        var theme = AuroraThemeManager.Instance.CurrentTheme;
        var (primary, _) = AuroraThemeManager.ResolveAccentColors(theme, AuroraThemeManager.Instance.CurrentAccentOverride);

        _viewModeToggle.Background = StormThemeBrushes.CardSurface;
        _viewModeToggle.BorderBrush = StormThemeBrushes.StrongBorder;
        _scanFolderBtn.Background = StormThemeBrushes.CardSurface;
        _scanFolderBtn.BorderBrush = StormThemeBrushes.StrongBorder;
        _emptyTitleText.Foreground = StormThemeBrushes.Accent;
        _emptyDescText.Foreground = StormThemeBrushes.SecondaryText;
        _emptyOpenRomBtnText.Foreground = StormThemeBrushes.PrimaryText;
        _emptyDrivesHeaderText.Foreground = StormThemeBrushes.BodyText;

        foreach (var al in _actionLabels)
        {
            al.Foreground = StormThemeBrushes.PrimaryText;
        }

        foreach (var s in _sortButtons)
        {
            bool sel = s.Mode == activeSort;
            s.Btn.Background = sel
                ? new SolidColorBrush(Color.FromArgb(theme.IsDark ? (byte)75 : (byte)42, primary.R, primary.G, primary.B))
                : StormThemeBrushes.CardSurface;
            s.Btn.BorderBrush = sel ? new SolidColorBrush(primary) : StormThemeBrushes.SubtleBorder;
            s.LabelText.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        }

        string? activeMod = StormDsUiState.Instance.ActiveModFilter;
        foreach (var item in _modChips)
        {
            bool isSelected = string.Equals(item.ModFilter, activeMod, StringComparison.OrdinalIgnoreCase);
            bool isRus = item.ModFilter == RomModTagExtractor.AnyModSentinel || RomModTagExtractor.IsRussianModTag(item.ModFilter);
            Color modAccent = isRus ? Color.Parse("#10B981") : Color.Parse("#F59E0B");
            item.LabelText.Foreground = isSelected ? StormThemeBrushes.PrimaryText : StormThemeBrushes.BodyText;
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
        string key = $"{StormDsLoc.CurrentLanguage}|{totalModCount}|{string.Join(",", options.Select(o => $"{o.Tag}:{o.Count}"))}";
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
        AddModChip(RomModTagExtractor.AnyModSentinel, string.Format(StormDsLoc.T("AllModsFormat"), totalModCount));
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
        chip.PointerPressed += (_, _) =>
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
        _viewModeLabel.Text = isTable ? StormDsLoc.T("ViewList") : StormDsLoc.T("ViewCards");
        bool hasAnyRoms = StormDsUiState.Instance.LibraryService.AllRoms.Count > 0 || StormDsUiState.Instance.GetFilteredRoms().Count > 0;
        _emptyLibraryCard.IsVisible = !hasAnyRoms;
        _cardsScrollViewer.IsVisible = hasAnyRoms && !isTable;
        _collectorTable.IsVisible = hasAnyRoms && isTable;
        if (!hasAnyRoms) PopulateDriveCards();
        else if (isTable) _collectorTable.RefreshRows();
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

        var roms = StormDsUiState.Instance.GetFilteredRoms();
        if (roms.Count == 0 && StormDsUiState.Instance.LibraryService.AllRoms.Count == 0)
        {
            _lastRenderKey = string.Empty;
            _romsWrapPanel.Children.Clear();
            return;
        }

        if (StormDsUiState.Instance.ActiveViewMode == BentoViewMode.BentoCards)
        {
            string renderKey = string.Join("|", roms.Select(r => $"{r.FilePath}:{r.IsFavorite}:{r.TotalPlayTimeSeconds}:{r.IsCloudSgw}"));
            if (renderKey == _lastRenderKey && _romsWrapPanel.Children.Count == roms.Count)
            {
                return;
            }
            _lastRenderKey = renderKey;
            _romsWrapPanel.Children.Clear();

            foreach (var rom in roms)
            {
                _romsWrapPanel.Children.Add(new BentoRomCard(rom));
            }
        }
        else
        {
            _collectorTable.RefreshRows();
        }
    }
}
