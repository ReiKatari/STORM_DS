// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Globalization;
using System.IO.Compression;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using SkiaSharp;
using StormDs.Core.Paths;

namespace StormDs.UI.Views.Emulation;

/// <summary>
/// Universal RetroArch (.slangp / .glslp / .slang / .glsl / .zip) shader preset loader and GPU SkSL transpiler for Windows.
/// Supports dot.glsl, LCD grid, CRT aperture, LUT textures, #include resolution, and multi-pass filter chains via SkiaSharp SKRuntimeEffect,
/// with built-in SkSL fallback kernels when complex multi-pass GLSL presets use desktop-only extensions.
/// </summary>
public static partial class RetroArchSkslShaderEngine
{
    public sealed record ShaderPassSpec(
        string Path,
        bool FilterLinear,
        string ScaleTypeX,
        string ScaleTypeY,
        float ScaleX,
        float ScaleY,
        SKRuntimeEffect? Effect,
        Dictionary<string, float> Params,
        Dictionary<string, SKImage> Luts);

    private sealed record CachedPreset(
        DateTime LastWriteUtc,
        List<ShaderPassSpec> Passes);

    private static readonly object s_cacheLock = new();
    private static readonly Dictionary<string, CachedPreset> s_presetCache = new(StringComparer.OrdinalIgnoreCase);
    private static readonly Dictionary<string, SKRuntimeEffect?> s_builtinEffects = new(StringComparer.OrdinalIgnoreCase);

    public static string CustomShadersDirectory
    {
        get
        {
            string dir = Path.Combine(StormDsPlatformPaths.ShadersDirectory, "custom");
            Directory.CreateDirectory(dir);
            return dir;
        }
    }

    public static void InvalidateCache()
    {
        lock (s_cacheLock)
        {
            foreach (var preset in s_presetCache.Values)
            {
                foreach (var pass in preset.Passes)
                {
                    pass.Effect?.Dispose();
                    foreach (var lut in pass.Luts.Values)
                    {
                        lut.Dispose();
                    }
                }
            }
            s_presetCache.Clear();
        }
    }

    public static IReadOnlyList<string> GetSearchDirectories()
    {
        return
        [
            CustomShadersDirectory,
            StormDsPlatformPaths.ShadersDirectory,
            Path.Combine(AppContext.BaseDirectory, "assets", "shaders"),
            Path.Combine(AppContext.BaseDirectory, "shaders"),
            @"F:\STORM DS\multiplatform\assets\shaders",
        ];
    }

    public static string? ResolveShaderPath(string? presetOrPath)
    {
        if (string.IsNullOrWhiteSpace(presetOrPath)) return null;
        string trimmed = presetOrPath.Trim();
        if (File.Exists(trimmed)) return Path.GetFullPath(trimmed);

        string rel = trimmed.Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar);
        foreach (string dir in GetSearchDirectories())
        {
            if (string.IsNullOrWhiteSpace(dir) || !Directory.Exists(dir)) continue;
            string candidate = Path.GetFullPath(Path.Combine(dir, rel));
            if (File.Exists(candidate)) return candidate;
        }
        return null;
    }

    public static List<string> DiscoverCustomShaders()
    {
        var found = new List<string>();
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        if (!Directory.Exists(CustomShadersDirectory)) return found;

        foreach (string ext in new[] { "*.slangp", "*.glslp", "*.slang", "*.glsl" })
        {
            foreach (string f in Directory.EnumerateFiles(CustomShadersDirectory, ext, SearchOption.AllDirectories)
                .OrderBy(p => p, StringComparer.OrdinalIgnoreCase))
            {
                string full = Path.GetFullPath(f);
                if (seen.Add(full))
                {
                    found.Add(full);
                }
            }
        }
        return found;
    }

    public static List<string> DiscoverAllShaders()
    {
        var found = new List<string>();
        var seenPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var seenBundledNames = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (string d in GetSearchDirectories())
        {
            if (!Directory.Exists(d)) continue;
            bool isCustom = string.Equals(d, CustomShadersDirectory, StringComparison.OrdinalIgnoreCase);
            const SearchOption opt = SearchOption.AllDirectories;

            foreach (string ext in new[] { "*.slangp", "*.glslp" })
            {
                foreach (string f in Directory.EnumerateFiles(d, ext, opt).OrderBy(p => p, StringComparer.OrdinalIgnoreCase))
                {
                    string full = Path.GetFullPath(f);
                    string name = Path.GetFileName(f);
                    if (isCustom ? seenPaths.Add(full) : (seenBundledNames.Add(name) && seenPaths.Add(full)))
                    {
                        found.Add(full);
                    }
                }
            }

            foreach (string ext in new[] { "*.glsl", "*.slang" })
            {
                foreach (string f in Directory.EnumerateFiles(d, ext, opt).OrderBy(p => p, StringComparer.OrdinalIgnoreCase))
                {
                    string full = Path.GetFullPath(f);
                    string name = Path.GetFileName(f);
                    string stem = Path.GetFileNameWithoutExtension(f);
                    bool isDotGlsl = string.Equals(name, "dot.glsl", StringComparison.OrdinalIgnoreCase);
                    bool hasMatchingPreset = !isDotGlsl && (
                        seenBundledNames.Contains(stem + ".slangp")
                        || seenBundledNames.Contains(stem + ".glslp")
                        || File.Exists(Path.ChangeExtension(full, ".slangp"))
                        || File.Exists(Path.ChangeExtension(full, ".glslp")));

                    if (hasMatchingPreset) continue;

                    if (isCustom ? seenPaths.Add(full) : (seenBundledNames.Add(name) && seenPaths.Add(full)))
                    {
                        found.Add(full);
                    }
                }
            }
        }

        return found;
    }

    public static string? ImportCustomShader(string sourcePath)
    {
        if (string.IsNullOrWhiteSpace(sourcePath) || !File.Exists(sourcePath)) return null;
        try
        {
            string ext = Path.GetExtension(sourcePath).ToLowerInvariant();
            if (ext == ".zip")
            {
                string baseName = Path.GetFileNameWithoutExtension(sourcePath);
                string packDir = Path.Combine(CustomShadersDirectory, SanitizeKey(baseName));
                Directory.CreateDirectory(packDir);
                ExtractZipSafely(sourcePath, packDir);
                InvalidateCache();
                return Directory.EnumerateFiles(packDir, "*.slangp", SearchOption.AllDirectories)
                    .Concat(Directory.EnumerateFiles(packDir, "*.glslp", SearchOption.AllDirectories))
                    .Concat(Directory.EnumerateFiles(packDir, "*.slang", SearchOption.AllDirectories))
                    .Concat(Directory.EnumerateFiles(packDir, "*.glsl", SearchOption.AllDirectories))
                    .FirstOrDefault();
            }

            if (ext is ".slangp" or ".glslp")
            {
                string srcDir = Path.GetDirectoryName(sourcePath) ?? string.Empty;
                string stem = SanitizeKey(Path.GetFileNameWithoutExtension(sourcePath));
                string destDir = Path.Combine(CustomShadersDirectory, stem);
                Directory.CreateDirectory(destDir);
                string dstPreset = Path.Combine(destDir, Path.GetFileName(sourcePath));
                File.Copy(sourcePath, dstPreset, overwrite: true);

                var kv = ParsePresetIni(File.ReadAllLines(sourcePath));
                foreach (var pair in kv)
                {
                    if ((pair.Key.StartsWith("shader", StringComparison.OrdinalIgnoreCase) && !string.Equals(pair.Key, "shaders", StringComparison.OrdinalIgnoreCase))
                        || pair.Value.EndsWith(".png", StringComparison.OrdinalIgnoreCase)
                        || pair.Value.EndsWith(".jpg", StringComparison.OrdinalIgnoreCase)
                        || pair.Value.EndsWith(".webp", StringComparison.OrdinalIgnoreCase))
                    {
                        CopyRelativeShaderAsset(srcDir, destDir, pair.Value);
                    }
                }
                InvalidateCache();
                return dstPreset;
            }

            if (ext is ".glsl" or ".slang")
            {
                string dst = Path.Combine(CustomShadersDirectory, Path.GetFileName(sourcePath));
                File.Copy(sourcePath, dst, overwrite: true);
                string srcDir = Path.GetDirectoryName(sourcePath) ?? string.Empty;
                string content = File.ReadAllText(sourcePath);
                foreach (Match m in IncludeDirectiveRegex().Matches(content))
                {
                    CopyRelativeShaderAsset(srcDir, CustomShadersDirectory, m.Groups[1].Value.Trim());
                }
                InvalidateCache();
                return dst;
            }

            return null;
        }
        catch
        {
            return null;
        }
    }

    public static bool ApplyToBgraBuffer(
        byte[] srcBgra,
        int srcW,
        int srcH,
        byte[] dstBgra,
        int dstW,
        int dstH,
        long frameCount,
        string? activePreset)
    {
        if (srcBgra.Length < srcW * srcH * 4 || dstBgra.Length < dstW * dstH * 4) return false;
        try
        {
            var srcInfo = new SKImageInfo(srcW, srcH, SKColorType.Bgra8888, SKAlphaType.Premul);
            var dstInfo = new SKImageInfo(dstW, dstH, SKColorType.Bgra8888, SKAlphaType.Premul);
            var srcHandle = GCHandle.Alloc(srcBgra, GCHandleType.Pinned);
            var dstHandle = GCHandle.Alloc(dstBgra, GCHandleType.Pinned);
            try
            {
                using var pixmap = new SKPixmap(srcInfo, srcHandle.AddrOfPinnedObject(), srcW * 4);
                using var srcImg = SKImage.FromPixels(pixmap);
                if (srcImg == null) return false;

                using var dstSurface = SKSurface.Create(dstInfo, dstHandle.AddrOfPinnedObject(), dstW * 4);
                if (dstSurface == null) return false;

                dstSurface.Canvas.Clear(SKColors.Black);
                var dstRect = SKRect.Create(0, 0, dstW, dstH);
                bool rendered = TryRenderPresetOrFallback(
                    dstSurface.Canvas,
                    null,
                    srcImg,
                    srcW,
                    srcH,
                    dstW,
                    dstH,
                    dstRect,
                    frameCount,
                    activePreset);
                dstSurface.Canvas.Flush();
                return rendered;
            }
            finally
            {
                srcHandle.Free();
                dstHandle.Free();
            }
        }
        catch
        {
            return false;
        }
    }

    public static bool TryRenderPresetOrFallback(
        SKCanvas targetCanvas,
        GRContext? gr,
        SKImage sourceImage,
        int origW,
        int origH,
        int outW,
        int outH,
        SKRect dstRect,
        long frameCount,
        string? activePreset)
    {
        string? resolved = ResolveShaderPath(activePreset);
        if (resolved != null && TryRenderPreset(targetCanvas, gr, sourceImage, origW, origH, outW, outH, dstRect, frameCount, resolved))
        {
            return true;
        }

        string kernelKey = ClassifyFallbackKernel(activePreset);
        var fallbackEffect = GetOrCompileBuiltinKernel(kernelKey);
        if (fallbackEffect == null)
        {
            var sampling = kernelKey == "linear"
                ? new SKSamplingOptions(SKFilterMode.Linear)
                : new SKSamplingOptions(SKFilterMode.Nearest);
            targetCanvas.DrawImage(sourceImage, dstRect, sampling, null);
            return true;
        }

        var samplingOpts = kernelKey is "linear" or "quilez"
            ? new SKSamplingOptions(SKFilterMode.Linear)
            : new SKSamplingOptions(SKFilterMode.Nearest);
        using var srcShader = sourceImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, samplingOpts);
        var uniforms = new SKRuntimeEffectUniforms(fallbackEffect)
        {
            ["SourceSize"] = new float[] { origW, origH, 1f / Math.Max(1, origW), 1f / Math.Max(1, origH) },
            ["OutputSize"] = new float[] { dstRect.Width, dstRect.Height, 1f / Math.Max(1f, dstRect.Width), 1f / Math.Max(1f, dstRect.Height) },
            ["FrameCount"] = (float)(frameCount & 0xFFFFF),
        };
        var children = new SKRuntimeEffectChildren(fallbackEffect)
        {
            ["uSource"] = srcShader,
        };
        try
        {
            using var effShader = fallbackEffect.ToShader(uniforms, children);
            if (effShader == null)
            {
                targetCanvas.DrawImage(sourceImage, dstRect, samplingOpts, null);
                return true;
            }
            using var paint = new SKPaint { Shader = effShader };
            targetCanvas.Save();
            targetCanvas.Translate(dstRect.Left, dstRect.Top);
            targetCanvas.DrawRect(SKRect.Create(0, 0, dstRect.Width, dstRect.Height), paint);
            targetCanvas.Restore();
            return true;
        }
        finally
        {
            children.Dispose();
            uniforms.Dispose();
        }
    }

    public static bool TryRenderPreset(
        SKCanvas targetCanvas,
        GRContext? gr,
        SKImage sourceImage,
        int origW,
        int origH,
        int outW,
        int outH,
        SKRect dstRect,
        long frameCount,
        string? shaderPath,
        string? passFilter = null,
        int passScale = 0)
    {
        if (string.IsNullOrWhiteSpace(shaderPath) || !File.Exists(shaderPath)) return false;

        var preset = GetOrCompilePreset(shaderPath);
        if (preset == null || preset.Passes.Count == 0) return false;
        if (preset.Passes.Any(p => p.Effect == null)) return false;

        int clampedScale = Math.Clamp(passScale, 0, 5);
        string normFilter = (passFilter ?? "default").Trim().ToLowerInvariant();

        SKImage curr = sourceImage;
        var ownedImages = new List<SKImage>();

        try
        {
            for (int i = 0; i < preset.Passes.Count; i++)
            {
                var pass = preset.Passes[i];
                bool isLast = i == preset.Passes.Count - 1;
                bool useExplicitScale = clampedScale >= 1;

                int passOutW;
                int passOutH;
                if (useExplicitScale)
                {
                    passOutW = Math.Clamp(origW * clampedScale, 1, 3840);
                    passOutH = Math.Clamp(origH * clampedScale, 1, 2160);
                }
                else
                {
                    passOutW = isLast ? outW : ComputePassDim(curr.Width, origW, outW, pass.ScaleTypeX, pass.ScaleX);
                    passOutH = isLast ? outH : ComputePassDim(curr.Height, origH, outH, pass.ScaleTypeY, pass.ScaleY);
                }

                bool filterLinear = normFilter switch
                {
                    "nearest" => false,
                    "linear" => true,
                    _ => pass.FilterLinear,
                };
                var sampling = filterLinear ? new SKSamplingOptions(SKFilterMode.Linear) : new SKSamplingOptions(SKFilterMode.Nearest);
                using var srcShader = curr.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, sampling);
                using var origShader = sourceImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, sampling);

                bool drawDirectlyToDst = isLast && !useExplicitScale;
                float outUniformW = drawDirectlyToDst ? dstRect.Width : passOutW;
                float outUniformH = drawDirectlyToDst ? dstRect.Height : passOutH;

                var uniforms = new SKRuntimeEffectUniforms(pass.Effect!)
                {
                    ["SourceSize"] = new float[] { curr.Width, curr.Height, 1f / Math.Max(1, curr.Width), 1f / Math.Max(1, curr.Height) },
                    ["OriginalSize"] = new float[] { origW, origH, 1f / Math.Max(1, origW), 1f / Math.Max(1, origH) },
                    ["OutputSize"] = new float[]
                    {
                        outUniformW,
                        outUniformH,
                        1f / Math.Max(1f, outUniformW),
                        1f / Math.Max(1f, outUniformH)
                    },
                    ["FrameCount"] = (float)(frameCount & 0xFFFFF),
                };

                var children = new SKRuntimeEffectChildren(pass.Effect!)
                {
                    ["uSource"] = srcShader,
                    ["uOriginal"] = origShader,
                };
                var lutShaders = new List<SKShader>();
                try
                {
                    foreach (var kv in pass.Luts)
                    {
                        var ls = kv.Value.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, new SKSamplingOptions(SKFilterMode.Linear));
                        lutShaders.Add(ls);
                        children[kv.Key] = ls;
                    }

                    using var effShader = pass.Effect!.ToShader(uniforms, children);
                    if (effShader == null) return false;

                    if (drawDirectlyToDst)
                    {
                        using var paint = new SKPaint { Shader = effShader };
                        targetCanvas.Save();
                        targetCanvas.Translate(dstRect.Left, dstRect.Top);
                        targetCanvas.DrawRect(SKRect.Create(0, 0, dstRect.Width, dstRect.Height), paint);
                        targetCanvas.Restore();
                        return true;
                    }
                    else
                    {
                        var info = new SKImageInfo(Math.Max(1, passOutW), Math.Max(1, passOutH), SKColorType.Bgra8888, SKAlphaType.Premul);
                        using var surf = gr != null ? SKSurface.Create(gr, false, info) : SKSurface.Create(info);
                        if (surf == null) return false;
                        using var paint = new SKPaint { Shader = effShader };
                        surf.Canvas.Clear(SKColors.Black);
                        surf.Canvas.DrawRect(SKRect.Create(0, 0, passOutW, passOutH), paint);
                        var snap = surf.Snapshot();
                        if (snap == null) return false;
                        ownedImages.Add(snap);
                        curr = snap;

                        if (isLast)
                        {
                            targetCanvas.DrawImage(curr, dstRect, sampling, null);
                            return true;
                        }
                    }
                }
                finally
                {
                    foreach (var ls in lutShaders) ls.Dispose();
                    children.Dispose();
                    uniforms.Dispose();
                }
            }
            return false;
        }
        finally
        {
            foreach (var img in ownedImages) img.Dispose();
        }
    }

    private static string ClassifyFallbackKernel(string? activePreset)
    {
        if (string.IsNullOrWhiteSpace(activePreset)) return "nearest";
        string key = activePreset.ToLowerInvariant();
        if (key.Contains("olive") || key.Contains("dmg")) return "lcd_olive";
        if (key.Contains("pocket") || key.Contains("grayscale")) return "grayscale";
        if (key.Contains("gba-color") || key.Contains("ags101") || key.Contains("gbc-color")) return "gba_warm";
        if (key.Contains("crt") || key.Contains("scanline")) return "crt";
        if (key.Contains("lcd") || key.Contains("dot")) return "lcd";
        if (key.Contains("xbr") || key.Contains("hq2") || key.Contains("hq4") || key.Contains("scale") || key.Contains("sabr")) return "smooth";
        if (key.Contains("fsr") || key.Contains("sharp")) return "sharpen";
        if (key.Contains("ntsc") || key.Contains("vhs") || key.Contains("composite") || key.Contains("dither")) return "ntsc";
        if (key.Contains("quilez")) return "quilez";
        if (key.Contains("linear") || key.Contains("bilinear") || key.Contains("bicubic")) return "linear";
        return "nearest";
    }

    private static SKRuntimeEffect? GetOrCompileBuiltinKernel(string kernelKey)
    {
        lock (s_cacheLock)
        {
            if (s_builtinEffects.TryGetValue(kernelKey, out var cached)) return cached;
        }

        string? sksl = kernelKey switch
        {
            "lcd" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 srcCoord = uv * SourceSize.xy;
    float2 cell = fract(srcCoord);
    half4 col = uSource.eval((floor(srcCoord) + 0.5));
    float gap = (cell.x > 0.80 || cell.y > 0.80) ? 0.64 : 1.04;
    int sub = int(mod(fragCoord.x, 3.0));
    float3 mask = sub == 0 ? float3(1.06, 0.94, 0.94) : (sub == 1 ? float3(0.94, 1.06, 0.94) : float3(0.94, 0.94, 1.06));
    return half4(half3(col.rgb) * half(gap) * half3(mask), 1.0);
}",
            "lcd_olive" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 srcCoord = uv * SourceSize.xy;
    float2 cell = fract(srcCoord);
    half4 col = uSource.eval((floor(srcCoord) + 0.5));
    float luma = dot(float3(col.rgb), float3(0.299, 0.587, 0.114));
    float gap = (cell.x > 0.82 || cell.y > 0.82) ? 0.82 : 1.0;
    float3 olive = float3(0.11 + luma * 0.56, 0.18 + luma * 0.62, 0.06 + luma * 0.21) * gap;
    return half4(half3(olive), 1.0);
}",
            "grayscale" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 srcCoord = uv * SourceSize.xy;
    half4 col = uSource.eval((floor(srcCoord) + 0.5));
    float luma = dot(float3(col.rgb), float3(0.299, 0.587, 0.114));
    return half4(half3(luma), 1.0);
}",
            "gba_warm" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 srcCoord = uv * SourceSize.xy;
    float2 cell = fract(srcCoord);
    half4 col = uSource.eval((floor(srcCoord) + 0.5));
    float gap = (cell.x > 0.85 && cell.y > 0.85) ? 0.86 : 1.0;
    return half4(half3(col.r * 1.06, col.g * 1.01, col.b * 0.89) * half(gap), 1.0);
}",
            "crt" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 curved = uv * 2.0 - 1.0;
    float vig = clamp(1.0 - 0.18 * dot(curved, curved), 0.65, 1.0);
    half4 col = uSource.eval(uv * SourceSize.xy);
    float scan = 0.78 + 0.24 * sin(uv.y * SourceSize.y * 6.2831853);
    int sub = int(mod(fragCoord.x, 3.0));
    float3 mask = sub == 0 ? float3(1.10, 0.88, 0.88) : (sub == 1 ? float3(0.88, 1.10, 0.88) : float3(0.88, 0.88, 1.10));
    return half4(half3(col.rgb) * half(scan * vig) * half3(mask), 1.0);
}",
            "smooth" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 p = uv * SourceSize.xy;
    float2 f = fract(p);
    float2 base = floor(p) + 0.5;
    half3 c = uSource.eval(base).rgb;
    half3 n = uSource.eval(base + float2(0.0, -1.0)).rgb;
    half3 s = uSource.eval(base + float2(0.0, 1.0)).rgb;
    half3 w = uSource.eval(base + float2(-1.0, 0.0)).rgb;
    half3 e = uSource.eval(base + float2(1.0, 0.0)).rgb;
    half3 hN = f.x < 0.5 ? w : e;
    half3 vN = f.y < 0.5 ? n : s;
    float diag = (length(float3(hN - vN)) < 0.08 && length(float3(hN - c)) > 0.08) ? 0.55 : 0.0;
    return half4(mix(c, hN, half(diag)), 1.0);
}",
            "sharpen" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 p = (fragCoord * OutputSize.zw) * SourceSize.xy;
    half3 c = uSource.eval(p).rgb;
    half3 n = uSource.eval(p + float2(0.0, -1.0)).rgb;
    half3 s = uSource.eval(p + float2(0.0, 1.0)).rgb;
    half3 w = uSource.eval(p + float2(-1.0, 0.0)).rgb;
    half3 e = uSource.eval(p + float2(1.0, 0.0)).rgb;
    half3 avg = (n + s + w + e) * 0.25;
    half3 mn = min(c, min(min(n, s), min(w, e)));
    half3 mx = max(c, max(max(n, s), max(w, e)));
    return half4(clamp(c + (c - avg) * 0.55, mn, mx), 1.0);
}",
            "ntsc" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 uv = fragCoord * OutputSize.zw;
    float2 p = uv * SourceSize.xy;
    float phase = sin(fragCoord.y * 0.9 + FrameCount * 0.15) * 0.04;
    half r = uSource.eval(p + float2(-0.8, 0.0)).r;
    half g = uSource.eval(p).g;
    half b = uSource.eval(p + float2(0.8, 0.0)).b;
    float scan = 0.92 + 0.08 * sin(fragCoord.y * 3.14159);
    return half4((half3(r, g, b) + half3(phase, 0.0, -phase)) * half(scan), 1.0);
}",
            "quilez" => @"
uniform shader uSource;
uniform float4 SourceSize;
uniform float4 OutputSize;
uniform float FrameCount;
half4 main(float2 fragCoord) {
    float2 p = (fragCoord * OutputSize.zw) * SourceSize.xy + 0.5;
    float2 i = floor(p);
    float2 f = p - i;
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return uSource.eval(i + f - 0.5);
}",
            _ => null,
        };

        SKRuntimeEffect? compiled = sksl != null ? SKRuntimeEffect.CreateShader(sksl, out _) : null;
        lock (s_cacheLock)
        {
            s_builtinEffects[kernelKey] = compiled;
        }
        return compiled;
    }

    private static string SanitizeKey(string raw)
    {
        var sb = new StringBuilder(raw.Length);
        foreach (char c in raw)
        {
            sb.Append(char.IsLetterOrDigit(c) || c == '_' || c == '-' ? c : '_');
        }
        return sb.Length > 0 ? sb.ToString() : "shader";
    }

    private static void ExtractZipSafely(string zipPath, string targetDir)
    {
        string fullRoot = Path.GetFullPath(targetDir).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
            + Path.DirectorySeparatorChar;
        using var archive = ZipFile.OpenRead(zipPath);
        foreach (var entry in archive.Entries)
        {
            string cleanRel = entry.FullName.Replace('\\', Path.DirectorySeparatorChar)
                .Replace('/', Path.DirectorySeparatorChar)
                .TrimStart(Path.DirectorySeparatorChar);
            if (string.IsNullOrWhiteSpace(cleanRel)) continue;

            string destFull = Path.GetFullPath(Path.Combine(fullRoot, cleanRel));
            if (!destFull.StartsWith(fullRoot, StringComparison.OrdinalIgnoreCase)) continue;

            if (string.IsNullOrEmpty(entry.Name))
            {
                Directory.CreateDirectory(destFull);
                continue;
            }
            Directory.CreateDirectory(Path.GetDirectoryName(destFull)!);
            entry.ExtractToFile(destFull, overwrite: true);
        }
    }

    private static void CopyRelativeShaderAsset(string srcDir, string destDir, string relPath)
    {
        try
        {
            string cleanRel = relPath.Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar).TrimStart(Path.DirectorySeparatorChar);
            string srcFile = Path.GetFullPath(Path.Combine(srcDir, cleanRel));
            if (!File.Exists(srcFile)) return;
            string dstFile = Path.GetFullPath(Path.Combine(destDir, cleanRel));
            if (!dstFile.StartsWith(destDir, StringComparison.OrdinalIgnoreCase))
            {
                dstFile = Path.Combine(destDir, Path.GetFileName(srcFile));
            }
            Directory.CreateDirectory(Path.GetDirectoryName(dstFile)!);
            File.Copy(srcFile, dstFile, overwrite: true);
        }
        catch
        {
        }
    }

    private static int ComputePassDim(int srcDim, int origDim, int outDim, string scaleType, float scale)
    {
        return scaleType.ToLowerInvariant() switch
        {
            "viewport" => Math.Clamp((int)Math.Round(outDim * scale), 1, 3840),
            "absolute" => Math.Clamp((int)Math.Round(scale), 1, 3840),
            "original" => Math.Clamp((int)Math.Round(origDim * scale), 1, 3840),
            _ => Math.Clamp((int)Math.Round(srcDim * scale), 1, 3840),
        };
    }

    private static CachedPreset? GetOrCompilePreset(string shaderPath)
    {
        DateTime mtime = File.GetLastWriteTimeUtc(shaderPath);
        lock (s_cacheLock)
        {
            if (s_presetCache.TryGetValue(shaderPath, out var cached) && cached.LastWriteUtc == mtime)
            {
                return cached;
            }
        }

        var compiled = LoadAndCompilePreset(shaderPath, mtime);
        lock (s_cacheLock)
        {
            if (compiled != null)
            {
                s_presetCache[shaderPath] = compiled;
            }
        }
        return compiled;
    }

    private static CachedPreset? LoadAndCompilePreset(string shaderPath, DateTime mtime)
    {
        try
        {
            string ext = Path.GetExtension(shaderPath).ToLowerInvariant();
            string baseDir = Path.GetDirectoryName(shaderPath) ?? AppContext.BaseDirectory;
            var passes = new List<ShaderPassSpec>();

            if (ext is ".slang" or ".glsl")
            {
                string src = ExpandIncludes(shaderPath, 0, []);
                var eff = CompileFragmentToSksl(src, new Dictionary<string, float>(), new Dictionary<string, SKImage>(), out _);
                passes.Add(new ShaderPassSpec(shaderPath, false, "viewport", "viewport", 1f, 1f, eff, [], []));
                return new CachedPreset(mtime, passes);
            }

            var kv = ParsePresetIni(File.ReadAllLines(shaderPath));
            if (!kv.TryGetValue("shaders", out string? countStr) || !int.TryParse(countStr, out int count) || count <= 0)
            {
                return null;
            }

            var presetParams = new Dictionary<string, float>(StringComparer.Ordinal);
            foreach (var pair in kv)
            {
                if (float.TryParse(pair.Value, NumberStyles.Float, CultureInfo.InvariantCulture, out float fv))
                {
                    presetParams[pair.Key] = fv;
                }
            }

            var luts = new Dictionary<string, SKImage>(StringComparer.Ordinal);
            if (kv.TryGetValue("textures", out string? texList))
            {
                foreach (string texName in texList.Split(';', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                {
                    if (kv.TryGetValue(texName, out string? relTex))
                    {
                        string lutPath = Path.GetFullPath(Path.Combine(baseDir, relTex.Replace('/', Path.DirectorySeparatorChar)));
                        if (File.Exists(lutPath))
                        {
                            using var bmp = SKBitmap.Decode(lutPath);
                            if (bmp != null)
                            {
                                var img = SKImage.FromBitmap(bmp);
                                if (img != null) luts[texName] = img;
                            }
                        }
                    }
                }
            }

            for (int i = 0; i < count; i++)
            {
                if (!kv.TryGetValue($"shader{i}", out string? relPass)) return null;
                string passPath = Path.GetFullPath(Path.Combine(baseDir, relPass.Replace('/', Path.DirectorySeparatorChar)));
                if (!File.Exists(passPath)) return null;

                bool lin = kv.TryGetValue($"filter_linear{i}", out string? ls) && ls.Equals("true", StringComparison.OrdinalIgnoreCase);
                string st = kv.TryGetValue($"scale_type{i}", out string? stv) ? stv : "source";
                string stx = kv.TryGetValue($"scale_type_x{i}", out string? stxv) ? stxv : st;
                string sty = kv.TryGetValue($"scale_type_y{i}", out string? styv) ? styv : st;
                float sx = kv.TryGetValue($"scale_x{i}", out string? sxv) && float.TryParse(sxv, NumberStyles.Float, CultureInfo.InvariantCulture, out float px) ? px
                         : (kv.TryGetValue($"scale{i}", out string? sv) && float.TryParse(sv, NumberStyles.Float, CultureInfo.InvariantCulture, out float ps) ? ps : 1f);
                float sy = kv.TryGetValue($"scale_y{i}", out string? syv) && float.TryParse(syv, NumberStyles.Float, CultureInfo.InvariantCulture, out float py) ? py
                         : (kv.TryGetValue($"scale{i}", out string? sv2) && float.TryParse(sv2, NumberStyles.Float, CultureInfo.InvariantCulture, out float ps2) ? ps2 : 1f);

                string passSource = ExpandIncludes(passPath, 0, []);
                var eff = CompileFragmentToSksl(passSource, presetParams, luts, out _);
                passes.Add(new ShaderPassSpec(passPath, lin, stx, sty, sx, sy, eff, presetParams, luts));
            }

            return new CachedPreset(mtime, passes);
        }
        catch
        {
            return null;
        }
    }

    private static string ExpandIncludes(string filePath, int depth, HashSet<string> stack)
    {
        if (depth > 16 || !File.Exists(filePath)) return string.Empty;
        string full = Path.GetFullPath(filePath);
        if (!stack.Add(full)) return string.Empty;

        try
        {
            string dir = Path.GetDirectoryName(full) ?? string.Empty;
            string text = File.ReadAllText(full);
            return IncludeDirectiveRegex().Replace(text, m =>
            {
                string rel = m.Groups[1].Value.Trim().Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar);
                string incPath = Path.GetFullPath(Path.Combine(dir, rel));
                return File.Exists(incPath) ? ExpandIncludes(incPath, depth + 1, stack) : string.Empty;
            });
        }
        finally
        {
            stack.Remove(full);
        }
    }

    private static Dictionary<string, string> ParsePresetIni(string[] lines)
    {
        var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (string raw in lines)
        {
            string line = raw.Trim();
            if (line.Length == 0 || line.StartsWith('#') || line.StartsWith("//")) continue;
            int eq = line.IndexOf('=');
            if (eq <= 0) continue;
            string k = line[..eq].Trim();
            string v = line[(eq + 1)..].Trim();
            int hash = v.IndexOf('#');
            if (hash >= 0 && !v.StartsWith('"')) v = v[..hash].Trim();
            v = v.Trim().Trim('"');
            map[k] = v;
        }
        return map;
    }

    public static SKRuntimeEffect? CompileFragmentToSksl(
        string rawSource,
        Dictionary<string, float> overrides,
        Dictionary<string, SKImage> luts,
        out string errorMsg)
    {
        errorMsg = string.Empty;
        string normalized = rawSource.Replace("\r\n", "\n");

        var paramDefaults = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (Match m in PragmaParamRegex().Matches(normalized))
        {
            string pName = m.Groups[1].Value;
            string defVal = overrides.TryGetValue(pName, out float ov)
                ? ov.ToString("0.0#####", CultureInfo.InvariantCulture)
                : EnsureFloatLiteral(m.Groups[2].Value);
            paramDefaults[pName] = defVal;
        }

        string fragBlock = ExtractFragmentSection(normalized);

        var cleanLines = new List<string>();
        int paramDepth = 0;
        bool skipElse = false;
        foreach (string rawLine in fragBlock.Split('\n'))
        {
            string t = rawLine.Trim();
            if (t.StartsWith("#version") ||
                t.StartsWith("#extension") ||
                t.StartsWith("#pragma") ||
                t.StartsWith("precision ") ||
                t.StartsWith("layout(") ||
                t.StartsWith("attribute ") ||
                t.StartsWith("varying ") ||
                t.StartsWith("COMPAT_VARYING ") ||
                t.StartsWith("uniform ") ||
                t.StartsWith("#define COMPAT_") ||
                t.StartsWith("#define texture"))
            {
                continue;
            }
            if (t == "#ifdef PARAMETER_UNIFORM")
            {
                paramDepth++;
                skipElse = false;
                continue;
            }
            if (paramDepth > 0 && t == "#else")
            {
                skipElse = true;
                continue;
            }
            if (paramDepth > 0 && t == "#endif")
            {
                paramDepth--;
                skipElse = false;
                continue;
            }
            if (skipElse) continue;
            if (t.StartsWith("#if") || t.StartsWith("#else") || t.StartsWith("#endif") ||
                t.StartsWith("#define MVPMatrix") || t.StartsWith("#define Frame") ||
                t.StartsWith("#define OutputSize") || t.StartsWith("#define TextureSize") ||
                t.StartsWith("#define InputSize"))
            {
                continue;
            }
            cleanLines.Add(rawLine);
        }

        string code = string.Join("\n", cleanLines);

        foreach (var p in paramDefaults)
        {
            code = Regex.Replace(code, $@"\bparams\.{Regex.Escape(p.Key)}\b", p.Value);
            code = Regex.Replace(code, $@"\b{Regex.Escape(p.Key)}\b", p.Value);
        }

        code = code
            .Replace("params.SourceSize", "SourceSize")
            .Replace("params.OriginalSize", "OriginalSize")
            .Replace("params.OutputSize", "OutputSize")
            .Replace("params.FrameCount", "FrameCount")
            .Replace("TextureSize", "SourceSize.xy")
            .Replace("InputSize", "SourceSize.xy")
            .Replace("OrigTextureSize", "OriginalSize.xy")
            .Replace("gl_FragCoord", "float4(fragCoord, 0.0, 1.0)")
            .Replace("COMPAT_PRECISION", "");

        code = Regex.Replace(code, @"\bvec([234])\b", "float$1");
        code = Regex.Replace(code, @"\bivec([234])\b", "int$1");
        code = Regex.Replace(code, @"\buvec([234])\b", "int$1");
        code = Regex.Replace(code, @"\buint\b", "float");
        code = Regex.Replace(code, @"\bmat2\b", "float2x2");
        code = Regex.Replace(code, @"\bmat3\b", "float3x3");
        code = Regex.Replace(code, @"\bmat4\b", "float4x4");

        code = RewriteTextureCalls(code, luts);

        code = Regex.Replace(
            code,
            @"void\s+main\s*\(\s*(?:void)?\s*\)\s*\{",
            "half4 main(float2 fragCoord) {\n    float2 vTexCoord = fragCoord * OutputSize.zw;\n    float2 TEX0 = vTexCoord;\n    float2 pixel_no = vTexCoord * SourceSize.xy;\n");

        code = Regex.Replace(code, @"\b(?:FragColor|gl_FragColor)\s*=\s*([^;]+);\s*return;", "return half4($1);");
        code = Regex.Replace(code, @"\b(?:FragColor|gl_FragColor)\s*=\s*([^;]+);", "return half4($1);");

        var header = new StringBuilder();
        header.AppendLine("uniform shader uSource;");
        header.AppendLine("uniform shader uOriginal;");
        foreach (var lut in luts)
        {
            header.AppendLine($"uniform shader {lut.Key};");
        }
        header.AppendLine("uniform float4 SourceSize;");
        header.AppendLine("uniform float4 OriginalSize;");
        header.AppendLine("uniform float4 OutputSize;");
        header.AppendLine("uniform float FrameCount;");
        header.AppendLine();
        header.Append(code);

        return SKRuntimeEffect.CreateShader(header.ToString(), out errorMsg);
    }

    private static string ExtractFragmentSection(string src)
    {
        int slangFrag = src.IndexOf("#pragma stage fragment", StringComparison.Ordinal);
        if (slangFrag >= 0)
        {
            return src[(slangFrag + "#pragma stage fragment".Length)..];
        }

        var sb = new StringBuilder();
        int sec = 0; // 0=common, 1=vertex, 2=frag
        int secDepth = -1;
        int depth = 0;
        foreach (string line in src.Split('\n'))
        {
            string t = line.Trim();
            if (t.StartsWith("#if"))
            {
                if (sec == 0 && (t.Contains("defined(VERTEX)") || t == "#ifdef VERTEX")) { sec = 1; secDepth = depth++; continue; }
                if (sec == 0 && (t.Contains("defined(FRAGMENT)") || t == "#ifdef FRAGMENT")) { sec = 2; secDepth = depth++; continue; }
                depth++;
            }
            else if (t.StartsWith("#elif") && depth - 1 == secDepth)
            {
                if (t.Contains("FRAGMENT")) { sec = 2; continue; }
                if (t.Contains("VERTEX")) { sec = 1; continue; }
            }
            else if (t.StartsWith("#else") && depth - 1 == secDepth && sec != 0)
            {
                sec = sec == 1 ? 2 : 1;
                continue;
            }
            else if (t.StartsWith("#endif"))
            {
                depth = Math.Max(0, depth - 1);
                if (sec != 0 && depth == secDepth) { sec = 0; secDepth = -1; continue; }
            }

            if (sec != 1) sb.AppendLine(line);
        }
        return sb.ToString();
    }

    private static string RewriteTextureCalls(string code, Dictionary<string, SKImage> luts)
    {
        var callPattern = TextureCallRegex();
        var sb = new StringBuilder(code.Length);
        int cursor = 0;

        while (cursor < code.Length)
        {
            var m = callPattern.Match(code, cursor);
            if (!m.Success)
            {
                sb.Append(code, cursor, code.Length - cursor);
                break;
            }

            sb.Append(code, cursor, m.Index - cursor);
            int argStart = m.Index + m.Length;
            int depth = 1;
            int commaIdx = -1;
            int endIdx = argStart;
            while (endIdx < code.Length && depth > 0)
            {
                char ch = code[endIdx];
                if (ch == '(') depth++;
                else if (ch == ')') depth--;
                else if (ch == ',' && depth == 1 && commaIdx < 0) commaIdx = endIdx;
                endIdx++;
            }

            if (depth != 0 || commaIdx < 0)
            {
                sb.Append(code, m.Index, m.Length);
                cursor = argStart;
                continue;
            }

            string sampler = code[argStart..commaIdx].Trim();
            string uvExpr = code[(commaIdx + 1)..(endIdx - 1)].Trim();

            string mapped = sampler switch
            {
                "Original" or "OrigTexture" => $"uOriginal.eval(({uvExpr}) * OriginalSize.xy)",
                _ when luts.TryGetValue(sampler, out var lutImg) =>
                    $"{sampler}.eval(({uvExpr}) * float2({lutImg.Width}.0, {lutImg.Height}.0))",
                _ => $"uSource.eval(({uvExpr}) * SourceSize.xy)",
            };

            sb.Append(mapped);
            cursor = endIdx;
        }
        return sb.ToString();
    }

    private static string EnsureFloatLiteral(string raw)
    {
        string s = raw.Trim();
        return s.Contains('.') ? s : $"{s}.0";
    }

    [GeneratedRegex(@"^\s*#pragma\s+parameter\s+([A-Za-z_][A-Za-z0-9_]*)\s+""[^""]*""\s+([^\s]+)", RegexOptions.Multiline)]
    private static partial Regex PragmaParamRegex();

    [GeneratedRegex(@"\b(?:COMPAT_TEXTURE|texture2D|texture)\s*\(")]
    private static partial Regex TextureCallRegex();

    [GeneratedRegex(@"^\s*#include\s+""([^""]+)""\s*$", RegexOptions.Multiline)]
    private static partial Regex IncludeDirectiveRegex();
}
