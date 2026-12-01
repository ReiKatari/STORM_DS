// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using StormDs.Core.Configuration;
using StormDs.Core.Native;
using StormDs.Core.Paths;

namespace StormDs.Core.Subsystems;

public enum PokewalkerIrLinkState
{
    Off = 0,
    Idle = 1,
    Advertising = 2,
    Connected = 3,
    Synced = 4
}

public enum PokewalkerScreenMode
{
    Home = 0,
    Pokeradar = 1,
    Dowsing = 2,
    Connect = 3,
    Trainer = 4
}

public sealed record PokewalkerSnapshot(
    bool Enabled,
    PokewalkerIrLinkState IrLinkState,
    int Steps,
    int Watts,
    PokewalkerScreenMode ScreenMode,
    int MenuIndex,
    int CaughtCount,
    int ItemsFound,
    bool StrollActive,
    int RouteId,
    int SpeciesId,
    int PacketCount,
    int LastIrCmd)
{
    public static readonly PokewalkerSnapshot Empty = new(
        true,
        PokewalkerIrLinkState.Idle,
        0,
        0,
        PokewalkerScreenMode.Home,
        0,
        0,
        0,
        false,
        1,
        25,
        0,
        0);
}

public sealed class PokewalkerService
{
    private const int EepromSize = 65536;
    private bool _eepromLoaded;

    public event Action? StateChanged;

    public string EepromFilePath => Path.Combine(StormDsPlatformPaths.RootDirectory, "pokewalker.eeprom");

    public PokewalkerSnapshot GetSnapshot()
    {
        Span<int> raw = stackalloc int[13];
        if (!StormDsNative.PokewalkerGetState(raw))
        {
            return PokewalkerSnapshot.Empty;
        }
        return new PokewalkerSnapshot(
            Enabled: raw[0] != 0,
            IrLinkState: Enum.IsDefined(typeof(PokewalkerIrLinkState), raw[1]) ? (PokewalkerIrLinkState)raw[1] : PokewalkerIrLinkState.Idle,
            Steps: Math.Max(0, raw[2]),
            Watts: Math.Max(0, raw[3]),
            ScreenMode: Enum.IsDefined(typeof(PokewalkerScreenMode), raw[4]) ? (PokewalkerScreenMode)raw[4] : PokewalkerScreenMode.Home,
            MenuIndex: Math.Max(0, raw[5]),
            CaughtCount: Math.Max(0, raw[6]),
            ItemsFound: Math.Max(0, raw[7]),
            StrollActive: raw[8] != 0,
            RouteId: Math.Max(0, raw[9]),
            SpeciesId: Math.Max(0, raw[10]),
            PacketCount: Math.Max(0, raw[11]),
            LastIrCmd: Math.Max(0, raw[12]));
    }

    public void EnsureEepromLoaded()
    {
        if (_eepromLoaded) return;
        _eepromLoaded = true;
        try
        {
            if (File.Exists(EepromFilePath))
            {
                byte[] bytes = File.ReadAllBytes(EepromFilePath);
                if (bytes.Length >= EepromSize)
                {
                    StormDsNative.PokewalkerLoadEeprom(bytes);
                }
            }
        }
        catch
        {
        }
    }

    public void SaveEepromToDisk()
    {
        try
        {
            byte[]? bytes = StormDsNative.PokewalkerSaveEeprom();
            if (bytes != null && bytes.Length >= EepromSize)
            {
                Directory.CreateDirectory(StormDsPlatformPaths.RootDirectory);
                File.WriteAllBytes(EepromFilePath, bytes);
            }
        }
        catch
        {
        }
    }

    public static bool IsPokewalkerRom(string? gameCode, string? title = null, string? fileName = null)
    {
        if (!string.IsNullOrWhiteSpace(gameCode))
        {
            string code = gameCode.Trim();
            if (code.StartsWith("IPK", StringComparison.OrdinalIgnoreCase) ||
                code.StartsWith("IPG", StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }
        }

        string combined = $"{title} {fileName}".Trim();
        if (string.IsNullOrEmpty(combined)) return false;

        return combined.Contains("pokewalker", StringComparison.OrdinalIgnoreCase) ||
            (combined.Contains("pokemon", StringComparison.OrdinalIgnoreCase) &&
             (combined.Contains("heartgold", StringComparison.OrdinalIgnoreCase) ||
              combined.Contains("heart gold", StringComparison.OrdinalIgnoreCase) ||
              combined.Contains("soulsilver", StringComparison.OrdinalIgnoreCase) ||
              combined.Contains("soul silver", StringComparison.OrdinalIgnoreCase)));
    }

    public void ApplyConfig(StormDsAppConfig cfg, PerRomProfile? profile = null, string? gameCode = null)
    {
        EnsureEepromLoaded();
        bool baseEnabled = profile?.PokewalkerEnabled ?? cfg.PokewalkerEnabled;
        bool isPokewalkerRom = IsPokewalkerRom(gameCode);
        StormDsNative.PokewalkerSetEnabled(baseEnabled || (isPokewalkerRom && cfg.PokewalkerEnabled));
        if (cfg.PokewalkerAutoIrLink && baseEnabled)
        {
            StormDsNative.PokewalkerSetIrLink(true);
        }
        StateChanged?.Invoke();
    }

    public void SetEnabled(bool enabled)
    {
        StormDsNative.PokewalkerSetEnabled(enabled);
        StateChanged?.Invoke();
    }

    public void ToggleIrLink()
    {
        var snap = GetSnapshot();
        bool live = snap.IrLinkState is PokewalkerIrLinkState.Advertising
            or PokewalkerIrLinkState.Connected
            or PokewalkerIrLinkState.Synced;
        StormDsNative.PokewalkerSetIrLink(!live);
        StateChanged?.Invoke();
    }

    public void PressButton(int buttonIndex)
    {
        StormDsNative.PokewalkerPressButton(buttonIndex);
        StateChanged?.Invoke();
    }

    public void AddSteps(uint delta)
    {
        StormDsNative.PokewalkerAddSteps(delta);
        SaveEepromToDisk();
        StateChanged?.Invoke();
    }

    public void Reset()
    {
        StormDsNative.PokewalkerReset();
        try
        {
            if (File.Exists(EepromFilePath)) File.Delete(EepromFilePath);
        }
        catch
        {
        }
        StateChanged?.Invoke();
    }
}
