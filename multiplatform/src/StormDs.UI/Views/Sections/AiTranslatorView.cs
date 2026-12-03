// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormDs.Core.Localization;
using StormDs.UI.Common;

namespace StormDs.UI.Views.Sections;

/// <summary>
/// Real-time AI Screen Translator and Neural TTS workspace section.
/// Allows testing configured AI translation providers (ONNX/Ollama/OpenAI/DeepL) and inspecting emulator frame taps.
/// </summary>
public class AiTranslatorView : ScrollViewer
{
    private readonly TextBlock _providerStatusText;
    private readonly TextBox _inputBox;
    private readonly TextBox _outputBox;
    private readonly TextBlock _statusText;

    public AiTranslatorView()
    {
        Margin = new Thickness(16, 8, 16, 8);
        Padding = new Thickness(0, 0, 14, 0);

        var rootStack = new StackPanel { Spacing = 14 };

        var card = new AuroraGlassCard { Padding = new Thickness(18), SpotlightEnabled = true };
        var stack = new StackPanel { Spacing = 10 };

        var titleRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        titleRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.AiTranslatorSpark, Size = 22, VerticalAlignment = VerticalAlignment.Center });
        var titleBlock = new TextBlock { Text = StormDsLoc.T("AiTitle"), FontSize = 15, FontWeight = FontWeight.Bold };
        titleRow.Children.Add(titleBlock);
        stack.Children.Add(titleRow);

        _providerStatusText = new TextBlock { FontSize = 12 };
        stack.Children.Add(_providerStatusText);

        var inputLabel = new TextBlock { Text = StormDsLoc.T("AiInputLabel"), FontSize = 11.5 };
        stack.Children.Add(inputLabel);

        _inputBox = new TextBox
        {
            Text = "HPがピンチだ！回復アイテムを使おう！",
            Height = 76,
            AcceptsReturn = true,
            TextWrapping = TextWrapping.Wrap
        };
        stack.Children.Add(_inputBox);

        _outputBox = new TextBox
        {
            IsReadOnly = true,
            Height = 76,
            TextWrapping = TextWrapping.Wrap,
            PlaceholderText = StormDsLoc.T("AiOutputPlaceholder")
        };

        _statusText = new TextBlock { FontSize = 11 };

        var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10 };
        var translateBtn = CreateBtn(AuroraIconKind.AiTranslatorSpark, StormDsLoc.T("AiTranslateBtn"), async () =>
        {
            string src = _inputBox.Text ?? string.Empty;
            if (string.IsNullOrWhiteSpace(src)) return;
            _statusText.Text = "...";
            try
            {
                string translated = await StormDsUiState.Instance.AiTranslatorService.TranslateTextAsync(
                    src,
                    StormDsUiState.Instance.AppConfig);
                _outputBox.Text = string.IsNullOrWhiteSpace(translated)
                    ? "-"
                    : translated;
                _statusText.Text = "OK";
            }
            catch (Exception ex)
            {
                _outputBox.Text = ex.Message;
                _statusText.Text = ex.Message;
            }
        });

        var tapBtn = CreateBtn(AuroraIconKind.ScreenshotCamera, StormDsLoc.T("AiCaptureBtn"), () =>
        {
            if (!StormDsUiState.Instance.IsEmulationActive || StormDsUiState.Instance.EngineService.NativeHandle == nint.Zero)
            {
                _statusText.Text = StormDsLoc.T("AiCaptureBtn");
                return;
            }
            var px = StormDsUiState.Instance.EngineService.TryCaptureOcrScreen(0, out int w, out int h);
            _statusText.Text = px != null
                ? $"{w}x{h} ({px.Length})"
                : "-";
        });

        var settingsBtn = CreateBtn(AuroraIconKind.SettingsCore, StormDsLoc.T("AiConfigBtn"), () =>
        {
            StormDsUiState.Instance.SetNavSection(NavSectionKind.Settings);
        });

        btnRow.Children.Add(translateBtn);
        btnRow.Children.Add(tapBtn);
        btnRow.Children.Add(settingsBtn);
        stack.Children.Add(btnRow);

        var outputLabel = new TextBlock { Text = StormDsLoc.T("AiOutputLabel"), FontSize = 11.5 };
        stack.Children.Add(outputLabel);
        stack.Children.Add(_outputBox);
        stack.Children.Add(_statusText);

        card.Content = stack;
        rootStack.Children.Add(card);
        Content = rootStack;

        StormThemeBrushes.BindTheme(this, () =>
        {
            titleBlock.Foreground = StormThemeBrushes.Accent;
            _providerStatusText.Foreground = StormThemeBrushes.SecondaryText;
            inputLabel.Foreground = StormThemeBrushes.BodyText;
            outputLabel.Foreground = StormThemeBrushes.BodyText;
            _statusText.Foreground = StormThemeBrushes.AccentSecondary;
            RefreshConfig();
        });

        StormDsUiState.Instance.SettingsSaved += RefreshConfig;
        RefreshConfig();
    }

    public void RefreshConfig()
    {
        var cfg = StormDsUiState.Instance.AppConfig;
        _providerStatusText.Text = $"{cfg.AiTranslatorProvider} | {cfg.AiTranslatorModel} | {cfg.AiTranslatorEndpoint} | TTS: {(cfg.AiTranslatorAutoSpeakTts ? "ON" : "OFF")}";
    }

    private static AuroraVolumetricButton CreateBtn(AuroraIconKind icon, string text, Action onClick)
    {
        var btn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 2) };
        var sp = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
        sp.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        sp.Children.Add(new TextBlock { Text = text, FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center });
        btn.Content = sp;
        btn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onClick();
        };
        return btn;
    }
}
