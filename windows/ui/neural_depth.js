/* STORM Neural-SR v2 + Real-Time 3D Depth / Stereo DIBR WebGL2 Post-Process Pipeline (Item 15) */
(function () {
  "use strict";

  const VERT = `#version 300 es
  precision highp float;
  layout(location = 0) in vec2 aPos;
  layout(location = 1) in vec2 aUv;
  out vec2 vUv;
  void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
  }`;

  // Pass 1: Edge-directed Neural-SR v2 + bilateral denoise + deblocking + anti-ringing detail restoration
  const NEURAL_FRAG = `#version 300 es
  precision highp float;
  in vec2 vUv;
  uniform sampler2D uSrc;
  uniform vec2 uSize;
  uniform int uMode; // 0=off, 1=pixel, 2=hd, 3=ultra, 4=fmv
  uniform float uSharp;
  uniform float uDenoise;
  uniform float uDetail;
  out vec4 fragColor;

  float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

  vec3 tap(vec2 uv) { return texture(uSrc, clamp(uv, 0.0, 1.0)).rgb; }

  void main() {
    vec3 c = tap(vUv);
    if (uMode == 0) {
      fragColor = vec4(c, 1.0);
      return;
    }
    vec2 inv = 1.0 / max(uSize, vec2(1.0));
    vec3 n = tap(vUv + vec2(0.0, -inv.y));
    vec3 s = tap(vUv + vec2(0.0, inv.y));
    vec3 w = tap(vUv + vec2(-inv.x, 0.0));
    vec3 e = tap(vUv + vec2(inv.x, 0.0));
    vec3 nw = tap(vUv + vec2(-inv.x, -inv.y));
    vec3 ne = tap(vUv + vec2(inv.x, -inv.y));
    vec3 sw = tap(vUv + vec2(-inv.x, inv.y));
    vec3 se = tap(vUv + vec2(inv.x, inv.y));

    // Edge gradient tensor (approximating first convolutional feature layer)
    float gx = abs(luma(e) - luma(w));
    float gy = abs(luma(s) - luma(n));
    float d1 = abs(luma(ne) - luma(sw));
    float d2 = abs(luma(nw) - luma(se));
    float edgeMag = clamp((gx + gy + (d1 + d2) * 0.5) * 2.2, 0.0, 1.0);

    // Edge-preserving bilateral denoise (especially effective on FMV & compressed textures)
    float sigma = mix(0.03, 0.16, uDenoise) * (uMode == 4 ? 1.45 : 1.0);
    float wN = exp(-dot(n - c, n - c) / (sigma * sigma));
    float wS = exp(-dot(s - c, s - c) / (sigma * sigma));
    float wW = exp(-dot(w - c, w - c) / (sigma * sigma));
    float wE = exp(-dot(e - c, e - c) / (sigma * sigma));
    vec3 denoised = (c + n * wN + s * wS + w * wW + e * wE) / (1.0 + wN + wS + wW + wE);

    // Residual directional reconstruction
    vec3 dirH = (w + e) * 0.5;
    vec3 dirV = (n + s) * 0.5;
    vec3 dirD = (nw + ne + sw + se) * 0.25;
    vec3 dirBlend = gx < gy ? dirH : dirV;
    if (min(d1, d2) < min(gx, gy) * 0.85) dirBlend = mix(dirBlend, dirD, 0.45);

    vec3 base = uMode == 1 ? mix(c, dirBlend, edgeMag * 0.35) : mix(denoised, dirBlend, (1.0 - edgeMag) * 0.25 * uDenoise);

    // Multi-scale anti-ringing detail enhancement (Neural-SR residual head)
    vec3 blur = (n + s + w + e) * 0.25;
    vec3 detail = base - blur;
    float modeBoost = uMode == 1 ? 0.55 : (uMode == 2 ? 0.90 : (uMode == 3 ? 1.25 : 0.72));
    vec3 sharpOut = base + detail * (uSharp * modeBoost + uDetail * 0.65);

    // Local min/max clamp removes ringing halos
    vec3 lo = min(min(min(c, n), min(s, w)), e);
    vec3 hi = max(max(max(c, n), max(s, w)), e);
    vec3 clamped = clamp(sharpOut, lo - vec3(0.03), hi + vec3(0.03));

    // Gentle HDR-like micro-contrast & chroma clarity for Ultra mode
    if (uMode == 3) {
      float lv = luma(clamped);
      clamped = mix(vec3(lv), clamped, 1.0 + uDetail * 0.14);
      clamped = pow(clamp(clamped, 0.0, 1.0), vec3(0.97));
    }
    fragColor = vec4(clamp(clamped, 0.0, 1.0), 1.0);
  }`;

  // Pass 2: Real-Time Monocular Depth Estimation + DIBR Stereo Synthesis + Dubois Anaglyph + Split Compare
  const DEPTH3D_FRAG = `#version 300 es
  precision highp float;
  in vec2 vUv;
  uniform sampler2D uOrig;
  uniform sampler2D uNeural;
  uniform vec2 uSize;
  uniform int uMode; // 0=off, 1=anaglyph_rc, 2=anaglyph_gm, 3=sbs, 4=hsbs, 5=tab, 6=parallax_25d, 7=depth_preview
  uniform float uStrength;
  uniform float uConv;
  uniform float uAntiGhost;
  uniform float uSwapEyes;
  uniform float uSplitPos; // <0 disabled, 0..1 split-screen before/after divider
  uniform float uTime;
  out vec4 fragColor;

  float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

  float estimateDepth(vec2 uv) {
    vec2 cu = clamp(uv, 0.0, 1.0);
    float halfMin = cu.y < 0.5 ? 0.001 : 0.501;
    float halfMax = cu.y < 0.5 ? 0.499 : 0.999;
    vec3 c = texture(uNeural, cu).rgb;
    float lum = luma(c);
    // Perspective ground/horizon prior (bottom feels closer, top feels further)
    float persp = smoothstep(0.05, 0.95, 1.0 - cu.y);
    // Color warmth cue (warm foreground tones pop forward relative to cool sky/bg)
    float warmth = clamp((c.r - c.b) * 0.5 + 0.5, 0.0, 1.0);
    // Local contrast cue (sharp foreground subjects vs smooth bg)
    vec2 inv = 1.0 / max(uSize, vec2(1.0));
    float lR = luma(texture(uNeural, clamp(cu + vec2(inv.x * 2.0, 0.0), 0.0, 1.0)).rgb);
    float lD = luma(texture(uNeural, clamp(cu + vec2(0.0, inv.y * 2.0), vec2(0.0, halfMin), vec2(1.0, halfMax))).rgb);
    float edge = clamp((abs(lR - lum) + abs(lD - lum)) * 3.0, 0.0, 1.0);
    // HUD flatness guard near extreme top/bottom strips
    float hudGuard = smoothstep(0.0, 0.09, cu.y) * smoothstep(1.0, 0.91, cu.y);
    float d = mix(0.5, 0.36 * lum + 0.34 * persp + 0.18 * warmth + 0.12 * edge, 0.65 + 0.35 * hudGuard);
    return clamp(d, 0.0, 1.0);
  }

  vec3 sampleEye(vec2 uv, float eyeSign) {
    float d = estimateDepth(uv);
    float shift = (d - 0.5 + uConv * 0.25) * uStrength * 0.018 * eyeSign;
    vec2 suv = uv + vec2(shift, 0.0);
    // 2-tap hole fill / anti-occlusion check
    float d2 = estimateDepth(suv);
    if (abs(d2 - d) > 0.35) {
      suv = uv + vec2(shift * 0.35, 0.0);
    }
    return texture(uNeural, clamp(suv, 0.0, 1.0)).rgb;
  }

  vec3 duboisRedCyan(vec3 L, vec3 R) {
    vec3 l = mix(L, vec3(dot(L, vec3(0.299, 0.587, 0.114))), uAntiGhost * 0.35);
    vec3 r = mix(R, vec3(dot(R, vec3(0.299, 0.587, 0.114))), uAntiGhost * 0.35);
    float red   =  0.456100 * l.r + 0.500484 * l.g + 0.176381 * l.b - 0.0434706 * r.r - 0.0879388 * r.g - 0.00155529 * r.b;
    float green = -0.0400822 * l.r - 0.0378246 * l.g - 0.0157589 * l.b + 0.378476 * r.r + 0.73364 * r.g - 0.0184503 * r.b;
    float blue  = -0.0152161 * l.r - 0.0205971 * l.g - 0.00546856 * l.b - 0.0721527 * r.r - 0.112961 * r.g + 1.2264 * r.b;
    return clamp(vec3(red, green, blue), 0.0, 1.0);
  }

  vec3 greenMagenta(vec3 L, vec3 R) {
    return clamp(vec3(R.r * 0.92 + L.r * 0.08, L.g * 0.96, R.b * 0.95 + L.b * 0.05), 0.0, 1.0);
  }

  void main() {
    if (uSplitPos >= 0.0 && vUv.x < uSplitPos) {
      fragColor = vec4(texture(uOrig, vUv).rgb, 1.0);
      return;
    }
    if (uSplitPos >= 0.0 && abs(vUv.x - uSplitPos) < (1.5 / max(uSize.x, 1.0))) {
      fragColor = vec4(0.54, 0.36, 0.96, 1.0);
      return;
    }

    float swap = uSwapEyes > 0.5 ? -1.0 : 1.0;
    vec3 outC;
    if (uMode == 0) {
      outC = texture(uNeural, vUv).rgb;
    } else if (uMode == 1) {
      outC = duboisRedCyan(sampleEye(vUv, -1.0 * swap), sampleEye(vUv, 1.0 * swap));
    } else if (uMode == 2) {
      outC = greenMagenta(sampleEye(vUv, -1.0 * swap), sampleEye(vUv, 1.0 * swap));
    } else if (uMode == 3 || uMode == 4) {
      vec2 sub = vUv.x < 0.5 ? vec2(vUv.x * 2.0, vUv.y) : vec2((vUv.x - 0.5) * 2.0, vUv.y);
      float eye = (vUv.x < 0.5 ? -1.0 : 1.0) * swap;
      outC = sampleEye(sub, eye);
    } else if (uMode == 5) {
      vec2 sub = vUv.y < 0.5 ? vec2(vUv.x, vUv.y * 2.0) : vec2(vUv.x, (vUv.y - 0.5) * 2.0);
      float eye = (vUv.y < 0.5 ? -1.0 : 1.0) * swap;
      outC = sampleEye(sub, eye);
    } else if (uMode == 6) {
      float wave = sin(uTime * 1.15) * 0.75;
      outC = sampleEye(vUv, wave * swap);
    } else {
      float d = estimateDepth(vUv);
      outC = mix(vec3(0.08, 0.14, 0.38), vec3(1.0, 0.85, 0.25), d);
    }
    fragColor = vec4(outC, 1.0);
  }`;

  const NEURAL_MAP = { off: 0, neural_pixel: 1, neural_hd: 2, neural_ultra: 3, neural_fmv: 4 };
  const DEPTH_MAP = { off: 0, anaglyph_rc: 1, anaglyph_gm: 2, sbs: 3, hsbs: 4, tab: 5, parallax_25d: 6, depth_preview: 7 };

  function compile(gl, type, src) {
    const sh = gl.createShader(type);
    gl.shaderSource(sh, src);
    gl.compileShader(sh);
    if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) {
      console.error("[STORM NeuralDepth]", gl.getShaderInfoLog(sh));
      gl.deleteShader(sh);
      return null;
    }
    return sh;
  }

  function link(gl, fsSrc) {
    const vs = compile(gl, gl.VERTEX_SHADER, VERT);
    const fs = compile(gl, gl.FRAGMENT_SHADER, fsSrc);
    if (!vs || !fs) return null;
    const p = gl.createProgram();
    gl.attachShader(p, vs);
    gl.attachShader(p, fs);
    gl.linkProgram(p);
    gl.deleteShader(vs);
    gl.deleteShader(fs);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) {
      console.error("[STORM NeuralDepth link]", gl.getProgramInfoLog(p));
      gl.deleteProgram(p);
      return null;
    }
    return p;
  }

  class NeuralDepthPipeline {
    constructor(gl) {
      this.gl = gl;
      this.neuralProg = link(gl, NEURAL_FRAG);
      this.depthProg = link(gl, DEPTH3D_FRAG);
      this.fboA = null;
      this.texA = null;
      this.fboB = null;
      this.texB = null;
      this.w = 0;
      this.h = 0;
      this.t0 = performance.now();

      const verts = new Float32Array([-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1]);
      this.vao = gl.createVertexArray();
      gl.bindVertexArray(this.vao);
      const vbo = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
      gl.bufferData(gl.ARRAY_BUFFER, verts, gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 16, 0);
      gl.enableVertexAttribArray(1);
      gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 16, 8);
      gl.bindVertexArray(null);
    }

    ensureFbos(w, h) {
      if (this.w === w && this.h === h && this.fboA && this.fboB) return;
      const gl = this.gl;
      if (this.fboA) gl.deleteFramebuffer(this.fboA);
      if (this.texA) gl.deleteTexture(this.texA);
      if (this.fboB) gl.deleteFramebuffer(this.fboB);
      if (this.texB) gl.deleteTexture(this.texB);

      const make = () => {
        const tex = gl.createTexture();
        gl.bindTexture(gl.TEXTURE_2D, tex);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
        const fbo = gl.createFramebuffer();
        gl.bindFramebuffer(gl.FRAMEBUFFER, fbo);
        gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, tex, 0);
        return [fbo, tex];
      };
      [this.fboA, this.texA] = make();
      [this.fboB, this.texB] = make();
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      this.w = w;
      this.h = h;
    }

    isActive(opts) {
      return (opts && ((opts.neural_mode && opts.neural_mode !== "off") || (opts.depth3d_mode && opts.depth3d_mode !== "off") || (typeof opts.splitPos === "number" && opts.splitPos >= 0)));
    }

    // Renders base shader pass into fboA, runs Neural-SR into fboB, runs 3D Depth to default framebuffer.
    runWithCallback(w, h, opts, drawBasePass) {
      if (!this.neuralProg || !this.depthProg) {
        drawBasePass();
        return;
      }
      const gl = this.gl;
      this.ensureFbos(Math.max(1, w), Math.max(1, h));

      // 0: Base shader into fboA
      gl.bindFramebuffer(gl.FRAMEBUFFER, this.fboA);
      gl.viewport(0, 0, w, h);
      drawBasePass();

      // 1: Neural-SR pass fboA -> fboB
      gl.bindFramebuffer(gl.FRAMEBUFFER, this.fboB);
      gl.viewport(0, 0, w, h);
      gl.useProgram(this.neuralProg);
      gl.bindVertexArray(this.vao);
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, this.texA);
      gl.uniform1i(gl.getUniformLocation(this.neuralProg, "uSrc"), 0);
      gl.uniform2f(gl.getUniformLocation(this.neuralProg, "uSize"), w, h);
      gl.uniform1i(gl.getUniformLocation(this.neuralProg, "uMode"), NEURAL_MAP[opts.neural_mode] || 0);
      gl.uniform1f(gl.getUniformLocation(this.neuralProg, "uSharp"), opts.neural_sharpness ?? 0.6);
      gl.uniform1f(gl.getUniformLocation(this.neuralProg, "uDenoise"), opts.neural_denoise ?? 0.25);
      gl.uniform1f(gl.getUniformLocation(this.neuralProg, "uDetail"), opts.neural_detail ?? 0.5);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);

      // 2: 3D Depth + Dubois + Split-Compare pass -> screen
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      gl.viewport(0, 0, w, h);
      gl.useProgram(this.depthProg);
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, this.texA);
      gl.uniform1i(gl.getUniformLocation(this.depthProg, "uOrig"), 0);
      gl.activeTexture(gl.TEXTURE1);
      gl.bindTexture(gl.TEXTURE_2D, this.texB);
      gl.uniform1i(gl.getUniformLocation(this.depthProg, "uNeural"), 1);
      gl.uniform2f(gl.getUniformLocation(this.depthProg, "uSize"), w, h);
      gl.uniform1i(gl.getUniformLocation(this.depthProg, "uMode"), DEPTH_MAP[opts.depth3d_mode] || 0);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uStrength"), opts.depth3d_strength ?? 0.5);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uConv"), opts.depth3d_convergence ?? 0.0);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uAntiGhost"), opts.depth3d_antighost ?? 0.35);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uSwapEyes"), opts.depth3d_swap_eyes ? 1.0 : 0.0);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uSplitPos"), typeof opts.splitPos === "number" ? opts.splitPos : -1.0);
      gl.uniform1f(gl.getUniformLocation(this.depthProg, "uTime"), (performance.now() - this.t0) * 0.001);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      gl.bindVertexArray(null);
    }
  }

  window.STORM_NEURAL_DEPTH = {
    NEURAL_MODES: ["off", "neural_pixel", "neural_hd", "neural_ultra", "neural_fmv"],
    DEPTH_MODES: ["off", "anaglyph_rc", "anaglyph_gm", "sbs", "hsbs", "tab", "parallax_25d", "depth_preview"],
    create(gl) { return new NeuralDepthPipeline(gl); }
  };
})();
