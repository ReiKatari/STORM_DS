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

    [JsonPropertyName("category")]
    public string Category { get; set; } = string.Empty;

    [JsonPropertyName("file")]
    public string File { get; set; } = string.Empty;

    [JsonPropertyName("desc_ru")]
    public string DescRu { get; set; } = string.Empty;

    [JsonPropertyName("desc_en")]
    public string DescEn { get; set; } = string.Empty;

    [JsonPropertyName("featured")]
    public bool Featured { get; set; }
}

public static class ShaderCatalogLoader
{
    private static List<ShaderCatalogEntry>? s_cached;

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
                string json = File.ReadAllText(path);
                var doc = JsonSerializer.Deserialize(json, StormDsJsonContext.Default.ShaderCatalogDocument);
                if (doc?.Shaders is { Count: > 0 })
                {
                    s_cached = doc.Shaders;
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
}
