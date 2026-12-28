/* STORM Unified WebGL2 + WebSocket Video Viewport, Dual-Screen, 3D Skins, Bezels, VMU & Volumetric Pad
 *
 * /ws/video?token=<SESSION_TOKEN> exact wire contract:
 *   Binary frame packet (little-endian, 16-byte header + RGBA8888 payload):
 *     Offset  Size  Type   Field
 *     0       4     u32    width   (frame pixel width)
 *     4       4     u32    height  (frame pixel height; vertical stacked height when dual_screen_stacked)
 *     8       4     u32    flags:
 *                            bit 0 (0x01) = dual_screen_stacked
 *                            bit 1 (0x02) = vmu_attached
 *                            bit 2 (0x04) = paused
 *                            bit 3 (0x08) = has_rumble
 *     12      4     u32    seq     (monotonic frame counter)
 *     16      W*H*4 u8[]   tight RGBA8888 pixel buffer
 *     opt.    ...          if (flags & 0x02) and trailing bytes present:
 *                            either (u32 vw, u32 vh, vw*vh*4 RGBA) or raw 48*32*4 (6144 bytes)
 *
 *   Server -> Client telemetry JSON text packet (~10 Hz):
 *     {"fps":60.0,"audio_fill":0.5,"rumble":0,"disc_index":0,"disc_count":1,
 *      "rewind_frames":0,"paused":false,"running":true,"vmu_b64":null}
 *
 *   Client -> Server low-latency input JSON text packet:
 *     {"type":"keys","mask":0,"port":0}
 *     {"type":"pointer","x":0.5,"y":0.5,"down":true,"kind":"touch|lightgun"}
 *     {"type":"vmu_keys","mask":0}
 */
(function () {
  "use strict";

  const FLAG_DUAL_STACKED = 0x01;
  const FLAG_VMU_ATTACHED = 0x02;
  const FLAG_PAUSED = 0x04;
  const FLAG_HAS_RUMBLE = 0x08;

  // Canonical button bitmask map (matches standard retro joypad / Rust host)
  const BTN_BITS = {
    B: 1 << 0,
    Y: 1 << 1,
    C_DOWN: 1 << 1,
    SELECT: 1 << 2,
    COIN: 1 << 2,
    START: 1 << 3,
    UP: 1 << 4,
    DOWN: 1 << 5,
    LEFT: 1 << 6,
    RIGHT: 1 << 7,
    A: 1 << 8,
    FIRE: 1 << 8,
    X: 1 << 9,
    D: 1 << 9,
    C_UP: 1 << 9,
    L: 1 << 10,
    L1: 1 << 10,
    R: 1 << 11,
    R1: 1 << 11,
    L2: 1 << 12,
    ZL: 1 << 12,
    R2: 1 << 13,
    ZR: 1 << 13,
    C_LEFT: 1 << 13,
    C: 1 << 14,
    C_RIGHT: 1 << 14,
    FIRE2: 1 << 14,
    Z: 1 << 15,
    HOME: 1 << 16,
    MODE: 1 << 17,
    TURBO_A: 1 << 18,
    TURBO_B: 1 << 19,
    KEY_1: 1 << 20,
    KEY_2: 1 << 21,
    KEY_3: 1 << 22,
    KEY_4: 1 << 23,
    KEY_5: 1 << 24,
    KEY_6: 1 << 25,
    KEY_7: 1 << 26,
    KEY_8: 1 << 27,
    KEY_9: 1 << 28,
    "KEY_*": 1 << 29,
    KEY_STAR: 1 << 29,
    KEY_0: 1 << 30,
    "KEY_#": 1 << 31,
    KEY_HASH: 1 << 31
  };

  const ASPECT_RATIOS = {
    "4:3": 4 / 3,
    "16:9": 16 / 9,
    "16:10": 16 / 10,
    "3:2": 3 / 2,
    "5:3": 5 / 3,
    "8:7": 8 / 7,
    "10:9": 10 / 9,
    "12:7": 384 / 224,
    "384:224": 384 / 224,
    "160:102": 160 / 102,
    "20:19": 20 / 19
  };

  function resolvePlatformAspect(plat, fw, fh) {
    const p = String(plat || "").toLowerCase();
    if (p.includes("virtual_boy") || p.includes("virtualboy")) return 384 / 224;
    if (p.includes("pokewalker") || p.includes("pokemini") || p.includes("pokemon_mini") || p === "gba" || p === "vmu") return 3 / 2;
    if (p === "gb" || p === "gb_dmg" || p === "gbpocket" || p === "gbc" || p.includes("game_gear") || p === "gg") return 10 / 9;
    if (p.includes("pc8001") || p.includes("pc88") || p.includes("pc98") || p.includes("sinclair_ql") || p === "ql" || p === "vga") return 16 / 10;
    if (p.includes("wii_u") || p.includes("wiiu") || p === "wii" || p === "wii_based") return 16 / 9;
    if (p.includes("lynx")) return 160 / 102;
    if (p === "ngp" || p === "ngpc" || p.includes("neogeo_pocket")) return 20 / 19;
    if (p === "3ds" || p === "new3ds") return 5 / 3;
    if (fw > 0 && fh > 0) return fw / fh;
    return 4 / 3;
  }

  const Viewport = {
    canvas: null,
    gl: null,
    vao: null,
    tex: null,
    programs: {},
    activeShaderId: "sharp_bilinear",
    frameW: 0,
    frameH: 0,
    frameFlags: 0,
    frameSeq: 0,
    dualMode: "vertical",
    dualSwapped: false,
    screenCount: 2,
    activePlatform: "",
    _dualSubRects: null,
    aspectMode: "auto",
    integerScale: false,
    brightness: 1.0,
    contrast: 1.0,
    saturation: 1.0,
    scanStrength: 0.28,
    pointerKind: "touch",
    ws: null,
    wsToken: "",
    reconnectTimer: null,
    running: false,
    calibrationActive: false,
    calibrationImg: null,
    calibrationLoaded: false,
    skinsManifest: null,
    bezelsManifest: null,
    activeSkin: null,
    activeBezel: null,
    pressedButtons: new Set(),
    onInput: null,
    onPointer: null,
    onTelemetry: null,
    _fpsCount: 0,
    _fpsLastTs: 0,
    _rafPending: false,
    _latestBuf: null,
    _latestVmu: null,
    _vmuDrag: null,
    _previewCanvas: null,
    _previewGl: null,
    _previewTex: null,
    _previewVao: null,
    _previewProgs: {},
    neuralOptions: {
      neural_mode: "off",
      neural_sharpness: 0.6,
      neural_denoise: 0.25,
      neural_detail: 0.5,
      depth3d_mode: "off",
      depth3d_strength: 0.5,
      depth3d_convergence: 0.0,
      depth3d_antighost: 0.35,
      depth3d_swap_eyes: false,
      splitPos: -1.0
    },
    _ndMain: null,
    _ndPreview: null,
    _previewSkinId: "none",
    _previewBezelId: "none",
    _lastCanvasInfo: { w: 256, h: 224 },

    init(opts) {
      this.canvas = document.getElementById("glCanvas");
      if (!this.canvas) return;
      this.onInput = opts && opts.onInput ? opts.onInput : null;
      this.onPointer = opts && opts.onPointer ? opts.onPointer : null;
      this.onTelemetry = opts && opts.onTelemetry ? opts.onTelemetry : null;
      this.wsToken = (opts && opts.token) || "";

      this.initGl();
      this.bindPointerLayer();
      this.bindVmuDrag();
      this.loadCalibrationImage();
      this.loadManifests();

      window.addEventListener("resize", () => this.fitStage());
    },

    initGl() {
      const gl = this.canvas.getContext("webgl2", {
        alpha: false,
        antialias: false,
        depth: false,
        stencil: false,
        preserveDrawingBuffer: false,
        powerPreference: "high-performance"
      });
      if (!gl) {
        this.gl = null;
        return;
      }
      this.gl = gl;

      const verts = new Float32Array([
        -1, -1, 0, 1,
         1, -1, 1, 1,
        -1,  1, 0, 0,
         1,  1, 1, 0
      ]);
      const vao = gl.createVertexArray();
      gl.bindVertexArray(vao);
      const vbo = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
      gl.bufferData(gl.ARRAY_BUFFER, verts, gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 16, 0);
      gl.enableVertexAttribArray(1);
      gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 16, 8);
      gl.bindVertexArray(null);
      this.vao = vao;

      const tex = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, tex);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
      this.tex = tex;

      this.programs = {};
      if (window.STORM_NEURAL_DEPTH) {
        this._ndMain = window.STORM_NEURAL_DEPTH.create(gl);
      }
      this.setShader(this.activeShaderId);
    },

    getOrCreateProgram(id) {
      if (!this.gl || !window.STORM_SHADERS) return null;
      if (!this.programs[id]) {
        try {
          this.programs[id] = window.STORM_SHADERS.createProgram(this.gl, id);
        } catch (err) {
          console.error("[STORM shader]", id, err);
          if (id !== "nearest") return this.getOrCreateProgram("nearest");
          return null;
        }
      }
      return this.programs[id];
    },

    setShader(id) {
      this.activeShaderId = id || "sharp_bilinear";
      this.renderFrame();
      this.renderPreview();
    },

    setColorOptions(opts) {
      if (!opts) return;
      if (typeof opts.brightness === "number") this.brightness = opts.brightness;
      if (typeof opts.contrast === "number") this.contrast = opts.contrast;
      if (typeof opts.saturation === "number") this.saturation = opts.saturation;
      if (typeof opts.scanStrength === "number") this.scanStrength = opts.scanStrength;
      if (opts.aspectMode) this.aspectMode = opts.aspectMode;
      if (typeof opts.integerScale === "boolean") this.integerScale = opts.integerScale;
      if (opts.dualMode) this.dualMode = opts.dualMode;
      if (opts.pointerKind) this.pointerKind = opts.pointerKind;
      ["neural_mode", "neural_sharpness", "neural_denoise", "neural_detail",
       "depth3d_mode", "depth3d_strength", "depth3d_convergence",
       "depth3d_antighost", "depth3d_swap_eyes", "splitPos"].forEach((k) => {
        if (opts[k] !== undefined) this.neuralOptions[k] = opts[k];
      });
      this.fitStage();
      this.renderFrame();
      this.renderPreview();
    },

    captureProcessedCanvas(fmt, quality) {
      if (!this.canvas) return "";
      const mime = fmt === "jpeg" || fmt === "jpg" ? "image/jpeg" : (fmt === "webp" ? "image/webp" : "image/png");
      try {
        return this.canvas.toDataURL(mime, Math.max(0.4, Math.min(1.0, (Number(quality) || 92) / 100)));
      } catch (_e) {
        return "";
      }
    },

    setDualLayout(mode) {
      if (mode === "swap") {
        this.dualSwapped = !this.dualSwapped;
      } else if (mode) {
        this.dualMode = mode;
      }
      this.fitStage();
      this.renderFrame();
    },

    computeMask(buttons) {
      let mask = 0;
      for (const b of buttons) {
        if (BTN_BITS[b]) mask |= BTN_BITS[b];
      }
      return mask >>> 0;
    },

    sendWsJson(obj) {
      if (this.ws && this.ws.readyState === WebSocket.OPEN) {
        try {
          this.ws.send(JSON.stringify(obj));
          return true;
        } catch (_e) {
          return false;
        }
      }
      return false;
    },

    sendKeys(buttons, port) {
      const mask = typeof buttons === "number" ? (buttons >>> 0) : this.computeMask(buttons);
      const sent = this.sendWsJson({ type: "keys", mask, port: port || 0 });
      if (!sent && this.onInput) this.onInput(mask, port || 0, buttons);
    },

    sendPointer(x, y, down, kind) {
      const payload = {
        type: "pointer",
        x: Number(x.toFixed(4)),
        y: Number(y.toFixed(4)),
        down: Boolean(down),
        kind: kind || this.pointerKind || "touch"
      };
      const sent = this.sendWsJson(payload);
      if (!sent && this.onPointer) this.onPointer(payload);
    },

    sendVmuKeys(mask) {
      this.sendWsJson({ type: "vmu_keys", mask: mask >>> 0 });
    },

    loadCalibrationImage() {
      const img = new Image();
      img.onload = () => {
        this.calibrationImg = img;
        this.calibrationLoaded = true;
        if (this.calibrationActive || !this.frameW) {
          this.uploadCalibration();
        }
      };
      img.onerror = () => {
        this.calibrationLoaded = false;
      };
      img.src = "/assets/tv_card_indian_head.png";
    },

    uploadCalibration() {
      if (!this.gl || !this.calibrationLoaded || !this.calibrationImg) return;
      const gl = this.gl;
      gl.bindTexture(gl.TEXTURE_2D, this.tex);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, this.calibrationImg);
      this.frameW = this.calibrationImg.naturalWidth || 640;
      this.frameH = this.calibrationImg.naturalHeight || 480;
      this.fitStage();
      this.renderFrame();
    },

    setCalibration(enabled) {
      this.calibrationActive = Boolean(enabled);
      const badge = document.getElementById("calibrationBadge");
      if (badge) badge.classList.toggle("hidden", !this.calibrationActive);
      if (this.calibrationActive) this.uploadCalibration();
    },

    async loadManifests() {
      try {
        const r = await fetch("/assets/skins3d/skins3d_manifest.json");
        if (r.ok) this.skinsManifest = await r.json();
      } catch (_e) {}
      try {
        const r = await fetch("/assets/bezels/bezel_manifest.json");
        if (r.ok) this.bezelsManifest = await r.json();
      } catch (_e) {}
    },

    findManifestDecor(manifest, id) {
      if (!manifest || !id || id === "none") return null;
      const list = Array.isArray(manifest) ? manifest : (manifest.skins || manifest.bezels || manifest.items || []);
      return list.find((it) => (it.id || it.name) === id) || null;
    },

    resolveEffectiveDecor(decor, manifest, isPortrait) {
      if (!decor) return null;
      const list = Array.isArray(manifest) ? manifest : (manifest && (manifest.skins || manifest.bezels || manifest.items)) || [];
      const plat = String(this.activePlatform || "").toLowerCase();
      const isSingle = this.screenCount === 1 || plat.includes("virtual_boy") || plat.includes("pokewalker");
      if (!isSingle) return decor;
      const cutouts = this.resolveDecorCutouts(decor, isPortrait, false);
      const isDualDecor = Boolean(decor.dual || decor.dualScreen || cutouts.length >= 2);
      const style = decor.style || decor.variantStyle || String(decor.id || "").split("__").pop();
      const targetPlat = plat.includes("virtual_boy") ? "virtual_boy" : (plat.includes("pokewalker") ? "pokewalker" : "");
      const decorPlat = String(decor.platform || "").toLowerCase();
      if (targetPlat && decorPlat !== targetPlat) {
        const match = list.find((it) => String(it.platform || "").toLowerCase() === targetPlat && (it.style === style || it.variantStyle === style || String(it.id || "").endsWith("__" + style)))
          || list.find((it) => String(it.platform || "").toLowerCase() === targetPlat);
        return match || null;
      }
      if (isDualDecor && !decor.dualSupported) {
        const match = list.find((it) => {
          const ip = String(it.platform || "").toLowerCase();
          const ic = this.resolveDecorCutouts(it, isPortrait, false);
          return !it.dual && !it.dualScreen && ic.length === 1 && (!targetPlat || ip === targetPlat || ip === decorPlat);
        });
        return match || null;
      }
      return decor;
    },

    applySkin(skinId) {
      this._previewSkinId = skinId || "none";
      const layer = document.getElementById("skin3dLayer");
      const img = document.getElementById("skin3dImg");
      if (!layer || !img) return;
      const found = this.findManifestDecor(this.skinsManifest, skinId);
      if (!found) {
        this.activeSkin = null;
        layer.classList.add("hidden");
        img.removeAttribute("src");
        this.fitStage();
        return;
      }
      this.activeSkin = found;
      this.fitStage();
    },

    renderSkinTouchZones(skin, isPortrait) {
      const layer = document.getElementById("skin3dLayer");
      if (!layer) return;
      layer.querySelectorAll(".skin-hitbox").forEach((el) => el.remove());
      const regions = isPortrait ? (skin.touchRegions || {}) : (skin.landscapeTouchRegions || skin.touchRegions || {});
      Object.entries(regions).forEach(([k, r]) => {
        if (!r || !r.w || !r.h) return;
        const btn = document.createElement("div");
        btn.className = "skin-hitbox";
        btn.style.cssText = `position:absolute;left:${r.x * 100}%;top:${r.y * 100}%;width:${r.w * 100}%;height:${r.h * 100}%;z-index:3;pointer-events:auto;cursor:pointer;`;
        btn.setAttribute("data-skin-btn", k.toUpperCase());
        const mapKey = (ev) => {
          const upper = k.toUpperCase();
          if (upper === "DPAD") {
            const br = btn.getBoundingClientRect();
            const dx = (ev.clientX - (br.left + br.width / 2)) / (br.width / 2);
            const dy = (ev.clientY - (br.top + br.height / 2)) / (br.height / 2);
            const dirs = [];
            if (dy < -0.28) dirs.push("UP");
            if (dy > 0.28) dirs.push("DOWN");
            if (dx < -0.28) dirs.push("LEFT");
            if (dx > 0.28) dirs.push("RIGHT");
            return dirs;
          }
          return [upper];
        };
        const down = (ev) => {
          ev.preventDefault();
          mapKey(ev).forEach((b) => this.pressedButtons.add(b));
          this.sendKeys(this.pressedButtons, 0);
        };
        const up = () => {
          ["UP","DOWN","LEFT","RIGHT",k.toUpperCase()].forEach((b) => this.pressedButtons.delete(b));
          this.sendKeys(this.pressedButtons, 0);
        };
        btn.addEventListener("pointerdown", (ev) => { btn.setPointerCapture(ev.pointerId); down(ev); });
        btn.addEventListener("pointerup", up);
        btn.addEventListener("pointercancel", up);
        layer.appendChild(btn);
      });
    },

    applyBezel(bezelId) {
      this._previewBezelId = bezelId || "none";
      const layer = document.getElementById("bezelLayer");
      const img = document.getElementById("bezelImg");
      if (!layer || !img) return;
      const found = this.findManifestDecor(this.bezelsManifest, bezelId);
      if (!found) {
        this.activeBezel = null;
        layer.classList.add("hidden");
        img.removeAttribute("src");
        this.fitStage();
        return;
      }
      this.activeBezel = found;
      this.fitStage();
    },

    resolveDecorCutouts(decor, isPortrait, wantDual) {
      if (!decor) return [];
      const dualArr = isPortrait ? decor.dualCutouts : (decor.landscapeDualCutouts || decor.dualCutouts);
      if (wantDual && Array.isArray(dualArr) && dualArr.length >= 2) {
        const validDual = dualArr
          .filter((c) => c && c.right > c.left && c.bottom > c.top)
          .map((c) => ({ x: c.left, y: c.top, w: c.right - c.left, h: c.bottom - c.top }));
        if (validDual.length >= 2) return validDual;
      }
      const arr = isPortrait ? decor.cutouts : (decor.landscapeCutouts || decor.cutouts);
      if (Array.isArray(arr) && arr.length > 0) {
        const valid = arr
          .filter((c) => c && c.right > c.left && c.bottom > c.top)
          .map((c) => ({ x: c.left, y: c.top, w: c.right - c.left, h: c.bottom - c.top }));
        if (valid.length > 0) return valid;
      }
      if (isPortrait && decor.portraitCutoutRight > decor.portraitCutoutLeft) {
        return [{ x: decor.portraitCutoutLeft, y: decor.portraitCutoutTop, w: decor.portraitCutoutRight - decor.portraitCutoutLeft, h: decor.portraitCutoutBottom - decor.portraitCutoutTop }];
      }
      if (!isPortrait && decor.cutoutRight > decor.cutoutLeft) {
        return [{ x: decor.cutoutLeft, y: decor.cutoutTop, w: decor.cutoutRight - decor.cutoutLeft, h: decor.cutoutBottom - decor.cutoutTop }];
      }
      const fb = (isPortrait ? decor.cutout_portrait : decor.cutout_landscape) || decor.viewport || null;
      return fb ? [fb] : [];
    },
    resolveDecorCutout(decor, isPortrait) {
      const list = this.resolveDecorCutouts(decor, isPortrait);
      return list.length ? list[0] : null;
    },

    connect(token) {
      this.wsToken = token || this.wsToken || "";
      this.running = true;
      if (this.reconnectTimer) {
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = null;
      }
      if (this.ws) {
        try { this.ws.close(); } catch (_e) {}
        this.ws = null;
      }
      const proto = location.protocol === "https:" ? "wss:" : "ws:";
      const q = this.wsToken ? ("?token=" + encodeURIComponent(this.wsToken)) : "";
      const url = proto + "//" + location.host + "/ws/video" + q;
      let ws;
      try {
        ws = new WebSocket(url);
      } catch (_e) {
        this.scheduleReconnect();
        return;
      }
      ws.binaryType = "arraybuffer";
      ws.onmessage = (ev) => {
        if (typeof ev.data === "string") {
          this.handleTelemetry(ev.data);
        } else if (ev.data instanceof ArrayBuffer) {
          this.handleBinaryFrame(ev.data);
        }
      };
      ws.onclose = () => {
        if (this.running) this.scheduleReconnect();
      };
      ws.onerror = () => {
        try { ws.close(); } catch (_e) {}
      };
      this.ws = ws;
      this._fpsLastTs = performance.now();
      this._fpsCount = 0;
    },

    disconnect() {
      this.running = false;
      if (this.reconnectTimer) {
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = null;
      }
      if (this.ws) {
        try { this.ws.close(); } catch (_e) {}
        this.ws = null;
      }
    },

    scheduleReconnect() {
      if (!this.running || this.reconnectTimer) return;
      this.reconnectTimer = setTimeout(() => {
        this.reconnectTimer = null;
        if (this.running) this.connect(this.wsToken);
      }, 1200);
    },

    handleTelemetry(raw) {
      let msg;
      try { msg = JSON.parse(raw); } catch (_e) { return; }
      if (msg.ra_event && window.STORM_APP && window.STORM_APP.handleRaEvent) {
        window.STORM_APP.handleRaEvent(msg.ra_event);
        return;
      }
      if (msg.vmu_b64) {
        this.decodeVmuBase64(msg.vmu_b64);
      }
      let stageDirty = false;
      if (typeof msg.screen_count === "number" && msg.screen_count !== this.screenCount) {
        this.screenCount = msg.screen_count;
        stageDirty = true;
      }
      if (msg.active_platform && msg.active_platform !== this.activePlatform) {
        this.activePlatform = msg.active_platform;
        stageDirty = true;
      }
      if (stageDirty) this.fitStage();
      if (this.onTelemetry) {
        this.onTelemetry({
          fps: typeof msg.fps === "number" ? msg.fps : null,
          audio_fill: typeof msg.audio_fill === "number" ? msg.audio_fill : 0,
          rumble: msg.rumble || 0,
          disc_index: msg.disc_index || 0,
          disc_count: msg.disc_count || 1,
          rewind_frames: msg.rewind_frames || 0,
          paused: Boolean(msg.paused),
          fast_forward: typeof msg.fast_forward === "number" ? msg.fast_forward : Boolean(msg.fast_forward),
          speed_multiplier: typeof msg.speed_multiplier === "number" ? msg.speed_multiplier : (typeof msg.fast_forward === "number" ? msg.fast_forward : null),
          speed_label: msg.speed_label || null,
          active_platform: msg.active_platform || "",
          screen_count: typeof msg.screen_count === "number" ? msg.screen_count : null,
          rewinding: Boolean(msg.rewinding),
          mic_active: Boolean(msg.mic_active),
          lid_closed: Boolean(msg.lid_closed),
          running: msg.running !== false
        });
      }
    },

    decodeVmuBase64(b64) {
      try {
        const bin = atob(b64);
        const bytes = new Uint8Array(bin.length);
        for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
        // 48x32 RGBA8888 (6144 bytes)
        if (bytes.length === 48 * 32 * 4) {
          this.drawVmu(48, 32, bytes);
        } else if (bytes.length === (48 * 32) / 8) {
          // 1-bit monochrome LCD (192 bytes)
          const rgba = new Uint8Array(48 * 32 * 4);
          for (let i = 0; i < 48 * 32; i++) {
            const on = (bytes[i >> 3] >> (7 - (i & 7))) & 1;
            const o = i * 4;
            rgba[o] = on ? 16 : 164;
            rgba[o + 1] = on ? 28 : 196;
            rgba[o + 2] = on ? 22 : 166;
            rgba[o + 3] = 255;
          }
          this.drawVmu(48, 32, rgba);
        }
      } catch (_e) {}
    },

    handleBinaryFrame(buf) {
      if (buf.byteLength < 16) return;
      const dv = new DataView(buf);
      const w = dv.getUint32(0, true);
      const h = dv.getUint32(4, true);
      const flags = dv.getUint32(8, true);
      const seq = dv.getUint32(12, true);
      const pxBytes = w * h * 4;
      if (!w || !h || buf.byteLength < 16 + pxBytes) return;

      this._latestBuf = { w, h, flags, seq, buf, pxBytes };

      if (flags & FLAG_VMU_ATTACHED) {
        const tailOff = 16 + pxBytes;
        const tailLen = buf.byteLength - tailOff;
        if (tailLen === 48 * 32 * 4) {
          this._latestVmu = { w: 48, h: 32, data: new Uint8Array(buf, tailOff, 48 * 32 * 4) };
        } else if (tailLen >= 8) {
          const vw = dv.getUint32(tailOff, true);
          const vh = dv.getUint32(tailOff + 4, true);
          const vBytes = vw * vh * 4;
          if (vw > 0 && vh > 0 && tailLen >= 8 + vBytes) {
            this._latestVmu = { w: vw, h: vh, data: new Uint8Array(buf, tailOff + 8, vBytes) };
          }
        }
      }

      if (!this._rafPending) {
        this._rafPending = true;
        requestAnimationFrame(() => {
          this._rafPending = false;
          this.flushLatestFrame();
        });
      }
    },

    flushLatestFrame() {
      if (document.hidden) return;
      const f = this._latestBuf;
      if (!f || !this.gl || !this.tex) return;
      if ((f.flags & FLAG_PAUSED) && this.frameSeq === f.seq && this.frameW === f.w && this.frameH === f.h) return;
      const gl = this.gl;
      const pixels = new Uint8Array(f.buf, 16, f.pxBytes);
      gl.bindTexture(gl.TEXTURE_2D, this.tex);
      if (f.w !== this.frameW || f.h !== this.frameH) {
        this.frameW = f.w;
        this.frameH = f.h;
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, f.w, f.h, 0, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
        this.fitStage();
      } else {
        gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, f.w, f.h, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
      }
      this.frameFlags = f.flags;
      this.frameSeq = f.seq;

      if (this.calibrationActive) {
        this.calibrationActive = false;
        const badge = document.getElementById("calibrationBadge");
        if (badge) badge.classList.add("hidden");
      }

      if (this._latestVmu) {
        this.drawVmu(this._latestVmu.w, this._latestVmu.h, this._latestVmu.data);
        this._latestVmu = null;
      }

      this.renderFrame();
      this._fpsCount++;
      const now = performance.now();
      if (now - this._fpsLastTs >= 500) {
        const fps = (this._fpsCount * 1000) / (now - this._fpsLastTs);
        this._fpsCount = 0;
        this._fpsLastTs = now;
        if (this.onTelemetry) {
          this.onTelemetry({
            fps,
            paused: Boolean(f.flags & FLAG_PAUSED),
            has_rumble: Boolean(f.flags & FLAG_HAS_RUMBLE),
            running: true
          });
        }
      }
    },

    drawVmu(w, h, rgba) {
      const c = document.getElementById("vmuCanvas");
      if (!c) return;
      if (c.width !== w || c.height !== h) {
        c.width = w;
        c.height = h;
      }
      const ctx = c.getContext("2d");
      if (!ctx) return;
      const need = w * h * 4;
      if (!this._vmuImgData || this._vmuImgData.width !== w || this._vmuImgData.height !== h) {
        this._vmuImgData = ctx.createImageData(w, h);
      }
      this._vmuImgData.data.set(rgba.subarray(0, need));
      ctx.putImageData(this._vmuImgData, 0, 0);
    },

    fitStage() {
      const stage = document.getElementById("playerStage");
      const frame = document.getElementById("viewportFrame");
      if (!stage || !frame || !this.canvas) return;
      const sw = stage.clientWidth || 640;
      const sh = stage.clientHeight || 480;
      const isPortrait = sh > sw;

      const plat = String(this.activePlatform || "").toLowerCase();
      const effBezel = this.resolveEffectiveDecor(this.activeBezel, this.bezelsManifest, isPortrait);
      const effSkin = this.resolveEffectiveDecor(this.activeSkin, this.skinsManifest, isPortrait);

      const skinLayer = document.getElementById("skin3dLayer");
      const skinImg = document.getElementById("skin3dImg");
      if (skinLayer && skinImg) {
        if (effSkin) {
          const sSrc = isPortrait
            ? (effSkin.portraitAssetFile || effSkin.portraitFile || effSkin.portrait || effSkin.assetFile || effSkin.file || "")
            : (effSkin.landscapeAssetFile || effSkin.file || effSkin.landscape || effSkin.assetFile || effSkin.image || "");
          const fullSrc = sSrc.startsWith("/") ? sSrc : ("/assets/skins3d/" + sSrc);
          if (skinImg.getAttribute("src") !== fullSrc) skinImg.src = fullSrc;
          skinLayer.classList.remove("hidden");
          this.renderSkinTouchZones(effSkin, isPortrait);
        } else {
          skinLayer.classList.add("hidden");
        }
      }

      const bezelLayer = document.getElementById("bezelLayer");
      const bezelImg = document.getElementById("bezelImg");
      if (bezelLayer && bezelImg) {
        if (effBezel) {
          const bSrc = isPortrait
            ? (effBezel.portraitAssetFile || effBezel.portraitFile || effBezel.portrait || effBezel.assetFile || effBezel.file || "")
            : (effBezel.assetFile || effBezel.file || effBezel.landscape || effBezel.image || "");
          const fullSrc = bSrc.startsWith("/") ? bSrc : ("/assets/bezels/" + bSrc);
          if (bezelImg.getAttribute("src") !== fullSrc) bezelImg.src = fullSrc;
          bezelLayer.classList.remove("hidden");
        } else {
          bezelLayer.classList.add("hidden");
        }
      }

      const isDualRaw = Boolean(this.frameFlags & FLAG_DUAL_STACKED) || (this.screenCount === 2 && (plat.includes("wii_u") || plat.includes("wiiu") || plat === "ds" || plat === "dsi" || plat === "3ds" || plat === "new3ds"));
      const isDual = isDualRaw && this.screenCount !== 1;
      const activeDecor = effBezel || effSkin;
      const cutouts = this.resolveDecorCutouts(activeDecor, isPortrait, isDual);
      this._dualSubRects = null;

      if (cutouts.length > 0 && cutouts[0].w > 0 && cutouts[0].h > 0) {
        if (isDual && cutouts.length >= 2) {
          const minX = Math.min(cutouts[0].x, cutouts[1].x);
          const minY = Math.min(cutouts[0].y, cutouts[1].y);
          const maxX = Math.max(cutouts[0].x + cutouts[0].w, cutouts[1].x + cutouts[1].w);
          const maxY = Math.max(cutouts[0].y + cutouts[0].h, cutouts[1].y + cutouts[1].h);
          const uw = Math.max(0.01, maxX - minX);
          const uh = Math.max(0.01, maxY - minY);
          this._dualSubRects = [
            { x: (cutouts[0].x - minX) / uw, y: (cutouts[0].y - minY) / uh, w: cutouts[0].w / uw, h: cutouts[0].h / uh },
            { x: (cutouts[1].x - minX) / uw, y: (cutouts[1].y - minY) / uh, w: cutouts[1].w / uw, h: cutouts[1].h / uh }
          ];
          const x = Math.round(minX * sw);
          const y = Math.round(minY * sh);
          const w = Math.max(120, Math.round(uw * sw));
          const h = Math.max(90, Math.round(uh * sh));
          frame.style.left = x + "px";
          frame.style.top = y + "px";
          frame.style.width = w + "px";
          frame.style.height = h + "px";
          frame.style.transform = "none";
          this.resizeCanvasTo(w, h);
          return;
        }
        // Single-screen lock: never leave a 2nd cutout exposed; fit into cutouts[0]
        const c0 = cutouts[0];
        const x = Math.round(c0.x * sw);
        const y = Math.round(c0.y * sh);
        const w = Math.max(120, Math.round(c0.w * sw));
        const h = Math.max(90, Math.round(c0.h * sh));
        frame.style.left = x + "px";
        frame.style.top = y + "px";
        frame.style.width = w + "px";
        frame.style.height = h + "px";
        frame.style.transform = "none";
        this.resizeCanvasTo(w, h);
        return;
      }

      const defaultW = plat.includes("wii_u") || plat.includes("wiiu") ? 1280 : (plat.includes("virtual_boy") ? 384 : (this._lastCanvasInfo.w || 256));
      const defaultH = plat.includes("wii_u") || plat.includes("wiiu") ? (isDual ? 1440 : 720) : (plat.includes("virtual_boy") ? 224 : (this._lastCanvasInfo.h || 224));
      const fw = this.frameW || defaultW;
      const fh = this.frameH || defaultH;
      let targetRatio = resolvePlatformAspect(plat, this.frameW, this.frameH);

      if (isDual) {
        const singleH = fh * 0.5;
        const singleRatio = (plat.includes("wii_u") || plat.includes("wiiu")) ? (16 / 9) : (fw / singleH);
        if (this.dualMode === "horizontal") targetRatio = singleRatio * 2;
        else if (this.dualMode === "focus_top" || this.dualMode === "focus_bottom" || this.dualMode === "pip") targetRatio = singleRatio;
        else targetRatio = singleRatio * 0.5;
      } else if (this.aspectMode === "stretch") {
        targetRatio = sw / sh;
      } else if (this.aspectMode === "native") {
        targetRatio = fw / fh;
      } else if (ASPECT_RATIOS[this.aspectMode]) {
        targetRatio = ASPECT_RATIOS[this.aspectMode];
      } else {
        targetRatio = resolvePlatformAspect(plat, this.frameW, this.frameH);
      }

      let w = sw;
      let h = sh;
      if (this.aspectMode !== "stretch") {
        if (sw / sh > targetRatio) {
          h = sh;
          w = h * targetRatio;
        } else {
          w = sw;
          h = w / targetRatio;
        }
      }

      if (this.integerScale && fw > 0 && fh > 0 && this.aspectMode !== "stretch") {
        const scale = Math.max(1, Math.floor(Math.min(sw / fw, sh / fh)));
        w = fw * scale;
        h = fh * scale;
      }

      w = Math.max(120, Math.round(w));
      h = Math.max(90, Math.round(h));
      frame.style.left = "50%";
      frame.style.top = "50%";
      frame.style.width = w + "px";
      frame.style.height = h + "px";
      frame.style.transform = "translate(-50%, -50%)";
      this.resizeCanvasTo(w, h);
    },

    resizeCanvasTo(w, h) {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const cw = Math.max(1, Math.round(w * dpr));
      const ch = Math.max(1, Math.round(h * dpr));
      if (this.canvas.width !== cw || this.canvas.height !== ch) {
        this.canvas.width = cw;
        this.canvas.height = ch;
      }
    },

    renderFrame() {
      if (!this.gl || !this.tex || !this.vao) return;
      const gl = this.gl;
      const progInfo = this.getOrCreateProgram(this.activeShaderId);
      if (!progInfo) return;

      gl.bindTexture(gl.TEXTURE_2D, this.tex);
      const filter = progInfo.linear ? gl.LINEAR : gl.NEAREST;
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter);

      gl.useProgram(progInfo.program);
      gl.bindVertexArray(this.vao);
      gl.activeTexture(gl.TEXTURE0);
      gl.uniform1i(progInfo.uTex, 0);
      gl.uniform2f(progInfo.uTexSize, Math.max(this.frameW, 1), Math.max(this.frameH, 1));
      gl.uniform1f(progInfo.uSwapRB, 0.0);
      gl.uniform1f(progInfo.uBrightness, this.brightness);
      gl.uniform1f(progInfo.uContrast, this.contrast);
      gl.uniform1f(progInfo.uSaturation, this.saturation);
      gl.uniform1f(progInfo.uScanStrength, this.scanStrength);

      const cw = this.canvas.width;
      const ch = this.canvas.height;
      const drawBasePass = () => {
        gl.bindTexture(gl.TEXTURE_2D, this.tex);
        const filter = progInfo.linear ? gl.LINEAR : gl.NEAREST;
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filter);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter);
        gl.useProgram(progInfo.program);
        gl.bindVertexArray(this.vao);
        gl.activeTexture(gl.TEXTURE0);
        gl.uniform1i(progInfo.uTex, 0);
        gl.uniform2f(progInfo.uTexSize, Math.max(this.frameW, 1), Math.max(this.frameH, 1));
        gl.uniform1f(progInfo.uSwapRB, 0.0);
        gl.uniform1f(progInfo.uBrightness, this.brightness);
        gl.uniform1f(progInfo.uContrast, this.contrast);
        gl.uniform1f(progInfo.uSaturation, this.saturation);
        gl.uniform1f(progInfo.uScanStrength, this.scanStrength);
        gl.clearColor(0, 0, 0, 1);
        gl.clear(gl.COLOR_BUFFER_BIT);
        const isDual = (Boolean(this.frameFlags & FLAG_DUAL_STACKED) || (this.screenCount === 2 && this.frameH > this.frameW * 0.9)) && this.screenCount !== 1;
        if (isDual) {
          const uv0 = [0, 0, 1, 0.5];
          const uv1 = [0, 0.5, 1, 1];
          const topUv = this.dualSwapped ? uv1 : uv0;
          const botUv = this.dualSwapped ? uv0 : uv1;
          if (this._dualSubRects && this._dualSubRects.length >= 2) {
            const s0 = this._dualSubRects[0];
            const s1 = this._dualSubRects[1];
            const drawSub = (s, uv) => {
              const vx = Math.round(s.x * cw);
              const vw = Math.max(1, Math.round(s.w * cw));
              const vh = Math.max(1, Math.round(s.h * ch));
              const vy = Math.max(0, ch - Math.round((s.y + s.h) * ch));
              gl.viewport(vx, vy, vw, vh);
              gl.uniform2f(progInfo.uOutSize, vw, vh);
              gl.uniform4fv(progInfo.uUvRect, uv);
              gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
            };
            drawSub(s0, topUv);
            drawSub(s1, botUv);
          } else if (this.dualMode === "pip") {
            gl.viewport(0, 0, cw, ch); gl.uniform2f(progInfo.uOutSize, cw, ch); gl.uniform4fv(progInfo.uUvRect, topUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
            const pw = Math.max(48, Math.round(cw * 0.30));
            const ph = Math.max(36, Math.round(ch * 0.30));
            const pad = Math.max(8, Math.round(cw * 0.015));
            gl.viewport(cw - pw - pad, pad, pw, ph); gl.uniform2f(progInfo.uOutSize, pw, ph); gl.uniform4fv(progInfo.uUvRect, botUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
          } else if (this.dualMode === "focus_top") {
            gl.viewport(0, 0, cw, ch); gl.uniform2f(progInfo.uOutSize, cw, ch); gl.uniform4fv(progInfo.uUvRect, topUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
          } else if (this.dualMode === "focus_bottom") {
            gl.viewport(0, 0, cw, ch); gl.uniform2f(progInfo.uOutSize, cw, ch); gl.uniform4fv(progInfo.uUvRect, botUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
          } else if (this.dualMode === "horizontal") {
            const half = Math.floor(cw / 2);
            gl.viewport(0, 0, half, ch); gl.uniform2f(progInfo.uOutSize, half, ch); gl.uniform4fv(progInfo.uUvRect, topUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
            gl.viewport(half, 0, cw - half, ch); gl.uniform2f(progInfo.uOutSize, cw - half, ch); gl.uniform4fv(progInfo.uUvRect, botUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
          } else {
            const halfH = Math.floor(ch / 2);
            gl.viewport(0, ch - halfH, cw, halfH); gl.uniform2f(progInfo.uOutSize, cw, halfH); gl.uniform4fv(progInfo.uUvRect, topUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
            gl.viewport(0, 0, cw, ch - halfH); gl.uniform2f(progInfo.uOutSize, cw, ch - halfH); gl.uniform4fv(progInfo.uUvRect, botUv); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
          }
        } else {
          gl.viewport(0, 0, cw, ch);
          gl.uniform2f(progInfo.uOutSize, cw, ch);
          gl.uniform4f(progInfo.uUvRect, 0, 0, 1, 1);
          gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
        }
        gl.bindVertexArray(null);
      };

      if (this._ndMain && this._ndMain.isActive(this.neuralOptions)) {
        this._ndMain.runWithCallback(cw, ch, this.neuralOptions, drawBasePass);
      } else {
        gl.bindFramebuffer(gl.FRAMEBUFFER, null);
        drawBasePass();
      }
    },

    /* Live Shader Preview Canvas */
    mountPreview(canvasEl) {
      this._previewCanvas = canvasEl;
      if (!canvasEl) return;
      const gl = canvasEl.getContext("webgl2", { alpha: false, antialias: false });
      if (!gl) return;
      this._previewGl = gl;
      this._previewProgs = {};

      const verts = new Float32Array([-1, -1, 0, 1, 1, -1, 1, 1, -1, 1, 0, 0, 1, 1, 1, 0]);
      const vao = gl.createVertexArray();
      gl.bindVertexArray(vao);
      const vbo = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
      gl.bufferData(gl.ARRAY_BUFFER, verts, gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 16, 0);
      gl.enableVertexAttribArray(1);
      gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 16, 8);
      this._previewVao = vao;

      const pw = 256;
      const ph = 192;
      const off = document.createElement("canvas");
      off.width = pw;
      off.height = ph;
      const ctx = off.getContext("2d");
      const bars = ["#e2e8f0", "#facc15", "#22d3ee", "#4ade80", "#e879f9", "#f87171", "#3b82f6"];
      bars.forEach((c, i) => {
        ctx.fillStyle = c;
        ctx.fillRect(Math.floor((i * pw) / bars.length), 0, Math.ceil(pw / bars.length), 108);
      });
      ctx.fillStyle = "#0f172a";
      ctx.fillRect(0, 108, pw, 84);
      for (let y = 114; y < 146; y += 4) {
        for (let x = 8; x < 72; x += 4) {
          ctx.fillStyle = ((x + y) % 8 === 0) ? "#38bdf8" : "#1e1b4b";
          ctx.fillRect(x, y, 4, 4);
        }
      }
      ctx.strokeStyle = "#ffffff";
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(86, 114);
      ctx.lineTo(150, 180);
      ctx.moveTo(86, 180);
      ctx.lineTo(150, 114);
      ctx.stroke();
      ctx.fillStyle = "#fbbf24";
      ctx.font = "bold 18px monospace";
      ctx.fillText("STORM", 162, 138);
      ctx.fillStyle = "#34d399";
      ctx.font = "bold 11px monospace";
      ctx.fillText("SHADER TEST", 162, 158);
      ctx.fillStyle = "#94a3b8";
      ctx.fillRect(8, 156, 64, 24);
      ctx.fillStyle = "#0f172a";
      ctx.font = "bold 10px monospace";
      ctx.fillText("256x192", 16, 172);

      const tex = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, tex);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, off);
      this._previewTex = tex;
      if (window.STORM_NEURAL_DEPTH) {
        this._ndPreview = window.STORM_NEURAL_DEPTH.create(gl);
      }
      this.renderPreview();
    },

    renderPreview() {
      const gl = this._previewGl;
      const c = this._previewCanvas;
      if (!gl || !c || !this._previewTex || !window.STORM_SHADERS) return;
      if (!this._previewProgs[this.activeShaderId]) {
        try {
          this._previewProgs[this.activeShaderId] = window.STORM_SHADERS.createProgram(gl, this.activeShaderId);
        } catch (_e) {
          return;
        }
      }
      const p = this._previewProgs[this.activeShaderId];
      const drawBase = () => {
        gl.bindTexture(gl.TEXTURE_2D, this._previewTex);
        const filt = p.linear ? gl.LINEAR : gl.NEAREST;
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, filt);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filt);
        gl.viewport(0, 0, c.width, c.height);
        gl.useProgram(p.program);
        gl.bindVertexArray(this._previewVao);
        gl.uniform1i(p.uTex, 0);
        gl.uniform2f(p.uTexSize, 256, 192);
        gl.uniform2f(p.uOutSize, c.width, c.height);
        gl.uniform4f(p.uUvRect, 0, 0, 1, 1);
        gl.uniform1f(p.uSwapRB, 0.0);
        gl.uniform1f(p.uBrightness, this.brightness);
        gl.uniform1f(p.uContrast, this.contrast);
        gl.uniform1f(p.uSaturation, this.saturation);
        gl.uniform1f(p.uScanStrength, this.scanStrength);
        gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
        gl.bindVertexArray(null);
      };
      if (this._ndPreview && this._ndPreview.isActive(this.neuralOptions)) {
        this._ndPreview.runWithCallback(c.width, c.height, this.neuralOptions, drawBase);
      } else {
        gl.bindFramebuffer(gl.FRAMEBUFFER, null);
        drawBase();
      }
    },

    bindPointerLayer() {
      const layer = document.getElementById("pointerLayer");
      if (!layer) return;
      let down = false;
      const send = (ev, pressed) => {
        const r = layer.getBoundingClientRect();
        if (!r.width || !r.height) return;
        const x = Math.max(0, Math.min(1, (ev.clientX - r.left) / r.width));
        const y = Math.max(0, Math.min(1, (ev.clientY - r.top) / r.height));
        this.sendPointer(x, y, pressed, this.pointerKind);
      };
      layer.addEventListener("pointerdown", (ev) => {
        down = true;
        layer.setPointerCapture(ev.pointerId);
        send(ev, true);
      });
      layer.addEventListener("pointermove", (ev) => {
        if (down) send(ev, true);
      });
      const end = (ev) => {
        if (!down) return;
        down = false;
        send(ev, false);
      };
      layer.addEventListener("pointerup", end);
      layer.addEventListener("pointercancel", end);
    },

    bindVmuDrag() {
      const widget = document.getElementById("vmuWidget");
      const handle = document.getElementById("vmuDragHandle");
      const btnHide = document.getElementById("btnVmuHide");
      if (!widget || !handle) return;
      if (btnHide) btnHide.onclick = () => { widget.classList.add("hidden"); window.STORM_APP?.saveSettings({ vmu_visible: false }); };

      handle.addEventListener("pointerdown", (ev) => {
        if (ev.target.closest("button")) return;
        const r = widget.getBoundingClientRect();
        const pr = widget.parentElement.getBoundingClientRect();
        this._vmuDrag = { dx: ev.clientX - r.left, dy: ev.clientY - r.top, pw: pr.width, ph: pr.height, px: pr.left, py: pr.top };
        handle.setPointerCapture(ev.pointerId);
      });
      handle.addEventListener("pointermove", (ev) => {
        if (!this._vmuDrag) return;
        const d = this._vmuDrag;
        const x = Math.max(8, Math.min(d.pw - widget.offsetWidth - 8, ev.clientX - d.px - d.dx));
        const y = Math.max(8, Math.min(d.ph - widget.offsetHeight - 8, ev.clientY - d.py - d.dy));
        widget.style.left = x + "px";
        widget.style.top = y + "px";
        widget.style.right = "auto";
        widget.style.bottom = "auto";
      });
      const stop = () => {
        if (this._vmuDrag) {
          this._vmuDrag = null;
          const x = parseInt(widget.style.left, 10);
          const y = parseInt(widget.style.top, 10);
          if (!Number.isNaN(x) && !Number.isNaN(y)) {
            window.STORM_APP?.saveSettings({ vmu_x: x, vmu_y: y, vmu_visible: !widget.classList.contains("hidden") });
          }
        }
      };
      handle.addEventListener("pointerup", stop);
      handle.addEventListener("pointercancel", stop);
    },

    renderPad(spec, dpadStyle, activePlatform) {
      const root = document.getElementById("padOverlay");
      if (!root) return;
      const plat = String(activePlatform || this.activePlatform || "").toLowerCase();
      let rawSpecObj = (spec && spec.buttons && !Array.isArray(spec.buttons)) ? spec.buttons : null;
      if (!rawSpecObj && spec && typeof spec.buttons_spec_json === "string") {
        try {
          const parsed = JSON.parse(spec.buttons_spec_json);
          if (parsed && !Array.isArray(parsed)) rawSpecObj = parsed;
          else if (Array.isArray(parsed)) rawSpecObj = { buttons: parsed };
        } catch (_e) {}
      }
      let buttons = (spec && Array.isArray(spec.buttons))
        ? spec.buttons
        : (rawSpecObj && Array.isArray(rawSpecObj.buttons) ? rawSpecObj.buttons : ["UP", "DOWN", "LEFT", "RIGHT", "SELECT", "START", "A", "B", "X", "Y", "L", "R"]);
      if (plat.includes("virtual_boy")) {
        buttons = ["UP", "DOWN", "LEFT", "RIGHT", "SELECT", "START", "A", "B", "L", "R"];
      } else if (plat.includes("pokewalker")) {
        buttons = ["LEFT", "A", "RIGHT"];
      }
      const hasTurbo = Boolean((spec && spec.has_turbo) || (rawSpecObj && rawSpecObj.has_turbo));
      const is12Key = buttons.some((b) => String(b).startsWith("KEY_")) || Boolean(spec && (spec.has_keypad || spec.has_12key)) || Boolean(rawSpecObj && rawSpecObj.has_keypad);
      const hasTriggers = buttons.some((b) => ["L", "R", "L1", "R1", "L2", "R2", "ZL", "ZR"].includes(b));
      const shortName = String((spec && spec.short_name) || (rawSpecObj && rawSpecObj.short_name) || "").toUpperCase();
      let faceSource = buttons.slice();
      if (shortName === "NEOGEO" && faceSource.includes("X") && !faceSource.includes("D")) {
        faceSource = faceSource.map((b) => (b === "X" ? "D" : b));
      }
      const hasCStick = ["3DS", "WII U", "N64"].includes(shortName) && !plat.includes("virtual_boy");
      const faceNames = ["Y", "X", "B", "A", "C", "D", "Z", "FIRE", "FIRE2"].filter((b) => faceSource.includes(b));
      if (hasTurbo && !faceNames.includes("TURBO_A")) faceNames.push("TURBO_A", "TURBO_B");
      const shoulderL = ["L2", "ZL", "L1", "L"].filter((b) => buttons.includes(b));
      const shoulderR = ["R2", "ZR", "R1", "R"].filter((b) => buttons.includes(b));
      const midNames = ["SELECT", "HOME", "START", "MODE", "COIN"].filter((b) => buttons.includes(b));
      const style = dpadStyle || "cross";

      let dpadHtml = "";
      if (style === "stick") {
        dpadHtml = `<div class="pad-stick-base" id="padStickBase"><div class="pad-stick-knob" id="padStickKnob"></div></div>`;
      } else if (style === "floating") {
        dpadHtml = `<div class="pad-floating-zone" id="padFloatingZone"><span>${spec ? (spec.short_name || "PAD") : "PAD"}</span></div>`;
      } else {
        dpadHtml = `<div class="pad-cross">
          <button class="pad-btn pad-dpad pad-up" data-btn="UP" type="button" aria-label="UP"></button>
          <button class="pad-btn pad-dpad pad-left" data-btn="LEFT" type="button" aria-label="LEFT"></button>
          <div class="pad-cross-hub"></div>
          <button class="pad-btn pad-dpad pad-right" data-btn="RIGHT" type="button" aria-label="RIGHT"></button>
          <button class="pad-btn pad-dpad pad-down" data-btn="DOWN" type="button" aria-label="DOWN"></button>
        </div>`;
      }

      const btnClass = (b) => {
        if (b === "A" || b === "FIRE") return "pad-face pad-c-a";
        if (b === "B" || b === "FIRE2") return "pad-face pad-c-b";
        if (b === "X" || b === "C" || b === "D") return "pad-face pad-c-x";
        if (b === "Y" || b === "Z") return "pad-face pad-c-y";
        if (b.startsWith("TURBO")) return "pad-face pad-c-turbo";
        return "pad-shoulder";
      };

      const keypadHtml = is12Key
        ? `<div class="pad-keypad">${["1","2","3","4","5","6","7","8","9","*","0","#"].map((k) =>
            `<button class="pad-btn pad-key" data-btn="KEY_${k}" type="button" aria-label="KEY ${k}">${k}</button>`).join("")}</div>`
        : "";

      const cStickHtml = hasCStick
        ? `<div class="pad-cstick" aria-label="C-Stick"><button class="pad-btn pad-key" data-btn="C_UP" type="button" aria-label="C-Up">C^</button><button class="pad-btn pad-key" data-btn="C_LEFT" type="button" aria-label="C-Left">C&lt;</button><button class="pad-btn pad-key" data-btn="C_RIGHT" type="button" aria-label="C-Right">C&gt;</button><button class="pad-btn pad-key" data-btn="C_DOWN" type="button" aria-label="C-Down">Cv</button></div>`
        : "";

      root.innerHTML = `
        <div class="pad-shoulders-left">${hasTriggers ? shoulderL.map((b) => `<button class="pad-btn pad-shoulder" data-btn="${b}" type="button">${b}</button>`).join("") : ""}</div>
        <div class="pad-shoulders-right">${hasTriggers ? shoulderR.map((b) => `<button class="pad-btn pad-shoulder" data-btn="${b}" type="button">${b}</button>`).join("") : ""}</div>
        <div class="pad-cluster-left">${dpadHtml}</div>
        <div class="pad-cluster-mid">${midNames.map((b) => `<button class="pad-btn pad-pill" data-btn="${b}" type="button">${b}</button>`).join("")}</div>
        <div class="pad-cluster-right">${keypadHtml}${cStickHtml}<div class="pad-face-grid count-${Math.min(faceNames.length, 6)}">${faceNames.map((b) => `<button class="pad-btn ${btnClass(b)}" data-btn="${b}" type="button">${b.replace("TURBO_", "T")}</button>`).join("")}</div></div>
      `;

      const emit = () => {
        this.sendKeys(this.pressedButtons, 0);
      };

      root.querySelectorAll(".pad-btn[data-btn]").forEach((el) => {
        const b = el.dataset.btn;
        const press = (ev) => {
          ev.preventDefault();
          el.classList.add("pressed");
          this.pressedButtons.add(b);
          emit();
        };
        const release = (ev) => {
          ev.preventDefault();
          el.classList.remove("pressed");
          this.pressedButtons.delete(b);
          emit();
        };
        el.addEventListener("pointerdown", (ev) => { el.setPointerCapture(ev.pointerId); press(ev); });
        el.addEventListener("pointerup", release);
        el.addEventListener("pointercancel", release);
        el.addEventListener("pointerleave", release);
      });

      const stickBase = document.getElementById("padStickBase") || document.getElementById("padFloatingZone");
      const knob = document.getElementById("padStickKnob");
      if (stickBase) {
        let active = false;
        let ox = 0;
        let oy = 0;
        const updateDirs = (dx, dy) => {
          const thr = 14;
          const prev = new Set(["UP", "DOWN", "LEFT", "RIGHT"].filter((d) => this.pressedButtons.has(d)));
          ["UP", "DOWN", "LEFT", "RIGHT"].forEach((d) => this.pressedButtons.delete(d));
          if (dy < -thr) this.pressedButtons.add("UP");
          if (dy > thr) this.pressedButtons.add("DOWN");
          if (dx < -thr) this.pressedButtons.add("LEFT");
          if (dx > thr) this.pressedButtons.add("RIGHT");
          if (knob) {
            const dist = Math.hypot(dx, dy);
            const maxR = 28;
            const k = dist > maxR ? maxR / dist : 1;
            knob.style.transform = `translate(${dx * k}px, ${dy * k}px)`;
          }
          const changed = ["UP", "DOWN", "LEFT", "RIGHT"].some((d) => prev.has(d) !== this.pressedButtons.has(d));
          if (changed) emit();
        };
        stickBase.addEventListener("pointerdown", (ev) => {
          ev.preventDefault();
          active = true;
          stickBase.setPointerCapture(ev.pointerId);
          const r = stickBase.getBoundingClientRect();
          ox = style === "floating" ? ev.clientX : r.left + r.width / 2;
          oy = style === "floating" ? ev.clientY : r.top + r.height / 2;
          updateDirs(ev.clientX - ox, ev.clientY - oy);
        });
        stickBase.addEventListener("pointermove", (ev) => {
          if (active) updateDirs(ev.clientX - ox, ev.clientY - oy);
        });
        const releaseStick = () => {
          if (!active) return;
          active = false;
          updateDirs(0, 0);
        };
        stickBase.addEventListener("pointerup", releaseStick);
        stickBase.addEventListener("pointercancel", releaseStick);
      }
    }
  };

  window.STORM_VIEWPORT = Viewport;
})();
