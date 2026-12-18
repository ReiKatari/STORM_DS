// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System.Runtime.InteropServices;

namespace StormDs.Core.Paths;

/// <summary>
/// Provides unified cross-platform path resolution adhering to STORM Ecosystem Law 5 and 100% 7.7.4+ conventions.
/// Supports Android (/storage/emulated/0/STORM DS), Windows (%APPDATA%\STORM DS or portable), Linux (XDG), and macOS.
/// </summary>
public static class StormDsPlatformPaths
{
    private const string AppFolderName = "STORM DS";
    private const string PortableMarkerFileName = "portable.txt";
    private const string AndroidStorageRoot = "/storage/emulated/0/STORM DS";

    private static readonly Lazy<string> RootDirectoryLazy = new(ResolveRootDirectory);

    public static string RootDirectory => RootDirectoryLazy.Value;

    public static string RomsDirectory => Path.Combine(RootDirectory, "roms");
    public static string SavesDirectory => Path.Combine(RootDirectory, "saves");
    public static string StatesDirectory => Path.Combine(RootDirectory, "states");
    public static string BiosDirectory => Path.Combine(RootDirectory, "bios");
    public static string NandDirectory => Path.Combine(RootDirectory, "nand");
    public static string ShadersDirectory => Path.Combine(RootDirectory, "shaders");
    public static string BezelsDirectory => Path.Combine(RootDirectory, "bezels");
    public static string CheatsDirectory => Path.Combine(RootDirectory, "cheats");
    public static string DriversDirectory => Path.Combine(RootDirectory, "drivers");
    public static string ConfigDirectory => Path.Combine(RootDirectory, "config");
    public static string ProfilesDirectory => Path.Combine(ConfigDirectory, "profiles");
    public static string CacheDirectory => Path.Combine(RootDirectory, "cache");
    public static string CoversDirectory => Path.Combine(CacheDirectory, "covers");
    public static string SgwStreamCacheDirectory => Path.Combine(CacheDirectory, "sgw_stream_cache");
    public static string ScreenshotsDirectory => Path.Combine(RootDirectory, "screenshots");
    public static string LogsDirectory => Path.Combine(RootDirectory, "logs");

    public static string SettingsFilePath => Path.Combine(ConfigDirectory, "settings.json");
    public static string VulkanCompatFilePath => Path.Combine(ConfigDirectory, "vulkan_compat.json");
    public static string RetroAchievementsQueuePath => Path.Combine(ConfigDirectory, "ra_offline_queue.json");

    /// <summary>
    /// Creates all standard subdirectories if they do not already exist.
    /// </summary>

    private static int s_biosExtracted;
    private static int s_shadersExtracted;
    private static int s_bezelsExtracted;

    /// <summary>
    /// Extracts bundled DS and DSi BIOS/firmware assets on first run without overwriting user-supplied files.
    /// </summary>
    public static void EnsureBundledBiosExtracted()
    {
        if (Interlocked.Exchange(ref s_biosExtracted, 1) != 0) return;
        try
        {
            Directory.CreateDirectory(BiosDirectory);
            string bundledBiosRoot = Path.Combine(AppContext.BaseDirectory, "assets", "bios");
            if (!Directory.Exists(bundledBiosRoot)) return;

            foreach (string sub in new[] { "ds", "dsi" })
            {
                string srcSub = Path.Combine(bundledBiosRoot, sub);
                if (!Directory.Exists(srcSub)) continue;

                string dstSub = Path.Combine(BiosDirectory, sub);
                Directory.CreateDirectory(dstSub);

                foreach (string srcFile in Directory.EnumerateFiles(srcSub, "*.*", SearchOption.TopDirectoryOnly))
                {
                    string fileName = Path.GetFileName(srcFile);
                    string dstNested = Path.Combine(dstSub, fileName);
                    if (!File.Exists(dstNested))
                    {
                        File.Copy(srcFile, dstNested, overwrite: false);
                    }
                    string dstFlat = Path.Combine(BiosDirectory, fileName);
                    if (!File.Exists(dstFlat))
                    {
                        File.Copy(srcFile, dstFlat, overwrite: false);
                    }
                }
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[StormDsPlatformPaths] Warning: Failed to extract bundled BIOS: {ex.Message}");
        }
    }

    /// <summary>
    /// Extracts bundled shader assets and catalog on first run without overwriting user-modified shaders.
    /// </summary>
    public static void EnsureBundledShadersExtracted()
    {
        if (Interlocked.Exchange(ref s_shadersExtracted, 1) != 0) return;
        try
        {
            Directory.CreateDirectory(ShadersDirectory);
            string bundledShadersRoot = Path.Combine(AppContext.BaseDirectory, "assets", "shaders");
            if (!Directory.Exists(bundledShadersRoot)) return;

            foreach (string srcFile in Directory.EnumerateFiles(bundledShadersRoot, "*.*", SearchOption.AllDirectories))
            {
                string rel = Path.GetRelativePath(bundledShadersRoot, srcFile);
                string dstFile = Path.Combine(ShadersDirectory, rel);
                string? dstDir = Path.GetDirectoryName(dstFile);
                if (!string.IsNullOrEmpty(dstDir))
                {
                    Directory.CreateDirectory(dstDir);
                }
                if (!File.Exists(dstFile))
                {
                    File.Copy(srcFile, dstFile, overwrite: false);
                }
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[StormDsPlatformPaths] Warning: Failed to extract bundled shaders: {ex.Message}");
        }
    }

    public static void EnsureBundledBezelsExtracted()
    {
        if (Interlocked.Exchange(ref s_bezelsExtracted, 1) != 0) return;
        try
        {
            Directory.CreateDirectory(BezelsDirectory);
            string bundledBezelsRoot = Path.Combine(AppContext.BaseDirectory, "assets", "bezels");
            if (!Directory.Exists(bundledBezelsRoot)) return;

            foreach (string srcFile in Directory.EnumerateFiles(bundledBezelsRoot, "*.*", SearchOption.AllDirectories))
            {
                string rel = Path.GetRelativePath(bundledBezelsRoot, srcFile);
                string dstFile = Path.Combine(BezelsDirectory, rel);
                string? dstDir = Path.GetDirectoryName(dstFile);
                if (!string.IsNullOrEmpty(dstDir)) Directory.CreateDirectory(dstDir);
                bool isMeta = srcFile.EndsWith(".json", StringComparison.OrdinalIgnoreCase);
                if (!File.Exists(dstFile) || isMeta)
                {
                    File.Copy(srcFile, dstFile, overwrite: isMeta);
                }
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[StormDsPlatformPaths] Warning: Failed to extract bundled bezels: {ex.Message}");
        }
    }

    public static void EnsureDirectories()
    {
        try
        {
            Directory.CreateDirectory(RootDirectory);
            Directory.CreateDirectory(RomsDirectory);
            Directory.CreateDirectory(SavesDirectory);
            Directory.CreateDirectory(StatesDirectory);
            Directory.CreateDirectory(BiosDirectory);
            Directory.CreateDirectory(NandDirectory);
            Directory.CreateDirectory(ShadersDirectory);
            Directory.CreateDirectory(BezelsDirectory);
            Directory.CreateDirectory(CheatsDirectory);
            Directory.CreateDirectory(DriversDirectory);
            Directory.CreateDirectory(ConfigDirectory);
            Directory.CreateDirectory(ProfilesDirectory);
            Directory.CreateDirectory(CacheDirectory);
            Directory.CreateDirectory(CoversDirectory);
            Directory.CreateDirectory(SgwStreamCacheDirectory);
            Directory.CreateDirectory(ScreenshotsDirectory);
            Directory.CreateDirectory(LogsDirectory);
            EnsureBundledBiosExtracted();
            EnsureBundledShadersExtracted();
            EnsureBundledBezelsExtracted();
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[StormDsPlatformPaths] Warning: Failed to create directories: {ex.Message}");
        }
    }

    /// <summary>
    /// Returns the save file path corresponding to a given ROM path or game code.
    /// </summary>
    public static string GetSaveFilePath(string romPathOrGameCode)
    {
        string name = Path.GetFileNameWithoutExtension(romPathOrGameCode);
        return Path.Combine(SavesDirectory, $"{name}.sav");
    }

    /// <summary>
    /// Returns the save state file path corresponding to a ROM path and slot index (0..9).
    /// </summary>
    public static string GetSaveStateFilePath(string romPathOrGameCode, int slotIndex)
    {
        string name = Path.GetFileNameWithoutExtension(romPathOrGameCode);
        return Path.Combine(StatesDirectory, $"{name}.st{slotIndex}");
    }

    /// <summary>
    /// Returns the per-ROM profile path for a given game code.
    /// </summary>
    public static string GetRomProfileFilePath(string gameCode)
    {
        return Path.Combine(ProfilesDirectory, $"{gameCode.Trim()}.json");
    }

    /// <summary>
    /// Auto-discovers common ROM directories across Windows, Linux, and Android.
    /// </summary>
    public static IReadOnlyList<string> DiscoverRomDirectories()
    {
        var discovered = new List<string> { RomsDirectory };

        if (OperatingSystem.IsWindows())
        {
            string userProfile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            string documents = Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments);
            string downloads = Path.Combine(userProfile, "Downloads");
            string desktop = Environment.GetFolderPath(Environment.SpecialFolder.Desktop);

            var candidates = new List<string>
            {
                Path.Combine(downloads, "NDS"),
                Path.Combine(downloads, "Nintendo DS"),
                Path.Combine(documents, "NDS"),
                Path.Combine(documents, "ROMs", "NDS"),
                Path.Combine(userProfile, "Emulation", "roms", "nds"),
                Path.Combine(userProfile, "Games", "ROMs", "NDS"),
                Path.Combine(desktop, "NDS")
            };

            try
            {
                foreach (var drv in DriveInfo.GetDrives())
                {
                    if (!drv.IsReady || (drv.DriveType != DriveType.Removable && drv.DriveType != DriveType.Fixed)) continue;
                    string root = drv.RootDirectory.FullName;
                    candidates.Add(Path.Combine(root, "ROMs", "NDS"));
                    candidates.Add(Path.Combine(root, "Games", "NDS"));
                    candidates.Add(Path.Combine(root, "NDS"));
                    if (drv.DriveType == DriveType.Removable)
                    {
                        candidates.Add(Path.Combine(root, "ROMs"));
                        candidates.Add(Path.Combine(root, "Games"));
                    }
                }
            }
            catch
            {
            }

            foreach (string candidate in candidates)
            {
                if (Directory.Exists(candidate) && !discovered.Contains(candidate, StringComparer.OrdinalIgnoreCase))
                {
                    discovered.Add(candidate);
                }
            }
        }
        else if (OperatingSystem.IsAndroid())
        {
            string[] androidCandidates =
            [
                "/storage/emulated/0/Download/NDS",
                "/storage/emulated/0/Download",
                "/storage/emulated/0/ROMs/NDS",
                "/storage/emulated/0/Roms/nds"
            ];

            foreach (string candidate in androidCandidates)
            {
                if (Directory.Exists(candidate) && !discovered.Contains(candidate, StringComparer.Ordinal))
                {
                    discovered.Add(candidate);
                }
            }
        }
        else if (OperatingSystem.IsLinux() || OperatingSystem.IsMacOS())
        {
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            string[] unixCandidates =
            [
                Path.Combine(home, "Games", "ROMs", "NDS"),
                Path.Combine(home, "ROMs", "NDS"),
                Path.Combine(home, "Downloads", "NDS")
            ];

            foreach (string candidate in unixCandidates)
            {
                if (Directory.Exists(candidate) && !discovered.Contains(candidate, StringComparer.Ordinal))
                {
                    discovered.Add(candidate);
                }
            }
        }

        return discovered;
    }

    private static string ResolveRootDirectory()
    {
        if (OperatingSystem.IsAndroid())
        {
            return AndroidStorageRoot;
        }

        string baseDirectory = AppContext.BaseDirectory;
        if (File.Exists(Path.Combine(baseDirectory, ".portable")))
        {
            return Path.Combine(baseDirectory, "data");
        }

        string portableMarker = Path.Combine(baseDirectory, PortableMarkerFileName);
        if (File.Exists(portableMarker))
        {
            return baseDirectory;
        }

        if (OperatingSystem.IsWindows())
        {
            string appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            return Path.Combine(appData, AppFolderName);
        }

        if (OperatingSystem.IsLinux())
        {
            string? xdgConfig = Environment.GetEnvironmentVariable("XDG_CONFIG_HOME");
            if (!string.IsNullOrWhiteSpace(xdgConfig))
            {
                return Path.Combine(xdgConfig, AppFolderName);
            }
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            return Path.Combine(home, ".config", AppFolderName);
        }

        if (OperatingSystem.IsMacOS())
        {
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            return Path.Combine(home, "Library", "Application Support", AppFolderName);
        }

        return Path.Combine(baseDirectory, AppFolderName);
    }
}
