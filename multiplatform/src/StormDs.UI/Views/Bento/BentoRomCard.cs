// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormDs.Core.Library;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Bento;

/// <summary>
/// Responsive Bento ROM Card for the main game grid.
/// Renders genuine 128x128 Nearest-Neighbor cartridge icon, Title, GameCode,
/// unit badge, file size, and tactile selection/double-click play.
/// </summary>
public class BentoRomCard : AuroraGlassCard
{
    private readonly RomMetadataRecord _rom;
    private readonly Image _iconImage;
    private readonly TextBlock _titleText;
    private readonly TextBlock _codeText;
    private readonly TextBlock _sizeText;
    private readonly Border _starButton;
    private readonly Border _selectionBorder;

    public RomMetadataRecord Rom => _rom;

    public BentoRomCard(RomMetadataRecord rom)
    {
        _rom = rom;
        Width = 190;
        Height = 230;
        Margin = new Thickness(6);
        SpotlightEnabled = true;
        Cursor = new Cursor(StandardCursorType.Hand);

        var rootGrid = new Grid
        {
            RowDefinitions = new RowDefinitions("130,*,Auto")
        };

        // 1. Icon Container
        var iconContainer = new Border
        {
            Width = 112,
            Height = 112,
            CornerRadius = new CornerRadius(10),
            BorderThickness = new Thickness(1),
            Margin = new Thickness(0, 10, 0, 0),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };

        _iconImage = new Image
        {
            Width = 112,
            Height = 112,
            Stretch = Stretch.Uniform
        };
        RenderOptions.SetBitmapInterpolationMode(_iconImage, BitmapInterpolationMode.None); // Strict Nearest-Neighbor

        var bgra = StormDsUiState.Instance.LibraryService.GetIconBgra128(rom.GameCode);
        if (bgra != null)
        {
            _iconImage.Source = BitmapHelper.CreateBgraBitmap(bgra, 128, 128);
        }

        var iconGrid = new Grid();
        iconGrid.Children.Add(_iconImage);

        if (StormDs.Core.Subsystems.PokewalkerService.IsPokewalkerRom(rom.GameCode, rom.TitleEnglish, rom.FileName))
        {
            var wearableBadge = new Border
            {
                Background = new SolidColorBrush(Color.FromArgb(230, 15, 118, 110)),
                BorderBrush = new SolidColorBrush(Color.Parse("#2DD4BF")),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(4),
                Padding = new Thickness(4, 1),
                Margin = new Thickness(3, 3, 3, 0),
                HorizontalAlignment = HorizontalAlignment.Left,
                VerticalAlignment = VerticalAlignment.Top
            };
            wearableBadge.Child = new TextBlock
            {
                Text = "WEARABLES",
                FontSize = 7.5,
                FontWeight = FontWeight.Bold,
                Foreground = Brushes.White
            };
            iconGrid.Children.Add(wearableBadge);
        }

        string? modTag = RomModTagExtractor.PrimaryModTag(rom.FileName, rom.TitleEnglish, rom.HeaderTitle);
        if (!string.IsNullOrEmpty(modTag))
        {
            bool isRusMod = RomModTagExtractor.IsRussianModTag(modTag);
            var modBadge = new Border
            {
                Background = new SolidColorBrush(isRusMod ? Color.FromArgb(230, 4, 120, 87) : Color.FromArgb(230, 180, 83, 9)),
                BorderBrush = new SolidColorBrush(isRusMod ? Color.Parse("#34D399") : Color.Parse("#FBBF24")),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(4),
                Padding = new Thickness(4, 1),
                Margin = new Thickness(3, 0, 3, 3),
                HorizontalAlignment = HorizontalAlignment.Left,
                VerticalAlignment = VerticalAlignment.Bottom
            };
            modBadge.Child = new TextBlock
            {
                Text = modTag,
                FontSize = 8.5,
                FontWeight = FontWeight.Bold,
                Foreground = Brushes.White
            };
            iconGrid.Children.Add(modBadge);
        }

        iconContainer.Child = iconGrid;
        rootGrid.Children.Add(iconContainer);
        Grid.SetRow(iconContainer, 0);

        // Favorite Star in top-right corner (hidden on SGW cloud entries)
        _starButton = new Border
        {
            Width = 26,
            Height = 26,
            CornerRadius = new CornerRadius(6),
            Background = new SolidColorBrush(Color.FromArgb(80, 0, 0, 0)),
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 8, 8, 0),
            IsVisible = !rom.IsCloudSgw
        };
        var starIcon = new AuroraVectorIcon
        {
            Kind = AuroraIconKind.StarFavorite,
            Size = 13,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        _starButton.Child = starIcon;
        _starButton.PointerPressed += (s, e) =>
        {
            e.Handled = true;
            StormDsUiState.Instance.ToggleFavorite(_rom);
            UpdateFavoriteVisual();
        };
        rootGrid.Children.Add(_starButton);
        Grid.SetRow(_starButton, 0);

        // 2. Title Area
        var titleStack = new StackPanel
        {
            Margin = new Thickness(10, 6, 10, 0),
            VerticalAlignment = VerticalAlignment.Top
        };

        string lang = StormDsUiState.Instance.AppConfig.Language;
        _titleText = new TextBlock
        {
            Text = rom.GetDisplayTitle(lang),
            FontSize = 12.5,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(Color.Parse("#F8FAFC")),
            TextTrimming = TextTrimming.CharacterEllipsis,
            MaxLines = 2,
            TextWrapping = TextWrapping.Wrap
        };
        titleStack.Children.Add(_titleText);
        rootGrid.Children.Add(titleStack);
        Grid.SetRow(titleStack, 1);

        // 3. Bottom Badges
        var bottomRow = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"),
            Margin = new Thickness(10, 0, 10, 8),
            VerticalAlignment = VerticalAlignment.Bottom
        };

        var leftBadges = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 4,
            VerticalAlignment = VerticalAlignment.Center
        };

        var unitBadge = new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(40, 56, 189, 248)),
            BorderBrush = new SolidColorBrush(Color.Parse("#38BDF8")),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(4),
            Padding = new Thickness(4, 1)
        };
        _codeText = new TextBlock
        {
            Text = rom.UnitCode.ToString(),
            FontSize = 9,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(Color.Parse("#38BDF8"))
        };
        unitBadge.Child = _codeText;
        leftBadges.Children.Add(unitBadge);

        if (!string.IsNullOrWhiteSpace(rom.GameCode))
        {
            var raBadge = new Border
            {
                Background = new SolidColorBrush(Color.FromArgb(40, 251, 191, 36)),
                BorderBrush = new SolidColorBrush(Color.Parse("#FBBF24")),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(4),
                Padding = new Thickness(4, 1)
            };
            var raStack = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 2,
                VerticalAlignment = VerticalAlignment.Center
            };
            raStack.Children.Add(new AuroraVectorIcon
            {
                Kind = AuroraIconKind.TrophyCrown,
                Size = 9,
                VerticalAlignment = VerticalAlignment.Center
            });
            raStack.Children.Add(new TextBlock
            {
                Text = "RA",
                FontSize = 8.5,
                FontWeight = FontWeight.ExtraBold,
                Foreground = new SolidColorBrush(Color.Parse("#FBBF24")),
                VerticalAlignment = VerticalAlignment.Center
            });
            raBadge.Child = raStack;
            leftBadges.Children.Add(raBadge);
        }

        bottomRow.Children.Add(leftBadges);
        Grid.SetColumn(leftBadges, 0);

        _sizeText = new TextBlock
        {
            Text = $"{rom.FileSizeBytes / (1024.0 * 1024.0):0.1} MB",
            FontSize = 10,
            Foreground = new SolidColorBrush(Color.Parse("#94A3B8")),
            VerticalAlignment = VerticalAlignment.Center,
            HorizontalAlignment = HorizontalAlignment.Right
        };
        bottomRow.Children.Add(_sizeText);
        Grid.SetColumn(_sizeText, 2);

        rootGrid.Children.Add(bottomRow);
        Grid.SetRow(bottomRow, 2);

        // Active selection highlight overlay
        _selectionBorder = new Border
        {
            CornerRadius = CornerRadius,
            BorderThickness = new Thickness(2),
            BorderBrush = Brushes.Transparent,
            IsHitTestVisible = false
        };
        rootGrid.Children.Add(_selectionBorder);
        Grid.SetRowSpan(_selectionBorder, 3);

        Content = rootGrid;

        PointerPressed += (s, e) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormDsUiState.Instance.SelectRom(_rom);
        };

        DoubleTapped += (s, e) =>
        {
            StormDsUiState.Instance.StartEmulation(_rom);
        };

        if (!rom.IsCloudSgw)
        {
            var launchItem = new MenuItem { Header = StormDs.Core.Localization.StormDsLoc.T("ActionLaunch") };
            launchItem.Click += (_, _) => StormDsUiState.Instance.StartEmulation(_rom);
            var delItem = new MenuItem { Header = StormDs.Core.Localization.StormDsLoc.T("DeleteGameBtn") };
            delItem.Click += (_, _) => StormDsUiState.Instance.RequestDeleteRom(_rom);
            ContextMenu = new ContextMenu
            {
                Items = { launchItem, new Separator(), delItem }
            };
        }

        UpdateFavoriteVisual();
        UpdateSelectionVisual();

        AttachedToVisualTree += (_, _) =>
        {
            StormDsUiState.Instance.RomSelected -= OnRomSelected;
            StormDsUiState.Instance.RomSelected += OnRomSelected;
            UpdateSelectionVisual();
        };
        DetachedFromVisualTree += (_, _) =>
        {
            StormDsUiState.Instance.RomSelected -= OnRomSelected;
        };
        StormThemeBrushes.BindTheme(this, () =>
        {
            iconContainer.Background = StormThemeBrushes.CardSurface;
            iconContainer.BorderBrush = StormThemeBrushes.SubtleBorder;
            _titleText.Foreground = StormThemeBrushes.PrimaryText;
            _sizeText.Foreground = StormThemeBrushes.SecondaryText;
            _codeText.Foreground = StormThemeBrushes.Accent;
            unitBadge.BorderBrush = StormThemeBrushes.Accent;
            unitBadge.Background = StormThemeBrushes.BadgeFill(StormThemeBrushes.AccentPrimaryColor);
            UpdateFavoriteVisual();
            UpdateSelectionVisual();
        });
    }

    private void OnRomSelected(RomMetadataRecord? _)
    {
        if (Dispatcher.UIThread.CheckAccess()) UpdateSelectionVisual();
        else Dispatcher.UIThread.Post(UpdateSelectionVisual);
    }

    private void UpdateFavoriteVisual()
    {
        _starButton.Background = _rom.IsFavorite
            ? new SolidColorBrush(Color.Parse("#F59E0B"))
            : StormThemeBrushes.CardSurface;
    }

    private void UpdateSelectionVisual()
    {
        bool isSelected = StormDsUiState.Instance.SelectedRom?.FilePath == _rom.FilePath;
        if (isSelected)
        {
            var theme = AuroraThemeManager.Instance.CurrentTheme;
            var (primary, _) = AuroraThemeManager.ResolveAccentColors(theme, AuroraThemeManager.Instance.CurrentAccentOverride);
            _selectionBorder.BorderBrush = new SolidColorBrush(primary);
        }
        else
        {
            _selectionBorder.BorderBrush = Brushes.Transparent;
        }
    }
}
