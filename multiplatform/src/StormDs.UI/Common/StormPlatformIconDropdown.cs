// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Templates;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using StormDs.Core.Library;

namespace StormDs.UI.Common;

public sealed record StormIconDropdownItem(string Id, string Label, string IconFileName);

/// <summary>
/// NativeAOT-compatible Dropdown (ComboBox) builder displaying bespoke Nano Banana 3
/// platform & category icons (`ic_plat_*.png`, `ic_cat_*.png`) to the LEFT of every option.
/// </summary>
public static class StormPlatformIconDropdown
{
    private static readonly Dictionary<string, Bitmap?> s_iconCache = new(StringComparer.OrdinalIgnoreCase);

    public static Bitmap? LoadDropdownIcon(string? fileName)
    {
        if (string.IsNullOrWhiteSpace(fileName)) return null;
        if (s_iconCache.TryGetValue(fileName, out var cached)) return cached;

        try
        {
            var uri = new Uri($"avares://StormDs.UI/Assets/Icons/Dropdowns/{fileName}");
            if (AssetLoader.Exists(uri))
            {
                using var stream = AssetLoader.Open(uri);
                var bmp = new Bitmap(stream);
                s_iconCache[fileName] = bmp;
                return bmp;
            }
        }
        catch
        {
        }

        s_iconCache[fileName] = null;
        return null;
    }

    public static string PlatformIconForUnitCode(NdsUnitCode unit) => unit switch
    {
        NdsUnitCode.DsiEnhanced => "ic_plat_ndsi_enhanced.png",
        NdsUnitCode.DsiWare => "ic_plat_ndsiware.png",
        _ => "ic_plat_nds.png"
    };

    public static string PlatformIconForName(string? platform)
    {
        if (string.IsNullOrWhiteSpace(platform)) return "ic_plat_nds.png";
        if (platform.Contains("DSiWare", StringComparison.OrdinalIgnoreCase)) return "ic_plat_ndsiware.png";
        if (platform.Contains("Enhanced", StringComparison.OrdinalIgnoreCase)) return "ic_plat_ndsi_enhanced.png";
        if (platform.Contains("DSi", StringComparison.OrdinalIgnoreCase)) return "ic_plat_ndsi.png";
        if (platform.Contains("All", StringComparison.OrdinalIgnoreCase) || platform.Contains("Все", StringComparison.OrdinalIgnoreCase)) return "ic_plat_all.png";
        return "ic_plat_nds.png";
    }

    public static string RegionIconForCode(string? regionCode)
    {
        string key = (regionCode ?? string.Empty).Trim().ToUpperInvariant();
        if (string.IsNullOrEmpty(key) || key == "ALL") return "ic_reg_all.png";
        if (key is "US" or "USA" or "U") return "ic_reg_usa.png";
        if (key is "EU" or "EUR" or "EUROPE" or "E") return "ic_reg_eur.png";
        if (key is "JP" or "JPN" or "JAPAN" or "J") return "ic_reg_jpn.png";
        if (key is "WW" or "WORLD" or "W" or "WLD") return "ic_reg_ww.png";
        if (key is "BR" or "BRA" or "BRAZIL") return "ic_reg_bra.png";
        if (key is "KR" or "KOR" or "KOREA") return "ic_reg_kor.png";
        return "ic_reg_ww.png";
    }

    public static string SourceTeamIconForId(string? sourceOrTeam)
    {
        string key = (sourceOrTeam ?? string.Empty).Trim().ToUpperInvariant();
        if (string.IsNullOrEmpty(key) || key == "ALL") return "ic_src_all.png";
        if (key == "STORM_TEAM" || key == "STORM TEAM" || key.Contains("STORM", StringComparison.Ordinal)) return "ic_src_storm_team.png";
        if (key == "TRANSLATIONS" || key == "ПЕРЕВОДЫ") return "ic_cat_translations.png";
        if (key == "INSTALLED" || key == "УСТАНОВЛЕННЫЕ") return "ic_src_installed.png";
        return "ic_src_other_team.png";
    }

    public static ComboBox CreateIconComboBox(
        IReadOnlyList<StormIconDropdownItem> items,
        int selectedIndex,
        Action<StormIconDropdownItem> onSelected,
        double minWidth = 190)
    {
        var combo = new ComboBox
        {
            MinWidth = minWidth,
            Height = 32,
            CornerRadius = new CornerRadius(8),
            ItemsSource = items,
            SelectedIndex = items.Count > 0 ? Math.Clamp(selectedIndex, 0, items.Count - 1) : -1,
            ItemTemplate = new FuncDataTemplate<StormIconDropdownItem>((item, _) =>
            {
                if (item == null) return new TextBlock();
                var row = new StackPanel
                {
                    Orientation = Orientation.Horizontal,
                    Spacing = 8,
                    VerticalAlignment = VerticalAlignment.Center
                };
                var bmp = LoadDropdownIcon(item.IconFileName);
                if (bmp != null)
                {
                    row.Children.Add(new Image
                    {
                        Source = bmp,
                        Width = 18,
                        Height = 18,
                        Stretch = Stretch.Uniform,
                        VerticalAlignment = VerticalAlignment.Center
                    });
                }
                row.Children.Add(new TextBlock
                {
                    Text = item.Label,
                    FontSize = 11.5,
                    FontWeight = FontWeight.Medium,
                    Foreground = StormThemeBrushes.PrimaryText,
                    VerticalAlignment = VerticalAlignment.Center
                });
                return row;
            })
        };

        combo.SelectionChanged += (_, _) =>
        {
            if (combo.SelectedItem is StormIconDropdownItem sel)
            {
                onSelected(sel);
            }
        };
        return combo;
    }
}
