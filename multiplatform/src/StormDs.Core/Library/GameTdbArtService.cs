// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System.Text.Json;
using System.Text.RegularExpressions;
using StormDs.Core.Paths;

namespace StormDs.Core.Library;

public enum CoverArtType
{
    Cover2D = 0,
    Cover3D = 1
}

/// <summary>
/// Asynchronous service for resolving and caching official 2D and 3D Nintendo DS/DSi/DSiWare cover art
/// from GameTDB, Libretro Thumbnails (via boxart_index or sanitized direct CDN URLs), and SGW coverUrl fallback.
/// </summary>
public sealed class GameTdbArtService
{
    private const string RepoDs = "Nintendo_-_Nintendo_DS";
    private const string RepoDsi = "Nintendo_-_Nintendo_DSi";
    private const string LibretroNameDs = "Nintendo%20-%20Nintendo%20DS";
    private const string LibretroNameDsi = "Nintendo%20-%20Nintendo%20DSi";
    private static readonly string[] Regions = ["US", "EN", "JA", "FR", "DE", "IT", "ES", "ZH", "KO", "RU"];
    private static readonly string[] LibretroRegions = ["(USA)", "(Europe)", "(USA, Europe)", "(World)", "(Japan)"];
    private static readonly Regex ParensOrBracketsRegex = new(@"\[[^\]]*\]|\([^)]*\)", RegexOptions.Compiled);
    private static readonly Regex MultiSpaceRegex = new(@"\s+", RegexOptions.Compiled);

    private readonly HttpClient _httpClient;
    private readonly SemaphoreSlim _indexLock = new(1, 1);
    private Dictionary<string, (string Repo, string EncodedName)>? _boxartIndex;

    public GameTdbArtService(HttpClient? httpClient = null)
    {
        _httpClient = httpClient ?? new HttpClient { Timeout = TimeSpan.FromSeconds(8) };
    }

    public static string MapPlatformToLibretroRepo(string? platformName)
    {
        string norm = (platformName ?? string.Empty).Trim().ToLowerInvariant();
        return norm switch
        {
            "nintendo dsi" or "dsi" or "nintendo dsiware" or "dsiware" => RepoDsi,
            _ => RepoDs
        };
    }

    public static string GetLibretroRepoForUnitCode(NdsUnitCode unitCode)
    {
        return unitCode == NdsUnitCode.DsiWare ? RepoDsi : RepoDs;
    }

    /// <summary>
    /// Sanitizes '&' -> '_' and '*/:?<>|' -> '_' per Libretro thumbnail filename rules before URL encoding.
    /// </summary>
    public static string SanitizeLibretroFileName(string rawTitle)
    {
        if (string.IsNullOrWhiteSpace(rawTitle)) return string.Empty;
        return rawTitle
            .Replace('&', '_')
            .Replace('*', '_')
            .Replace('/', '_')
            .Replace(':', '_')
            .Replace('?', '_')
            .Replace('<', '_')
            .Replace('>', '_')
            .Replace('|', '_')
            .Trim();
    }

    /// <summary>
    /// Returns the local cached path to the cover image, downloading it from GameTDB, Libretro, or SGW fallback if necessary.
    /// </summary>
    public Task<string?> GetOrDownloadCoverAsync(
        string gameCode,
        CoverArtType type = CoverArtType.Cover2D,
        CancellationToken cancellationToken = default)
    {
        return GetOrDownloadCoverAsync(
            gameCode: gameCode,
            title: null,
            unitCode: NdsUnitCode.Nds,
            sgwCoverUrl: null,
            type: type,
            cancellationToken: cancellationToken);
    }

    public async Task<string?> GetOrDownloadCoverAsync(
        string gameCode,
        string? title,
        NdsUnitCode unitCode = NdsUnitCode.Nds,
        string? sgwCoverUrl = null,
        CoverArtType type = CoverArtType.Cover2D,
        CancellationToken cancellationToken = default)
    {
        string cleanCode = (gameCode ?? string.Empty).Trim().ToUpperInvariant();
        string typeKey = type == CoverArtType.Cover3D ? "cover3D" : "coverM";
        string cacheKey = cleanCode.Length >= 3 ? cleanCode : NormalizeIndexKey(title ?? "cover");
        if (string.IsNullOrWhiteSpace(cacheKey)) return null;

        string localFileName = $"{cacheKey}_{typeKey}.png";
        string localPath = Path.Combine(StormDsPlatformPaths.CoversDirectory, localFileName);

        if (File.Exists(localPath) && new FileInfo(localPath).Length > 1024)
        {
            return localPath;
        }

        Directory.CreateDirectory(StormDsPlatformPaths.CoversDirectory);

        // 1. Standard GameTDB region URLs (only when valid 4-char code is present)
        if (cleanCode.Length >= 3)
        {
            foreach (string region in Regions)
            {
                if (cancellationToken.IsCancellationRequested) break;
                string url = $"https://art.gametdb.com/ds/{typeKey}/{region}/{cleanCode}.png";
                if (await TryDownloadImageAsync(url, localPath, cancellationToken))
                {
                    return localPath;
                }
            }
        }

        // 2. Libretro boxart_index lookup + sanitized direct Libretro CDN fallback
        if (!string.IsNullOrWhiteSpace(title))
        {
            string preferredRepo = GetLibretroRepoForUnitCode(unitCode);
            var index = await EnsureBoxartIndexAsync(cancellationToken);
            string normKey = NormalizeIndexKey(title);
            if (!string.IsNullOrEmpty(normKey) && index.TryGetValue($"{preferredRepo}|{normKey}", out var entry) ||
                (!string.IsNullOrEmpty(normKey) && index.TryGetValue($"ANY|{normKey}", out entry)))
            {
                foreach (string url in BuildLibretroCdnUrls(entry.Repo, entry.EncodedName))
                {
                    if (await TryDownloadImageAsync(url, localPath, cancellationToken))
                    {
                        return localPath;
                    }
                }
            }

            string sanitizedBase = SanitizeLibretroFileName(
                MultiSpaceRegex.Replace(ParensOrBracketsRegex.Replace(title, " "), " ").Trim());
            if (!string.IsNullOrWhiteSpace(sanitizedBase))
            {
                foreach (string regionSuffix in LibretroRegions)
                {
                    string encoded = Uri.EscapeDataString($"{sanitizedBase} {regionSuffix}.png");
                    foreach (string url in BuildLibretroCdnUrls(preferredRepo, encoded))
                    {
                        if (await TryDownloadImageAsync(url, localPath, cancellationToken))
                        {
                            return localPath;
                        }
                    }
                }
            }
        }

        // 3. SGW explicit coverUrl fallback
        if (!string.IsNullOrWhiteSpace(sgwCoverUrl) &&
            Uri.TryCreate(sgwCoverUrl.Trim(), UriKind.Absolute, out var sgwUri) &&
            (sgwUri.Scheme == Uri.UriSchemeHttp || sgwUri.Scheme == Uri.UriSchemeHttps))
        {
            if (await TryDownloadImageAsync(sgwUri.ToString(), localPath, cancellationToken))
            {
                return localPath;
            }
        }

        return null;
    }

    private async Task<bool> TryDownloadImageAsync(string url, string localPath, CancellationToken cancellationToken)
    {
        try
        {
            using var response = await _httpClient.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, cancellationToken);
            if (response.IsSuccessStatusCode)
            {
                byte[] data = await response.Content.ReadAsByteArrayAsync(cancellationToken);
                if (data.Length > 1024)
                {
                    await File.WriteAllBytesAsync(localPath, data, cancellationToken);
                    return true;
                }
            }
        }
        catch
        {
            // Try next candidate URL
        }
        return false;
    }

    private static IEnumerable<string> BuildLibretroCdnUrls(string repo, string encodedFileName)
    {
        string libretroName = repo == RepoDsi ? LibretroNameDsi : LibretroNameDs;
        yield return $"https://cdn.jsdelivr.net/gh/libretro-thumbnails/{repo}@master/Named_Boxarts/{encodedFileName}";
        yield return $"https://fastly.jsdelivr.net/gh/libretro-thumbnails/{repo}@master/Named_Boxarts/{encodedFileName}";
        yield return $"https://thumbnails.libretro.com/{libretroName}/Named_Boxarts/{encodedFileName}";
        yield return $"https://raw.githubusercontent.com/libretro-thumbnails/{repo}/master/Named_Boxarts/{encodedFileName}";
    }

    private async Task<Dictionary<string, (string Repo, string EncodedName)>> EnsureBoxartIndexAsync(CancellationToken ct)
    {
        if (_boxartIndex != null) return _boxartIndex;
        await _indexLock.WaitAsync(ct);
        try
        {
            if (_boxartIndex != null) return _boxartIndex;

            string indexPath = Path.Combine(StormDsPlatformPaths.CoversDirectory, "boxart_index.txt");
            var map = new Dictionary<string, (string Repo, string EncodedName)>(StringComparer.OrdinalIgnoreCase);

            if (File.Exists(indexPath) && DateTime.UtcNow - File.GetLastWriteTimeUtc(indexPath) < TimeSpan.FromDays(30))
            {
                ParseIndexLines(await File.ReadAllLinesAsync(indexPath, ct), map);
                if (map.Count > 0)
                {
                    _boxartIndex = map;
                    return map;
                }
            }

            var lines = new List<string>();
            await FetchRepoIndexAsync(RepoDs, lines, ct);
            await FetchRepoIndexAsync(RepoDsi, lines, ct);
            if (lines.Count > 0)
            {
                await File.WriteAllLinesAsync(indexPath, lines, ct);
                ParseIndexLines(lines, map);
            }

            _boxartIndex = map;
            return map;
        }
        catch
        {
            return _boxartIndex ?? [];
        }
        finally
        {
            _indexLock.Release();
        }
    }

    private async Task FetchRepoIndexAsync(string repo, List<string> lines, CancellationToken ct)
    {
        string flatUrl = $"https://data.jsdelivr.com/v1/package/gh/libretro-thumbnails/{repo}@master/flat";
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, flatUrl);
            req.Headers.TryAddWithoutValidation("User-Agent", $"STORM-DS/{Localization.StormDsLoc.AppVersion}");
            using var resp = await _httpClient.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return;
            await using var stream = await resp.Content.ReadAsStreamAsync(ct);
            using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct);
            if (!doc.RootElement.TryGetProperty("files", out var files) || files.ValueKind != JsonValueKind.Array) return;
            foreach (var item in files.EnumerateArray())
            {
                if (!item.TryGetProperty("name", out var nameEl)) continue;
                string raw = (nameEl.GetString() ?? string.Empty).TrimStart('/');
                if (!raw.StartsWith("Named_Boxarts/", StringComparison.OrdinalIgnoreCase) ||
                    !raw.EndsWith(".png", StringComparison.OrdinalIgnoreCase)) continue;
                string fileName = raw["Named_Boxarts/".Length..];
                if (string.IsNullOrWhiteSpace(fileName) || fileName.Contains('/')) continue;
                lines.Add($"{repo}\t{Uri.EscapeDataString(fileName)}");
            }
        }
        catch
        {
            // Non-fatal network error
        }
    }

    private static void ParseIndexLines(IEnumerable<string> lines, Dictionary<string, (string Repo, string EncodedName)> map)
    {
        foreach (string line in lines)
        {
            if (string.IsNullOrWhiteSpace(line)) continue;
            int tab = line.IndexOf('\t');
            if (tab <= 0) continue;
            string repo = line[..tab];
            string encoded = line[(tab + 1)..];
            string decoded = Uri.UnescapeDataString(encoded);
            int extIdx = decoded.LastIndexOf(".png", StringComparison.OrdinalIgnoreCase);
            string stem = extIdx > 0 ? decoded[..extIdx] : decoded;
            int parenIdx = stem.IndexOf(" (", StringComparison.Ordinal);
            if (parenIdx > 0) stem = stem[..parenIdx];
            string norm = NormalizeIndexKey(stem);
            if (string.IsNullOrEmpty(norm)) continue;
            map.TryAdd($"{repo}|{norm}", (repo, encoded));
            map.TryAdd($"ANY|{norm}", (repo, encoded));
        }
    }

    private static string NormalizeIndexKey(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        string cleaned = ParensOrBracketsRegex.Replace(raw, " ").ToLowerInvariant().Replace("&", " ");
        Span<char> buf = stackalloc char[cleaned.Length];
        int len = 0;
        bool lastSpace = true;
        foreach (char ch in cleaned)
        {
            if (char.IsLetterOrDigit(ch))
            {
                buf[len++] = ch;
                lastSpace = false;
            }
            else if (!lastSpace)
            {
                buf[len++] = ' ';
                lastSpace = true;
            }
        }
        if (len > 0 && buf[len - 1] == ' ') len--;
        return new string(buf[..len]);
    }
}
