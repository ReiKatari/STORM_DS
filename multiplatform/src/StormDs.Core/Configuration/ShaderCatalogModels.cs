// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System.Text.Json;
using System.Text.Json.Serialization;

namespace StormDs.Core.Configuration;

public sealed class ShaderCatalogDocument
{
    [JsonPropertyName("version")]
    public int Version { get; set; }

    [JsonPropertyName("shaders")]
    public List<ShaderCatalogEntry> Shaders { get; set; } = [];
}

public sealed class ShaderCatalogEntry
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = string.Empty;

    [JsonPropertyName("name")]
    public string Name { get; set; } = string.Empty;

    [JsonPropertyName("group")]
    public string Group { get; set; } = string.Empty;

    [JsonPropertyName("category")]
    public string Category { get; set; } = string.Empty;

    [JsonPropertyName("presetPath")]
    public string PresetPath { get; set; } = string.Empty;

    [JsonPropertyName("slangpFallback")]
    public string SlangpFallback { get; set; } = string.Empty;

    [JsonPropertyName("file")]
    public string File { get; set; } = string.Empty;

    [JsonPropertyName("desc_ru")]
    public string DescRu { get; set; } = string.Empty;

    [JsonPropertyName("desc_en")]
    public string DescEn { get; set; } = string.Empty;

    [JsonPropertyName("featured")]
    public bool Featured { get; set; }

    public string GetEffectivePath()
    {
        if (!string.IsNullOrWhiteSpace(PresetPath)) return PresetPath;
        if (!string.IsNullOrWhiteSpace(SlangpFallback)) return SlangpFallback;
        return File;
    }
}

public static class ShaderCatalogLoader
{
    private static List<ShaderCatalogEntry>? s_cached;

    public static string NormalizePresetPath(string? path)
    {
        if (string.IsNullOrWhiteSpace(path)) return string.Empty;
        string clean = path.Trim().Replace('\\', '/');
        while (clean.StartsWith("./", StringComparison.Ordinal))
        {
            clean = clean[2..];
        }
        return clean.TrimStart('/').ToLowerInvariant();
    }

    public static List<ShaderCatalogEntry> Deduplicate(IEnumerable<ShaderCatalogEntry> entries)
    {
        var seenIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var seenPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var result = new List<ShaderCatalogEntry>();
        foreach (var entry in entries)
        {
            if (string.IsNullOrWhiteSpace(entry.Id) || !seenIds.Add(entry.Id.Trim())) continue;
            string normPath = NormalizePresetPath(entry.GetEffectivePath());
            if (!string.IsNullOrEmpty(normPath) && !seenPaths.Add(normPath)) continue;
            result.Add(entry);
        }
        return result;
    }

    public static IReadOnlyList<ShaderCatalogEntry> LoadCatalog()
    {
        if (s_cached != null) return s_cached;

        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "assets", "shaders", "shaders_catalog.json"),
            Path.Combine(Paths.StormDsPlatformPaths.ShadersDirectory, "shaders_catalog.json")
        ];

        foreach (string path in candidates)
        {
            if (!File.Exists(path)) continue;
            try
            {
                string json = File.ReadAllText(path).TrimStart();
                if (json.StartsWith('['))
                {
                    var list = JsonSerializer.Deserialize(json, StormDsJsonContext.Default.ListShaderCatalogEntry);
                    if (list is { Count: > 0 })
                    {
                        s_cached = Deduplicate(list);
                        return s_cached;
                    }
                }
                else
                {
                    var doc = JsonSerializer.Deserialize(json, StormDsJsonContext.Default.ShaderCatalogDocument);
                    if (doc?.Shaders is { Count: > 0 })
                    {
                        s_cached = Deduplicate(doc.Shaders);
                        return s_cached;
                    }
                }
            }
            catch
            {
            }
        }

        s_cached = [];
        return s_cached;
    }
}

public sealed class BezelCatalogEntry
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = string.Empty;

    [JsonPropertyName("system")]
    public string System { get; set; } = "NDS";

    [JsonPropertyName("variantStyle")]
    public string VariantStyle { get; set; } = string.Empty;

    [JsonPropertyName("title")]
    public string Title { get; set; } = string.Empty;

    [JsonPropertyName("assetFile")]
    public string AssetFile { get; set; } = string.Empty;

    [JsonPropertyName("portraitAssetFile")]
    public string PortraitAssetFile { get; set; } = string.Empty;

    [JsonPropertyName("cutLeft")]
    public int CutLeft { get; set; } = 275;

    [JsonPropertyName("cutTop")]
    public int CutTop { get; set; } = 56;

    [JsonPropertyName("cutRight")]
    public int CutRight { get; set; } = 1325;

    [JsonPropertyName("cutBottom")]
    public int CutBottom { get; set; } = 844;

    [JsonPropertyName("canvasW")]
    public int CanvasW { get; set; } = 1600;

    [JsonPropertyName("canvasH")]
    public int CanvasH { get; set; } = 900;

    [JsonPropertyName("portraitCutLeft")]
    public int PortraitCutLeft { get; set; } = 43;

    [JsonPropertyName("portraitCutTop")]
    public int PortraitCutTop { get; set; } = 272;

    [JsonPropertyName("portraitCutRight")]
    public int PortraitCutRight { get; set; } = 677;

    [JsonPropertyName("portraitCutBottom")]
    public int PortraitCutBottom { get; set; } = 748;

    [JsonPropertyName("portraitCanvasW")]
    public int PortraitCanvasW { get; set; } = 720;

    [JsonPropertyName("portraitCanvasH")]
    public int PortraitCanvasH { get; set; } = 1600;

    [JsonPropertyName("accentHex")]
    public string AccentHex { get; set; } = "#38BDF8";
}

public static class BezelCatalogLoader
{
    private static List<BezelCatalogEntry>? s_cached;

    public static IReadOnlyList<BezelCatalogEntry> LoadCatalog()
    {
        if (s_cached != null) return s_cached;

        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "assets", "bezels", "bezels_catalog.json"),
            Path.Combine(Paths.StormDsPlatformPaths.BezelsDirectory, "bezels_catalog.json")
        ];

        foreach (string path in candidates)
        {
            if (!File.Exists(path)) continue;
            try
            {
                string json = File.ReadAllText(path);
                var list = JsonSerializer.Deserialize(json, StormDsJsonContext.Default.ListBezelCatalogEntry);
                if (list is { Count: > 0 })
                {
                    s_cached = list;
                    return s_cached;
                }
            }
            catch
            {
            }
        }

        s_cached = [];
        return s_cached;
    }

    public static BezelCatalogEntry? FindById(string? idOrLegacy)
    {
        string normalized = StormDsAppConfig.NormalizeBezelStyle(idOrLegacy);
        var list = LoadCatalog();
        return list.FirstOrDefault(b => string.Equals(b.Id, normalized, StringComparison.OrdinalIgnoreCase))
            ?? list.FirstOrDefault();
    }

    public static string? ResolveBezelAssetPath(string? relativeAssetFile)
    {
        if (string.IsNullOrWhiteSpace(relativeAssetFile)) return null;
        string clean = relativeAssetFile.Replace('\\', '/');
        string fileName = clean.StartsWith("bezels/", StringComparison.OrdinalIgnoreCase)
            ? clean["bezels/".Length..]
            : clean;
        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "assets", "bezels", fileName),
            Path.Combine(Paths.StormDsPlatformPaths.BezelsDirectory, fileName)
        ];
        foreach (string c in candidates)
        {
            if (File.Exists(c)) return c;
        }
        return null;
    }
}
