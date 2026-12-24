// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System.Text.Json;
using StormDs.Core.Configuration;
using StormDs.Core.Paths;
using StormDs.Core.Subsystems;

namespace StormDs.Core.Library;

public enum RomFilter
{
    All = 0,
    NdsOnly = 1,
    DsiEnhanced = 2,
    DsiWare = 3,
    Favorites = 4,
    WithAchievements = 5,
    Pokewalker = 6,
    RecentlyPlayed = 7,
    Unplayed = 8,
    HasSaves = 9
}

public enum SortingMode
{
    Title = 0,
    RecentlyPlayed = 1,
    MostPlayed = 2,
    FileSize = 3,
    GameCode = 4,
    PlayTime = 5
}

/// <summary>
/// High-performance ROM library manager supporting recursive folder scanning, GameTDB cover art,
/// instantaneous in-memory filtering/sorting, play history tracking, and sub-second auto-selection.
/// </summary>
public sealed class RomLibraryService
{
    private readonly List<RomMetadataRecord> _roms = [];
    private readonly Dictionary<string, byte[]> _iconCache = new(StringComparer.OrdinalIgnoreCase);
    private readonly object _syncLock = new();

    public IReadOnlyList<RomMetadataRecord> AllRoms
    {
        get
        {
            lock (_syncLock) return _roms.ToList();
        }
    }

    public event Action? LibraryChanged;

    public RomLibraryService()
    {
        LoadCache();
    }

    private void LoadCache()
    {
        try
        {
            string cachePath = Path.Combine(StormDsPlatformPaths.CacheDirectory, "rom_library.json");
            if (!File.Exists(cachePath)) return;
            string json = File.ReadAllText(cachePath);
            var list = JsonSerializer.Deserialize(json, StormDsJsonContext.Default.ListRomMetadataRecord);
            if (list != null)
            {
                lock (_syncLock)
                {
                    _roms.Clear();
                    _roms.AddRange(list.Where(r => !r.IsCloudSgw && !string.IsNullOrWhiteSpace(r.FilePath) && File.Exists(r.FilePath)));
                }
            }
        }
        catch
        {
            // Ignore stale cache
        }
    }

    /// <summary>
    /// Scans discovered ROM directories asynchronously, updating the in-memory catalog and disk cache.
    /// </summary>
    public async Task ScanDirectoriesAsync(IEnumerable<string>? customPaths = null, CancellationToken cancellationToken = default)
    {
        var scanPaths = customPaths?.ToList() ?? StormDsPlatformPaths.DiscoverRomDirectories().ToList();
        var discovered = new List<RomMetadataRecord>();
        var seenPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        await Task.Run(() =>
        {
            foreach (string dir in scanPaths)
            {
                if (cancellationToken.IsCancellationRequested) break;
                if (!Directory.Exists(dir)) continue;

                try
                {
                    var files = Directory.EnumerateFiles(dir, "*.*", SearchOption.AllDirectories)
                        .Where(f => IsSupportedRomExtension(f));

                    foreach (string file in files)
                    {
                        if (cancellationToken.IsCancellationRequested) break;
                        string canonicalPath;
                        try
                        {
                            canonicalPath = Path.GetFullPath(file);
                        }
                        catch
                        {
                            canonicalPath = file;
                        }
                        if (!seenPaths.Add(canonicalPath))
                        {
                            continue;
                        }
                        try
                        {
                            var record = NdsCartridgeParser.ParseFile(canonicalPath, out byte[]? iconBgra);
                            if (record != null)
                            {
                                discovered.Add(record);
                                if (iconBgra != null && !string.IsNullOrWhiteSpace(record.GameCode))
                                {
                                    lock (_syncLock)
                                    {
                                        _iconCache[record.GameCode] = iconBgra;
                                        SaveIconToDisk(record.GameCode, iconBgra);
                                    }
                                }
                            }
                        }
                        catch (Exception ex)
                        {
                            Console.Error.WriteLine($"[RomLibraryService] Notice: Skipping {file}: {ex.Message}");
                        }
                    }
                }
                catch (Exception ex)
                {
                    Console.Error.WriteLine($"[RomLibraryService] Notice: Error scanning directory {dir}: {ex.Message}");
                }
            }
        }, cancellationToken);

        lock (_syncLock)
        {
            // Preserve play history on rescan (safe against duplicate FilePath keys in legacy caches)
            var existingMap = _roms
                .Where(r => !string.IsNullOrWhiteSpace(r.FilePath))
                .GroupBy(r => r.FilePath, StringComparer.OrdinalIgnoreCase)
                .ToDictionary(g => g.Key, g => g.First(), StringComparer.OrdinalIgnoreCase);
            foreach (var item in discovered)
            {
                if (existingMap.TryGetValue(item.FilePath, out var existing))
                {
                    item.IsFavorite = existing.IsFavorite;
                    item.PlayCount = existing.PlayCount;
                    item.LastPlayedUtc = existing.LastPlayedUtc;
                    item.TotalPlayTimeSeconds = existing.TotalPlayTimeSeconds;
                }
            }

            _roms.Clear();
            _roms.AddRange(discovered);
        }

        SaveCache();
        LibraryChanged?.Invoke();
    }

    /// <summary>
    /// Filters and sorts ROMs based on active criteria and search query.
    /// </summary>
    public IReadOnlyList<RomMetadataRecord> Query(
        string searchQuery = "",
        RomFilter filter = RomFilter.All,
        SortingMode sorting = SortingMode.Title,
        string preferredLang = "en",
        string? modFilter = null)
    {
        IEnumerable<RomMetadataRecord> query;
        lock (_syncLock)
        {
            query = _roms.ToList();
        }

        // 1. Filter
        query = filter switch
        {
            RomFilter.NdsOnly => query.Where(r => r.UnitCode == NdsUnitCode.Nds),
            RomFilter.DsiEnhanced => query.Where(r => r.UnitCode == NdsUnitCode.DsiEnhanced),
            RomFilter.DsiWare => query.Where(r => r.UnitCode == NdsUnitCode.DsiWare),
            RomFilter.Pokewalker => query.Where(r => PokewalkerService.IsPokewalkerRom(r.GameCode, r.TitleEnglish, r.FileName)),
            RomFilter.Favorites => query.Where(r => r.IsFavorite),
            RomFilter.WithAchievements => query.Where(r => !string.IsNullOrWhiteSpace(r.GameCode)),
            RomFilter.RecentlyPlayed => query.Where(r => r.PlayCount > 0 || r.LastPlayedUtc.HasValue),
            RomFilter.Unplayed => query.Where(r => r.PlayCount == 0 && !r.LastPlayedUtc.HasValue),
            RomFilter.HasSaves => query.Where(HasRomSaveFile),
            _ => query
        };

        // 1b. MOD Filter
        if (!string.IsNullOrWhiteSpace(modFilter))
        {
            query = query.Where(r => RomModTagExtractor.MatchesModFilter(RomModTagExtractor.ExtractModTags(r), modFilter));
        }

        // 2. Search query
        if (!string.IsNullOrWhiteSpace(searchQuery))
        {
            string q = searchQuery.Trim();
            query = query.Where(r =>
                r.GetDisplayTitle(preferredLang).Contains(q, StringComparison.OrdinalIgnoreCase) ||
                r.GameCode.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                r.FileName.Contains(q, StringComparison.OrdinalIgnoreCase));
        }

        // 3. Sort
        query = sorting switch
        {
            SortingMode.Title => query.OrderBy(r => r.GetDisplayTitle(preferredLang), StringComparer.OrdinalIgnoreCase),
            SortingMode.RecentlyPlayed => query.OrderByDescending(r => r.LastPlayedUtc ?? DateTime.MinValue),
            SortingMode.MostPlayed => query.OrderByDescending(r => r.PlayCount),
            SortingMode.FileSize => query.OrderByDescending(r => r.FileSizeBytes),
            SortingMode.GameCode => query.OrderBy(r => r.GameCode, StringComparer.OrdinalIgnoreCase),
            SortingMode.PlayTime => query.OrderByDescending(r => r.TotalPlayTimeSeconds).ThenByDescending(r => r.PlayCount),
            _ => query.OrderBy(r => r.GetDisplayTitle(preferredLang), StringComparer.OrdinalIgnoreCase)
        };

        return query.ToList();
    }

    public (int TotalModCount, IReadOnlyList<(string Tag, int Count)> Options) GetAvailableModOptions()
    {
        List<RomMetadataRecord> snapshot;
        lock (_syncLock)
        {
            snapshot = _roms.ToList();
        }

        int totalModCount = 0;
        var counts = new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
        foreach (var rom in snapshot)
        {
            var tags = RomModTagExtractor.ExtractModTags(rom);
            if (tags.Count == 0) continue;
            totalModCount++;
            foreach (var tag in tags)
            {
                counts[tag] = counts.TryGetValue(tag, out int c) ? c + 1 : 1;
            }
        }

        return (totalModCount, RomModTagExtractor.SortModFilterOptions(counts));
    }

    /// <summary>
    /// Selects the first or last-played ROM in under 1 second per Law 21.
    /// </summary>
    public RomMetadataRecord? AutoSelectFirstRom()
    {
        lock (_syncLock)
        {
            if (_roms.Count == 0) return null;

            // Prefer last played
            var lastPlayed = _roms.Where(r => r.LastPlayedUtc.HasValue)
                .OrderByDescending(r => r.LastPlayedUtc)
                .FirstOrDefault();

            if (lastPlayed != null) return lastPlayed;

            // Otherwise first favorite or first by title
            var favorite = _roms.FirstOrDefault(r => r.IsFavorite);
            if (favorite != null) return favorite;

            return _roms.OrderBy(r => r.GetDisplayTitle()).FirstOrDefault();
        }
    }

    /// <summary>
    /// Retrieves cached 128x128 BGRA cartridge icon for a game code.
    /// </summary>
    public byte[]? GetIconBgra128(string gameCode)
    {
        if (string.IsNullOrWhiteSpace(gameCode)) return null;

        lock (_syncLock)
        {
            if (_iconCache.TryGetValue(gameCode, out var cached))
            {
                return cached;
            }
        }

        string diskPath = Path.Combine(StormDsPlatformPaths.CacheDirectory, "icons", $"{gameCode}.bgra");
        if (File.Exists(diskPath))
        {
            try
            {
                byte[] bytes = File.ReadAllBytes(diskPath);
                if (bytes.Length == 128 * 128 * 4)
                {
                    lock (_syncLock)
                    {
                        _iconCache[gameCode] = bytes;
                    }
                    return bytes;
                }
            }
            catch
            {
                // Ignore corrupt icon on disk
            }
        }

        return null;
    }

    public void RecordGamePlayed(string gameCodeOrPath)
    {
        lock (_syncLock)
        {
            var match = _roms.FirstOrDefault(r =>
                string.Equals(r.FilePath, gameCodeOrPath, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(r.GameCode, gameCodeOrPath, StringComparison.OrdinalIgnoreCase));

            if (match != null)
            {
                match.PlayCount++;
                match.LastPlayedUtc = DateTime.UtcNow;
                SaveCache();
            }
        }
    }

    public void ToggleFavorite(string gameCodeOrPath)
    {
        lock (_syncLock)
        {
            var match = _roms.FirstOrDefault(r =>
                string.Equals(r.FilePath, gameCodeOrPath, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(r.GameCode, gameCodeOrPath, StringComparison.OrdinalIgnoreCase));

            if (match != null)
            {
                match.IsFavorite = !match.IsFavorite;
                SaveCache();
                LibraryChanged?.Invoke();
            }
        }
    }

    private static bool IsSupportedRomExtension(string filePath)
    {
        string ext = Path.GetExtension(filePath).ToLowerInvariant();
        return ext is ".nds" or ".srl" or ".dsi" or ".ids" or ".app" or ".zip" or ".ndz" or ".7z" or ".rar";
    }

    private void SaveIconToDisk(string gameCode, byte[] iconBgra)
    {
        try
        {
            string dir = Path.Combine(StormDsPlatformPaths.CacheDirectory, "icons");
            Directory.CreateDirectory(dir);
            string file = Path.Combine(dir, $"{gameCode}.bgra");
            File.WriteAllBytes(file, iconBgra);
        }
        catch
        {
            // Non-critical cache write failure
        }
    }

    private static bool HasRomSaveFile(RomMetadataRecord r)
    {
        string saveKey = !string.IsNullOrWhiteSpace(r.GameCode)
            ? r.GameCode.Trim()
            : Path.GetFileNameWithoutExtension(r.FilePath);
        if (File.Exists(StormDsPlatformPaths.GetSaveFilePath(saveKey))) return true;
        string besideRom = Path.ChangeExtension(r.FilePath, ".sav");
        return File.Exists(besideRom);
    }

    public void SaveCache()
    {
        try
        {
            string cachePath = Path.Combine(StormDsPlatformPaths.CacheDirectory, "rom_library.json");
            Directory.CreateDirectory(StormDsPlatformPaths.CacheDirectory);
            lock (_syncLock)
            {
                var localOnly = _roms.Where(r => !r.IsCloudSgw).ToList();
                string json = JsonSerializer.Serialize(localOnly, StormDsJsonContext.Default.ListRomMetadataRecord);
                File.WriteAllText(cachePath, json);
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[RomLibraryService] Notice: Cache write error: {ex.Message}");
        }
    }

    public bool DeleteRom(RomMetadataRecord rom, bool deleteFromDisk = true)
    {
        if (rom == null || rom.IsCloudSgw || string.IsNullOrWhiteSpace(rom.FilePath))
        {
            return false;
        }

        try
        {
            if (deleteFromDisk && File.Exists(rom.FilePath))
            {
                File.Delete(rom.FilePath);
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[RomLibraryService] Error deleting ROM file '{rom.FilePath}': {ex.Message}");
            return false;
        }

        bool removed;
        lock (_syncLock)
        {
            removed = _roms.RemoveAll(r => !r.IsCloudSgw && string.Equals(r.FilePath, rom.FilePath, StringComparison.OrdinalIgnoreCase)) > 0;
        }
        if (removed)
        {
            SaveCache();
            LibraryChanged?.Invoke();
        }
        return true;
    }

    public RomMetadataRecord? ImportSingleRomFile(string filePath)
    {
        try
        {
            var meta = NdsCartridgeParser.ParseFile(filePath, out _);
            if (meta != null)
            {
                bool added = false;
                lock (_syncLock)
                {
                    if (!_roms.Any(r => string.Equals(r.FilePath, filePath, StringComparison.OrdinalIgnoreCase)))
                    {
                        _roms.Add(meta);
                        added = true;
                    }
                }
                if (added)
                {
                    SaveCache();
                    LibraryChanged?.Invoke();
                }
                return meta;
            }
        }
        catch
        {
        }
        return null;
    }
}
