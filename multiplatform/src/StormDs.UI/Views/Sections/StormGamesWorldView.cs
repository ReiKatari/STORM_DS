// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormDs.Core.Library;
using StormDs.Core.Localization;
using StormDs.Core.Paths;
using StormDs.Core.Subsystems;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Sections;

/// <summary>
/// STORM GAMES WORLD Catalog View (Rule 11 & Rule 18).
/// Uses bespoke Nano Banana 3 icon Dropdown platform selector (`ic_plat_*.png` on LEFT, ZERO horizontal platform strips)
/// and displays the matching platform icon beside every catalog entry.
/// </summary>
public class StormGamesWorldView : Grid
{
    private readonly WrapPanel _cardsWrap;
    private readonly AuroraSearchBox _searchBox;
    private readonly TextBlock _titleBlock;
    private readonly TextBlock _statusText;
    private readonly Border _dropdownHost;
    private readonly Border _sourceDropdownHost;
    private readonly Border _regionDropdownHost;
    private string _platformFilter = "all";
    private string _sourceFilter = "all";
    private string _regionFilter = "all";
    private string _searchQuery = string.Empty;

    public StormGamesWorldView()
    {
        Margin = new Thickness(16, 12, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,Auto,*");

        var headerRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(0, 0, 0, 10) };
        _titleBlock = new TextBlock
        {
            Text = StormDsLoc.T("SgwCatalogTitle"),
            FontSize = 16,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent,
            VerticalAlignment = VerticalAlignment.Center
        };
        headerRow.Children.Add(_titleBlock);

        var refreshBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        var rfStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
        rfStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.SyncDevices, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        rfStack.Children.Add(new TextBlock { Text = StormDsLoc.T("ActionRefresh"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center });
        refreshBtn.Content = rfStack;
        refreshBtn.Click += (_, _) => _ = LoadCatalogAsync();
        headerRow.Children.Add(refreshBtn);
        Grid.SetColumn(refreshBtn, 1);

        Children.Add(headerRow);
        Grid.SetRow(headerRow, 0);

        var filterBar = new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            Margin = new Thickness(0, 0, 0, 12),
            VerticalAlignment = VerticalAlignment.Center
        };

        _dropdownHost = new Border { Margin = new Thickness(0, 0, 8, 6) };
        _sourceDropdownHost = new Border { Margin = new Thickness(0, 0, 8, 6) };
        _regionDropdownHost = new Border { Margin = new Thickness(0, 0, 8, 6) };
        RebuildPlatformDropdown();
        RebuildSourceDropdown();
        RebuildRegionDropdown();
        filterBar.Children.Add(_dropdownHost);
        filterBar.Children.Add(_sourceDropdownHost);
        filterBar.Children.Add(_regionDropdownHost);

        _searchBox = new AuroraSearchBox
        {
            PlaceholderText = StormDsLoc.T("SearchPlaceholderCmd"),
            Width = 240,
            Height = 32,
            Margin = new Thickness(0, 0, 8, 6)
        };
        _searchBox.TextChanged += (_, _) =>
        {
            _searchQuery = _searchBox.Text ?? string.Empty;
            RenderCatalog();
        };
        filterBar.Children.Add(_searchBox);

        _statusText = new TextBlock
        {
            Text = string.Empty,
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 0, 6)
        };
        filterBar.Children.Add(_statusText);

        Children.Add(filterBar);
        Grid.SetRow(filterBar, 1);

        _cardsWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        var scroll = new ScrollViewer
        {
            Content = _cardsWrap,
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled
        };
        Children.Add(scroll);
        Grid.SetRow(scroll, 2);

        StormDsLoc.LanguageChanged += _ =>
        {
            _titleBlock.Text = StormDsLoc.T("SgwCatalogTitle");
            _searchBox.PlaceholderText = StormDsLoc.T("SearchPlaceholderCmd");
            RebuildPlatformDropdown();
            RebuildSourceDropdown();
            RebuildRegionDropdown();
            RenderCatalog();
        };
        StormThemeBrushes.BindTheme(this, () =>
        {
            _titleBlock.Foreground = StormThemeBrushes.Accent;
            RenderCatalog();
        });
    }

    private void RebuildPlatformDropdown()
    {
        var items = new List<StormIconDropdownItem>
        {
            new("all", StormDsLoc.T("PlatformAllLabel"), "ic_plat_all.png"),
            new("nds", StormDsLoc.T("PlatformNdsLabel"), "ic_plat_nds.png"),
            new("dsi", "Nintendo DSi", "ic_plat_ndsi.png"),
            new("dsienhanced", StormDsLoc.T("PlatformDsiEnhancedLabel"), "ic_plat_ndsi_enhanced.png"),
            new("dsiware", StormDsLoc.T("PlatformDsiWareLabel"), "ic_plat_ndsiware.png")
        };
        int idx = items.FindIndex(i => string.Equals(i.Id, _platformFilter, StringComparison.OrdinalIgnoreCase));
        if (idx < 0) idx = 0;

        _dropdownHost.Child = StormPlatformIconDropdown.CreateIconComboBox(items, idx, sel =>
        {
            _platformFilter = sel.Id;
            RenderCatalog();
        }, minWidth: 210);
    }

    private void RebuildSourceDropdown()
    {
        var items = new List<StormIconDropdownItem>
        {
            new("all", StormDsLoc.T("SgwFilterAll"), StormPlatformIconDropdown.SourceTeamIconForId("ALL")),
            new("storm_team", "STORM TEAM", StormPlatformIconDropdown.SourceTeamIconForId("STORM_TEAM")),
            new("translations", StormDsLoc.T("SgwFilterTranslations"), StormPlatformIconDropdown.SourceTeamIconForId("TRANSLATIONS")),
            new("installed", StormDsLoc.T("SgwFilterInstalled"), StormPlatformIconDropdown.SourceTeamIconForId("INSTALLED"))
        };

        var otherTeams = StormDsUiState.Instance.SgwService.CachedEntries
            .Select(e => e.Author?.Trim() ?? string.Empty)
            .Where(a => !string.IsNullOrWhiteSpace(a) && !a.Contains("STORM", StringComparison.OrdinalIgnoreCase))
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .OrderBy(a => a, StringComparer.OrdinalIgnoreCase);

        foreach (string team in otherTeams)
        {
            items.Add(new("team:" + team, team, StormPlatformIconDropdown.SourceTeamIconForId(team)));
        }

        int idx = items.FindIndex(i => string.Equals(i.Id, _sourceFilter, StringComparison.OrdinalIgnoreCase));
        if (idx < 0) idx = 0;

        _sourceDropdownHost.Child = StormPlatformIconDropdown.CreateIconComboBox(items, idx, sel =>
        {
            _sourceFilter = sel.Id;
            RenderCatalog();
        }, minWidth: 185);
    }

    private void RebuildRegionDropdown()
    {
        var items = new List<StormIconDropdownItem>
        {
            new("all", StormDsLoc.T("SgwFilterAllRegions"), StormPlatformIconDropdown.RegionIconForCode("ALL")),
            new("usa", "USA", StormPlatformIconDropdown.RegionIconForCode("USA")),
            new("eur", "EUR", StormPlatformIconDropdown.RegionIconForCode("EUR")),
            new("jpn", "JPN", StormPlatformIconDropdown.RegionIconForCode("JPN")),
            new("ww", "WW", StormPlatformIconDropdown.RegionIconForCode("WW")),
            new("bra", "BRA", StormPlatformIconDropdown.RegionIconForCode("BRA")),
            new("kor", "KOR", StormPlatformIconDropdown.RegionIconForCode("KOR"))
        };

        int idx = items.FindIndex(i => string.Equals(i.Id, _regionFilter, StringComparison.OrdinalIgnoreCase));
        if (idx < 0) idx = 0;

        _regionDropdownHost.Child = StormPlatformIconDropdown.CreateIconComboBox(items, idx, sel =>
        {
            _regionFilter = sel.Id;
            RenderCatalog();
        }, minWidth: 155);
    }

    public void RefreshData()
    {
        if (StormDsUiState.Instance.SgwService.CachedEntries.Count == 0)
        {
            _ = LoadCatalogAsync();
        }
        else
        {
            RenderCatalog();
        }
    }

    private async Task LoadCatalogAsync()
    {
        await Dispatcher.UIThread.InvokeAsync(() => _statusText.Text = StormDsLoc.T("SgwStreamingStatus"));
        await StormDsUiState.Instance.SgwService.FetchCatalogAsync().ConfigureAwait(false);
        await Dispatcher.UIThread.InvokeAsync(() =>
        {
            _statusText.Text = $"{StormDsUiState.Instance.SgwService.CachedEntries.Count} ROMs";
            RebuildSourceDropdown();
            RenderCatalog();
        });
    }

    private void RenderCatalog()
    {
        _cardsWrap.Children.Clear();
        var entries = StormDsUiState.Instance.SgwService.CachedEntries.AsEnumerable();

        entries = _platformFilter switch
        {
            "nds" => entries.Where(e => !e.Platform.Contains("DSi", StringComparison.OrdinalIgnoreCase)),
            "dsi" => entries.Where(e => e.Platform.Contains("DSi", StringComparison.OrdinalIgnoreCase) && !e.Platform.Contains("DSiWare", StringComparison.OrdinalIgnoreCase)),
            "dsienhanced" => entries.Where(e => e.Platform.Contains("Enhanced", StringComparison.OrdinalIgnoreCase)),
            "dsiware" => entries.Where(e => e.Platform.Contains("DSiWare", StringComparison.OrdinalIgnoreCase)),
            _ => entries
        };

        if (!string.Equals(_sourceFilter, "all", StringComparison.OrdinalIgnoreCase))
        {
            var localRoms = StormDsUiState.Instance.LibraryService.AllRoms;
            entries = _sourceFilter switch
            {
                "storm_team" => entries.Where(e => e.Author.Contains("STORM", StringComparison.OrdinalIgnoreCase)),
                "translations" => entries.Where(e => e.HasTranslation || !string.IsNullOrWhiteSpace(e.Author)),
                "installed" => entries.Where(e => localRoms.Any(r =>
                    (!string.IsNullOrWhiteSpace(e.GameCode) && string.Equals(r.GameCode, e.GameCode, StringComparison.OrdinalIgnoreCase)) ||
                    string.Equals(r.SgwEntryId, e.Id, StringComparison.OrdinalIgnoreCase))),
                _ when _sourceFilter.StartsWith("team:", StringComparison.OrdinalIgnoreCase) =>
                    entries.Where(e => string.Equals(e.Author.Trim(), _sourceFilter["team:".Length..], StringComparison.OrdinalIgnoreCase)),
                _ => entries
            };
        }

        if (!string.Equals(_regionFilter, "all", StringComparison.OrdinalIgnoreCase))
        {
            entries = entries.Where(e => MatchesRegionFilter(e.Region, _regionFilter));
        }

        if (!string.IsNullOrWhiteSpace(_searchQuery))
        {
            string q = _searchQuery.Trim();
            entries = entries.Where(e =>
                e.Title.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                e.GameCode.Contains(q, StringComparison.OrdinalIgnoreCase));
        }

        foreach (var entry in entries)
        {
            var card = new AuroraGlassCard
            {
                Width = 280,
                Margin = new Thickness(6),
                Padding = new Thickness(12),
                SpotlightEnabled = true
            };
            var st = new StackPanel { Spacing = 8 };

            // Platform pill with Nano Banana 3 icon on the LEFT
            var platRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
            var platBmp = StormPlatformIconDropdown.LoadDropdownIcon(StormPlatformIconDropdown.PlatformIconForName(entry.Platform));
            if (platBmp != null)
            {
                platRow.Children.Add(new Image { Source = platBmp, Width = 16, Height = 16, Stretch = Stretch.Uniform });
            }
            platRow.Children.Add(new TextBlock
            {
                Text = string.IsNullOrWhiteSpace(entry.Platform) ? "Nintendo DS" : entry.Platform,
                FontSize = 10.5,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent
            });
            st.Children.Add(platRow);

            st.Children.Add(new TextBlock
            {
                Text = entry.Title,
                FontSize = 13,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.PrimaryText,
                TextWrapping = TextWrapping.Wrap,
                MaxLines = 2
            });

            string meta = $"{entry.GameCode} | {entry.Region} | {entry.Version}".Trim(' ', '|');
            st.Children.Add(new TextBlock
            {
                Text = string.IsNullOrWhiteSpace(meta) ? entry.Author : meta,
                FontSize = 10.5,
                Foreground = StormThemeBrushes.SecondaryText
            });

            var actions = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 8 };
            var playBtn = new AuroraVolumetricButton { IsHero = true, Height = 30 };
            playBtn.Content = new TextBlock { Text = StormDsLoc.T("SgwActionDirectPlay"), FontSize = 11, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            playBtn.Click += (_, _) =>
            {
                var cloud = SgwCatalogService.ToCloudRecord(entry);
                _ = StormDsUiState.Instance.StartCloudSgwEmulationAsync(cloud);
            };
            actions.Children.Add(playBtn);

            var dlBtn = new AuroraVolumetricButton { Height = 30 };
            dlBtn.Content = new TextBlock { Text = StormDsLoc.T("SgwActionDownload"), FontSize = 10.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            dlBtn.Click += async (_, _) =>
            {
                var cloud = SgwCatalogService.ToCloudRecord(entry);
                string? cached = await StormDsUiState.Instance.SgwService.StreamToCacheAsync(cloud);
                if (!string.IsNullOrWhiteSpace(cached) && File.Exists(cached))
                {
                    Directory.CreateDirectory(StormDsPlatformPaths.RomsDirectory);
                    string dst = Path.Combine(StormDsPlatformPaths.RomsDirectory, Path.GetFileName(cached));
                    File.Copy(cached, dst, overwrite: true);
                    StormDsUiState.Instance.LibraryService.ImportSingleRomFile(dst);
                    StormDsUiState.Instance.NotifyStatus(dst);
                }
            };
            actions.Children.Add(dlBtn);
            Grid.SetColumn(dlBtn, 1);

            st.Children.Add(actions);
            card.Content = st;
            _cardsWrap.Children.Add(card);
        }
    }

    private static bool MatchesRegionFilter(string? rawRegion, string filterId)
    {
        if (string.IsNullOrWhiteSpace(rawRegion)) return false;
        string u = rawRegion.ToUpperInvariant();
        return filterId.ToLowerInvariant() switch
        {
            "usa" => u.Contains("USA") || u.Contains("US"),
            "eur" => u.Contains("EUR") || u.Contains("EU") || u.Contains("EUROPE"),
            "jpn" => u.Contains("JPN") || u.Contains("JP") || u.Contains("JAPAN"),
            "ww" => u.Contains("WW") || u.Contains("WLD") || u.Contains("WORLD"),
            "bra" => u.Contains("BRA") || u.Contains("BR") || u.Contains("BRAZIL"),
            "kor" => u.Contains("KOR") || u.Contains("KR") || u.Contains("KOREA"),
            _ => true
        };
    }
}
