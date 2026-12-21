// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using SkiaSharp;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormDs.Core.Configuration;
using StormDs.Core.Input;
using StormDs.Core.Localization;
using StormDs.UI.Common;
using StormDs.UI.Views.Emulation;

namespace StormDs.UI.Views.Settings;

/// <summary>
/// 8-Tab Settings View covering 100% of StormDsAppConfig.
/// Instant real-time search filtering, hot-swap of 9 Themes, 13 Accents, 10 Fonts, 11 Languages,
/// and Dual-Mirror Updater (GitHub + STORM GAMES WORLD GIT).
/// </summary>
public class SettingsView : Grid
{
    private readonly AuroraSearchBox _searchBox;
    private readonly StackPanel _tabsRail;
    private readonly ContentControl _contentPresenter;
    private readonly ScrollViewer _contentScrollViewer;
    private readonly TextBlock _savedFeedbackText;
    private readonly List<(int Index, AuroraIconKind Icon, string Title, Border Button)> _tabButtons = [];
    private int _activeTabIndex;
    private bool _hasLoadedAnyTab;
    private string _filterQuery = string.Empty;
    private string? _listeningBindTarget;
    private bool _listeningIsHotkey;
    private Button? _listeningButton;
    private Dictionary<string, string>? _listeningTargetDict;
    private string? _listeningOriginalText;

    public void FocusSearchBox() => _searchBox.Focus();
    public void SelectTab(int index) => LoadTab(Math.Clamp(index, 0, Math.Max(0, _tabButtons.Count - 1)));

    public SettingsView()
    {
        Focusable = true;
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");
        ColumnDefinitions = new ColumnDefinitions("268,*");
        AddHandler(KeyDownEvent, OnSettingsTunnelKeyDown, RoutingStrategies.Tunnel, handledEventsToo: true);

        // 1. Full-Width Top Bar: Stretched Search Box + Save Configuration Pill
        var topBar = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            ColumnSpacing = 14,
            Margin = new Thickness(0, 0, 0, 12)
        };

        _searchBox = new AuroraSearchBox
        {
            PlaceholderText = "Поиск настроек (Ctrl+F)...",
            HotkeyHint = "Ctrl+F",
            Height = 36,
            HorizontalAlignment = HorizontalAlignment.Stretch
        };
        _searchBox.TextChanged += (s, e) =>
        {
            _filterQuery = _searchBox.Text ?? string.Empty;
            LoadTab(_activeTabIndex);
        };
        topBar.Children.Add(_searchBox);
        Grid.SetColumn(_searchBox, 0);

        var topRight = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Center
        };

        _savedFeedbackText = new TextBlock
        {
            Text = string.Empty,
            FontSize = 11.5,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#10B981")),
            VerticalAlignment = VerticalAlignment.Center,
            IsVisible = false
        };
        topRight.Children.Add(_savedFeedbackText);

        var savePill = new Border
        {
            Height = 36,
            CornerRadius = new CornerRadius(8),
            Background = new SolidColorBrush(Color.FromArgb(40, 16, 185, 129)),
            BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
            BorderThickness = new Thickness(1),
            Padding = new Thickness(14, 0),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var spStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
        spStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.CheckSuccess, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        spStack.Children.Add(new TextBlock { Text = "Сохранить конфигурацию", FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(Color.Parse("#10B981")), VerticalAlignment = VerticalAlignment.Center });
        savePill.Child = spStack;
        savePill.PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayAchievementChime();
            CommitSave(showBanner: true);
        };
        topRight.Children.Add(savePill);
        topBar.Children.Add(topRight);
        Grid.SetColumn(topRight, 1);

        Children.Add(topBar);
        Grid.SetRow(topBar, 0);
        Grid.SetColumn(topBar, 0);
        Grid.SetColumnSpan(topBar, 2);

        // 2. Left Tabs List (Full-Word Category Titles, Zero Ellipsis Clipping)
        var tabsScroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 10, 0),
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled
        };

        _tabsRail = new StackPanel { Spacing = 4 };

        AddTabHeader(0, AuroraIconKind.VulkanFlame, StormDsLoc.T("SettingsTabVideo"));
        AddTabHeader(1, AuroraIconKind.AudioWaveDsp, StormDsLoc.T("SettingsTabAudio"));
        AddTabHeader(2, AuroraIconKind.GamepadController, StormDsLoc.T("SettingsTabControls"));
        AddTabHeader(3, AuroraIconKind.DualScreenLayout, StormDsLoc.T("SettingsTabScreens"));
        AddTabHeader(4, AuroraIconKind.Slot2Gba, StormDsLoc.T("SettingsTabSystem"));
        AddTabHeader(5, AuroraIconKind.LanMesh, StormDsLoc.T("SettingsTabMultiplayer"));
        AddTabHeader(6, AuroraIconKind.TrophyCrown, StormDsLoc.T("SettingsTabRetroAchievements"));
        AddTabHeader(7, AuroraIconKind.ThemePalette, StormDsLoc.T("SettingsTabThemes"));
        AddTabHeader(8, AuroraIconKind.FolderVault, StormDsLoc.T("SettingsTabFolders"));

        tabsScroll.Content = _tabsRail;
        Children.Add(tabsScroll);
        Grid.SetRow(tabsScroll, 1); Grid.SetColumn(tabsScroll, 0);

        PropertyChanged += (_, ch) =>
        {
            if (ch.Property == BoundsProperty && Bounds.Width > 0)
            {
                ColumnDefinitions = new ColumnDefinitions(Bounds.Width < 780 ? "230,*" : "268,*");
            }
        };

        // 3. Right Content Area (AuroraGlassCard)
        var glassCard = new AuroraGlassCard
        {
            SpotlightEnabled = true,
            Margin = new Thickness(6, 0, 0, 0)
        };

        _contentPresenter = new ContentControl();
        _contentScrollViewer = new ScrollViewer
        {
            Padding = new Thickness(18, 16, 26, 16),
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled
        };
        _contentPresenter.Content = _contentScrollViewer;
        glassCard.Content = _contentPresenter;

        Children.Add(glassCard);
        Grid.SetRow(glassCard, 1); Grid.SetColumn(glassCard, 1);

        StormThemeBrushes.BindTheme(this, () => LoadTab(_activeTabIndex));
        LoadTab(0);
    }

    private void CommitSave(bool showBanner = false)
    {
        StormDsUiState.Instance.SaveConfig(showBanner);
        _savedFeedbackText.Text = StormDsLoc.T("SettingsSavedMsg");
        _savedFeedbackText.IsVisible = true;
        DispatcherTimer.RunOnce(() => _savedFeedbackText.IsVisible = false, TimeSpan.FromSeconds(2));
    }

    private void AddTabHeader(int index, AuroraIconKind icon, string title)
    {
        var btn = new Border
        {
            Height = 44,
            CornerRadius = new CornerRadius(10),
            Padding = new Thickness(10, 0),
            Background = Brushes.Transparent,
            Cursor = new Cursor(StandardCursorType.Hand)
        };

        var row = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("Auto,*")
        };

        var vectorIcon = new AuroraVectorIcon
        {
            Kind = icon,
            Size = 18,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 10, 0)
        };
        row.Children.Add(vectorIcon);
        Grid.SetColumn(vectorIcon, 0);

        var tb = new TextBlock
        {
            Text = title,
            FontSize = 12,
            FontWeight = FontWeight.Medium,
            Foreground = StormThemeBrushes.SecondaryText,
            VerticalAlignment = VerticalAlignment.Center
        };
        row.Children.Add(tb);
        Grid.SetColumn(tb, 1);

        btn.Child = row;

        btn.PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            LoadTab(index);
        };

        _tabsRail.Children.Add(btn);
        _tabButtons.Add((index, icon, title, btn));
    }

    private void LoadTab(int index)
    {
        CancelListeningKeyBind();
        bool sameTab = _hasLoadedAnyTab && _activeTabIndex == index;
        Vector savedOffset = sameTab ? _contentScrollViewer.Offset : default;
        _activeTabIndex = index;
        _hasLoadedAnyTab = true;

        var primaryColor = StormThemeBrushes.AccentPrimaryColor;

        foreach (var item in _tabButtons)
        {
            bool isSel = item.Index == index;
            item.Button.Background = isSel ? new SolidColorBrush(Color.FromArgb(50, primaryColor.R, primaryColor.G, primaryColor.B)) : Brushes.Transparent;
            item.Button.BorderBrush = isSel ? new SolidColorBrush(primaryColor) : Brushes.Transparent;
            item.Button.BorderThickness = new Thickness(isSel ? 1 : 0);
            if (item.Button.Child is Grid g && g.Children.Count > 1 && g.Children[1] is TextBlock tb)
            {
                tb.Foreground = isSel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
            }
        }

        var container = new StackPanel { Spacing = 14 };
        string q = _filterQuery.Trim();

        if (q.Length >= 2)
        {
            var allItems = new StackPanel { Spacing = 14 };
            BuildGraphicsTab(allItems);
            BuildAudioTab(allItems);
            BuildInputTab(allItems);
            BuildScreenTab(allItems);
            BuildSystemTab(allItems);
            BuildMultiplayerTab(allItems);
            BuildRetroAchievementsTab(allItems);
            BuildThemesTab(allItems);
            BuildFoldersAndGamesTab(allItems);

            var list = allItems.Children.ToList();
            allItems.Children.Clear();
            foreach (var child in list)
            {
                if (ControlContainsText(child, q))
                {
                    container.Children.Add(child);
                }
            }

            if (container.Children.Count == 0)
            {
                container.Children.Add(new TextBlock
                {
                    Text = $"По запросу '{q}' настройки не найдены.",
                    FontSize = 12,
                    Foreground = StormThemeBrushes.SecondaryText
                });
            }
        }
        else
        {
            switch (index)
            {
                case 0: BuildGraphicsTab(container); break;
                case 1: BuildAudioTab(container); break;
                case 2: BuildInputTab(container); break;
                case 3: BuildScreenTab(container); break;
                case 4: BuildSystemTab(container); break;
                case 5: BuildMultiplayerTab(container); break;
                case 6: BuildRetroAchievementsTab(container); break;
                case 7: BuildThemesTab(container); break;
                case 8: BuildFoldersAndGamesTab(container); break;
            }
        }

        _contentScrollViewer.Content = container;
        _contentScrollViewer.Offset = savedOffset;
        if (sameTab)
        {
            Dispatcher.UIThread.Post(() =>
            {
                if (_activeTabIndex == index)
                {
                    _contentScrollViewer.Offset = savedOffset;
                }
            }, DispatcherPriority.Render);
        }
    }

    private static bool ControlContainsText(Control control, string query)
    {
        if (control is TextBlock tb && tb.Text?.Contains(query, StringComparison.OrdinalIgnoreCase) == true) return true;
        if (control is AuroraNeonCheckBox cb && cb.Label?.Contains(query, StringComparison.OrdinalIgnoreCase) == true) return true;
        if (control is Panel panel)
        {
            foreach (var child in panel.Children)
            {
                if (ControlContainsText(child, query)) return true;
            }
        }
        if (control is Border border && border.Child is Control bc && ControlContainsText(bc, query)) return true;
        if (control is ContentControl cc && cc.Content is Control contentCtrl && ControlContainsText(contentCtrl, query)) return true;
        return false;
    }

    // --- Tab 1: Graphics & Vulkan ---
    private void BuildGraphicsTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle("Графический конвейер и Vulkan"));

        var compatCheck = new AuroraNeonCheckBox
        {
            Label = "Совместимость старых видеокарт и Vulkan 1.0 / 1.1",
            IsChecked = cfg.VulkanCompatibilityTier == VulkanCompatibilityTier.Vulkan10_11LegacyCompat
        };
        compatCheck.IsCheckedChanged += (s, chk) =>
        {
            cfg.VulkanCompatibilityTier = chk ? VulkanCompatibilityTier.Vulkan10_11LegacyCompat : VulkanCompatibilityTier.Auto;
            CommitSave();
        };
        p.Children.Add(compatCheck);

        if (cfg.RendererBackend != RendererBackend.Vulkan && cfg.RendererBackend != RendererBackend.OpenGl)
        {
            cfg.RendererBackend = RendererBackend.Vulkan;
        }
        int rendererIdx = cfg.RendererBackend == RendererBackend.OpenGl ? 1 : 0;
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("RendererBackend") + ":",
            new[] { "Vulkan", "OpenGL" },
            rendererIdx,
            (idx) => cfg.RendererBackend = idx == 1 ? RendererBackend.OpenGl : RendererBackend.Vulkan));

        uint vkVerRaw = StormDsUiState.Instance.VulkanApiVersion;
        string vkDevVer = vkVerRaw > 0
            ? $"{(vkVerRaw >> 22) & 0x3FF}.{(vkVerRaw >> 12) & 0x3FF}.{vkVerRaw & 0xFFF}"
            : "1.1";
        p.Children.Add(new TextBlock
        {
            Text = string.Format(StormDsLoc.T("RendererApiInfoFormat"), vkDevVer),
            FontSize = 10.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, -2, 0, 6)
        });

        p.Children.Add(CreateSliderRow("Масштаб внутреннего разрешения 3D:", 1, 8, cfg.InternalResolutionScale, "x Native (1x-8x)", (v) =>
        {
            cfg.InternalResolutionScale = (int)Math.Round(v);
        }));

        p.Children.Add(CreateCheckBoxRow("Динамическое масштабирование разрешения (DRS 60 FPS)", cfg.DynamicResolutionScaling, (v) => cfg.DynamicResolutionScaling = v));
        p.Children.Add(CreateCheckBoxRow("Широкоэкранный 3D режим (16:9)", cfg.Widescreen3D, (v) => cfg.Widescreen3D = v));
        p.Children.Add(CreateCheckBoxRow("Патч разблокировки 60 FPS в 3D играх", cfg.Patch60Fps, (v) => cfg.Patch60Fps = v));
        p.Children.Add(CreateCheckBoxRow("Объёмное затенение SSAO (Screen Space Ambient Occlusion)", cfg.SsaoEnabled, (v) => cfg.SsaoEnabled = v));
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("Depth3dModeLabel"),
            new[] { "Off", "Parallax", "Anaglyph (Dubois)", "Side-by-Side (SBS)", "Top-Bottom" },
            Math.Clamp(cfg.Depth3dMode, 0, 4),
            (idx) =>
            {
                cfg.Depth3dMode = Math.Clamp(idx, 0, 4);
                cfg.Depth3DStereo = cfg.Depth3dMode > 0;
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));
        p.Children.Add(CreateSliderRow(StormDsLoc.T("Depth3dStrengthLabel"), 10, 100, cfg.Depth3dStrength, "%", (v) =>
        {
            cfg.Depth3dStrength = Math.Clamp((int)Math.Round(v), 10, 100);
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateComboBoxRow(
            "Текстурный фильтр:",
            new[]
            {
                "Чёткий пиксель (Nearest)",
                "Плавное сглаживание (Linear)",
                "Высокое качество (Bicubic)",
                "Шейдер Slang",
                "AMD FSR 1 (EASU + RCAS)",
                "AMD FSR 3 (Temporal + RCAS)"
            },
            (int)cfg.ScreenFilter,
            (idx) =>
            {
                cfg.ScreenFilter = (ScreenFilter)idx;
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));

        p.Children.Add(CreateComboBoxRow(
            "Пресет качества FSR:",
            new[]
            {
                "Ультра качество (3.0x)",
                "Качество (2.5x)",
                "Баланс (2.0x)",
                "Производительность (1.5x)"
            },
            Math.Clamp(cfg.FsrQualityMode, 0, 3),
            (idx) =>
            {
                cfg.FsrQualityMode = Math.Clamp(idx, 0, 3);
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));
        p.Children.Add(new TextBlock
        {
            Text = StormDsLoc.T("FsrQualityDesc"),
            FontSize = 10.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, -2, 0, 6)
        });

        p.Children.Add(CreateSliderRow("Резкость FSR RCAS (0-100%):", 0, 100, cfg.FsrRcasSharpness, "%", (v) =>
        {
            cfg.FsrRcasSharpness = Math.Clamp((int)Math.Round(v), 0, 100);
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateCheckBoxRow(
            "Генерация кадров (60 -> 120 FPS, добавляет ~16.7 мс задержки ввода)",
            cfg.FrameGenEnabled,
            (v) =>
            {
                cfg.FrameGenEnabled = v;
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));

        
        BuildShaderGallerySection(p, cfg);

        // TV Calibration (E302, E307)
        p.Children.Add(CreateSectionTitle("Настройка телевизора"));
        string[] tvModes = new[] { "off" }.Concat(StormTvCalibrationControl.AllModes).ToArray();
        string[] tvLabels = tvModes.Select(StormTvCalibrationControl.GetModeLabel).ToArray();
        int tvIdx = Math.Max(0, Array.IndexOf(tvModes, cfg.TvCalibrationMode));
        p.Children.Add(CreateComboBoxRow("Испытательная таблица:", tvLabels, tvIdx, idx =>
        {
            cfg.TvCalibrationMode = tvModes[Math.Clamp(idx, 0, tvModes.Length - 1)];
            if (cfg.TvCalibrationMode == "off") cfg.TvCalibrationAsBackground = false;
            StormDsUiState.Instance.NotifyTvCalibrationChanged();
            CommitSave();
        }));
        p.Children.Add(CreateCheckBoxRow("Использовать как фон приложения", cfg.TvCalibrationAsBackground, v =>
        {
            cfg.TvCalibrationAsBackground = v;
            if (v && (string.IsNullOrWhiteSpace(cfg.TvCalibrationMode) || cfg.TvCalibrationMode == "off"))
                cfg.TvCalibrationMode = "white_snow";
            StormDsUiState.Instance.NotifyTvCalibrationChanged();
            CommitSave();
        }));
        var tvOpenBtn = new Button
        {
            Content = "Открыть таблицу на весь экран",
            Margin = new Thickness(0, 4, 0, 8),
            Padding = new Thickness(12, 6),
            CornerRadius = new CornerRadius(8)
        };
        tvOpenBtn.Click += (_, _) => StormDsUiState.Instance.RequestOpenTvCalibration();
        p.Children.Add(tvOpenBtn);

        p.Children.Add(CreatePathSettingRow("Пользовательский Vulkan драйвер:", cfg.CustomTurnipDriverPath, new[] { "*.adpkg", "*.zip", "*.so", "*.dll" }, (txt) => { cfg.CustomTurnipDriverPath = txt; CommitSave(); }));
    }

    private sealed record DesktopShaderGalleryItem(
        string Id,
        string Name,
        string Category,
        string FileOrPath,
        string Description,
        bool Featured,
        bool IsBuiltin,
        bool IsCustom);

    private void BuildShaderGallerySection(StackPanel parent, StormDsAppConfig cfg)
    {
        bool isRu = string.Equals(StormDsLoc.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase);

        var galleryCard = new Border
        {
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(12),
            Margin = new Thickness(0, 8, 0, 6)
        };
        var gStack = new StackPanel { Spacing = 8 };

        gStack.Children.Add(new TextBlock
        {
            Text = isRu ? "ГАЛЕРЕЯ ШЕЙДЕРОВ (ЖИВОЙ ПРЕДПРОСМОТР SKIASHARP)" : "SHADER GALLERY (LIVE SKIASHARP PREVIEW)",
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        List<DesktopShaderGalleryItem> BuildAllItems()
        {
            var seenIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var seenPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var list = new List<DesktopShaderGalleryItem>
            {
                new("builtin_off", isRu ? "Выключен (Оригинал)" : "Off (None)", "builtin", string.Empty,
                    isRu ? "Исходное изображение без постобработки" : "Original unfiltered image", true, true, false)
            };
            seenIds.Add("builtin_off");
            foreach (var entry in ShaderCatalogLoader.LoadCatalog())
            {
                string desc = isRu ? entry.DescRu : entry.DescEn;
                string effPath = entry.GetEffectivePath();
                string normPath = ShaderCatalogLoader.NormalizePresetPath(effPath);
                if (!seenIds.Add(entry.Id)) continue;
                if (!string.IsNullOrEmpty(normPath) && !seenPaths.Add(normPath)) continue;
                string cat = !string.IsNullOrWhiteSpace(entry.Category) ? entry.Category : entry.Group;
                list.Add(new DesktopShaderGalleryItem(
                    entry.Id,
                    entry.Name,
                    cat,
                    effPath,
                    string.IsNullOrWhiteSpace(desc) ? effPath : desc,
                    entry.Featured,
                    effPath.StartsWith("builtin:", StringComparison.OrdinalIgnoreCase),
                    false));
            }
            foreach (string customPath in RetroArchSkslShaderEngine.DiscoverCustomShaders())
            {
                string normPath = ShaderCatalogLoader.NormalizePresetPath(customPath);
                if (!string.IsNullOrEmpty(normPath) && !seenPaths.Add(normPath)) continue;
                string name = Path.GetFileNameWithoutExtension(customPath);
                string customId = "custom_" + customPath;
                if (!seenIds.Add(customId)) continue;
                list.Add(new DesktopShaderGalleryItem(
                    customId,
                    name,
                    "custom",
                    customPath,
                    customPath,
                    false,
                    false,
                    true));
            }
            return list;
        }

        string ResolveSelectedItemId(IReadOnlyList<DesktopShaderGalleryItem> items, string? presetPath, bool slangActive)
        {
            if (slangActive && !string.IsNullOrWhiteSpace(presetPath))
            {
                string norm = ShaderCatalogLoader.NormalizePresetPath(presetPath);
                var match = items.FirstOrDefault(x =>
                    !string.IsNullOrEmpty(x.FileOrPath) &&
                    string.Equals(ShaderCatalogLoader.NormalizePresetPath(x.FileOrPath), norm, StringComparison.OrdinalIgnoreCase));
                if (match != null) return match.Id;
            }
            return "builtin_off";
        }

        var allItems = BuildAllItems();
        string selectedCategory = "all";
        string searchQuery = string.Empty;
        bool initialSlangActive = cfg.ScreenFilter == ScreenFilter.SlangShader && !string.IsNullOrWhiteSpace(cfg.ActiveSlangPreset);
        string pendingPreset = initialSlangActive ? cfg.ActiveSlangPreset! : string.Empty;
        string selectedItemId = ResolveSelectedItemId(allItems, pendingPreset, initialSlangActive);
        int previewMode = 0; // 0=Split, 1=After, 2=Before
        double splitRatio = 0.5;

        const int prevW = 512;
        const int prevH = 384;
        byte[] sampleSrcBgra = CreateSampleDsPreviewBgra(256, 192);
        byte[] originalScaledBgra = new byte[prevW * prevH * 4];
        byte[] effectScaledBgra = new byte[prevW * prevH * 4];
        byte[] compositeBgra = new byte[prevW * prevH * 4];
        RetroArchSkslShaderEngine.ApplyToBgraBuffer(sampleSrcBgra, 256, 192, originalScaledBgra, prevW, prevH, 0, null);

        var previewBitmap = new WriteableBitmap(
            new PixelSize(prevW, prevH),
            new Vector(96, 96),
            PixelFormat.Bgra8888,
            AlphaFormat.Premul);

        var previewImage = new Image
        {
            Source = previewBitmap,
            Stretch = Stretch.Uniform,
            Height = 180,
            HorizontalAlignment = HorizontalAlignment.Stretch
        };

        var splitOverlayLine = new Border
        {
            Width = 2,
            Background = StormThemeBrushes.Accent,
            HorizontalAlignment = HorizontalAlignment.Left,
            IsHitTestVisible = false
        };

        var shaderDescText = new TextBlock
        {
            Text = string.Empty,
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };

        var splitLabelLeft = new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(180, 10, 14, 24)),
            CornerRadius = new CornerRadius(6),
            Padding = new Thickness(7, 2),
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(8),
            IsHitTestVisible = false,
            Child = new TextBlock { Text = isRu ? "Оригинал" : "Original", FontSize = 10, FontWeight = FontWeight.Bold, Foreground = Brushes.White }
        };

        var splitLabelRight = new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(180, 10, 14, 24)),
            CornerRadius = new CornerRadius(6),
            Padding = new Thickness(7, 2),
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(8),
            IsHitTestVisible = false,
            Child = new TextBlock { Text = isRu ? "Предпросмотр" : "Preview", FontSize = 10, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent }
        };

        var previewContainer = new Grid
        {
            Height = 180,
            Background = Brushes.Black,
            ClipToBounds = true,
            Cursor = new Cursor(StandardCursorType.SizeWestEast)
        };
        previewContainer.Children.Add(previewImage);
        previewContainer.Children.Add(splitOverlayLine);
        previewContainer.Children.Add(splitLabelLeft);
        previewContainer.Children.Add(splitLabelRight);

        void RefreshComposite()
        {
            int splitPx = previewMode switch
            {
                1 => 0,
                2 => prevW,
                _ => Math.Clamp((int)Math.Round(prevW * splitRatio), 1, prevW - 1)
            };

            for (int y = 0; y < prevH; y++)
            {
                int row = y * prevW * 4;
                if (splitPx > 0)
                {
                    Buffer.BlockCopy(originalScaledBgra, row, compositeBgra, row, splitPx * 4);
                }
                if (splitPx < prevW)
                {
                    Buffer.BlockCopy(effectScaledBgra, row + splitPx * 4, compositeBgra, row + splitPx * 4, (prevW - splitPx) * 4);
                }
            }

            BitmapHelper.UpdateBgraBitmap(previewBitmap, compositeBgra, prevW, prevH);
            previewImage.InvalidateVisual();

            double boundsW = previewContainer.Bounds.Width > 10 ? previewContainer.Bounds.Width : 460;
            splitOverlayLine.IsVisible = previewMode == 0;
            splitOverlayLine.Margin = new Thickness(Math.Clamp(boundsW * splitRatio, 1, boundsW - 2), 0, 0, 0);
            splitLabelLeft.IsVisible = previewMode != 1;
            splitLabelRight.IsVisible = previewMode != 2;
        }

        void RenderPendingEffect()
        {
            if (string.IsNullOrWhiteSpace(pendingPreset))
            {
                Buffer.BlockCopy(originalScaledBgra, 0, effectScaledBgra, 0, originalScaledBgra.Length);
            }
            else if (!RetroArchSkslShaderEngine.ApplyToBgraBuffer(sampleSrcBgra, 256, 192, effectScaledBgra, prevW, prevH, 0, pendingPreset))
            {
                Buffer.BlockCopy(originalScaledBgra, 0, effectScaledBgra, 0, originalScaledBgra.Length);
            }

            var currentItem = allItems.FirstOrDefault(x => string.Equals(x.Id, selectedItemId, StringComparison.Ordinal));
            shaderDescText.Text = currentItem?.Description ?? (string.IsNullOrWhiteSpace(pendingPreset) ? StormDsLoc.T("SlangShader") : pendingPreset);
            RefreshComposite();
        }

        bool draggingPreview = false;
        previewContainer.PointerPressed += (_, e) =>
        {
            if (previewMode != 0 || previewContainer.Bounds.Width <= 0) return;
            draggingPreview = true;
            e.Pointer.Capture(previewContainer);
            splitRatio = Math.Clamp(e.GetPosition(previewContainer).X / previewContainer.Bounds.Width, 0.05, 0.95);
            RefreshComposite();
        };
        previewContainer.PointerMoved += (_, e) =>
        {
            if (!draggingPreview || previewMode != 0 || previewContainer.Bounds.Width <= 0) return;
            splitRatio = Math.Clamp(e.GetPosition(previewContainer).X / previewContainer.Bounds.Width, 0.05, 0.95);
            RefreshComposite();
        };
        previewContainer.PointerReleased += (_, e) =>
        {
            draggingPreview = false;
            if (e.Pointer.Captured == previewContainer) e.Pointer.Capture(null);
        };
        previewContainer.SizeChanged += (_, _) => RefreshComposite();

        gStack.Children.Add(new Border
        {
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(10),
            ClipToBounds = true,
            Child = previewContainer
        });

        // Preview mode bar (Split / After / Before + slider)
        var modeRow = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,Auto,Auto,*"), ColumnSpacing = 6 };
        Button MakeModeBtn(string text, int modeVal)
        {
            var b = new Button
            {
                Content = text,
                FontSize = 10.5,
                Padding = new Thickness(9, 4),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            b.Click += (_, _) =>
            {
                previewMode = modeVal;
                RefreshComposite();
            };
            return b;
        }
        var btnSplit = MakeModeBtn(isRu ? "Разделение" : "Split", 0);
        var btnAfter = MakeModeBtn(isRu ? "После" : "After", 1);
        var btnBefore = MakeModeBtn(isRu ? "До" : "Before", 2);
        var splitSlider = new AuroraVolumetricSlider { Minimum = 5, Maximum = 95, Value = 50, Height = 22 };
        splitSlider.ValueChanged += (_, v) =>
        {
            previewMode = 0;
            splitRatio = Math.Clamp(v / 100.0, 0.05, 0.95);
            RefreshComposite();
        };
        modeRow.Children.Add(btnSplit); Grid.SetColumn(btnSplit, 0);
        modeRow.Children.Add(btnAfter); Grid.SetColumn(btnAfter, 1);
        modeRow.Children.Add(btnBefore); Grid.SetColumn(btnBefore, 2);
        modeRow.Children.Add(splitSlider); Grid.SetColumn(splitSlider, 3);
        gStack.Children.Add(modeRow);

        // Search + Browse Custom Shader button
        var searchRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 8 };
        var shaderSearchBox = new AuroraSearchBox
        {
            PlaceholderText = isRu ? "Поиск шейдеров..." : "Search shaders...",
            Height = 32
        };
        var browseShaderBtn = new Button
        {
            Content = isRu ? "Обзор (.slangp/.glsl/.zip)..." : "Browse (.slangp/.glsl/.zip)...",
            Height = 32,
            Padding = new Thickness(10, 4),
            FontSize = 11,
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        searchRow.Children.Add(shaderSearchBox); Grid.SetColumn(shaderSearchBox, 0);
        searchRow.Children.Add(browseShaderBtn); Grid.SetColumn(browseShaderBtn, 1);
        gStack.Children.Add(searchRow);

        // Category Filter Pills
        var catOrder = new[]
        {
            ("all", isRu ? "Все" : "All"),
            ("builtin", isRu ? "Встроенные" : "Built-in"),
            ("featured", isRu ? "Избранные" : "Featured"),
            ("handheld", isRu ? "Портативные (LCD)" : "Handheld (LCD)"),
            ("crt", isRu ? "ЭЛТ (CRT)" : "CRT"),
            ("pixel", isRu ? "Пиксель-арт" : "Pixel Art"),
            ("upscale_aa", isRu ? "Апскейл" : "Upscale"),
            ("analog_fx", isRu ? "Аналоговые" : "Analog"),
            ("custom", isRu ? "Пользовательские" : "Custom"),
        };
        var pillsWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        var pillButtons = new Dictionary<string, Button>(StringComparer.OrdinalIgnoreCase);
        var itemsPanel = new StackPanel { Spacing = 4 };

        void UpdateCategoryPillStyles()
        {
            foreach (var kv in pillButtons)
            {
                bool active = string.Equals(kv.Key, selectedCategory, StringComparison.OrdinalIgnoreCase);
                kv.Value.Background = active ? StormThemeBrushes.Accent : StormThemeBrushes.CardSurface;
                kv.Value.Foreground = active ? Brushes.Black : StormThemeBrushes.BodyText;
                kv.Value.FontWeight = active ? FontWeight.Bold : FontWeight.Medium;
            }
        }

        void RebuildShaderItems()
        {
            itemsPanel.Children.Clear();
            string q = searchQuery.Trim().ToLowerInvariant();
            var filtered = allItems.Where(item =>
            {
                bool catMatch = selectedCategory switch
                {
                    "all" => true,
                    "builtin" => item.IsBuiltin,
                    "featured" => item.Featured,
                    "custom" => item.IsCustom,
                    _ => string.Equals(item.Category, selectedCategory, StringComparison.OrdinalIgnoreCase),
                };
                bool qMatch = q.Length == 0 ||
                    item.Name.ToLowerInvariant().Contains(q) ||
                    item.FileOrPath.ToLowerInvariant().Contains(q) ||
                    item.Description.ToLowerInvariant().Contains(q);
                return catMatch && qMatch;
            }).ToList();

            if (filtered.Count == 0)
            {
                itemsPanel.Children.Add(new TextBlock
                {
                    Text = isRu ? "Шейдеры не найдены" : "No shaders found",
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.SecondaryText,
                    Margin = new Thickness(6, 10)
                });
                return;
            }

            foreach (var item in filtered)
            {
                bool isSel = string.Equals(item.Id, selectedItemId, StringComparison.Ordinal);
                var rowBtn = new Button
                {
                    HorizontalAlignment = HorizontalAlignment.Stretch,
                    HorizontalContentAlignment = HorizontalAlignment.Left,
                    Padding = new Thickness(10, 6),
                    Background = isSel ? StormThemeBrushes.Accent : StormThemeBrushes.CardSurface,
                    Foreground = isSel ? Brushes.Black : StormThemeBrushes.BodyText,
                    Cursor = new Cursor(StandardCursorType.Hand),
                    Content = new TextBlock
                    {
                        Text = item.Name,
                        FontSize = 11.5,
                        FontWeight = isSel ? FontWeight.Bold : FontWeight.Medium,
                        TextTrimming = TextTrimming.CharacterEllipsis
                    }
                };
                rowBtn.Click += (_, _) =>
                {
                    selectedItemId = item.Id;
                    pendingPreset = item.FileOrPath;
                    RenderPendingEffect();
                    RebuildShaderItems();
                };
                itemsPanel.Children.Add(rowBtn);
            }
        }

        foreach (var (catId, catLabel) in catOrder)
        {
            var pill = new Button
            {
                Content = catLabel,
                FontSize = 10.5,
                Padding = new Thickness(9, 4),
                Margin = new Thickness(0, 0, 5, 5),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            pill.Click += (_, _) =>
            {
                selectedCategory = catId;
                UpdateCategoryPillStyles();
                RebuildShaderItems();
            };
            pillButtons[catId] = pill;
            pillsWrap.Children.Add(pill);
        }
        gStack.Children.Add(pillsWrap);

        shaderSearchBox.TextChanged += (_, _) =>
        {
            searchQuery = shaderSearchBox.Text ?? string.Empty;
            RebuildShaderItems();
        };

        browseShaderBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = isRu ? "Выберите шейдер (.slangp, .glslp, .slang, .glsl, .zip)" : "Select shader (.slangp, .glslp, .slang, .glsl, .zip)",
                AllowMultiple = false,
                FileTypeFilter = new[]
                {
                    new FilePickerFileType("RetroArch Shaders") { Patterns = new[] { "*.slangp", "*.glslp", "*.slang", "*.glsl", "*.zip" } },
                    FilePickerFileTypes.All
                }
            });
            string? picked = files.Count > 0 ? files[0].TryGetLocalPath() : null;
            if (string.IsNullOrWhiteSpace(picked)) return;
            string? imported = RetroArchSkslShaderEngine.ImportCustomShader(picked);
            if (!string.IsNullOrWhiteSpace(imported))
            {
                allItems = BuildAllItems();
                selectedCategory = "custom";
                pendingPreset = imported;
                selectedItemId = ResolveSelectedItemId(allItems, imported, true);
                UpdateCategoryPillStyles();
                RenderPendingEffect();
                RebuildShaderItems();
            }
        };

        var listScroll = new ScrollViewer
        {
            MaxHeight = 175,
            Content = itemsPanel
        };
        gStack.Children.Add(new Border
        {
            Background = StormThemeBrushes.GlassPanel,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(4),
            Child = listScroll
        });

        gStack.Children.Add(shaderDescText);

        // Explicit Apply / Cancel row
        var actionRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            HorizontalAlignment = HorizontalAlignment.Right
        };
        var cancelBtn = new Button
        {
            Content = StormDsLoc.T("ActionCancel"),
            MinWidth = 105,
            Height = 32,
            HorizontalContentAlignment = HorizontalAlignment.Center,
            VerticalContentAlignment = VerticalAlignment.Center,
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        cancelBtn.Click += (_, _) =>
        {
            bool slangActive = cfg.ScreenFilter == ScreenFilter.SlangShader && !string.IsNullOrWhiteSpace(cfg.ActiveSlangPreset);
            pendingPreset = slangActive ? cfg.ActiveSlangPreset! : string.Empty;
            selectedItemId = ResolveSelectedItemId(allItems, pendingPreset, slangActive);
            RenderPendingEffect();
            RebuildShaderItems();
        };

        var applyBtn = new AuroraVolumetricButton
        {
            Height = 32,
            MinWidth = 130,
            Content = new TextBlock
            {
                Text = StormDsLoc.T("ActionApply"),
                FontSize = 11.5,
                FontWeight = FontWeight.Bold,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        applyBtn.Click += (_, _) =>
        {
            cfg.ActiveSlangPreset = pendingPreset;
            if (string.IsNullOrWhiteSpace(pendingPreset))
            {
                if (cfg.ScreenFilter == ScreenFilter.SlangShader)
                {
                    cfg.ScreenFilter = ScreenFilter.Nearest;
                }
            }
            else
            {
                cfg.ScreenFilter = ScreenFilter.SlangShader;
            }
            CommitSave(showBanner: true);
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        };
        actionRow.Children.Add(cancelBtn);
        actionRow.Children.Add(applyBtn);
        gStack.Children.Add(actionRow);

        UpdateCategoryPillStyles();
        RenderPendingEffect();
        RebuildShaderItems();

        galleryCard.Child = gStack;
        parent.Children.Add(galleryCard);
    }

    private static byte[] CreateSampleDsPreviewBgra(int w, int h)
    {
        byte[] buf = new byte[w * h * 4];
        void FillRect(int rx, int ry, int rw, int rh, byte r, byte g, byte b)
        {
            int x0 = Math.Max(0, rx);
            int y0 = Math.Max(0, ry);
            int x1 = Math.Min(w, rx + rw);
            int y1 = Math.Min(h, ry + rh);
            for (int y = y0; y < y1; y++)
            {
                for (int x = x0; x < x1; x++)
                {
                    int idx = (y * w + x) * 4;
                    buf[idx] = b;
                    buf[idx + 1] = g;
                    buf[idx + 2] = r;
                    buf[idx + 3] = 255;
                }
            }
        }

        FillRect(0, 0, w, 32, 28, 62, 148);
        FillRect(0, 32, w, 32, 46, 98, 188);
        FillRect(0, 64, w, 32, 74, 142, 224);
        FillRect(0, 96, w, 32, 120, 188, 244);
        FillRect(204, 18, 24, 24, 255, 228, 108);
        FillRect(28, 24, 48, 14, 255, 255, 255);
        for (int s = 0; s < 44; s++) FillRect(16 + s, 128 - s, 88 - s * 2, 1, 66, 92, 140);
        for (int s = 0; s < 54; s++) FillRect(96 + s, 128 - s, 108 - s * 2, 1, 86, 118, 168);
        FillRect(0, 128, w, 14, 52, 168, 72);
        FillRect(0, 128, w, 6, 86, 208, 92);
        FillRect(0, 142, w, h - 142, 132, 78, 44);
        FillRect(64, 94, 20, 8, 220, 48, 56);
        FillRect(66, 102, 16, 10, 252, 204, 158);
        FillRect(64, 112, 20, 12, 42, 108, 224);
        FillRect(84, 104, 12, 4, 224, 236, 248);
        FillRect(136, 98, 12, 16, 252, 208, 44);
        FillRect(8, 8, 108, 20, 18, 22, 34);
        FillRect(14, 13, 10, 10, 255, 68, 92);
        FillRect(28, 13, 10, 10, 255, 68, 92);
        FillRect(42, 13, 10, 10, 255, 68, 92);
        FillRect(60, 15, 48, 6, 72, 228, 152);
        return buf;
    }

    // --- Tab 2: Audio & DSP ---
    private void BuildAudioTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle("Звуковой тракт и DSP процессинг"));

        p.Children.Add(CreateSliderRow("Аппаратная задержка аудио:", 10, 100, cfg.AudioLatency, "мс", (v) =>
        {
            cfg.AudioLatency = (int)Math.Round(v);
        }));

        p.Children.Add(CreateComboBoxRow(
            "Интерполяция звука:",
            new[] { "Нет (Без интерполяции)", "Линейная", "Косинусная", "Кубическая", "Гауссова (DS Hardware)" },
            (int)cfg.AudioInterpolation,
            (idx) => cfg.AudioInterpolation = (AudioInterpolation)idx));

        p.Children.Add(CreateCheckBoxRow("DSP усиление низких частот (Bass Boost)", cfg.DspBassBoost, (v) => cfg.DspBassBoost = v));
        p.Children.Add(CreateCheckBoxRow("DSP мягкий лимитер (Soft Limiter)", cfg.DspSoftLimiter, (v) => cfg.DspSoftLimiter = v));
        p.Children.Add(CreateCheckBoxRow("DSP пространственное стерео (Spatial)", cfg.DspSpatialStereo, (v) => cfg.DspSpatialStereo = v));
        var panoStatus = new TextBlock
        {
            Text = cfg.AudioStereoPanorama <= 0 ? "Выключено" : $"{cfg.AudioStereoPanorama} / 12",
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 0, 2)
        };
        p.Children.Add(CreateSliderRow("Стерео-панорама (Dual-Stage DSP, 0-12):", 0, 12, cfg.AudioStereoPanorama, "", (v) =>
        {
            int lvl = Math.Clamp((int)Math.Round(v), 0, 12);
            cfg.AudioStereoPanorama = lvl;
            StormDsUiState.Instance.EngineService.AudioStereoPanorama = lvl;
            panoStatus.Text = lvl <= 0 ? "Выключено" : $"{lvl} / 12";
        }));
        p.Children.Add(panoStatus);
        p.Children.Add(CreateCheckBoxRow("DSP реверберация помещения", cfg.DspReverb, (v) => cfg.DspReverb = v));
        p.Children.Add(CreateCheckBoxRow("Тактильный звуковой отклик интерфейса STORM", cfg.UiTactileAudioEnabled, (v) =>
        {
            cfg.UiTactileAudioEnabled = v;
            AuroraTactileFeedbackService.Instance.Enabled = v;
        }));
        p.Children.Add(CreateSliderRow("Громкость тактильных звуков интерфейса:", 0.0, 1.0, cfg.UiTactileVolume, "%", (v) => cfg.UiTactileVolume = (float)v, displayScale: 100.0));

        p.Children.Add(CreateComboBoxRow(
            "Режим микрофона:",
            new[] { "Реальный микрофон ОС", "Имитация дуновения", "Белый шум", "Датчик движения" },
            (int)cfg.MicMode,
            (idx) => cfg.MicMode = (MicMode)idx));
    }

    // --- Tab 3: Desktop Keyboard, XInput Gamepad, Touch & Gyro ---
    private void BuildInputTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle(StormDsLoc.T("P1P2PortsTitle")));

        var xinput = new XInputGamepadService();
        var connectedPorts = xinput.GetConnectedPortIndices();
        bool p1Connected = xinput.IsControllerConnected(cfg.XInputP2Swapped ? 1u : 0u);
        bool p2Connected = xinput.IsControllerConnected(cfg.XInputP2Swapped ? 0u : 1u);

        var portsGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 10, Margin = new Thickness(0, 0, 0, 6) };
        Border MakePortCard(string title, Color accent, bool isConn, uint physPort)
        {
            var st = new StackPanel { Spacing = 3 };
            st.Children.Add(new TextBlock { Text = title, FontSize = 12, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(accent) });
            st.Children.Add(new TextBlock
            {
                Text = isConn ? $"XInput Port {physPort} ({StormDsLoc.T("on")})" : $"XInput Port {physPort} ({StormDsLoc.T("off")})",
                FontSize = 11,
                Foreground = StormThemeBrushes.BodyText
            });
            return new Border
            {
                Padding = new Thickness(12, 8),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.BadgeFill(isConn ? accent : Color.Parse("#64748B")),
                BorderBrush = new SolidColorBrush(isConn ? accent : Color.Parse("#64748B")),
                BorderThickness = new Thickness(1),
                Child = st
            };
        }
        var p1Card = MakePortCard(StormDsLoc.T("Player1Label"), Color.Parse("#38BDF8"), p1Connected, cfg.XInputP2Swapped ? 1u : 0u);
        var p2Card = MakePortCard(StormDsLoc.T("Player2Label"), Color.Parse("#10B981"), p2Connected, cfg.XInputP2Swapped ? 0u : 1u);
        portsGrid.Children.Add(p1Card);
        portsGrid.Children.Add(p2Card);
        Grid.SetColumn(p2Card, 1);
        p.Children.Add(portsGrid);

        var portBar = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, Margin = new Thickness(0, 0, 0, 8), VerticalAlignment = VerticalAlignment.Center };
        var swapPortsBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0) };
        swapPortsBtn.Content = new TextBlock { Text = StormDsLoc.T("SwapPortsBtn"), FontSize = 11, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        swapPortsBtn.Click += (_, _) =>
        {
            cfg.XInputP2Swapped = !cfg.XInputP2Swapped;
            CommitSave(showBanner: true);
            LoadTab(_activeTabIndex);
        };
        portBar.Children.Add(swapPortsBtn);
        string portsListText = connectedPorts.Count > 0
            ? $"{StormDsLoc.T("ConnectedControllersLabel")} {string.Join(", ", connectedPorts.Select(idx => $"XInput #{idx}"))}"
            : StormDsLoc.T("NoControllersDetected");
        portBar.Children.Add(new TextBlock { Text = portsListText, FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center });
        p.Children.Add(portBar);

        p.Children.Add(CreateSectionTitle(StormDsLoc.T("XInputHotkeysTitle")));
        cfg.XInputHotkeyBindings ??= StormDsAppConfig.GetDefaultXInputHotkeyBindings();
        var xhActions = new (string Id, string Label)[]
        {
            ("PauseResume", StormDsLoc.T("HotkeyPauseOpenMenu")),
            ("FastForward", StormDsLoc.T("ActionFastForward")),
            ("Rewind", StormDsLoc.T("ActionRewind")),
            ("QuickSave", StormDsLoc.T("ActionQuickSave")),
            ("QuickLoad", StormDsLoc.T("ActionQuickLoad")),
            ("SwapScreens", StormDsLoc.T("SwapScreensBtn")),
            ("TakeScreenshot", StormDsLoc.T("MenuScreenshot")),
            ("MuteVolume", "Mute / Unmute")
        };
        foreach (var (actionId, lbl) in xhActions)
        {
            string curToken = cfg.XInputHotkeyBindings.TryGetValue(actionId, out var tok) ? tok : "None";
            int tokIdx = Array.FindIndex(XInputGamepadService.AvailableHotkeyTokens, t => string.Equals(t, curToken, StringComparison.OrdinalIgnoreCase));
            if (tokIdx < 0) tokIdx = 0;
            p.Children.Add(CreateComboBoxRow(
                lbl,
                XInputGamepadService.AvailableHotkeyTokens,
                tokIdx,
                idx => cfg.XInputHotkeyBindings[actionId] = XInputGamepadService.AvailableHotkeyTokens[Math.Clamp(idx, 0, XInputGamepadService.AvailableHotkeyTokens.Length - 1)]));
        }

        p.Children.Add(CreateSectionTitle("Назначение кнопок Nintendo DS (нажмите и выберите клавишу)"));
        var dsGrid = new UniformGrid { Columns = 2 };
        var dsBindings = new (string Id, string Label)[]
        {
            ("Up", "Крестовина: Вверх"), ("Down", "Крестовина: Вниз"),
            ("Left", "Крестовина: Влево"), ("Right", "Крестовина: Вправо"),
            ("A", "Кнопка A (Восток)"), ("B", "Кнопка B (Юг)"),
            ("X", "Кнопка X (Север)"), ("Y", "Кнопка Y (Запад)"),
            ("L", "Шифт L"), ("R", "Шифт R"),
            ("Start", "Кнопка Start"), ("Select", "Кнопка Select")
        };
        foreach (var (id, lbl) in dsBindings)
        {
            dsGrid.Children.Add(CreateKeyBindRow(lbl, id, isHotkey: false, cfg.KeyMap));
        }
        p.Children.Add(dsGrid);

        p.Children.Add(CreateSectionTitle("Горячие клавиши эмулятора"));
        var hkGrid = new UniformGrid { Columns = 2 };
        var hotkeyBindings = new (string Id, string Label)[]
        {
            ("PauseResume", StormDsLoc.T("HotkeyPauseOpenMenu")),
            ("FastForward", StormDsLoc.T("ActionFastForward")),
            ("HoldFastForward", StormDsLoc.T("HotkeyHoldFastForward")),
            ("Rewind", StormDsLoc.T("ActionRewind")),
            ("ScreenViewLock", StormDsLoc.T("ScreenViewLockLabel")),
            ("QuickSave", StormDsLoc.T("ActionQuickSave")),
            ("QuickLoad", StormDsLoc.T("ActionQuickLoad")),
            ("SwapScreens", "Поменять экраны"),
            ("RotateScreens", "Повернуть экраны (90°)"),
            ("Fullscreen", StormDsLoc.T("ActionFullscreen")),
            ("TakeScreenshot", StormDsLoc.T("MenuScreenshot")),
            ("MuteVolume", "Mute / Unmute"),
            ("ToggleFps", "FPS HUD")
        };
        foreach (var (id, lbl) in hotkeyBindings)
        {
            hkGrid.Children.Add(CreateKeyBindRow(lbl, id, isHotkey: true, cfg.Hotkeys));
        }
        p.Children.Add(hkGrid);

        var resetKeysBtn = new AuroraVolumetricButton { Height = 32, Width = 240, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 4, 0, 8) };
        resetKeysBtn.Content = new TextBlock { Text = "Сбросить клавиши по умолчанию", FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
        resetKeysBtn.Click += (_, _) =>
        {
            cfg.KeyMap = StormDsAppConfig.GetDefaultKeyMap();
            cfg.Hotkeys = StormDsAppConfig.GetDefaultHotkeys();
            _listeningBindTarget = null;
            CommitSave(showBanner: true);
            LoadTab(_activeTabIndex);
        };
        p.Children.Add(resetKeysBtn);

        p.Children.Add(CreateSectionTitle("Сенсорный оверлей и гироскоп"));

        p.Children.Add(CreateCheckBoxRow("Показывать сенсорное управление (экранные кнопки)", cfg.ShowTouchOverlayOnDesktop, (v) =>
        {
            cfg.ShowTouchOverlayOnDesktop = v;
            if (v) cfg.DisableTouchControls = false;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));
        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("DisableTouchControlsLabel"), cfg.DisableTouchControls, (v) =>
        {
            cfg.DisableTouchControls = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));
        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("HideTouchOnGamepadLabel"), cfg.HideTouchOnGamepad, (v) =>
        {
            cfg.HideTouchOnGamepad = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));
        int ffModeIdx = string.Equals(cfg.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase) ? 1 : 0;
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("FastForwardModeLabel"),
            new[] { StormDsLoc.T("FastForwardToggleMode"), StormDsLoc.T("FastForwardHoldMode") },
            ffModeIdx,
            (idx) => cfg.FastForwardMode = idx == 1 ? "hold" : "toggle"));

        float[] ffSpeeds = [1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f];
        string[] ffSpeedLabels = ["1.5x", "2x", "3x", "4x", "6x", "8x"];
        int ffSpdIdx = Array.FindIndex(ffSpeeds, s => Math.Abs(s - cfg.FastForwardSpeedMultiplier) < 0.25f);
        if (ffSpdIdx < 0) ffSpdIdx = 2;
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("FastForwardSpeedLabel"),
            ffSpeedLabels,
            ffSpdIdx,
            idx => cfg.FastForwardSpeedMultiplier = ffSpeeds[Math.Clamp(idx, 0, ffSpeeds.Length - 1)]));

        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("RewindEnabledLabel"), cfg.RewindEnabled, v => cfg.RewindEnabled = v));
        float[] rwSpeeds = [0.5f, 1.0f, 2.0f, 3.0f, 4.0f];
        string[] rwSpeedLabels = ["0.5x", "1x", "2x", "3x", "4x"];
        int rwSpdIdx = Array.FindIndex(rwSpeeds, s => Math.Abs(s - cfg.RewindSpeed) < 0.2f);
        if (rwSpdIdx < 0) rwSpdIdx = 1;
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("RewindSpeedLabel"),
            rwSpeedLabels,
            rwSpdIdx,
            idx => cfg.RewindSpeed = rwSpeeds[Math.Clamp(idx, 0, rwSpeeds.Length - 1)]));

        p.Children.Add(CreateComboBoxRow(
            "Стиль экранных кнопок:",
            new[] { "Aurora 3D Glass", "Cyber Neon", "Минимальный контур", "Pokewalker Classic (NTR-032)", "Pokewalker HeartGold и SoulSilver" },
            (int)cfg.TouchOverlayPreset,
            (idx) => cfg.TouchOverlayPreset = (TouchOverlayPreset)idx));

        p.Children.Add(CreateSliderRow("Прозрачность экранных кнопок:", 0.1, 1.0, cfg.TouchOverlayOpacity, "%", (v) => cfg.TouchOverlayOpacity = (float)v, displayScale: 100.0));
        p.Children.Add(CreateSliderRow("Масштаб экранных кнопок:", 0.5, 2.0, cfg.TouchOverlayScale, "x", (v) => cfg.TouchOverlayScale = (float)v));
        p.Children.Add(CreateSliderRow("Интенсивность виброотклика (Haptic):", 0.0, 1.0, cfg.HapticIntensity, "%", (v) => cfg.HapticIntensity = (float)v, displayScale: 100.0));

        p.Children.Add(CreateSliderRow("Чувствительность гироскопа:", 0.1, 3.0, cfg.GyroSensitivity, "x", (v) => cfg.GyroSensitivity = (float)v));
        p.Children.Add(CreateCheckBoxRow("Инвертировать гироскоп по оси X", cfg.GyroInvertX, (v) => cfg.GyroInvertX = v));
        p.Children.Add(CreateCheckBoxRow("Инвертировать гироскоп по оси Y", cfg.GyroInvertY, (v) => cfg.GyroInvertY = v));
    }

    private void CancelListeningKeyBind()
    {
        if (_listeningButton != null)
        {
            _listeningButton.BorderBrush = StormThemeBrushes.StrongBorder;
            if (_listeningButton.Content is TextBlock tb)
            {
                tb.Text = _listeningOriginalText ?? "-";
                tb.Foreground = StormThemeBrushes.PrimaryText;
            }
        }
        _listeningBindTarget = null;
        _listeningButton = null;
        _listeningTargetDict = null;
        _listeningOriginalText = null;
    }

    private void OnSettingsTunnelKeyDown(object? sender, KeyEventArgs e)
    {
        if (_listeningBindTarget == null || _listeningButton == null || _listeningTargetDict == null)
        {
            return;
        }

        e.Handled = true;
        if (e.Key == Key.Escape)
        {
            CancelListeningKeyBind();
            return;
        }

        string keyName = e.Key.ToString();
        _listeningTargetDict[_listeningBindTarget] = keyName;
        var btn = _listeningButton;
        _listeningBindTarget = null;
        _listeningButton = null;
        _listeningTargetDict = null;
        _listeningOriginalText = null;

        btn.BorderBrush = StormThemeBrushes.StrongBorder;
        if (btn.Content is TextBlock tb)
        {
            tb.Text = keyName;
            tb.Foreground = StormThemeBrushes.PrimaryText;
        }

        AuroraTactileFeedbackService.Instance.PlayAchievementChime();
        CommitSave();
    }

    private Border CreateKeyBindRow(string label, string actionId, bool isHotkey, Dictionary<string, string> targetDict)
    {
        string curKey = targetDict.TryGetValue(actionId, out var val) ? val : "-";
        var row = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            Margin = new Thickness(6, 4)
        };
        row.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis,
            Margin = new Thickness(0, 0, 8, 0)
        });

        var keyBtn = new Button
        {
            MinWidth = 96,
            Height = 28,
            Padding = new Thickness(8, 2),
            CornerRadius = new CornerRadius(6),
            Background = StormThemeBrushes.CardSurface,
            BorderBrush = StormThemeBrushes.StrongBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock
            {
                Text = curKey,
                FontSize = 11,
                FontWeight = FontWeight.SemiBold,
                Foreground = StormThemeBrushes.PrimaryText,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };

        keyBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            if (_listeningButton != null && !ReferenceEquals(_listeningButton, keyBtn))
            {
                CancelListeningKeyBind();
            }
            _listeningBindTarget = actionId;
            _listeningIsHotkey = isHotkey;
            _listeningTargetDict = targetDict;
            _listeningOriginalText = targetDict.TryGetValue(actionId, out var currentVal) ? currentVal : "-";
            _listeningButton = keyBtn;
            keyBtn.BorderBrush = StormThemeBrushes.Accent;
            if (keyBtn.Content is TextBlock tb)
            {
                tb.Text = "Нажмите...";
                tb.Foreground = StormThemeBrushes.Accent;
            }
            keyBtn.Focus();
        };

        keyBtn.LostFocus += (_, _) =>
        {
            if (ReferenceEquals(_listeningButton, keyBtn))
            {
                CancelListeningKeyBind();
            }
        };

        row.Children.Add(keyBtn);
        Grid.SetColumn(keyBtn, 1);

        return new Border
        {
            Margin = new Thickness(2),
            CornerRadius = new CornerRadius(7),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = row
        };
    }

    // --- Tab 4: Screens & Scaling ---
    private void BuildScreenTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle("Масштабирование интерфейса и экранов DS"));

        double[] scaleValues = [0.0, 0.80, 0.90, 1.00, 1.10, 1.25, 1.50];
        int scaleIdx = 0;
        if (cfg.UiScaleFactor > 0.05)
        {
            double bestDiff = double.MaxValue;
            for (int i = 1; i < scaleValues.Length; i++)
            {
                double diff = Math.Abs(scaleValues[i] - cfg.UiScaleFactor);
                if (diff < bestDiff)
                {
                    bestDiff = diff;
                    scaleIdx = i;
                }
            }
        }

        p.Children.Add(CreateComboBoxRow(
            "Масштаб интерфейса Windows (Ctrl +/-/0):",
            new[] { "Автоматический (по экрану)", "80% (Компактный)", "90%", "100% (Стандарт)", "110%", "125% (Крупный)", "150% (Максимальный)" },
            scaleIdx,
            (idx) =>
            {
                cfg.UiScaleFactor = scaleValues[Math.Clamp(idx, 0, scaleValues.Length - 1)];
                StormDsUiState.Instance.NotifyUiScaleChanged();
            }));

        p.Children.Add(CreateComboBoxRow(
            "Схема расположения экранов DS:",
            new[] { "Вертикальная классическая", "Горизонтальная (Рядом)", "Гибридная (Большой верх)", "Только верхний экран", "Только нижний экран", "Отдельное окно для сенсора" },
            (int)cfg.ScreenLayoutMode,
            (idx) =>
            {
                cfg.ScreenLayoutMode = (ScreenLayoutMode)idx;
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));

        p.Children.Add(CreateComboBoxRow(
            "Режим масштабирования экранов DS:",
            new[] { "Вписать с пропорциями (4:3)", "Целочисленное (Pixel-Perfect)", "Растянуть на весь экран" },
            (int)cfg.ScreenScaleMode,
            (idx) =>
            {
                cfg.ScreenScaleMode = (ScreenScaleMode)idx;
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));

        p.Children.Add(CreateSliderRow("Размер главного экрана в гибридном режиме:", 0.55, 0.80, cfg.HybridPrimaryRatio, "доля", (v) =>
        {
            cfg.HybridPrimaryRatio = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateSliderRow("Разрыв между экранами (Gap):", 0, 64, cfg.ScreenGap, "пикселей", (v) =>
        {
            cfg.ScreenGap = (int)Math.Round(v);
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateCheckBoxRow("Показывать сенсорные кнопки на ПК", cfg.ShowTouchOverlayOnDesktop, (v) =>
        {
            cfg.ShowTouchOverlayOnDesktop = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("ScreenViewLockLabel"), cfg.ScreenViewLocked, (v) =>
        {
            cfg.ScreenViewLocked = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("ConsoleSkinEnableLabel"), cfg.ConsoleSkinEnabled, (v) =>
        {
            cfg.ConsoleSkinEnabled = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("ConsoleBezelEnableLabel"), cfg.BezelEnabled, (v) =>
        {
            cfg.BezelEnabled = v;
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));

        var bezelCatalog = BezelCatalogLoader.LoadCatalog();
        string[] bezelIds = bezelCatalog.Count > 0
            ? bezelCatalog.Select(b => b.Id).ToArray()
            : ["hardware_art", "classic_cartridge", "super_border", "cyber_arcade", "museum_dark", "retro_magazine"];
        string[] bezelTitles = bezelCatalog.Count > 0
            ? bezelCatalog.Select(b => b.Title).ToArray()
            : ["Hardware Art Studio", "Classic Cartridge Edition", "Super Border Display", "Cyber Arcade Neon", "Museum Dark Frame", "Retro Magazine Edition"];
        string normalizedStyle = StormDsAppConfig.NormalizeBezelStyle(cfg.BezelStyle);
        int bezelIdx = Array.FindIndex(bezelIds, id => string.Equals(id, normalizedStyle, StringComparison.OrdinalIgnoreCase));
        if (bezelIdx < 0) bezelIdx = 0;
        p.Children.Add(CreateComboBoxRow(
            StormDsLoc.T("ConsoleBezelStyleLabel"),
            bezelTitles,
            bezelIdx,
            (idx) =>
            {
                cfg.BezelStyle = bezelIds[Math.Clamp(idx, 0, bezelIds.Length - 1)];
                StormDsUiState.Instance.NotifyDisplayConfigChanged();
            }));

        p.Children.Add(CreateSliderRow("Bezel Opacity:", 20, 100, cfg.BezelOpacity, "%", (v) =>
        {
            cfg.BezelOpacity = Math.Clamp((int)Math.Round(v), 20, 100);
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));
    }

    // --- Tab 5: STORM CORE & BIOS & Slot-2 ---
    private void BuildSystemTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle(StormDs.Core.Localization.StormDsLoc.T("StormCoreSectionTitle")));

        p.Children.Add(CreateComboBoxRow(
            "Режим консоли:",
            new[] { "Авто (по ROM)", "Nintendo DS", "Nintendo DSi" },
            (int)cfg.ConsoleMode,
            (idx) => cfg.ConsoleMode = (ConsoleMode)idx));

        p.Children.Add(CreateCheckBoxRow("Прямой запуск игр (Direct Boot без стартового меню)", cfg.DirectBoot, (v) => cfg.DirectBoot = v));
        p.Children.Add(CreateCheckBoxRow(StormDs.Core.Localization.StormDsLoc.T("StormCompilerEnableLabel"), cfg.JitEnable, (v) => cfg.JitEnable = v));

        int blockIdx = cfg.StormCompilerBlockSize switch { <= 32 => 0, >= 128 => 2, _ => 1 };
        p.Children.Add(CreateComboBoxRow(
            StormDs.Core.Localization.StormDsLoc.T("StormCompilerBlockSizeLabel"),
            new[]
            {
                StormDs.Core.Localization.StormDsLoc.T("StormCompilerBlock32"),
                StormDs.Core.Localization.StormDsLoc.T("StormCompilerBlock64"),
                StormDs.Core.Localization.StormDsLoc.T("StormCompilerBlock128"),
            },
            blockIdx,
            (idx) =>
            {
                cfg.StormCompilerBlockSize = idx switch { 0 => 32, 2 => 128, _ => 64 };
                if (StormDsUiState.Instance.IsEmulationActive && StormDsUiState.Instance.EngineService.NativeHandle != nint.Zero)
                {
                    StormDsUiState.Instance.EngineService.UpdateRuntimeConfig(cfg);
                }
            }));
        p.Children.Add(new TextBlock
        {
            Text = StormDsLoc.T("StormCompilerBlockSizeDesc"),
            FontSize = 10.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, -2, 0, 6)
        });
        p.Children.Add(CreateCheckBoxRow("Разрешить читы ActionReplay глобально", cfg.CheatsEnabled, (v) => { cfg.CheatsEnabled = v; StormDsUiState.Instance.ApplyLiveCheats(); }));
        p.Children.Add(CreateCheckBoxRow("Использовать внешние дампы BIOS и Firmware", cfg.UseExternalBios, (v) => cfg.UseExternalBios = v));
        p.Children.Add(CreatePathSettingRow("Путь BIOS ARM9 (bios9.bin):", cfg.Bios9Path, new[] { "*.bin" }, t => { cfg.Bios9Path = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("Путь BIOS ARM7 (bios7.bin):", cfg.Bios7Path, new[] { "*.bin" }, t => { cfg.Bios7Path = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("Путь Firmware (firmware.bin):", cfg.FirmwarePath, new[] { "*.bin" }, t => { cfg.FirmwarePath = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("DSi BIOS ARM9 (dsi_bios9.bin):", cfg.DsiBios9Path, new[] { "*.bin" }, t => { cfg.DsiBios9Path = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("DSi BIOS ARM7 (dsi_bios7.bin):", cfg.DsiBios7Path, new[] { "*.bin" }, t => { cfg.DsiBios7Path = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("DSi Firmware (dsi_firmware.bin):", cfg.DsiFirmwarePath, new[] { "*.bin" }, t => { cfg.DsiFirmwarePath = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("Образ DSiWare NAND (.bin / .nand):", cfg.DsiNandPath, new[] { "*.bin", "*.img", "*.nand" }, t => { cfg.DsiNandPath = t; CommitSave(); }));

        int ocIdx = cfg.Arm9Overclock switch { 1 => 0, 2 => 1, 3 => 2, 4 => 3, _ => 0 };
        p.Children.Add(CreateComboBoxRow(
            "Частота ЦП ARM9:",
            new[] { "67 МГц (по умолчанию / 1x)", "133 МГц (режим DSi / 2x)", "200 МГц (разгон 3x)", "266 МГц (турбо-режим 4x)" },
            ocIdx,
            (idx) => cfg.Arm9Overclock = idx + 1));
        p.Children.Add(new TextBlock
        {
            Text = StormDsLoc.T("Arm9OverclockDesc"),
            FontSize = 10.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, -2, 0, 6)
        });

        p.Children.Add(CreateComboBoxRow(
            "Аксессуар Slot-2:",
            new[] { "Отсутствует", "Картридж Game Boy Advance", "Расширение памяти RAM", "Rumble Pak (Вибрация)", "Солнечный датчик Boktai", "Guitar Hero Grip", "Motion Pak (Акселерометр)", "Шагомер (Pedometer)" },
            (int)cfg.Slot2AddonType,
            (idx) => cfg.Slot2AddonType = (Slot2AddonType)idx));

        p.Children.Add(CreatePathSettingRow("Образ картриджа GBA Slot-2 (.gba):", cfg.GbaRomPath, new[] { "*.gba" }, t => { cfg.GbaRomPath = t; CommitSave(); }));
        p.Children.Add(CreatePathSettingRow("Сохранение GBA Slot-2 (.sav):", cfg.GbaSavePath, new[] { "*.sav" }, t => { cfg.GbaSavePath = t; CommitSave(); }));
        p.Children.Add(CreateSliderRow("Уровень солнечного света Boktai (Lux):", 0, 10, cfg.SolarLuxLevel, "/10", (v) => cfg.SolarLuxLevel = (int)Math.Round(v)));

        p.Children.Add(CreateSectionTitle("Nintendo Pokewalker (WEARABLES · NTR-032)"));
        p.Children.Add(CreateCheckBoxRow(StormDs.Core.Localization.StormDsLoc.T("PokewalkerEnabledLabel"), cfg.PokewalkerEnabled, (v) => { cfg.PokewalkerEnabled = v; StormDsUiState.Instance.PokewalkerService.SetEnabled(v); }));
        p.Children.Add(CreateComboBoxRow(
            StormDs.Core.Localization.StormDsLoc.T("PokewalkerSkinLabel"),
            new[] { "NTR-032 Classic", "HeartGold Edition", "SoulSilver Edition" },
            (int)cfg.PokewalkerSkin,
            (idx) => cfg.PokewalkerSkin = (PokewalkerSkinVariant)idx));
        p.Children.Add(CreateCheckBoxRow("Автоматически включать ИК-порт Pokewalker при запуске", cfg.PokewalkerAutoIrLink, (v) => cfg.PokewalkerAutoIrLink = v));

        var resetPwBtn = new AuroraVolumetricButton { Height = 30, Width = 220, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 4, 0, 0) };
        resetPwBtn.Content = new TextBlock { Text = StormDs.Core.Localization.StormDsLoc.T("PokewalkerReset"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
        resetPwBtn.Click += (_, _) =>
        {
            StormDsUiState.Instance.PokewalkerService.Reset();
            StormDsUiState.Instance.NotifyStatus(StormDs.Core.Localization.StormDsLoc.T("PokewalkerReset"));
        };
        p.Children.Add(resetPwBtn);
    }

    // --- Tab 5: Multiplayer (WFC & LAN Mesh) ---
    private void BuildMultiplayerTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle(StormDsLoc.T("NetworkWfc")));

        p.Children.Add(CreateComboBoxRow(
            "Сервер WFC DNS:",
            new[] { "Wiimmfi (Рекомендуется)", "AltWFC Private", "Kaeru WFC", "Пользовательский IP" },
            (int)cfg.WfcDnsPreset,
            (idx) => cfg.WfcDnsPreset = (WfcDnsPreset)idx));

        p.Children.Add(CreateTextSettingRow("Пользовательский WFC DNS адрес:", cfg.WfcCustomDns, (txt) => cfg.WfcCustomDns = txt));
        p.Children.Add(CreateCheckBoxRow("Локальное обнаружение LAN Mesh без роутера", cfg.LanDiscoveryEnabled, (v) => cfg.LanDiscoveryEnabled = v));
    }

    // --- Tab 6: RetroAchievements & AI Translation ---
    private void BuildRetroAchievementsTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle("RetroAchievements"));
        p.Children.Add(CreateTextSettingRow("Имя пользователя RetroAchievements:", cfg.RetroAchievementsUsername, (t) => cfg.RetroAchievementsUsername = t));
        p.Children.Add(CreateTextSettingRow("Web API Token:", cfg.RetroAchievementsToken, (t) => cfg.RetroAchievementsToken = t));
        p.Children.Add(CreateCheckBoxRow("Хардкорный режим (без сохранений и читов)", cfg.RetroAchievementsHardcoreMode, (v) =>
        {
            StormDsUiState.Instance.SetHardcoreModeEnabled(v);
        }));
        p.Children.Add(CreateCheckBoxRow("Rich Presence статус активности в профиле", cfg.RetroAchievementsRichPresence, (v) => cfg.RetroAchievementsRichPresence = v));
        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("RetroAchievementsBadgesLabel"), cfg.RetroAchievementsBadgesEnabled, (v) => cfg.RetroAchievementsBadgesEnabled = v));

        p.Children.Add(CreateSectionTitle(StormDsLoc.T("AiTranslator")));

        p.Children.Add(CreateComboBoxRow(
            "Провайдер ИИ-перевода:",
            new[] { "Встроенный ONNX NPU", "Ollama (Локальная модель)", "OpenAI API", "DeepL API" },
            (int)cfg.AiTranslatorProvider,
            (idx) => cfg.AiTranslatorProvider = (AiTranslatorProvider)idx));

        p.Children.Add(CreateTextSettingRow("API Endpoint URL:", cfg.AiTranslatorEndpoint, (t) => cfg.AiTranslatorEndpoint = t));
        p.Children.Add(CreateTextSettingRow("API Ключ:", cfg.AiTranslatorApiKey, (t) => cfg.AiTranslatorApiKey = t));
        p.Children.Add(CreateTextSettingRow("Имя модели нейросети:", cfg.AiTranslatorModel, (t) => cfg.AiTranslatorModel = t));
        p.Children.Add(CreateTextSettingRow("Целевой язык перевода (ru, en, de...):", cfg.AiTranslatorTargetLanguage, (t) => cfg.AiTranslatorTargetLanguage = string.IsNullOrWhiteSpace(t) ? "ru" : t.Trim()));
        p.Children.Add(CreateCheckBoxRow("Автоматическое озвучивание диалогов через Neural TTS", cfg.AiTranslatorAutoSpeakTts, (v) => cfg.AiTranslatorAutoSpeakTts = v));
    }

    // --- Tab 8: Themes, Fonts, Languages & Updater ---
    private void BuildThemesTab(StackPanel p)
    {
        p.Children.Add(CreateSectionTitle("10 Динамических тем оформления"));

        var themes = new[]
        {
            ("MIDNIGHT", "STORM MIDNIGHT"),
            ("NIGHT", "STORM NIGHT"),
            ("DARK", "STORM DARK"),
            ("DAY", "STORM DAY"),
            ("FANTASY", "STORM FANTASY"),
            ("CYBERPUNK", "STORM CYBERPUNK"),
            ("WARHAMMER 40K", "STORM WARHAMMER 40K"),
            ("ELEMENTAL", "STORM ELEMENTAL"),
            ("STORM", "STORM AURORA"),
            ("CLASSIC OLED", "STORM CLASSIC OLED")
        };

        var themesGrid = new UniformGrid { Columns = 3 };
        foreach (var t in themes)
        {
            bool isSel = string.Equals(AuroraThemeManager.Instance.CurrentTheme.Id, t.Item1, StringComparison.OrdinalIgnoreCase);
            var btn = new Button
            {
                Margin = new Thickness(4),
                Padding = new Thickness(8, 6),
                Background = isSel ? StormThemeBrushes.HoverSurface : StormThemeBrushes.CardSurface,
                BorderBrush = isSel ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(8),
                Cursor = new Cursor(StandardCursorType.Hand),
                HorizontalContentAlignment = HorizontalAlignment.Center
            };
            var s = new StackPanel { Spacing = 2, HorizontalAlignment = HorizontalAlignment.Center };
            s.Children.Add(new TextBlock { Text = t.Item1, FontSize = 11, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, HorizontalAlignment = HorizontalAlignment.Center });
            s.Children.Add(new TextBlock { Text = t.Item2, FontSize = 9, Foreground = StormThemeBrushes.SecondaryText, HorizontalAlignment = HorizontalAlignment.Center });
            btn.Content = s;
            btn.Click += (sender, e) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                AuroraThemeManager.Instance.ApplyTheme(t.Item1);
                StormDsUiState.Instance.AppConfig.Theme = "STORM " + t.Item1;
                CommitSave();
            };
            themesGrid.Children.Add(btn);
        }
        p.Children.Add(themesGrid);

        p.Children.Add(CreateSectionTitle("Акцентные цвета интерфейса (14 вариантов)"));
        var accentsWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        foreach (var kind in Enum.GetValues<AuroraAccentKind>())
        {
            var (swatchColor, _) = AuroraThemeManager.ResolveAccentColors(AuroraThemeManager.Instance.CurrentTheme, kind);
            bool activeAccent = AuroraThemeManager.Instance.CurrentAccentOverride == kind;
            var swatchBtn = new Button
            {
                Margin = new Thickness(0, 0, 6, 6),
                Padding = new Thickness(8, 5),
                CornerRadius = new CornerRadius(8),
                Background = activeAccent ? StormThemeBrushes.HoverSurface : StormThemeBrushes.CardSurface,
                BorderBrush = activeAccent ? new SolidColorBrush(swatchColor) : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
            row.Children.Add(new Border
            {
                Width = 12,
                Height = 12,
                CornerRadius = new CornerRadius(6),
                Background = new SolidColorBrush(swatchColor),
                VerticalAlignment = VerticalAlignment.Center
            });
            row.Children.Add(new TextBlock
            {
                Text = kind == AuroraAccentKind.DefaultThemeAccent ? "По теме" : kind.ToString(),
                FontSize = 10.5,
                Foreground = StormThemeBrushes.PrimaryText,
                VerticalAlignment = VerticalAlignment.Center
            });
            swatchBtn.Content = row;
            swatchBtn.Click += (_, _) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.Instance.CurrentTheme.Id, kind);
                StormDsUiState.Instance.AppConfig.AccentName = kind.ToString();
                CommitSave();
                LoadTab(_activeTabIndex);
            };
            accentsWrap.Children.Add(swatchBtn);
        }
        p.Children.Add(accentsWrap);

        p.Children.Add(CreateSectionTitle("Типографика и системные шрифты (10 пресетов)"));
        var fontsGrid = new UniformGrid { Columns = 2 };
        foreach (var preset in Enum.GetValues<AuroraTypographyPreset>())
        {
            bool activeFont = AuroraThemeManager.Instance.CurrentTypography == preset;
            var fBtn = new Button
            {
                Margin = new Thickness(3),
                Padding = new Thickness(8, 5),
                CornerRadius = new CornerRadius(6),
                Background = activeFont ? StormThemeBrushes.HoverSurface : StormThemeBrushes.CardSurface,
                BorderBrush = activeFont ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand),
                HorizontalContentAlignment = HorizontalAlignment.Center
            };
            fBtn.Content = new TextBlock
            {
                Text = preset.ToString(),
                FontSize = 11,
                FontFamily = AuroraThemeManager.ResolveFontFamily(preset),
                Foreground = StormThemeBrushes.PrimaryText
            };
            fBtn.Click += (_, _) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.Instance.CurrentTheme.Id, null, preset);
                StormDsUiState.Instance.AppConfig.TypographyName = preset.ToString();
                CommitSave();
                LoadTab(_activeTabIndex);
            };
            fontsGrid.Children.Add(fBtn);
        }
        p.Children.Add(fontsGrid);

        p.Children.Add(CreateSectionTitle($"{StormDsLoc.SupportedLanguages.Count} Системных языков интерфейса"));
        var langGrid = new UniformGrid { Columns = 4 };
        foreach (var l in StormDsLoc.SupportedLanguages)
        {
            bool activeLang = string.Equals(StormDsLoc.CurrentLanguage, l.Code, StringComparison.OrdinalIgnoreCase);
            var btn = new Button
            {
                Margin = new Thickness(3),
                Padding = new Thickness(6, 4),
                Background = activeLang ? StormThemeBrushes.HoverSurface : StormThemeBrushes.CardSurface,
                BorderBrush = activeLang ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(6),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            btn.Content = new TextBlock { Text = l.NativeName, FontSize = 11, HorizontalAlignment = HorizontalAlignment.Center, Foreground = StormThemeBrushes.PrimaryText };
            btn.Click += (sender, e) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                StormDsLoc.CurrentLanguage = l.Code;
                StormDsUiState.Instance.AppConfig.Language = l.Code;
                CommitSave();
                LoadTab(_activeTabIndex);
            };
            langGrid.Children.Add(btn);
        }
        p.Children.Add(langGrid);

        p.Children.Add(CreateSectionTitle("Двухзеркальный апдейтер (Dual-Mirror)"));
        var updateCard = new Border
        {
            Padding = new Thickness(12),
            CornerRadius = new CornerRadius(8),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1)
        };
        var uStack = new StackPanel { Spacing = 8 };
        var updateStatusText = new TextBlock
        {
            Text = $"Текущая версия: {StormDsLoc.AppVersion}. Зеркала: GitHub Releases API + STORM GAMES WORLD",
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            TextWrapping = TextWrapping.Wrap
        };
        uStack.Children.Add(updateStatusText);

        uStack.Children.Add(CreateCheckBoxRow(
            "Автоматически проверять обновления при запуске",
            StormDsUiState.Instance.AppConfig.AutoCheckUpdates,
            v => StormDsUiState.Instance.AppConfig.AutoCheckUpdates = v));

        uStack.Children.Add(CreateComboBoxRow(
            "Источник загрузки обновлений:",
            new[] { "Спрашивать каждый раз", "GitHub", "STORM GAMES WORLD" },
            Math.Clamp(StormDsUiState.Instance.AppConfig.UpdateDownloadSource, 0, 2),
            idx => StormDsUiState.Instance.AppConfig.UpdateDownloadSource = Math.Clamp(idx, 0, 2)));

        uStack.Children.Add(CreateCheckBoxRow(
            "Сворачивать в системный трей вместо выхода при нажатии закрытия окна",
            StormDsUiState.Instance.AppConfig.MinimizeToTrayOnClose,
            v => StormDsUiState.Instance.AppConfig.MinimizeToTrayOnClose = v));

        var checkBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Width = 220,
            HorizontalAlignment = HorizontalAlignment.Left
        };
        var cbStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        cbStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.UpdateRocket, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        cbStack.Children.Add(new TextBlock { Text = "Проверить обновления", FontSize = 11, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center });
        checkBtn.Content = cbStack;
        checkBtn.Click += (s, e) =>
        {
            updateStatusText.Text = $"Открыто окно проверки обновлений ({StormDsLoc.AppVersion})";
            StormDsUiState.Instance.RequestUpdateCheck(true);
        };
        uStack.Children.Add(checkBtn);
        updateCard.Child = uStack;
        p.Children.Add(updateCard);
    }

    // --- Tab 9: Folders, Removable Drives & SGW Direct Play ---
    private void BuildFoldersAndGamesTab(StackPanel p)
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        p.Children.Add(CreateSectionTitle(StormDsLoc.T("FoldersDrivesTitle")));

        p.Children.Add(CreateCheckBoxRow(StormDsLoc.T("SgwDirectPlayLabel"), cfg.SgwDirectPlayEnabled, v =>
        {
            cfg.SgwDirectPlayEnabled = v;
            CommitSave();
            if (v) _ = StormDsUiState.Instance.RefreshSgwCatalogAsync();
            StormDsUiState.Instance.NotifyDisplayConfigChanged();
        }));
        p.Children.Add(new TextBlock
        {
            Text = StormDsLoc.T("SgwDirectPlayDesc"),
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, -2, 0, 8)
        });

        var addFolderBtn = new AuroraVolumetricButton { Height = 32, Width = 220, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 0, 0, 6) };
        addFolderBtn.Content = new TextBlock { Text = StormDsLoc.T("AddRomFolderBtn"), FontSize = 11.5, FontWeight = FontWeight.Bold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        addFolderBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var folders = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions
            {
                Title = StormDsLoc.T("AddRomFolderBtn"),
                AllowMultiple = false
            });
            string? folderPath = folders.Count > 0 ? folders[0].TryGetLocalPath() : null;
            if (!string.IsNullOrWhiteSpace(folderPath) && Directory.Exists(folderPath))
            {
                if (!cfg.RomDirectories.Contains(folderPath, StringComparer.OrdinalIgnoreCase))
                {
                    cfg.RomDirectories.Add(folderPath);
                    CommitSave(showBanner: true);
                    _ = StormDsUiState.Instance.LibraryService.ScanDirectoriesAsync(cfg.RomDirectories);
                    LoadTab(_activeTabIndex);
                }
            }
        };
        p.Children.Add(addFolderBtn);

        foreach (string dir in cfg.RomDirectories.ToList())
        {
            var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(0, 2) };
            row.Children.Add(new TextBlock { Text = dir, FontSize = 11.5, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis });
            var rmBtn = new Button
            {
                Content = StormDsLoc.T("RemoveFolderBtn"),
                Height = 26,
                Padding = new Thickness(10, 2),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            string target = dir;
            rmBtn.Click += (_, _) =>
            {
                cfg.RomDirectories.RemoveAll(d => string.Equals(d, target, StringComparison.OrdinalIgnoreCase));
                CommitSave();
                _ = StormDsUiState.Instance.LibraryService.ScanDirectoriesAsync(cfg.RomDirectories);
                LoadTab(_activeTabIndex);
            };
            row.Children.Add(rmBtn);
            Grid.SetColumn(rmBtn, 1);
            p.Children.Add(new Border
            {
                Padding = new Thickness(10, 6),
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = row
            });
        }

        p.Children.Add(CreateSectionTitle(StormDsLoc.T("RemovableDrivesHeader")));
        var drivesWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        try
        {
            foreach (var drv in DriveInfo.GetDrives().Where(d => d.IsReady && (d.DriveType == DriveType.Removable || d.DriveType == DriveType.Fixed)))
            {
                string root = drv.RootDirectory.FullName;
                string tag = drv.DriveType == DriveType.Removable ? "USB / SD" : "DRIVE";
                string label = string.IsNullOrWhiteSpace(drv.VolumeLabel) ? root.TrimEnd('\\') : $"{root.TrimEnd('\\')} ({drv.VolumeLabel})";
                var drvBtn = new Button
                {
                    Margin = new Thickness(0, 0, 8, 8),
                    Padding = new Thickness(12, 8),
                    CornerRadius = new CornerRadius(8),
                    Background = StormThemeBrushes.CardSurface,
                    BorderBrush = StormThemeBrushes.SubtleBorder,
                    BorderThickness = new Thickness(1),
                    Cursor = new Cursor(StandardCursorType.Hand),
                    Content = new TextBlock { Text = $"{label} [{tag}]", FontSize = 11, Foreground = StormThemeBrushes.PrimaryText }
                };
                drvBtn.Click += async (_, _) =>
                {
                    var top = TopLevel.GetTopLevel(this);
                    if (top?.StorageProvider == null) return;
                    IStorageFolder? startFolder = null;
                    try { startFolder = await top.StorageProvider.TryGetFolderFromPathAsync(root); } catch { }
                    var picked = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions
                    {
                        Title = label,
                        AllowMultiple = false,
                        SuggestedStartLocation = startFolder
                    });
                    string? fp = picked.Count > 0 ? picked[0].TryGetLocalPath() : null;
                    if (!string.IsNullOrWhiteSpace(fp) && Directory.Exists(fp))
                    {
                        if (!cfg.RomDirectories.Contains(fp, StringComparer.OrdinalIgnoreCase))
                        {
                            cfg.RomDirectories.Add(fp);
                            CommitSave(showBanner: true);
                        }
                        await StormDsUiState.Instance.LibraryService.ScanDirectoriesAsync(new[] { fp });
                        LoadTab(_activeTabIndex);
                    }
                };
                drivesWrap.Children.Add(drvBtn);
            }
        }
        catch
        {
        }
        p.Children.Add(drivesWrap);
    }

    // Helper Builder Methods
    private static TextBlock CreateSectionTitle(string title)
    {
        return new TextBlock
        {
            Text = title.ToUpperInvariant(),
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent,
            Margin = new Thickness(0, 6, 0, 2)
        };
    }

    private Control CreateCheckBoxRow(string label, bool initial, Action<bool> onChange)
    {
        var cb = new AuroraNeonCheckBox
        {
            Label = label,
            IsChecked = initial,
            Margin = new Thickness(0, 2)
        };
        cb.IsCheckedChanged += (s, chk) =>
        {
            onChange(chk);
            CommitSave();
        };
        return cb;
    }

    private Grid CreateSliderRow(string label, double min, double max, double initial, string unit, Action<double> onChange, double displayScale = 1.0)
    {
        var g = new Grid
        {
            Margin = new Thickness(0, 4),
            RowDefinitions = new RowDefinitions("Auto,Auto")
        };

        string FormatVal(double v) => unit == "%"
            ? $"{label} {Math.Round(v * displayScale):0}%"
            : $"{label} {(v * displayScale):0.##} {unit}".TrimEnd();

        var labelText = new TextBlock { Text = FormatVal(initial), FontSize = 11, Foreground = StormThemeBrushes.BodyText, Margin = new Thickness(0, 0, 0, 2) };
        g.Children.Add(labelText);
        Grid.SetRow(labelText, 0);

        var slider = new AuroraVolumetricSlider
        {
            Minimum = min,
            Maximum = max,
            Value = Math.Clamp(initial, min, max),
            Height = 24
        };
        slider.ValueChanged += (s, val) =>
        {
            labelText.Text = FormatVal(val);
            onChange(val);
        };
        slider.DragCompleted += val =>
        {
            labelText.Text = FormatVal(val);
            onChange(val);
            CommitSave();
        };
        g.Children.Add(slider);
        Grid.SetRow(slider, 1);

        return g;
    }

    private Grid CreateComboBoxRow(string label, string[] options, int selectedIndex, Action<int> onSelect)
    {
        var g = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            Margin = new Thickness(0, 4)
        };

        g.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, 0, 12, 0)
        });

        int safeIdx = options.Length > 0 ? Math.Clamp(selectedIndex, 0, options.Length - 1) : -1;
        var combo = new ComboBox
        {
            HorizontalAlignment = HorizontalAlignment.Right,
            MinWidth = 200,
            MaxWidth = 260,
            Width = 240,
            ItemsSource = options,
            SelectedIndex = safeIdx
        };
        combo.SelectionChanged += (s, e) =>
        {
            if (combo.SelectedIndex >= 0)
            {
                onSelect(combo.SelectedIndex);
                CommitSave();
            }
        };
        g.Children.Add(combo);
        Grid.SetColumn(combo, 1);

        return g;
    }

    private Grid CreateTextSettingRow(string label, string initial, Action<string> onChange)
    {
        var g = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            Margin = new Thickness(0, 4)
        };

        g.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, 0, 12, 0)
        });

        var tb = new TextBox
        {
            Text = initial,
            HorizontalAlignment = HorizontalAlignment.Right,
            MinWidth = 200,
            MaxWidth = 260,
            Width = 240,
            Height = 30
        };
        tb.LostFocus += (s, e) =>
        {
            onChange(tb.Text ?? string.Empty);
            CommitSave();
        };
        tb.KeyDown += (s, e) =>
        {
            if (e.Key == Key.Enter)
            {
                onChange(tb.Text ?? string.Empty);
                CommitSave(showBanner: true);
            }
        };
        g.Children.Add(tb);
        Grid.SetColumn(tb, 1);

        return g;
    }

    private Grid CreatePathSettingRow(string label, string initial, string[] patterns, Action<string> onChange)
    {
        var g = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,210,Auto"),
            Margin = new Thickness(0, 4)
        };

        g.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, 0, 12, 0)
        });

        var tb = new TextBox
        {
            Text = initial,
            Height = 30
        };
        tb.LostFocus += (_, _) => onChange(tb.Text ?? string.Empty);
        g.Children.Add(tb);
        Grid.SetColumn(tb, 1);

        var browseBtn = new Button
        {
            Content = "...",
            Width = 34,
            Height = 30,
            Margin = new Thickness(6, 0, 0, 0),
            Cursor = new Cursor(StandardCursorType.Hand),
            HorizontalContentAlignment = HorizontalAlignment.Center,
            VerticalContentAlignment = VerticalAlignment.Center
        };
        browseBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = label,
                AllowMultiple = false,
                FileTypeFilter = new[]
                {
                    new FilePickerFileType(label) { Patterns = patterns },
                    FilePickerFileTypes.All
                }
            });
            string? path = files.Count > 0 ? files[0].TryGetLocalPath() : null;
            if (!string.IsNullOrWhiteSpace(path))
            {
                tb.Text = path;
                onChange(path);
            }
        };
        g.Children.Add(browseBtn);
        Grid.SetColumn(browseBtn, 2);

        return g;
    }
}
