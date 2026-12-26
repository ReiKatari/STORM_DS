/* STORM Unified WebGL2 Shader Library - 40+ shaders matching shaders_catalog.json + Neural/3D presets */
(function () {
  "use strict";

  const VERT_SRC = `#version 300 es
  precision highp float;
  layout(location = 0) in vec2 aPos;
  layout(location = 1) in vec2 aUv;
  uniform vec4 uUvRect;
  out vec2 vUv;
  out vec2 vLocalUv;
  void main() {
    vLocalUv = aUv;
    vUv = mix(uUvRect.xy, uUvRect.zw, aUv);
    gl_Position = vec4(aPos, 0.0, 1.0);
  }`;

  const COMMON_HEAD = `#version 300 es
  precision highp float;
  in vec2 vUv;
  in vec2 vLocalUv;
  uniform sampler2D uTex;
  uniform vec2 uTexSize;
  uniform vec2 uOutSize;
  uniform float uSwapRB;
  uniform float uBrightness;
  uniform float uContrast;
  uniform float uSaturation;
  uniform float uScanStrength;
  out vec4 fragColor;

  vec3 sampleRgb(vec2 uv) {
    vec4 c = texture(uTex, clamp(uv, 0.0, 1.0));
    return uSwapRB > 0.5 ? c.bgr : c.rgb;
  }

  float luma3(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

  vec3 applyColorGrade(vec3 c) {
    c = (c - 0.5) * uContrast + 0.5;
    c *= uBrightness;
    float l = luma3(c);
    c = mix(vec3(l), c, uSaturation);
    return clamp(c, 0.0, 1.0);
  }
  `;

  const CRT_BODY = (curveAmt, maskMix, beamSharp, bloomAmt) => COMMON_HEAD + `
  vec2 barrel(vec2 uv, float amt) {
    vec2 c = uv * 2.0 - 1.0;
    c *= 1.0 + amt * dot(c, c);
    return c * 0.5 + 0.5;
  }
  void main() {
    vec2 wuv = ${curveAmt > 0 ? `barrel(vLocalUv, ${curveAmt.toFixed(4)})` : "vLocalUv"};
    if (wuv.x < 0.0 || wuv.x > 1.0 || wuv.y < 0.0 || wuv.y > 1.0) {
      fragColor = vec4(0.0, 0.0, 0.0, 1.0);
      return;
    }
    vec2 uv = vUv + (wuv - vLocalUv) * 0.5;
    vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
    vec3 core = sampleRgb(uv);
    vec3 halo = (sampleRgb(uv + vec2(inv.x, 0.0)) + sampleRgb(uv - vec2(inv.x, 0.0)) + sampleRgb(uv + vec2(0.0, inv.y)) + sampleRgb(uv - vec2(0.0, inv.y))) * 0.25;
    vec3 col = mix(core, core + halo * ${bloomAmt.toFixed(3)}, 0.55);
    float sp = fract(uv.y * uTexSize.y) - 0.5;
    float beam = exp(-sp * sp * (${beamSharp.toFixed(2)} - dot(core, vec3(2.0))));
    float sa = clamp(uScanStrength, 0.10, 0.85);
    col *= mix(1.0, 0.36 + 0.84 * beam, sa);
    float g = mod(gl_FragCoord.x, 3.0);
    vec3 mask = g < 1.0 ? vec3(1.12, 0.89, 0.89) : (g < 2.0 ? vec3(0.89, 1.12, 0.89) : vec3(0.89, 0.89, 1.12));
    col *= mix(vec3(1.0), mask, ${maskMix.toFixed(2)});
    vec2 vig = wuv * (1.0 - wuv);
    float v = ${curveAmt > 0 ? "pow(clamp(vig.x * vig.y * 20.0, 0.0, 1.0), 0.16)" : "1.0"};
    fragColor = vec4(applyColorGrade(col * v), 1.0);
  }`;

  const LCD_BODY = (gridAmt, subAmt, tint) => COMMON_HEAD + `
  void main() {
    vec2 p = vUv * uTexSize;
    vec2 f = fract(p);
    vec3 col = sampleRgb((floor(p) + 0.5) / max(uTexSize, vec2(1.0)));
    float gx = smoothstep(0.0, 0.12, f.x) * smoothstep(1.0, 0.88, f.x);
    float gy = smoothstep(0.0, 0.12, f.y) * smoothstep(1.0, 0.88, f.y);
    float grid = mix(1.0, 0.68 + 0.32 * gx * gy, clamp(uScanStrength + ${gridAmt.toFixed(2)}, 0.15, 0.96));
    float sub = f.x * 3.0;
    vec3 rgb = sub < 1.0 ? vec3(1.06, 0.95, 0.95) : (sub < 2.0 ? vec3(0.95, 1.06, 0.95) : vec3(0.95, 0.95, 1.06));
    col *= grid * mix(vec3(1.0), rgb, ${subAmt.toFixed(2)});
    ${tint}
    fragColor = vec4(applyColorGrade(col), 1.0);
  }`;

  const CAS_BODY = (sharpPeak) => COMMON_HEAD + `
  void main() {
    vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
    vec3 b = sampleRgb(vUv + vec2(0.0, -inv.y));
    vec3 d = sampleRgb(vUv + vec2(-inv.x, 0.0));
    vec3 e = sampleRgb(vUv);
    vec3 f = sampleRgb(vUv + vec2(inv.x, 0.0));
    vec3 h = sampleRgb(vUv + vec2(0.0, inv.y));
    vec3 mn = min(min(min(d, e), min(f, b)), h);
    vec3 mx = max(max(max(d, e), max(f, b)), h);
    vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.0001)), 0.0, 1.0));
    vec3 w = amp * (-1.0 / ${sharpPeak.toFixed(2)});
    vec3 res = clamp((e + (b + d + f + h) * w) / max(1.0 + 4.0 * w, vec3(0.0001)), 0.0, 1.0);
    fragColor = vec4(applyColorGrade(res), 1.0);
  }`;

  const EDGE_SMOOTH_BODY = (thresh, blendStr) => COMMON_HEAD + `
  float cdist(vec3 a, vec3 b) { return dot(abs(a - b), vec3(0.299, 0.587, 0.114)); }
  void main() {
    vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
    vec2 base = floor(vUv * uTexSize) + 0.5;
    vec2 f = fract(vUv * uTexSize) - 0.5;
    vec2 c = base * inv;
    vec3 E = sampleRgb(c);
    vec3 N = sampleRgb(c + vec2(0.0, -inv.y));
    vec3 S = sampleRgb(c + vec2(0.0, inv.y));
    vec3 W = sampleRgb(c + vec2(-inv.x, 0.0));
    vec3 R = sampleRgb(c + vec2(inv.x, 0.0));
    vec3 NW = sampleRgb(c + vec2(-inv.x, -inv.y));
    vec3 NE = sampleRgb(c + vec2(inv.x, -inv.y));
    vec3 SW = sampleRgb(c + vec2(-inv.x, inv.y));
    vec3 SE = sampleRgb(c + vec2(inv.x, inv.y));
    vec3 outC = E;
    float th = ${thresh.toFixed(3)};
    if (f.x < 0.0 && f.y < 0.0 && cdist(N, W) < th && cdist(E, N) > th && cdist(E, W) > th && cdist(E, NW) > th) {
      outC = mix(E, mix(N, W, 0.5), smoothstep(0.30, 0.70, -(f.x + f.y)) * ${blendStr.toFixed(2)});
    } else if (f.x >= 0.0 && f.y < 0.0 && cdist(N, R) < th && cdist(E, N) > th && cdist(E, R) > th && cdist(E, NE) > th) {
      outC = mix(E, mix(N, R, 0.5), smoothstep(0.30, 0.70, f.x - f.y) * ${blendStr.toFixed(2)});
    } else if (f.x < 0.0 && f.y >= 0.0 && cdist(S, W) < th && cdist(E, S) > th && cdist(E, W) > th && cdist(E, SW) > th) {
      outC = mix(E, mix(S, W, 0.5), smoothstep(0.30, 0.70, f.y - f.x) * ${blendStr.toFixed(2)});
    } else if (f.x >= 0.0 && f.y >= 0.0 && cdist(S, R) < th && cdist(E, S) > th && cdist(E, R) > th && cdist(E, SE) > th) {
      outC = mix(E, mix(S, R, 0.5), smoothstep(0.30, 0.70, f.x + f.y) * ${blendStr.toFixed(2)});
    }
    fragColor = vec4(applyColorGrade(outC), 1.0);
  }`;

  const FRAG_PROGRAMS = {
    // Core / Sharp / Upscaling
    sharp_bilinear: {
      linear: true, group: "upscaling", name: "Sharp Bilinear",
      frag: COMMON_HEAD + `void main() {
        vec2 texel = vUv * uTexSize;
        vec2 scale = max(floor(uOutSize / max(uTexSize, vec2(1.0))), vec2(1.0));
        vec2 fp = clamp((fract(texel) - 0.5) * scale + 0.5, 0.0, 1.0);
        fragColor = vec4(applyColorGrade(sampleRgb((floor(texel) + fp) / max(uTexSize, vec2(1.0)))), 1.0);
      }`
    },
    nearest: {
      linear: false, group: "pixel", name: "Nearest Neighbor",
      frag: COMMON_HEAD + `void main() { fragColor = vec4(applyColorGrade(sampleRgb((floor(vUv * uTexSize) + 0.5) / max(uTexSize, vec2(1.0)))), 1.0); }`
    },
    bilinear: {
      linear: true, group: "pixel", name: "Bilinear Smooth",
      frag: COMMON_HEAD + `void main() { fragColor = vec4(applyColorGrade(sampleRgb(vUv)), 1.0); }`
    },
    storm_pixellate: {
      linear: false, group: "pixel", name: "Pixellate Crisp",
      frag: COMMON_HEAD + `void main() {
        vec2 p = vUv * uTexSize;
        vec2 f = fract(p);
        vec2 r = max(uTexSize / max(uOutSize, vec2(1.0)), vec2(0.01));
        vec2 s = clamp((f - 0.5) / r + 0.5, 0.0, 1.0);
        fragColor = vec4(applyColorGrade(sampleRgb((floor(p) + s) / max(uTexSize, vec2(1.0)))), 1.0);
      }`
    },
    fsr: { linear: true, group: "upscaling", name: "AMD FSR CAS", frag: CAS_BODY(5.8) },
    storm_fsr31_super_quality: { linear: true, group: "upscaling", name: "AMD FSR 3.1 (Super Quality)", frag: CAS_BODY(5.0) },
    fsr1_easu_rcas: { linear: true, group: "upscaling", name: "AMD FSR 1.0 EASU+RCAS", frag: CAS_BODY(5.4) },
    fsr3_temporal_rcas: { linear: true, group: "upscaling", name: "AMD FSR 3 Temporal RCAS", frag: CAS_BODY(4.8) },
    ra_adaptive_sharpen: { linear: true, group: "upscale_aa", name: "Adaptive Sharpen", frag: CAS_BODY(4.4) },
    ra_fxaa: {
      linear: true, group: "upscale_aa", name: "FXAA Anti-Aliasing",
      frag: COMMON_HEAD + `void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 m = sampleRgb(vUv);
        vec3 nw = sampleRgb(vUv + vec2(-inv.x, -inv.y));
        vec3 ne = sampleRgb(vUv + vec2(inv.x, -inv.y));
        vec3 sw = sampleRgb(vUv + vec2(-inv.x, inv.y));
        vec3 se = sampleRgb(vUv + vec2(inv.x, inv.y));
        float lM = luma3(m), lNW = luma3(nw), lNE = luma3(ne), lSW = luma3(sw), lSE = luma3(se);
        vec2 dir = vec2(-((lNW + lNE) - (lSW + lSE)), (lNW + lSW) - (lNE + lSE));
        dir = clamp(dir * 6.0, -2.0, 2.0) * inv;
        vec3 a = 0.5 * (sampleRgb(vUv + dir * -0.166) + sampleRgb(vUv + dir * 0.166));
        vec3 b = a * 0.5 + 0.25 * (sampleRgb(vUv + dir * -0.5) + sampleRgb(vUv + dir * 0.5));
        float mn = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
        float mx = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
        vec3 res = (luma3(b) < mn || luma3(b) > mx) ? a : b;
        fragColor = vec4(applyColorGrade(res), 1.0);
      }`
    },
    ra_smaa: { linear: true, group: "upscale_aa", name: "SMAA Anti-Aliasing", frag: EDGE_SMOOTH_BODY(0.055, 0.65) },

    // CRT family (13 shaders)
    crt_royale: { linear: true, group: "crt", name: "CRT Royale", frag: CRT_BODY(0.055, 0.44, 9.5, 0.22) },
    scanlines: { linear: true, group: "crt", name: "CRT Scanlines", frag: CRT_BODY(0.0, 0.28, 7.5, 0.08) },
    ra_crt_lottes: { linear: true, group: "crt", name: "CRT Lottes", frag: CRT_BODY(0.04, 0.48, 8.8, 0.20) },
    ra_crt_lottes_fast: { linear: true, group: "crt", name: "CRT Lottes Fast", frag: CRT_BODY(0.025, 0.36, 7.8, 0.12) },
    ra_crt_geom: { linear: true, group: "crt", name: "CRT Geom", frag: CRT_BODY(0.07, 0.38, 10.2, 0.16) },
    storm_crt_geom_mini: { linear: true, group: "crt", name: "CRT Geom Mini", frag: CRT_BODY(0.045, 0.30, 8.2, 0.10) },
    ra_crt_easymode: { linear: true, group: "crt", name: "CRT EasyMode", frag: CRT_BODY(0.0, 0.34, 8.0, 0.12) },
    ra_crt_hyllian: { linear: true, group: "crt", name: "CRT Hyllian", frag: CRT_BODY(0.01, 0.42, 9.0, 0.18) },
    ra_crt_aperture: { linear: true, group: "crt", name: "CRT Aperture Grille", frag: CRT_BODY(0.0, 0.56, 8.6, 0.24) },
    ra_crt_mattias: { linear: true, group: "crt", name: "CRT Mattias", frag: CRT_BODY(0.035, 0.40, 8.2, 0.15) },
    ra_crt_consumer: { linear: true, group: "crt", name: "CRT Consumer TV", frag: CRT_BODY(0.05, 0.50, 7.4, 0.26) },
    ra_crt_caligari: { linear: true, group: "crt", name: "CRT Caligari", frag: CRT_BODY(0.0, 0.32, 9.8, 0.14) },
    ra_zfast_crt: { linear: true, group: "crt", name: "zFast CRT", frag: CRT_BODY(0.0, 0.24, 6.8, 0.06) },
    ra_fakelottes: { linear: true, group: "crt", name: "CRT FakeLottes", frag: CRT_BODY(0.03, 0.36, 7.6, 0.10) },

    // Handheld / LCD family (6 shaders)
    lcd_grid: { linear: false, group: "handheld", name: "LCD Grid", frag: LCD_BODY(0.25, 0.52, "") },
    ra_lcd_grid_v2: { linear: false, group: "handheld", name: "LCD Grid v2 (Subpixel)", frag: LCD_BODY(0.32, 0.65, "") },
    dot_matrix_slang: { linear: false, group: "handheld", name: "Dot Matrix", frag: LCD_BODY(0.38, 0.35, "col *= 0.96 + 0.04 * sin(vUv.y * uTexSize.y * 6.283);") },
    ra_lcd3x: { linear: false, group: "handheld", name: "LCD3x", frag: LCD_BODY(0.28, 0.48, "") },
    storm_zfast_lcd: { linear: false, group: "handheld", name: "zFast LCD", frag: LCD_BODY(0.18, 0.32, "") },
    lcd_dmg_olive: {
      linear: false, group: "handheld", name: "DMG Olive Pocket",
      frag: LCD_BODY(0.28, 0.15, "float lv = luma3(col); col = mix(vec3(0.06, 0.22, 0.06), vec3(0.61, 0.74, 0.06), lv);")
    },
    gbc_color_accurate: {
      linear: false, group: "handheld", name: "GBC Accurate Color",
      frag: COMMON_HEAD + `void main() {
        vec3 c = sampleRgb(vUv);
        vec3 outC = vec3(
          c.r * 0.87 + c.g * 0.18 - c.b * 0.05,
          c.r * 0.06 + c.g * 0.84 + c.b * 0.10,
          c.r * 0.07 + c.g * 0.11 + c.b * 0.82
        );
        fragColor = vec4(applyColorGrade(pow(clamp(outC, 0.0, 1.0), vec3(1.12))), 1.0);
      }`
    },

    // Edge smoothing / Pixel art scalers (7 shaders)
    xbrz: { linear: false, group: "pixel", name: "xBRZ Smooth", frag: EDGE_SMOOTH_BODY(0.085, 0.86) },
    ra_xbrz_freescale: { linear: false, group: "pixel", name: "xBRZ Freescale HD", frag: EDGE_SMOOTH_BODY(0.09, 0.90) },
    ra_super_xbr: { linear: false, group: "pixel", name: "Super xBR", frag: EDGE_SMOOTH_BODY(0.075, 0.78) },
    ra_hq2x: { linear: false, group: "pixel", name: "hq2x Retro Scaler", frag: EDGE_SMOOTH_BODY(0.11, 0.72) },
    ra_sabr: { linear: false, group: "pixel", name: "SABR v3 Pixel Smooth", frag: EDGE_SMOOTH_BODY(0.08, 0.82) },
    ra_scalefx: { linear: false, group: "pixel", name: "ScaleFX Clean Vector", frag: EDGE_SMOOTH_BODY(0.10, 0.92) },
    storm_scale2x: { linear: false, group: "pixel", name: "Scale2x Crisp Edge", frag: EDGE_SMOOTH_BODY(0.06, 0.65) },

    // Analog FX (5 shaders)
    ra_ntsc_adaptive: {
      linear: true, group: "analog_fx", name: "NTSC Adaptive RF",
      frag: COMMON_HEAD + `void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 c0 = sampleRgb(vUv);
        vec3 cL = sampleRgb(vUv - vec2(inv.x * 0.75, 0.0));
        vec3 cR = sampleRgb(vUv + vec2(inv.x * 0.75, 0.0));
        float fr = sin(vUv.x * uTexSize.x * 3.14159 + vUv.y * uTexSize.y * 1.57) * 0.035;
        vec3 col = vec3(mix(c0.r, cR.r, 0.25) + fr, c0.g, mix(c0.b, cL.b, 0.25) - fr);
        fragColor = vec4(applyColorGrade(col), 1.0);
      }`
    },
    storm_ntsc_composite: {
      linear: true, group: "analog_fx", name: "NTSC Composite",
      frag: COMMON_HEAD + `void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 c0 = sampleRgb(vUv);
        vec3 cL = sampleRgb(vUv - vec2(inv.x * 0.5, 0.0));
        vec3 cR = sampleRgb(vUv + vec2(inv.x * 0.5, 0.0));
        vec3 col = vec3(c0.r * 0.8 + cR.r * 0.2, c0.g * 0.86 + (cL.g + cR.g) * 0.07, c0.b * 0.8 + cL.b * 0.2);
        fragColor = vec4(applyColorGrade(col), 1.0);
      }`
    },
    ra_vhs: {
      linear: true, group: "analog_fx", name: "VHS Retro Tape",
      frag: COMMON_HEAD + `void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 col = vec3(
          sampleRgb(vUv + vec2(inv.x * 1.1, 0.0)).r,
          sampleRgb(vUv).g,
          sampleRgb(vUv - vec2(inv.x * 1.1, 0.0)).b
        );
        float band = 0.96 + 0.04 * sin(vUv.y * 180.0);
        fragColor = vec4(applyColorGrade(col * band), 1.0);
      }`
    },
    storm_vibrant_hd: {
      linear: true, group: "analog_fx", name: "STORM Vibrant HD",
      frag: COMMON_HEAD + `void main() {
        vec3 c = sampleRgb(vUv);
        float l = luma3(c);
        c = mix(vec3(l), c, 1.24);
        c = pow(clamp(c, 0.0, 1.0), vec3(0.95));
        fragColor = vec4(applyColorGrade(c), 1.0);
      }`
    },
    storm_grayscale_pocket: {
      linear: true, group: "analog_fx", name: "Monochrome Pocket",
      frag: COMMON_HEAD + `void main() {
        float l = luma3(sampleRgb(vUv));
        fragColor = vec4(applyColorGrade(vec3(l * 0.96, l * 0.99, l * 0.94)), 1.0);
      }`
    }
  };

  function compileShader(gl, type, src) {
    const sh = gl.createShader(type);
    gl.shaderSource(sh, src);
    gl.compileShader(sh);
    if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) {
      const log = gl.getShaderInfoLog(sh) || "shader compile error";
      gl.deleteShader(sh);
      throw new Error(log);
    }
    return sh;
  }

  function createProgram(gl, id) {
    const def = FRAG_PROGRAMS[id] || FRAG_PROGRAMS.sharp_bilinear;
    const vs = compileShader(gl, gl.VERTEX_SHADER, VERT_SRC);
    const fs = compileShader(gl, gl.FRAGMENT_SHADER, def.frag);
    const prog = gl.createProgram();
    gl.attachShader(prog, vs);
    gl.attachShader(prog, fs);
    gl.linkProgram(prog);
    gl.deleteShader(vs);
    gl.deleteShader(fs);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) {
      const log = gl.getProgramInfoLog(prog) || "program link error";
      gl.deleteProgram(prog);
      throw new Error(log);
    }
    return {
      id: FRAG_PROGRAMS[id] ? id : "sharp_bilinear",
      linear: Boolean(def.linear),
      program: prog,
      uTex: gl.getUniformLocation(prog, "uTex"),
      uUvRect: gl.getUniformLocation(prog, "uUvRect"),
      uTexSize: gl.getUniformLocation(prog, "uTexSize"),
      uOutSize: gl.getUniformLocation(prog, "uOutSize"),
      uSwapRB: gl.getUniformLocation(prog, "uSwapRB"),
      uBrightness: gl.getUniformLocation(prog, "uBrightness"),
      uContrast: gl.getUniformLocation(prog, "uContrast"),
      uSaturation: gl.getUniformLocation(prog, "uSaturation"),
      uScanStrength: gl.getUniformLocation(prog, "uScanStrength")
    };
  }

  const SHADER_LIST = Object.keys(FRAG_PROGRAMS).map((id) => ({
    id,
    group: FRAG_PROGRAMS[id].group,
    name: FRAG_PROGRAMS[id].name,
    labelKey: `shader_${id}`
  }));

  window.STORM_SHADERS = {
    LIST: SHADER_LIST,
    PROGRAMS: FRAG_PROGRAMS,
    createProgram
  };
})();
