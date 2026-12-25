/* STORM Unified WebGL2 Shader Programs
 * Programs: nearest, bilinear, sharp_bilinear, scanlines, crt_royale, lcd_grid, xbrz, fsr
 */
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
    vec3 rgb = uSwapRB > 0.5 ? c.bgr : c.rgb;
    return rgb;
  }

  vec3 applyColorGrade(vec3 c) {
    c = (c - 0.5) * uContrast + 0.5;
    c *= uBrightness;
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(luma), c, uSaturation);
    return clamp(c, 0.0, 1.0);
  }
  `;

  const FRAG_PROGRAMS = {
    nearest: {
      linear: false,
      labelKey: "shader_nearest",
      frag: COMMON_HEAD + `
      void main() {
        vec2 px = (floor(vUv * uTexSize) + 0.5) / max(uTexSize, vec2(1.0));
        fragColor = vec4(applyColorGrade(sampleRgb(px)), 1.0);
      }`
    },
    bilinear: {
      linear: true,
      labelKey: "shader_bilinear",
      frag: COMMON_HEAD + `
      void main() {
        fragColor = vec4(applyColorGrade(sampleRgb(vUv)), 1.0);
      }`
    },
    sharp_bilinear: {
      linear: true,
      labelKey: "shader_sharp_bilinear",
      frag: COMMON_HEAD + `
      void main() {
        vec2 texel = vUv * uTexSize;
        vec2 scale = max(floor(uOutSize / max(uTexSize, vec2(1.0))), vec2(1.0));
        vec2 region = 0.5 - 0.5 / scale;
        vec2 f = fract(texel) - 0.5;
        vec2 center = floor(texel) + 0.5;
        vec2 shifted = center + clamp(f, -region, region) * scale * 0.5 + f * 0.5;
        // Classic sharp-bilinear interpolation
        vec2 fp = clamp((fract(texel) - 0.5) * scale + 0.5, 0.0, 1.0);
        vec2 uv = (floor(texel) + fp) / max(uTexSize, vec2(1.0));
        fragColor = vec4(applyColorGrade(sampleRgb(uv)), 1.0);
      }`
    },
    scanlines: {
      linear: true,
      labelKey: "shader_scanlines",
      frag: COMMON_HEAD + `
      void main() {
        vec3 col = sampleRgb(vUv);
        float y = vUv.y * uTexSize.y;
        float line = 0.5 + 0.5 * cos(y * 6.2831853);
        float strength = clamp(uScanStrength, 0.08, 0.75);
        float mask = 1.0 - strength * (1.0 - line);
        // Subtle RGB triad modulation
        float sub = fract(vLocalUv.x * uOutSize.x / 3.0);
        vec3 triad = mix(vec3(1.0), vec3(
          sub < 0.333 ? 1.08 : 0.94,
          (sub >= 0.333 && sub < 0.666) ? 1.08 : 0.94,
          sub >= 0.666 ? 1.08 : 0.94
        ), strength * 0.45);
        fragColor = vec4(applyColorGrade(col * mask * triad), 1.0);
      }`
    },
    crt_royale: {
      linear: true,
      labelKey: "shader_crt_royale",
      frag: COMMON_HEAD + `
      vec2 barrel(vec2 uv, float amt) {
        vec2 c = uv * 2.0 - 1.0;
        float r2 = dot(c, c);
        c *= 1.0 + amt * r2;
        return c * 0.5 + 0.5;
      }
      void main() {
        vec2 warped = barrel(vLocalUv, 0.055);
        if (warped.x < 0.0 || warped.x > 1.0 || warped.y < 0.0 || warped.y > 1.0) {
          fragColor = vec4(0.0, 0.0, 0.0, 1.0);
          return;
        }
        vec2 uShift = warped - vLocalUv;
        vec2 uv = vUv + uShift * 0.5;
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 core = sampleRgb(uv);
        // Bloom / halation halo
        vec3 halo = (
          sampleRgb(uv + vec2(inv.x, 0.0)) +
          sampleRgb(uv - vec2(inv.x, 0.0)) +
          sampleRgb(uv + vec2(0.0, inv.y)) +
          sampleRgb(uv - vec2(0.0, inv.y))
        ) * 0.25;
        vec3 col = mix(core, core + halo * 0.22, 0.55);
        // Gaussian scanline beam
        float scanPos = fract(uv.y * uTexSize.y) - 0.5;
        float beam = exp(-scanPos * scanPos * (9.5 - dot(core, vec3(2.2))));
        float sAmt = clamp(uScanStrength, 0.15, 0.8);
        col *= mix(1.0, 0.35 + 0.82 * beam, sAmt);
        // Aperture grille phosphor mask
        float g = mod(gl_FragCoord.x, 3.0);
        vec3 mask = g < 1.0 ? vec3(1.12, 0.88, 0.88) : (g < 2.0 ? vec3(0.88, 1.12, 0.88) : vec3(0.88, 0.88, 1.12));
        col *= mix(vec3(1.0), mask, 0.42);
        // Vignette
        vec2 vig = warped * (1.0 - warped);
        float v = pow(clamp(vig.x * vig.y * 18.0, 0.0, 1.0), 0.18);
        fragColor = vec4(applyColorGrade(col * v), 1.0);
      }`
    },
    lcd_grid: {
      linear: false,
      labelKey: "shader_lcd_grid",
      frag: COMMON_HEAD + `
      void main() {
        vec2 p = vUv * uTexSize;
        vec2 f = fract(p);
        vec3 col = sampleRgb((floor(p) + 0.5) / max(uTexSize, vec2(1.0)));
        // Crisp handheld subpixel matrix borders
        float gx = smoothstep(0.0, 0.12, f.x) * smoothstep(1.0, 0.88, f.x);
        float gy = smoothstep(0.0, 0.12, f.y) * smoothstep(1.0, 0.88, f.y);
        float grid = mix(1.0, 0.72 + 0.28 * gx * gy, clamp(uScanStrength + 0.25, 0.3, 0.95));
        float sub = f.x * 3.0;
        vec3 rgb = sub < 1.0 ? vec3(1.06, 0.95, 0.95) : (sub < 2.0 ? vec3(0.95, 1.06, 0.95) : vec3(0.95, 0.95, 1.06));
        fragColor = vec4(applyColorGrade(col * grid * mix(vec3(1.0), rgb, 0.55)), 1.0);
      }`
    },
    xbrz: {
      linear: false,
      labelKey: "shader_xbrz",
      frag: COMMON_HEAD + `
      float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
      float cdist(vec3 a, vec3 b) {
        vec3 d = a - b;
        return dot(abs(d), vec3(0.299, 0.587, 0.114));
      }
      void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec2 base = floor(vUv * uTexSize) + 0.5;
        vec2 f = fract(vUv * uTexSize) - 0.5;
        vec2 uvC = base * inv;
        vec3 E = sampleRgb(uvC);
        vec3 N = sampleRgb(uvC + vec2(0.0, -inv.y));
        vec3 S = sampleRgb(uvC + vec2(0.0,  inv.y));
        vec3 W = sampleRgb(uvC + vec2(-inv.x, 0.0));
        vec3 R = sampleRgb(uvC + vec2( inv.x, 0.0));
        vec3 NW = sampleRgb(uvC + vec2(-inv.x, -inv.y));
        vec3 NE = sampleRgb(uvC + vec2( inv.x, -inv.y));
        vec3 SW = sampleRgb(uvC + vec2(-inv.x,  inv.y));
        vec3 SE = sampleRgb(uvC + vec2( inv.x,  inv.y));

        // Edge-directed diagonal smoothing inspired by xBRZ
        vec3 outC = E;
        float thresh = 0.085;
        float dMain = cdist(N, W);
        float dAlt  = cdist(S, R);
        if (f.x < 0.0 && f.y < 0.0 && cdist(N, W) < thresh && cdist(E, N) > thresh && cdist(E, W) > thresh && cdist(E, NW) > thresh) {
          float w = smoothstep(0.32, 0.72, -(f.x + f.y));
          outC = mix(E, mix(N, W, 0.5), w * 0.85);
        } else if (f.x >= 0.0 && f.y < 0.0 && cdist(N, R) < thresh && cdist(E, N) > thresh && cdist(E, R) > thresh && cdist(E, NE) > thresh) {
          float w = smoothstep(0.32, 0.72, f.x - f.y);
          outC = mix(E, mix(N, R, 0.5), w * 0.85);
        } else if (f.x < 0.0 && f.y >= 0.0 && cdist(S, W) < thresh && cdist(E, S) > thresh && cdist(E, W) > thresh && cdist(E, SW) > thresh) {
          float w = smoothstep(0.32, 0.72, f.y - f.x);
          outC = mix(E, mix(S, W, 0.5), w * 0.85);
        } else if (f.x >= 0.0 && f.y >= 0.0 && dAlt < thresh && cdist(E, S) > thresh && cdist(E, R) > thresh && cdist(E, SE) > thresh) {
          float w = smoothstep(0.32, 0.72, f.x + f.y);
          outC = mix(E, mix(S, R, 0.5), w * 0.85);
        } else {
          // Mild anti-staircase blend on subtle gradients
          vec3 avg = (N + S + W + R) * 0.25;
          float flatAmt = 1.0 - smoothstep(0.02, 0.16, abs(luma(E) - luma(avg)));
          outC = mix(E, mix(E, avg, 0.28), flatAmt * (0.25 + 0.0 * dMain));
        }
        fragColor = vec4(applyColorGrade(outC), 1.0);
      }`
    },
    fsr: {
      linear: true,
      labelKey: "shader_fsr",
      frag: COMMON_HEAD + `
      void main() {
        vec2 inv = 1.0 / max(uTexSize, vec2(1.0));
        vec3 b = sampleRgb(vUv + vec2(0.0, -inv.y));
        vec3 d = sampleRgb(vUv + vec2(-inv.x, 0.0));
        vec3 e = sampleRgb(vUv);
        vec3 f = sampleRgb(vUv + vec2(inv.x, 0.0));
        vec3 h = sampleRgb(vUv + vec2(0.0, inv.y));
        // FidelityFX CAS-inspired adaptive contrast sharpening
        vec3 mn = min(min(min(d, e), min(f, b)), h);
        vec3 mx = max(max(max(d, e), max(f, b)), h);
        vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.0001)), 0.0, 1.0));
        float peak = -1.0 / mix(8.0, 5.0, 0.72);
        vec3 w = amp * peak;
        vec3 num = e + (b + d + f + h) * w;
        vec3 den = 1.0 + 4.0 * w;
        vec3 res = clamp(num / max(den, vec3(0.0001)), 0.0, 1.0);
        fragColor = vec4(applyColorGrade(res), 1.0);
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
    labelKey: FRAG_PROGRAMS[id].labelKey
  }));

  window.STORM_SHADERS = {
    LIST: SHADER_LIST,
    PROGRAMS: FRAG_PROGRAMS,
    createProgram
  };
})();
