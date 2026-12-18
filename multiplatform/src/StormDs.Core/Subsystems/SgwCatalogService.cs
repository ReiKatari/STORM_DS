// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using StormDs.Core.Configuration;
using StormDs.Core.Library;
using StormDs.Core.Paths;

namespace StormDs.Core.Subsystems;

public sealed class SgwCatalogEntry
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = string.Empty;

    [JsonPropertyName("title")]
    public string Title { get; set; } = string.Empty;

    [JsonPropertyName("platform")]
    public string Platform { get; set; } = "Nintendo DS";

    [JsonPropertyName("gameCode")]
    public string GameCode { get; set; } = string.Empty;

    [JsonPropertyName("region")]
    public string Region { get; set; } = string.Empty;

    [JsonPropertyName("version")]
    public string Version { get; set; } = string.Empty;

    [JsonPropertyName("coverUrl")]
    public string CoverUrl { get; set; } = string.Empty;

    [JsonPropertyName("downloadUrl")]
    public string DownloadUrl { get; set; } = string.Empty;

    [JsonPropertyName("fileSizeBytes")]
    public long FileSizeBytes { get; set; }

    [JsonPropertyName("author")]
    public string Author { get; set; } = "STORM TEAM";

    [JsonPropertyName("hasTranslation")]
    public bool HasTranslation { get; set; }
}

/// <summary>
/// Provides STORM GAMES WORLD catalog browsing, offline cache fallback, and transparent LRU
/// streaming into cacheDir/sgw_stream_cache (max 6 files / 512 MB) for Direct Play.
/// </summary>
public sealed class SgwCatalogService
{
    private const int MaxStreamCacheFiles = 6;
    private const long MaxStreamCacheBytes = 512L * 1024 * 1024;
    private const string CatalogEndpoint = "https://stormgamesworld.ru/api/translations?platform=nds";

    private static readonly HttpClient s_http = new()
    {
        Timeout = TimeSpan.FromSeconds(18)
    };

    private List<SgwCatalogEntry> _cachedEntries = [];

    static SgwCatalogService()
    {
        s_http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM-DS/9.8.2");
    }

    public IReadOnlyList<SgwCatalogEntry> CachedEntries => _cachedEntries;

    public async Task<IReadOnlyList<SgwCatalogEntry>> FetchCatalogAsync(CancellationToken ct = default)
    {
        string cacheFile = Path.Combine(StormDsPlatformPaths.CacheDirectory, "sgw_catalog_ds.json");
        try
        {
            using var resp = await s_http.GetAsync(CatalogEndpoint, ct).ConfigureAwait(false);
            if (resp.IsSuccessStatusCode)
            {
                string json = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                var parsed = ParseCatalogJson(json);
                if (parsed.Count > 0)
                {
                    _cachedEntries = parsed;
                    try
                    {
                        Directory.CreateDirectory(StormDsPlatformPaths.CacheDirectory);
                        File.WriteAllText(cacheFile, JsonSerializer.Serialize(parsed, StormDsJsonContext.Default.ListSgwCatalogEntry));
                    }
                    catch
                    {
                    }
                    return _cachedEntries;
                }
            }
        }
        catch
        {
        }

        if (_cachedEntries.Count == 0 && File.Exists(cacheFile))
        {
            try
            {
                string cachedJson = File.ReadAllText(cacheFile);
                var parsed = ParseCatalogJson(cachedJson);
                if (parsed.Count > 0) _cachedEntries = parsed;
            }
            catch
            {
            }
        }

        return _cachedEntries;
    }

    public IReadOnlyList<RomMetadataRecord> BuildCloudRomRecords(IReadOnlyList<RomMetadataRecord> localRoms)
    {
        if (_cachedEntries.Count == 0) return [];
        var existingCodes = new HashSet<string>(
            localRoms.Where(r => !string.IsNullOrWhiteSpace(r.GameCode)).Select(r => r.GameCode.Trim()),
            StringComparer.OrdinalIgnoreCase);

        var list = new List<RomMetadataRecord>();
        foreach (var entry in _cachedEntries)
        {
            if (string.IsNullOrWhiteSpace(entry.DownloadUrl)) continue;
            if (!string.IsNullOrWhiteSpace(entry.GameCode) && existingCodes.Contains(entry.GameCode.Trim()))
            {
                continue;
            }
            list.Add(ToCloudRecord(entry));
        }
        return list;
    }

    public static RomMetadataRecord ToCloudRecord(SgwCatalogEntry entry)
    {
        NdsUnitCode unit = entry.Platform.Contains("DSiWare", StringComparison.OrdinalIgnoreCase)
            ? NdsUnitCode.DsiWare
            : (entry.Platform.Contains("DSi", StringComparison.OrdinalIgnoreCase) ? NdsUnitCode.DsiEnhanced : NdsUnitCode.Nds);

        return new RomMetadataRecord
        {
            FilePath = $"sgw://{entry.Id}",
            FileName = $"{SanitizeFileName(entry.Title)}.nds",
            FileSizeBytes = entry.FileSizeBytes,
            GameCode = entry.GameCode ?? string.Empty,
            HeaderTitle = entry.Title ?? string.Empty,
            TitleEnglish = entry.Title ?? string.Empty,
            UnitCode = unit,
            IsCloudSgw = true,
            SgwEntryId = entry.Id,
            SgwCoverUrl = entry.CoverUrl,
            SgwDownloadUrl = entry.DownloadUrl,
            SgwPlatform = entry.Platform
        };
    }

    public async Task<string?> StreamToCacheAsync(RomMetadataRecord cloudRom, CancellationToken ct = default)
    {
        if (!cloudRom.IsCloudSgw || string.IsNullOrWhiteSpace(cloudRom.SgwDownloadUrl))
        {
            return File.Exists(cloudRom.FilePath) ? cloudRom.FilePath : null;
        }

        string dir = StormDsPlatformPaths.SgwStreamCacheDirectory;
        Directory.CreateDirectory(dir);
        string ext = GuessExtension(cloudRom.SgwDownloadUrl);
        string keyHash = Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(cloudRom.SgwEntryId + "|" + cloudRom.SgwDownloadUrl))).Substring(0, 16);
        string targetPath = Path.Combine(dir, $"{SanitizeFileName(cloudRom.TitleEnglish)}_{keyHash}{ext}");

        if (File.Exists(targetPath) && new FileInfo(targetPath).Length > 512)
        {
            try { File.SetLastAccessTimeUtc(targetPath, DateTime.UtcNow); } catch { }
            return targetPath;
        }

        EvictLruIfNeeded(dir);

        string tmpPath = targetPath + ".part";
        try
        {
            using var resp = await s_http.GetAsync(cloudRom.SgwDownloadUrl, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            resp.EnsureSuccessStatusCode();
            await using (var src = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false))
            await using (var dst = File.Create(tmpPath))
            {
                await src.CopyToAsync(dst, ct).ConfigureAwait(false);
            }
            if (File.Exists(targetPath)) File.Delete(targetPath);
            File.Move(tmpPath, targetPath);
            EvictLruIfNeeded(dir);
            return targetPath;
        }
        catch
        {
            try { if (File.Exists(tmpPath)) File.Delete(tmpPath); } catch { }
            return null;
        }
    }

    private static List<SgwCatalogEntry> ParseCatalogJson(string json)
    {
        var result = new List<SgwCatalogEntry>();
        if (string.IsNullOrWhiteSpace(json)) return result;
        try
        {
            string trimmed = json.TrimStart();
            if (trimmed.StartsWith('['))
            {
                var direct = JsonSerializer.Deserialize(trimmed, StormDsJsonContext.Default.ListSgwCatalogEntry);
                if (direct != null) return direct.Where(IsNintendoDsPlatform).ToList();
            }
            using var doc = JsonDocument.Parse(trimmed);
            if (doc.RootElement.TryGetProperty("items", out var items) && items.ValueKind == JsonValueKind.Array ||
                doc.RootElement.TryGetProperty("games", out items) && items.ValueKind == JsonValueKind.Array ||
                doc.RootElement.TryGetProperty("data", out items) && items.ValueKind == JsonValueKind.Array)
            {
                foreach (var el in items.EnumerateArray())
                {
                    string region = el.TryGetProperty("region", out var pR) ? pR.GetString() ?? string.Empty : string.Empty;
                    if (string.IsNullOrWhiteSpace(region) && el.TryGetProperty("regionLabel", out var pRl))
                    {
                        region = pRl.GetString() ?? string.Empty;
                    }
                    if (string.IsNullOrWhiteSpace(region) && el.TryGetProperty("regions", out var pRegs) && pRegs.ValueKind == JsonValueKind.Array)
                    {
                        region = string.Join(", ", pRegs.EnumerateArray().Select(x => x.GetString()).Where(s => !string.IsNullOrWhiteSpace(s)));
                    }

                    string author = el.TryGetProperty("translator", out var pTr) ? pTr.GetString() ?? string.Empty : string.Empty;
                    if (string.IsNullOrWhiteSpace(author) && el.TryGetProperty("team", out var pTm)) author = pTm.GetString() ?? string.Empty;
                    if (string.IsNullOrWhiteSpace(author) && el.TryGetProperty("author", out var pAu)) author = pAu.GetString() ?? string.Empty;

                    bool hasTrans = el.TryGetProperty("hasTranslation", out var pHt) && pHt.ValueKind == JsonValueKind.True;

                    var e = new SgwCatalogEntry
                    {
                        Id = el.TryGetProperty("id", out var pId) ? pId.ToString() : string.Empty,
                        Title = el.TryGetProperty("title", out var pT) ? pT.GetString() ?? string.Empty : string.Empty,
                        Platform = el.TryGetProperty("platform", out var pP) ? pP.GetString() ?? "Nintendo DS" : "Nintendo DS",
                        GameCode = el.TryGetProperty("gameCode", out var pGc) ? pGc.GetString() ?? string.Empty : string.Empty,
                        Region = region,
                        Version = el.TryGetProperty("version", out var pV) ? pV.GetString() ?? string.Empty : string.Empty,
                        CoverUrl = el.TryGetProperty("coverUrl", out var pC) ? pC.GetString() ?? string.Empty : string.Empty,
                        DownloadUrl = el.TryGetProperty("downloadUrl", out var pD) ? pD.GetString() ?? string.Empty : string.Empty,
                        FileSizeBytes = el.TryGetProperty("fileSizeBytes", out var pS) && pS.TryGetInt64(out long sz) ? sz : 0L,
                        Author = string.IsNullOrWhiteSpace(author) ? string.Empty : author,
                        HasTranslation = hasTrans || !string.IsNullOrWhiteSpace(author)
                    };
                    if (IsNintendoDsPlatform(e)) result.Add(e);
                }
            }
        }
        catch
        {
        }
        return result;
    }

    private static bool IsNintendoDsPlatform(SgwCatalogEntry e)
    {
        if (string.IsNullOrWhiteSpace(e.Platform)) return true;
        return e.Platform.Contains("DS", StringComparison.OrdinalIgnoreCase) ||
               e.Platform.Contains("NDS", StringComparison.OrdinalIgnoreCase);
    }

    private static void EvictLruIfNeeded(string dir)
    {
        try
        {
            var files = new DirectoryInfo(dir).GetFiles()
                .Where(f => !f.Extension.Equals(".part", StringComparison.OrdinalIgnoreCase))
                .OrderBy(f => f.LastAccessTimeUtc)
                .ToList();
            long total = files.Sum(f => f.Length);
            while (files.Count >= MaxStreamCacheFiles || total > MaxStreamCacheBytes)
            {
                if (files.Count == 0) break;
                var oldest = files[0];
                total -= oldest.Length;
                files.RemoveAt(0);
                try { oldest.Delete(); } catch { }
            }
        }
        catch
        {
        }
    }

    private static string GuessExtension(string url)
    {
        if (url.Contains(".zip", StringComparison.OrdinalIgnoreCase)) return ".zip";
        if (url.Contains(".dsi", StringComparison.OrdinalIgnoreCase)) return ".dsi";
        if (url.Contains(".ndz", StringComparison.OrdinalIgnoreCase)) return ".ndz";
        return ".nds";
    }

    private static string SanitizeFileName(string name)
    {
        if (string.IsNullOrWhiteSpace(name)) return "sgw_game";
        var sb = new StringBuilder(name.Length);
        foreach (char ch in name)
        {
            sb.Append(Path.GetInvalidFileNameChars().Contains(ch) ? '_' : ch);
        }
        return sb.ToString().Trim();
    }
}
