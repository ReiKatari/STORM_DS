/* STORM Unified Aurora Fluid Desktop Host Controller (app.js) */
(function () {
  "use strict";

  const ICON = {
    grid: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></svg>`,
    table: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="4" width="18" height="16" rx="2"/><line x1="3" y1="10" x2="21" y2="10"/><line x1="9" y1="10" x2="9" y2="20"/></svg>`,
    search: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>`,
    star: `<svg viewBox="0 0 24 24" fill="currentColor"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg>`,
    starO: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg>`,
    play: `<svg viewBox="0 0 24 24" fill="currentColor"><polygon points="6 4 20 12 6 20 6 4"/></svg>`,
    save: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2z"/><polyline points="17 21 17 13 7 13 7 21"/><polyline points="7 3 7 8 15 8"/></svg>`,
    load: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>`,
    rewind: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="11 19 2 12 11 5 11 19"/><polygon points="22 19 13 12 22 5 22 19"/></svg>`,
    ff: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="13 19 22 12 13 5 13 19"/><polygon points="2 19 11 12 2 5 2 19"/></svg>`,
    cam: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/><circle cx="12" cy="13" r="4"/></svg>`,
    disc: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="3"/></svg>`,
    lid: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="4" width="18" height="7" rx="1"/><rect x="3" y="13" width="18" height="7" rx="1"/></svg>`,
    mic: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="23"/></svg>`,
    amiibo: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 2l3 7h7l-5.5 4.2 2 7L12 16l-6.5 4.2 2-7L2 9h7z"/></svg>`,
    vmu: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="5" y="2" width="14" height="20" rx="2"/><rect x="8" y="5" width="8" height="6" rx="1"/><circle cx="12" cy="16" r="2"/></svg>`,
    cheats: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>`,
    pause: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><line x1="9" y1="5" x2="9" y2="19"/><line x1="15" y1="5" x2="15" y2="19"/></svg>`,
    reset: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/></svg>`,
    exit: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>`,
    layers: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/></svg>`,
    dl: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>`,
    arrow: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/></svg>`,
    trophy: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M18 2H6v7a6 6 0 0 0 12 0V2z"/><path d="M4 22h16"/></svg>`,
    chev: `<svg class="ss-chev" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><polyline points="6 9 12 15 18 9"/></svg>`,
    sliders: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/></svg>`,
    expand: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/></svg>`
  };

  const DEFAULT_SETTINGS = {
    lang: "ru",
    theme: "midnight",
    accent: "#8b5cf6",
    font: "inter",
    ui_scale: 1.0,
    close_to_tray: true,
    check_updates: true,
    start_minimized: false,
    shader: "sharp_bilinear",
    aspect_mode: "4:3",
    integer_scale: false,
    brightness: 1.0,
    contrast: 1.0,
    saturation: 1.0,
    scan_strength: 0.28,
    tv_calibration_background: false,
    dual_layout: "vertical",
    volume: 85,
    muted: false,
    sample_rate: "48000",
    audio_latency: 48,
    resampler: "linear",
    show_pad: false,
    dpad_style: "cross",
    rumble: true,
    turbo_hz: 15,
    region: "auto",
    bios_path: "",
    rewind_enabled: true,
    rewind_frames: 600,
    ff_speed: 3,
    run_ahead: 0,
    auto_save_sram: true,
    skin3d_id: "none",
    bezel_id: "none",
    roms_dir: "",
    saves_dir: "",
    states_dir: "",
    screenshots_dir: "",
    cheats_dir: "",
    ra_hardcore: false,
    ra_presence: true,
    ra_notify: true,
    netplay_nick: "STORM Player",
    netplay_port: 55435,
    netplay_rollback: 2,
    netplay_relay: "",
    netplay_upnp: true,
    settings_modal_w: 760,
    settings_modal_h: 580
  };

  const App = {
    token: "",
    spec: {
      name: "STORM",
      short_name: "EMULATOR",
      platform: "Multi",
      version: "1.0.0",
      subtitle: "",
      extensions: [".zip", ".7z"],
      buttons: ["UP", "DOWN", "LEFT", "RIGHT", "SELECT", "START", "A", "B", "X", "Y", "L", "R"],
      has_turbo: false,
      has_dual_screen: false,
      has_vmu: false,
      has_disc: false,
      has_lid: false,
      has_mic: false,
      has_amiibo: false,
      has_cheats: true,
      has_lightgun: false
    },
    settings: Object.assign({}, DEFAULT_SETTINGS),
    state: { running: false, paused: false, game_id: null, game_title: "", fps: 60, disc_index: 0, disc_count: 1, rewind_frames: 0 },
    library: [],
    skins3d: [],
    bezels: [],
    sgwCatalog: [],
    raStatus: { logged_in: false, username: "", points: 0, achievements: [], history: [] },
    stats: { total_games: 0, total_hours: 0, sessions: 0, favorites: 0, activity: [], platforms: [] },
    updateInfo: null,
    nav: "library",
    viewMode: "grid",
    searchQ: "",
    filterPlatform: "all",
    filterMod: "all",
    sgwQ: "",
    sgwPlatform: "all",
    sgwLang: "all",
    sgwSort: "popular",
    netplayMode: "local",
    activeSettingsTab: "general",
    activeHotkeysVisible: true,
    modalCleanup: null,
    _keyDownSet: new Set(),
    _hintTimer: null,
    _hintEl: null,

    esc(s) {
      return String(s == null ? "" : s)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
    },

    lang() {
      return this.settings.lang || (window.detectBrowserLang ? window.detectBrowserLang() : "ru");
    },

    t(key, vars) {
      let str = window.t ? window.t(this.lang(), key) : key;
      if (vars && typeof vars === "object") {
        Object.keys(vars).forEach((k) => {
          str = str.replace(new RegExp("\\{" + k + "\\}", "g"), String(vars[k]));
        });
      }
      return str;
    },

    async api(path, opts) {
      const headers = Object.assign({ "Content-Type": "application/json" }, (opts && opts.headers) || {});
      if (this.token) headers["X-Storm-Token"] = this.token;
      const res = await fetch(path, Object.assign({}, opts, { headers }));
      const ct = res.headers.get("content-type") || "";
      if (!res.ok) {
        const msg = ct.includes("json") ? JSON.stringify(await res.json()) : await res.text();
        throw new Error(msg || ("HTTP " + res.status));
      }
      if (ct.includes("json")) return res.json();
      return res.text();
    },

    ipcSend(payload) {
      try {
        if (window.ipc && typeof window.ipc.postMessage === "function") {
          window.ipc.postMessage(JSON.stringify(payload));
          return true;
        }
        if (window.chrome && window.chrome.webview && typeof window.chrome.webview.postMessage === "function") {
          window.chrome.webview.postMessage(payload);
          return true;
        }
      } catch (_e) {}
      return false;
    },

    async windowAction(action, extra) {
      const body = Object.assign({ action }, extra || {});
      if (!this.ipcSend(Object.assign({ type: "window" }, body))) {
        try {
          await this.api("/api/window/" + encodeURIComponent(action), {
            method: "POST",
            body: JSON.stringify(extra || {})
          });
        } catch (_e) {}
      }
    },

    toast(msg, kind) {
      const stack = document.getElementById("toastStack");
      if (!stack) return;
      const el = document.createElement("div");
      el.className = "toast " + (kind || "info");
      el.textContent = String(msg);
      stack.appendChild(el);
      setTimeout(() => {
        el.style.opacity = "0";
        el.style.transition = "opacity 0.25s ease";
        setTimeout(() => el.remove(), 260);
      }, 3200);
    },

    applyTheme() {
      const s = this.settings;
      const themes = (window.STORM_THEMES || []).map((t) => "theme-" + t.id);
      themes.forEach((cls) => document.body.classList.remove(cls));
      document.body.classList.add("theme-" + (s.theme || "midnight"));

      const accList = window.STORM_ACCENTS || [];
      const foundAcc = accList.find((a) => a.hex.toLowerCase() === String(s.accent || "").toLowerCase()) || accList[0];
      if (foundAcc) {
        document.documentElement.style.setProperty("--accent", foundAcc.hex);
        document.documentElement.style.setProperty("--accent-rgb", foundAcc.rgb);
        const lum = foundAcc.hex.toLowerCase() === "#e2e8f0" ? "#0f172a" : "#ffffff";
        document.documentElement.style.setProperty("--accent-fg", lum);
      }

      const fontList = window.STORM_UI_FONTS || [];
      const foundFont = fontList.find((f) => f.id === s.font) || fontList[0];
      if (foundFont) {
        document.documentElement.style.setProperty("--font-family", foundFont.css);
      }

      const scale = Math.max(0.8, Math.min(1.35, Number(s.ui_scale) || 1));
      document.documentElement.style.setProperty("--ui-scale", String(scale));
      this.applyTvCalibrationBackground();

      const langMeta = (window.STORM_LANGS || []).find((l) => l.code === this.lang());
      document.documentElement.lang = this.lang();
      document.documentElement.dir = (langMeta && langMeta.rtl) ? "rtl" : "ltr";

      this.syncViewportVisuals();
      this.applyStaticI18n();
    },

    syncViewportVisuals() {
      if (!window.STORM_VIEWPORT) return;
      const s = this.settings;
      window.STORM_VIEWPORT.setShader(s.shader || "sharp_bilinear");
      window.STORM_VIEWPORT.setColorOptions({
        brightness: Number(s.brightness) || 1,
        contrast: Number(s.contrast) || 1,
        saturation: Number(s.saturation) || 1,
        scanStrength: Number(s.scan_strength) || 0.28,
        aspectMode: s.aspect_mode || "4:3",
        integerScale: Boolean(s.integer_scale),
        dualMode: s.dual_layout || "vertical",
        pointerKind: this.spec.has_lightgun ? "lightgun" : "touch"
      });
      window.STORM_VIEWPORT.applySkin(s.skin3d_id || "none");
      window.STORM_VIEWPORT.applyBezel(s.bezel_id || "none");
    },

    applyStaticI18n() {
      const suffix = (this.spec.short_name || this.spec.name || "").replace(/^STORM\s+/i, "").trim().toUpperCase();
      const tSuf = document.getElementById("titleAppSuffix");
      const bSuf = document.getElementById("brandAppSuffix");
      const bSub = document.getElementById("brandSubtitle");
      if (tSuf) tSuf.textContent = suffix;
      if (bSuf) bSuf.textContent = suffix;
      if (bSub) bSub.textContent = this.spec.subtitle || this.t("subtitle");
      document.title = suffix ? ("STORM " + suffix) : "STORM";

      document.querySelectorAll("[data-i18n]").forEach((el) => {
        const key = el.getAttribute("data-i18n");
        if (key) el.textContent = this.t(key);
      });
      document.querySelectorAll("[data-i18n-title]").forEach((el) => {
        const key = el.getAttribute("data-i18n-title");
        if (key) el.setAttribute("title", this.t(key));
      });
      document.querySelectorAll("[data-i18n-aria]").forEach((el) => {
        const key = el.getAttribute("data-i18n-aria");
        if (key) el.setAttribute("aria-label", this.t(key));
      });
      this.updateBadges();
    },

    updateBadges() {
      const total = this.library.length;
      const favs = this.library.filter((g) => g.favorite).length;
      const rec = this.library.filter((g) => g.last_played).length;
      const setTxt = (id, v) => { const el = document.getElementById(id); if (el) el.textContent = String(v); };
      setTxt("headerGameCount", total);
      setTxt("badgeLibrary", total);
      setTxt("badgeFav", favs);
      setTxt("badgeRecent", rec);
    },

    async boot() {
      const urlParams = new URLSearchParams(location.search);
      this.token = urlParams.get("token") || window.__STORM_TOKEN__ || "";

      this.bindShell();
      this.bindHintEngine();
      this.bindGlobalKeys();

      if (window.STORM_VIEWPORT) {
        window.STORM_VIEWPORT.init({
          token: this.token,
          onInput: (mask, port) => {
            this.api("/api/input/state", { method: "POST", body: JSON.stringify({ mask, port }) }).catch(() => {});
          },
          onPointer: (payload) => {
            this.api("/api/input/pointer", { method: "POST", body: JSON.stringify(payload) }).catch(() => {});
          },
          onTelemetry: (tel) => this.handleTelemetry(tel)
        });
      }

      // Hydrate from Rust Axum backend gracefully
      await Promise.allSettled([
        this.loadSpec(),
        this.loadSettings(),
        this.loadLibrary(),
        this.loadState(),
        this.loadAssets(),
        this.loadRaStatus()
      ]);

      this.applyTheme();
      this.render();
      this.enhanceRanges(document);
      this.enhanceSelects(document);

      if (this.settings.check_updates) {
        this.checkUpdates(true);
      }

      // Expose silent screenshot capture hooks
      window.__STORM_DEBUG__ = {
        showView: (name) => {
          this.closeModal();
          this.hidePlayer();
          this.nav = name || "library";
          this.render();
          return true;
        },
        openSettings: (tab) => {
          this.openSettingsModal(tab || "general");
          return true;
        },
        openGuide: (chapterIdx) => {
          this.closeModal();
          this.hidePlayer();
          this.nav = "guide";
          if (window.STORM_GUIDE && typeof chapterIdx === "number") {
            window.STORM_GUIDE.chapterIdx = chapterIdx;
            window.STORM_GUIDE.pinIdx = 0;
          }
          this.render();
          return true;
        },
        openPlayer: () => {
          this.closeModal();
          this.showPlayer({ id: "preview", title: this.spec.name + " Demo" });
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.setCalibration(true);
          return true;
        },
        openPause: () => {
          this.closeModal();
          this.showPlayer({ id: "preview", title: this.spec.name + " Demo" });
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.setCalibration(true);
          this.togglePauseOverlay(true);
          return true;
        }
      };
    },

    async loadSpec() {
      const data = await this.api("/api/spec");
      if (data && typeof data === "object") this.spec = Object.assign({}, this.spec, data);
    },

    async loadSettings() {
      const data = await this.api("/api/settings");
      if (data && typeof data === "object") {
        this.settings = Object.assign({}, DEFAULT_SETTINGS, data);
      }
    },

    async saveSettings(patch) {
      this.settings = Object.assign({}, this.settings, patch || {});
      this.applyTheme();
      try {
        await this.api("/api/settings", { method: "POST", body: JSON.stringify(this.settings) });
      } catch (_e) {}
    },

    async loadLibrary() {
      const data = await this.api("/api/library");
      this.library = Array.isArray(data) ? data : (Array.isArray(data.games) ? data.games : []);
      this.updateBadges();
    },

    async loadState() {
      const data = await this.api("/api/state");
      if (data && typeof data === "object") {
        this.state = Object.assign({}, this.state, data);
      }
    },

    async loadAssets() {
      const [sk, bz] = await Promise.allSettled([
        this.api("/api/assets/skins3d"),
        this.api("/api/assets/bezels")
      ]);
      if (sk.status === "fulfilled") {
        this.skins3d = Array.isArray(sk.value) ? sk.value : (sk.value.skins || sk.value.items || []);
      }
      if (bz.status === "fulfilled") {
        this.bezels = Array.isArray(bz.value) ? bz.value : (bz.value.bezels || bz.value.items || []);
      }
    },

    async loadRaStatus() {
      const data = await this.api("/api/ra/status");
      if (data && typeof data === "object") this.raStatus = Object.assign({}, this.raStatus, data);
    },

    bindShell() {
      // 8-edge invisible frameless resize grips
      document.querySelectorAll(".resize-grip").forEach((g) => {
        g.addEventListener("pointerdown", (ev) => {
          ev.preventDefault();
          this.windowAction("resize", { dir: g.dataset.dir });
        });
      });

      // Titlebar drag & double-click maximize
      ["titleDragLeft", "titleDragMid"].forEach((id) => {
        const el = document.getElementById(id);
        if (!el) return;
        el.addEventListener("pointerdown", (ev) => {
          if (ev.button !== 0 || ev.target.closest("button")) return;
          this.windowAction("drag");
        });
        el.addEventListener("dblclick", (ev) => {
          if (ev.target.closest("button")) return;
          this.windowAction("maximize");
        });
      });

      const on = (id, fn) => { const el = document.getElementById(id); if (el) el.onclick = fn; };
      on("btnWinMin", () => this.windowAction("minimize"));
      on("btnWinMax", () => this.windowAction("maximize"));
      on("btnWinClose", () => this.windowAction(this.settings.close_to_tray ? "hide_tray" : "close"));
      on("btnToggleSidebar", () => {
        const sb = document.getElementById("sidebar");
        if (sb) sb.classList.toggle("collapsed");
      });
      on("btnCmdPalette", () => this.openCommandPalette());
      on("btnOpenGuide", () => { this.hidePlayer(); this.nav = "guide"; this.render(); });
      on("btnOpenSettings", () => this.openSettingsModal());
      on("btnUpdatePill", () => this.openUpdateModal());
      on("btnAddRoms", () => this.actionAddRoms());
      on("btnScanFolder", () => this.actionScanFolder());

      document.querySelectorAll(".nav-pill[data-nav]").forEach((btn) => {
        btn.onclick = () => {
          this.nav = btn.dataset.nav;
          this.render();
        };
      });

      // Gameplay overlay controls
      on("btnPlayerBack", () => this.stopGame());
      on("btnPlayerPause", () => this.togglePause());
      on("btnTogglePad", () => {
        this.settings.show_pad = !this.settings.show_pad;
        const pad = document.getElementById("padOverlay");
        if (pad) pad.classList.toggle("hidden", !this.settings.show_pad);
        if (this.settings.show_pad && window.STORM_VIEWPORT) {
          window.STORM_VIEWPORT.renderPad(this.spec, this.settings.dpad_style);
        }
        this.saveSettings({ show_pad: this.settings.show_pad });
      });
      on("btnToggleHotkeys", () => {
        this.activeHotkeysVisible = !this.activeHotkeysVisible;
        const bar = document.getElementById("hotkeyBar");
        if (bar) bar.classList.toggle("hidden", !this.activeHotkeysVisible);
      });

      document.querySelectorAll("#dualLayoutBar [data-layout]").forEach((btn) => {
        btn.onclick = () => {
          const mode = btn.dataset.layout;
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.setDualLayout(mode);
          if (mode !== "swap") {
            this.settings.dual_layout = mode;
            this.saveSettings({ dual_layout: mode });
          }
          document.querySelectorAll("#dualLayoutBar [data-layout]").forEach((b) => {
            b.classList.toggle("active", b.dataset.layout === this.settings.dual_layout);
          });
        };
      });

      // Full-window Drag-and-Drop
      let dragDepth = 0;
      const overlay = document.getElementById("dragOverlay");
      window.addEventListener("dragenter", (ev) => {
        ev.preventDefault();
        dragDepth++;
        if (overlay) overlay.classList.remove("hidden");
      });
      window.addEventListener("dragover", (ev) => ev.preventDefault());
      window.addEventListener("dragleave", () => {
        dragDepth = Math.max(0, dragDepth - 1);
        if (dragDepth === 0 && overlay) overlay.classList.add("hidden");
      });
      window.addEventListener("drop", async (ev) => {
        ev.preventDefault();
        dragDepth = 0;
        if (overlay) overlay.classList.add("hidden");
        const files = Array.from(ev.dataTransfer ? ev.dataTransfer.files : []);
        const paths = files.map((f) => f.path || f.name).filter(Boolean);
        if (paths.length) {
          try {
            await this.api("/api/library/add", { method: "POST", body: JSON.stringify({ paths }) });
            await this.loadLibrary();
            this.render();
            this.toast(this.t("toast_added_count", { count: paths.length }), "success");
          } catch (err) {
            this.toast(err.message, "error");
          }
        }
      });

      // Close context menu and modal backdrop
      document.addEventListener("click", (ev) => {
        const ctx = document.getElementById("ctxMenu");
        if (ctx && !ctx.classList.contains("hidden") && !ev.target.closest("#ctxMenu")) {
          ctx.classList.add("hidden");
        }
      });
      const mb = document.getElementById("modalBackdrop");
      if (mb) {
        mb.addEventListener("click", (ev) => {
          if (ev.target === mb) this.closeModal();
        });
      }
    },

    bindGlobalKeys() {
      const KEY_TO_BTN = {
        ArrowUp: "UP", ArrowDown: "DOWN", ArrowLeft: "LEFT", ArrowRight: "RIGHT",
        KeyZ: "B", KeyX: "A", KeyA: "Y", KeyS: "X",
        KeyQ: "L", KeyW: "R", Enter: "START", ShiftRight: "SELECT", Backspace: "SELECT"
      };
      window.addEventListener("keydown", (ev) => {
        if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === "k") {
          ev.preventDefault();
          this.openCommandPalette();
          return;
        }
        if (ev.key === "Escape") {
          const portal = document.getElementById("stormSelectPortal");
          if (portal) { portal.remove(); return; }
          const mb = document.getElementById("modalBackdrop");
          if (mb && !mb.classList.contains("hidden")) { this.closeModal(); return; }
          const ctx = document.getElementById("ctxMenu");
          if (ctx && !ctx.classList.contains("hidden")) { ctx.classList.add("hidden"); return; }
          if (this.state.running) { this.togglePause(); return; }
        }
        if (!this.state.running || this.state.paused) return;
        if (ev.target && ["INPUT", "TEXTAREA", "SELECT"].includes(ev.target.tagName)) return;
        const btn = KEY_TO_BTN[ev.code];
        if (btn && !this._keyDownSet.has(btn)) {
          this._keyDownSet.add(btn);
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.sendKeys(this._keyDownSet, 0);
        }
      });
      window.addEventListener("keyup", (ev) => {
        const btn = KEY_TO_BTN[ev.code];
        if (btn && this._keyDownSet.has(btn)) {
          this._keyDownSet.delete(btn);
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.sendKeys(this._keyDownSet, 0);
        }
      });
    },

    /* Dynamic Viewport-Clamped StormHint Tooltip Engine */
    bindHintEngine() {
      const tip = document.getElementById("stormHintTip");
      if (!tip) return;
      this._hintEl = tip;

      const show = (anchor) => {
        const key = anchor.getAttribute("data-hint");
        const raw = anchor.getAttribute("data-hint-text");
        const text = raw || (key ? this.t(key) : "");
        if (!text || text === key) return;
        tip.textContent = text;
        tip.classList.remove("hidden");
        const r = anchor.getBoundingClientRect();
        const tw = tip.offsetWidth || 240;
        const th = tip.offsetHeight || 48;
        let x = r.left + r.width / 2 - tw / 2;
        let y = r.top - th - 10;
        if (y < 8) y = r.bottom + 10;
        x = Math.max(8, Math.min(window.innerWidth - tw - 8, x));
        y = Math.max(8, Math.min(window.innerHeight - th - 8, y));
        tip.style.left = x + "px";
        tip.style.top = y + "px";
      };
      const hide = () => tip.classList.add("hidden");

      document.addEventListener("pointerover", (ev) => {
        const el = ev.target.closest("[data-hint],[data-hint-text]");
        if (!el) return;
        clearTimeout(this._hintTimer);
        this._hintTimer = setTimeout(() => show(el), el.classList.contains("hint-btn") ? 80 : 380);
      });
      document.addEventListener("pointerout", (ev) => {
        if (ev.target.closest("[data-hint],[data-hint-text]")) {
          clearTimeout(this._hintTimer);
          hide();
        }
      });
      document.addEventListener("focusin", (ev) => {
        const el = ev.target.closest("[data-hint],[data-hint-text]");
        if (el) show(el);
      });
      document.addEventListener("focusout", hide);
      document.addEventListener("click", (ev) => {
        const hb = ev.target.closest(".hint-btn");
        if (hb) {
          ev.preventDefault();
          ev.stopPropagation();
          show(hb);
        }
      });
    },

    hintBtn(key) {
      return `<button class="hint-btn" type="button" data-hint="${this.esc(key)}" aria-label="?">?</button>`;
    },

    /* Range slider track fill sync */
    enhanceRanges(root) {
      (root || document).querySelectorAll('input[type="range"]').forEach((r) => {
        const sync = () => {
          const min = Number(r.min) || 0;
          const max = Number(r.max) || 100;
          const val = Number(r.value) || 0;
          const pct = max > min ? ((val - min) * 100) / (max - min) : 0;
          r.style.setProperty("--range-pct", pct.toFixed(1) + "%");
        };
        sync();
        r.addEventListener("input", sync);
      });
    },

    /* Custom Themed Dropdowns (zero OS popup menus!) */
    enhanceSelects(root) {
      (root || document).querySelectorAll("select.storm-select").forEach((sel) => {
        if (sel.dataset.stormEnhanced === "1") return;
        sel.dataset.stormEnhanced = "1";
        const wrap = document.createElement("div");
        wrap.className = "storm-select-wrap";
        if (sel.style.width) wrap.style.width = sel.style.width;
        if (sel.classList.contains("full-width")) wrap.classList.add("full-width");
        sel.parentNode.insertBefore(wrap, sel);
        wrap.appendChild(sel);
        sel.classList.add("storm-select-native");

        const trig = document.createElement("button");
        trig.type = "button";
        trig.className = "storm-select-trigger";
        const lbl = document.createElement("span");
        lbl.className = "ss-trig-label";
        trig.appendChild(lbl);
        trig.insertAdjacentHTML("beforeend", ICON.chev);
        wrap.appendChild(trig);

        const syncLabel = () => {
          const opt = sel.options[sel.selectedIndex];
          lbl.textContent = opt ? opt.textContent : "";
        };
        syncLabel();
        sel.addEventListener("change", syncLabel);

        trig.onclick = (ev) => {
          ev.stopPropagation();
          this.openSelectPortal(sel, trig);
        };
      });
    },

    openSelectPortal(sel, trig) {
      const old = document.getElementById("stormSelectPortal");
      if (old) {
        old.remove();
        if (old._owner === sel) return;
      }
      const portal = document.createElement("div");
      portal.id = "stormSelectPortal";
      portal.className = "ss-portal";
      portal._owner = sel;
      const menu = document.createElement("div");
      menu.className = "ss-menu";

      Array.from(sel.options).forEach((opt, idx) => {
        const item = document.createElement("button");
        item.type = "button";
        item.className = "ss-item" + (idx === sel.selectedIndex ? " active" : "");
        item.innerHTML = `<span class="ss-mark"></span><span class="ss-label">${this.esc(opt.textContent)}</span>`;
        item.onclick = () => {
          sel.selectedIndex = idx;
          sel.dispatchEvent(new Event("change", { bubbles: true }));
          trig.classList.remove("open");
          portal.remove();
        };
        menu.appendChild(item);
      });

      portal.appendChild(menu);
      document.body.appendChild(portal);
      trig.classList.add("open");

      const r = trig.getBoundingClientRect();
      const mw = Math.max(r.width, 190);
      menu.style.minWidth = mw + "px";
      menu.style.left = Math.max(8, Math.min(window.innerWidth - mw - 8, r.left)) + "px";
      const mh = Math.min(menu.scrollHeight || 220, Math.round(window.innerHeight * 0.56));
      const below = window.innerHeight - r.bottom - 12;
      menu.style.top = (below >= mh || below >= 160 ? r.bottom + 6 : Math.max(8, r.top - mh - 6)) + "px";

      portal.onclick = (ev) => {
        if (ev.target === portal) {
          trig.classList.remove("open");
          portal.remove();
        }
      };
    },

    /* Banner helper */
    setBanner(visible, label, cur, total) {
      const b = document.getElementById("importProgressBanner");
      if (!b) return;
      b.classList.toggle("hidden", !visible);
      if (!visible) return;
      const l = document.getElementById("importBannerLabel");
      const c = document.getElementById("importBannerCount");
      const f = document.getElementById("importBannerFill");
      if (l) l.textContent = label || "-";
      if (c) c.textContent = `${cur} / ${total}`;
      if (f) f.style.width = (total > 0 ? Math.min(100, Math.round((cur / total) * 100)) : 0) + "%";
    },

    async actionAddRoms() {
      try {
        const res = await this.api("/api/dialog/open_roms", { method: "POST", body: "{}" });
        const paths = (res && res.paths) || [];
        if (!paths.length) return;
        await this.api("/api/library/add", { method: "POST", body: JSON.stringify({ paths }) });
        await this.loadLibrary();
        this.render();
        this.toast(this.t("toast_added_count", { count: paths.length }), "success");
      } catch (err) {
        this.toast(err.message, "error");
      }
    },

    async actionScanFolder() {
      try {
        const res = await this.api("/api/dialog/open_folder", { method: "POST", body: "{}" });
        const folder = res && (res.path || res.folder);
        if (!folder) return;
        this.setBanner(true, this.t("scanning_folder"), 0, 1);
        await this.api("/api/library/scan", { method: "POST", body: JSON.stringify({ path: folder }) });
        await this.loadLibrary();
        this.setBanner(false);
        this.render();
        this.toast(this.t("toast_scan_done"), "success");
      } catch (err) {
        this.setBanner(false);
        this.toast(err.message, "error");
      }
    },

    /* ==================== VIEWS ROUTER ==================== */
    render() {
      document.querySelectorAll(".nav-pill[data-nav]").forEach((btn) => {
        btn.classList.toggle("active", btn.dataset.nav === this.nav);
      });
      const root = document.getElementById("mainScroll");
      if (!root) return;

      if (this.nav === "library" || this.nav === "favorites" || this.nav === "recent") {
        this.renderLibraryView(root);
      } else if (this.nav === "sgw") {
        this.renderSgwView(root);
      } else if (this.nav === "ra") {
        this.renderRaView(root);
      } else if (this.nav === "skins") {
        this.renderSkinsStudioView(root);
      } else if (this.nav === "netplay") {
        this.renderNetplayView(root);
      } else if (this.nav === "stats") {
        this.renderStatsView(root);
      } else if (this.nav === "guide") {
        if (window.STORM_GUIDE) window.STORM_GUIDE.render(root, this);
      }

      this.enhanceRanges(root);
      this.enhanceSelects(root);
    },

    filteredLibrary() {
      let list = this.library.slice();
      if (this.nav === "favorites") list = list.filter((g) => g.favorite);
      if (this.nav === "recent") list = list.filter((g) => g.last_played).sort((a, b) => (b.last_played || 0) - (a.last_played || 0));
      if (this.filterPlatform !== "all") list = list.filter((g) => (g.platform || this.spec.platform) === this.filterPlatform);
      if (this.filterMod === "translated") list = list.filter((g) => g.translated || g.has_ru);
      if (this.filterMod === "vanilla") list = list.filter((g) => !g.translated && !g.has_ru);
      const q = this.searchQ.trim().toLowerCase();
      if (q) list = list.filter((g) => String(g.title || "").toLowerCase().includes(q) || String(g.filename || "").toLowerCase().includes(q));
      return list;
    },

    renderLibraryView(root) {
      const items = this.filteredLibrary();
      const recentOne = this.library.find((g) => g.last_played);
      const platforms = Array.from(new Set(this.library.map((g) => g.platform || this.spec.platform).filter(Boolean)));
      const titleKey = this.nav === "favorites" ? "nav_favorites" : (this.nav === "recent" ? "nav_recent" : "nav_library");

      const heroHtml = (this.nav === "library" && recentOne) ? `
        <div class="card hero-resume">
          <div class="hero-cover">
            <img src="/api/library/cover/${encodeURIComponent(recentOne.id)}" alt="" onerror="this.remove()"/>
            <span>${this.esc((recentOne.title || "G").slice(0, 1).toUpperCase())}</span>
          </div>
          <div class="hero-body">
            <div class="hero-kicker">${this.esc(this.t("continue_playing"))}</div>
            <div class="hero-title">${this.esc(recentOne.title)}</div>
            <div class="hero-meta">${this.esc(recentOne.platform || this.spec.platform)} - ${this.esc(recentOne.format || "ROM")}</div>
            <div class="progress-track"><div class="progress-fill" style="width:${Math.min(100, recentOne.progress_pct || 42)}%"></div></div>
          </div>
          <button class="btn-3d btn-primary" id="btnHeroPlay" type="button">${ICON.play}<span>${this.esc(this.t("play_now"))}</span></button>
        </div>` : "";

      const toolbarHtml = `
        <div class="lib-toolbar">
          <div class="search-box">${ICON.search}<input class="storm-input" id="libSearch" type="text" placeholder="${this.esc(this.t("search_ph"))}" value="${this.esc(this.searchQ)}"/></div>
          <select class="storm-select" id="libFilterScope" style="width:165px">
            <option value="library" ${this.nav === "library" ? "selected" : ""}>${this.esc(this.t("filter_all_games"))}</option>
            <option value="favorites" ${this.nav === "favorites" ? "selected" : ""}>${this.esc(this.t("nav_favorites"))}</option>
            <option value="recent" ${this.nav === "recent" ? "selected" : ""}>${this.esc(this.t("nav_recent"))}</option>
          </select>
          <select class="storm-select" id="libFilterPlatform" style="width:170px">
            <option value="all" ${this.filterPlatform === "all" ? "selected" : ""}>${this.esc(this.t("filter_all_platforms"))}</option>
            ${platforms.map((p) => `<option value="${this.esc(p)}" ${this.filterPlatform === p ? "selected" : ""}>${this.esc(p)}</option>`).join("")}
          </select>
          <select class="storm-select" id="libFilterMod" style="width:165px">
            <option value="all" ${this.filterMod === "all" ? "selected" : ""}>${this.esc(this.t("filter_all_mods"))}</option>
            <option value="translated" ${this.filterMod === "translated" ? "selected" : ""}>${this.esc(this.t("filter_translated"))}</option>
            <option value="vanilla" ${this.filterMod === "vanilla" ? "selected" : ""}>${this.esc(this.t("filter_vanilla"))}</option>
          </select>
          <div class="view-toggle">
            <button class="view-btn ${this.viewMode === "grid" ? "active" : ""}" data-vmode="grid" type="button" title="${this.esc(this.t("view_grid"))}">${ICON.grid}</button>
            <button class="view-btn ${this.viewMode === "table" ? "active" : ""}" data-vmode="table" type="button" title="${this.esc(this.t("view_table"))}">${ICON.table}</button>
          </div>
        </div>`;

      let bodyHtml = "";
      if (!items.length) {
        bodyHtml = `<div class="empty-state">
          <h2>${this.esc(this.t("empty_title"))}</h2>
          <p>${this.esc(this.t("empty_desc"))}</p>
        </div>`;
      } else if (this.viewMode === "table") {
        bodyHtml = `<div class="table-wrap"><table class="storm-table">
          <thead><tr>
            <th>${this.esc(this.t("col_cover"))}</th>
            <th>${this.esc(this.t("col_title"))}</th>
            <th>${this.esc(this.t("col_platform"))}</th>
            <th>${this.esc(this.t("col_format"))}</th>
            <th>${this.esc(this.t("col_size"))}</th>
            <th>${this.esc(this.t("col_playtime"))}</th>
            <th>${this.esc(this.t("col_actions"))}</th>
          </tr></thead>
          <tbody>${items.map((g) => `<tr data-gid="${this.esc(g.id)}">
            <td><img class="tbl-cover" src="/api/library/cover/${encodeURIComponent(g.id)}" alt="" onerror="this.style.visibility='hidden'"/></td>
            <td><strong>${this.esc(g.title)}</strong></td>
            <td>${this.esc(g.platform || this.spec.platform)}</td>
            <td>${this.esc((g.format || "ROM").toUpperCase())}</td>
            <td class="tabular">${this.esc(this.fmtSize(g.size_bytes))}</td>
            <td class="tabular">${this.esc(this.fmtHours(g.playtime_sec))}</td>
            <td><button class="btn-3d btn-sm btn-primary" data-play="${this.esc(g.id)}" type="button">${this.esc(this.t("play_now"))}</button></td>
          </tr>`).join("")}</tbody>
        </table></div>`;
      } else {
        bodyHtml = `<div class="games-grid">${items.map((g) => `
          <div class="game-card" data-gid="${this.esc(g.id)}">
            <div class="game-cover-wrap">
              <img src="/api/library/cover/${encodeURIComponent(g.id)}" alt="${this.esc(g.title)}" onerror="this.style.display='none';this.nextElementSibling.classList.remove('hidden')"/>
              <div class="game-cover-fallback hidden">
                <span class="fb-title">${this.esc(g.title)}</span>
                <span class="fb-meta">${this.esc(g.platform || this.spec.platform)}</span>
              </div>
              <span class="fmt-badge">${this.esc((g.format || "ROM").toUpperCase())}</span>
              <button class="fav-star-btn ${g.favorite ? "active" : ""}" data-fav="${this.esc(g.id)}" type="button">${g.favorite ? ICON.star : ICON.starO}</button>
            </div>
            <div class="game-info">
              <div class="game-title">${this.esc(g.title)}</div>
              <div class="game-sub">${this.esc(g.region || g.platform || this.spec.platform)}</div>
              <div class="game-meta-row">
                <span class="game-tag ${g.translated ? "ok" : ""}">${this.esc(g.translated ? "RU" : (g.format || "ROM").toUpperCase())}</span>
                <span class="tabular" style="font-size:10.5px;color:var(--muted)">${this.esc(this.fmtHours(g.playtime_sec))}</span>
              </div>
            </div>
          </div>`).join("")}</div>`;
      }

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t(titleKey))}</h1>
            <p class="page-sub">${this.esc(this.t("filter_all_games"))}: <strong class="tabular">${items.length}</strong></p>
          </div>
        </div>
        ${heroHtml}${toolbarHtml}${bodyHtml}`;

      const bind = (id, fn) => { const el = document.getElementById(id); if (el) el.onclick = fn; };
      bind("btnHeroPlay", () => recentOne && this.launchGame(recentOne));

      const sInput = document.getElementById("libSearch");
      if (sInput) sInput.oninput = () => { this.searchQ = sInput.value; this.renderLibraryView(root); const ni = document.getElementById("libSearch"); if (ni) { ni.focus(); ni.setSelectionRange(ni.value.length, ni.value.length); } };
      const fs = document.getElementById("libFilterScope");
      if (fs) fs.onchange = () => { this.nav = fs.value; this.render(); };
      const fp = document.getElementById("libFilterPlatform");
      if (fp) fp.onchange = () => { this.filterPlatform = fp.value; this.render(); };
      const fm = document.getElementById("libFilterMod");
      if (fm) fm.onchange = () => { this.filterMod = fm.value; this.render(); };

      root.querySelectorAll("[data-vmode]").forEach((b) => {
        b.onclick = () => { this.viewMode = b.dataset.vmode; this.render(); };
      });
      root.querySelectorAll("[data-fav]").forEach((b) => {
        b.onclick = async (ev) => {
          ev.stopPropagation();
          const gid = b.dataset.fav;
          try {
            await this.api("/api/library/favorite", { method: "POST", body: JSON.stringify({ id: gid }) });
            const g = this.library.find((x) => x.id === gid);
            if (g) g.favorite = !g.favorite;
            this.updateBadges();
            this.render();
          } catch (err) { this.toast(err.message, "error"); }
        };
      });
      root.querySelectorAll("[data-play]").forEach((b) => {
        b.onclick = (ev) => {
          ev.stopPropagation();
          const g = this.library.find((x) => x.id === b.dataset.play);
          if (g) this.launchGame(g);
        };
      });
      root.querySelectorAll(".game-card[data-gid]").forEach((card) => {
        card.onclick = () => {
          const g = this.library.find((x) => x.id === card.dataset.gid);
          if (g) this.launchGame(g);
        };
        card.oncontextmenu = (ev) => {
          ev.preventDefault();
          const g = this.library.find((x) => x.id === card.dataset.gid);
          if (g) this.openGameContextMenu(ev.clientX, ev.clientY, g);
        };
      });
    },

    openGameContextMenu(x, y, g) {
      const ctx = document.getElementById("ctxMenu");
      if (!ctx) return;
      ctx.innerHTML = `
        <button class="ctx-item" data-act="play" type="button">${this.esc(this.t("play_now"))}</button>
        <button class="ctx-item" data-act="fav" type="button">${this.esc(g.favorite ? this.t("ctx_unfav") : this.t("ctx_fav"))}</button>
        <button class="ctx-item" data-act="per_game" type="button">${this.esc(this.t("per_game_title"))}</button>
        <div class="ctx-sep"></div>
        <button class="ctx-item danger" data-act="remove" type="button">${this.esc(this.t("ctx_remove"))}</button>
      `;
      ctx.style.left = Math.min(x, window.innerWidth - 220) + "px";
      ctx.style.top = Math.min(y, window.innerHeight - 160) + "px";
      ctx.classList.remove("hidden");

      ctx.querySelectorAll("[data-act]").forEach((b) => {
        b.onclick = async () => {
          ctx.classList.add("hidden");
          const a = b.dataset.act;
          if (a === "play") this.launchGame(g);
          else if (a === "fav") {
            await this.api("/api/library/favorite", { method: "POST", body: JSON.stringify({ id: g.id }) }).catch(() => {});
            g.favorite = !g.favorite; this.updateBadges(); this.render();
          } else if (a === "per_game") {
            this.openPerGameModal(g);
          } else if (a === "remove") {
            await this.api("/api/library/remove", { method: "POST", body: JSON.stringify({ id: g.id }) }).catch(() => {});
            this.library = this.library.filter((item) => item.id !== g.id);
            this.updateBadges(); this.render();
          }
        };
      });
    },

    applyTvCalibrationBackground() {
      const enabled = Boolean(this.settings.tv_calibration_background);
      document.body.classList.toggle("tv-calib-bg-on", enabled);
      const layer = document.getElementById("tvCalibrationBackgroundLayer");
      if (layer) layer.classList.toggle("hidden", !enabled);
      document.documentElement.style.setProperty("--tv-bg-b", String(this.settings.brightness ?? 1));
      document.documentElement.style.setProperty("--tv-bg-c", String(this.settings.contrast ?? 1));
      document.documentElement.style.setProperty("--tv-bg-s", String(this.settings.saturation ?? 1));
    },

    /* ==================== STORM GAMES WORLD (3-Dropdown Catalog) ==================== */
    paintSgwView(root) {
      const getPlat = (i) => i.platform || i.platform_name || this.spec.platform;
      const getLang = (i) => i.lang || (i.is_translated ? "RU" : "EN");
      const getCover = (i) => i.cover || i.cover_url || "";
      const platforms = Array.from(new Set(this.sgwCatalog.map(getPlat).filter(Boolean))).sort();
      let list = this.sgwCatalog.slice();
      if (this.sgwPlatform !== "all") list = list.filter((i) => getPlat(i) === this.sgwPlatform);
      if (this.sgwLang !== "all") list = list.filter((i) => String(getLang(i)).toLowerCase().includes(this.sgwLang));
      const q = this.sgwQ.trim().toLowerCase();
      if (q) list = list.filter((i) => String(i.title || "").toLowerCase().includes(q));
      if (this.sgwSort === "name") list.sort((a, b) => String(a.title).localeCompare(String(b.title)));
      const shown = list.slice(0, 48);

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t("sgw_title"))}</h1>
            <p class="page-sub">${this.esc(this.t("sgw_sub"))}</p>
          </div>
          <button class="btn-3d btn-ghost" id="btnSgwRefresh" type="button">${ICON.reset}<span>${this.esc(this.t("btn_refresh"))}</span></button>
        </div>
        <div class="card sgw-filters">
          <div class="search-box">${ICON.search}<input class="storm-input" id="sgwSearch" type="text" placeholder="${this.esc(this.t("search_ph"))}" value="${this.esc(this.sgwQ)}"/></div>
          <select class="storm-select" id="sgwPlatform">
            <option value="all" ${this.sgwPlatform === "all" ? "selected" : ""}>${this.esc(this.t("filter_all_platforms"))}</option>
            ${platforms.map((p) => `<option value="${this.esc(p)}" ${this.sgwPlatform === p ? "selected" : ""}>${this.esc(p)}</option>`).join("")}
          </select>
          <select class="storm-select" id="sgwLang">
            <option value="all" ${this.sgwLang === "all" ? "selected" : ""}>${this.esc(this.t("sgw_all_langs"))}</option>
            <option value="ru" ${this.sgwLang === "ru" ? "selected" : ""}>Русский</option>
            <option value="en" ${this.sgwLang === "en" ? "selected" : ""}>English</option>
            <option value="jp" ${this.sgwLang === "jp" ? "selected" : ""}>日本語</option>
          </select>
          <select class="storm-select" id="sgwSort">
            <option value="popular" ${this.sgwSort === "popular" ? "selected" : ""}>${this.esc(this.t("sort_popular"))}</option>
            <option value="name" ${this.sgwSort === "name" ? "selected" : ""}>${this.esc(this.t("sort_title"))}</option>
          </select>
        </div>
        ${shown.length ? `<div class="sgw-grid">${shown.map((it) => `
          <div class="card sgw-card">
            <img class="sgw-cover" src="${this.esc(getCover(it))}" alt="" onerror="this.style.opacity='0.2'"/>
            <strong style="font-size:13.5px">${this.esc(it.title)}</strong>
            <div class="sgw-meta">
              <span class="sgw-pill">${this.esc(getPlat(it))}</span>
              <span class="sgw-pill emerald">${this.esc(getLang(it))}</span>
            </div>
            <button class="btn-3d btn-primary btn-sm full-width" data-sgw-dl="${this.esc(it.id)}" type="button">${ICON.dl}<span>${this.esc(this.t("btn_download"))}</span></button>
          </div>`).join("")}</div>` : `<div class="empty-state"><h2>${this.esc(this.t("sgw_empty_title"))}</h2><p>${this.esc(this.t("sgw_empty_desc"))}</p></div>`}`;

      const rf = document.getElementById("btnSgwRefresh");
      if (rf) rf.onclick = () => { this.sgwCatalog = []; this._sgwFetching = false; this.render(); };
      const s = document.getElementById("sgwSearch");
      if (s) s.oninput = () => { this.sgwQ = s.value; };
      const p = document.getElementById("sgwPlatform");
      if (p) p.onchange = () => { this.sgwPlatform = p.value; this.render(); };
      const l = document.getElementById("sgwLang");
      if (l) l.onchange = () => { this.sgwLang = l.value; this.render(); };
      const so = document.getElementById("sgwSort");
      if (so) so.onchange = () => { this.sgwSort = so.value; this.render(); };
      root.querySelectorAll("[data-sgw-dl]").forEach((b) => {
        b.onclick = async () => {
          const id = b.dataset.sgwDl;
          try {
            this.setBanner(true, this.t("downloading"), 0, 1);
            await this.api("/api/sgw/download", { method: "POST", body: JSON.stringify({ id }) });
            this.setBanner(false);
            await this.loadLibrary();
            this.toast(this.t("toast_download_done"), "success");
          } catch (err) {
            this.setBanner(false);
            this.toast(err.message, "error");
          }
        };
      });
      this.enhanceSelects(root);
    },

    async renderSgwView(root) {
      // Paint immediately synchronously so view transitions and captures never lag on network fetch.
      this.paintSgwView(root);
      if (!this.sgwCatalog.length && !this._sgwFetching) {
        this._sgwFetching = true;
        try {
          const data = await this.api("/api/sgw/catalog");
          this.sgwCatalog = Array.isArray(data) ? data : (data.items || data.games || []);
        } catch (_e) {
          this.sgwCatalog = [];
        } finally {
          this._sgwFetching = false;
        }
        if (this.nav === "sgw") {
          const curRoot = document.getElementById("mainScroll");
          if (curRoot) this.paintSgwView(curRoot);
        }
      }
    },

    /* ==================== RETROACHIEVEMENTS ==================== */
    renderRaView(root) {
      const ra = this.raStatus;
      const chartData = (ra.history && ra.history.length) ? ra.history : [12, 18, 25, 22, 34, 41, 48];
      const achList = ra.achievements || [];

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">RetroAchievements</h1>
            <p class="page-sub">${this.esc(this.t("ra_sub"))}</p>
          </div>
          ${ra.logged_in ? `<button class="btn-3d btn-danger btn-sm" id="btnRaLogout" type="button">${this.esc(this.t("ra_logout"))}</button>` : ""}
        </div>
        ${ra.logged_in ? `
          <div class="stats-kpis">
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_user"))}</span><span class="kpi-val" style="font-size:19px">${this.esc(ra.username)}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_points"))}</span><span class="kpi-val tabular">${this.esc(ra.points || 0)}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_unlocked"))}</span><span class="kpi-val tabular">${achList.filter((a) => a.unlocked).length}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_mode"))}</span><span class="kpi-val" style="font-size:17px">${this.settings.ra_hardcore ? "Hardcore" : "Softcore"}</span></div>
          </div>
          <div class="card"><h3 style="margin-bottom:8px;font-size:14px">${this.esc(this.t("ra_chart_title"))}</h3>${this.renderBezierChart(chartData, ["M", "T", "W", "T", "F", "S", "S"])}</div>
          <div class="ra-grid">${achList.map((a) => `<div class="card ra-ach-card">
            <div class="ra-badge ${a.unlocked ? "" : "locked"}">${ICON.trophy}</div>
            <div><strong style="font-size:13px">${this.esc(a.title)}</strong><div style="font-size:11.6px;color:var(--muted)">${this.esc(a.desc || "")}</div></div>
          </div>`).join("")}</div>
        ` : `<div class="card" style="max-width:460px;display:flex;flex-direction:column;gap:12px">
          <h3 style="font-size:15.5px">${this.esc(this.t("ra_login_title"))}</h3>
          <div class="field-block"><label>${this.esc(this.t("ra_user"))}</label><input class="storm-input" id="raUser" type="text"/></div>
          <div class="field-block"><label>${this.esc(this.t("ra_password"))}</label><input class="storm-input" id="raPass" type="password"/></div>
          <button class="btn-3d btn-primary" id="btnRaLogin" type="button">${this.esc(this.t("ra_login"))}</button>
        </div>`}`;

      const btnLogin = document.getElementById("btnRaLogin");
      if (btnLogin) btnLogin.onclick = async () => {
        const username = document.getElementById("raUser").value.trim();
        const password = document.getElementById("raPass").value;
        try {
          await this.api("/api/ra/login", { method: "POST", body: JSON.stringify({ username, password }) });
          await this.loadRaStatus();
          this.render();
          this.toast(this.t("toast_saved"), "success");
        } catch (err) { this.toast(err.message, "error"); }
      };
      const btnOut = document.getElementById("btnRaLogout");
      if (btnOut) btnOut.onclick = async () => {
        await this.api("/api/ra/logout", { method: "POST", body: "{}" }).catch(() => {});
        this.raStatus = { logged_in: false, username: "", points: 0, achievements: [], history: [] };
        this.render();
      };
    },

    /* ==================== SKINS, BEZELS & SHADERS STUDIO ==================== */
    renderSkinsStudioView(root) {
      const shaders = (window.STORM_SHADERS && window.STORM_SHADERS.LIST) || [];
      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t("nav_skins"))}</h1>
            <p class="page-sub">${this.esc(this.t("skins_sub"))}</p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost ${this.settings.tv_calibration_background ? "btn-primary" : ""}" id="btnTvCalibBg" type="button">${this.esc(this.t("set_tv_calib_bg"))}</button>
            <button class="btn-3d btn-ghost" id="btnTvCalib" type="button">${this.esc(this.t("tv_calibration"))}</button>
          </div>
        </div>
        <div class="studio-grid">
          <div class="card" style="display:flex;flex-direction:column;gap:12px">
            <h3 style="font-size:14.5px">${this.esc(this.t("shader_preview"))}</h3>
            <div class="shader-preview-box"><canvas id="studioPreviewCanvas" width="512" height="384"></canvas></div>
            <div class="form-grid-2">
              <div class="field-block"><label>${this.esc(this.t("set_brightness"))} <span class="tabular" id="stBVal">${Number(this.settings.brightness).toFixed(2)}</span></label><input type="range" id="stBright" min="0.5" max="1.6" step="0.02" value="${this.settings.brightness}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_contrast"))} <span class="tabular" id="stCVal">${Number(this.settings.contrast).toFixed(2)}</span></label><input type="range" id="stCont" min="0.5" max="1.6" step="0.02" value="${this.settings.contrast}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_saturation"))} <span class="tabular" id="stSVal">${Number(this.settings.saturation).toFixed(2)}</span></label><input type="range" id="stSat" min="0" max="2" step="0.05" value="${this.settings.saturation}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_scanlines"))} <span class="tabular" id="stScVal">${Number(this.settings.scan_strength).toFixed(2)}</span></label><input type="range" id="stScan" min="0" max="0.8" step="0.02" value="${this.settings.scan_strength}"/></div>
            </div>
          </div>
          <div class="card" style="display:flex;flex-direction:column;gap:12px">
            <h3 style="font-size:14.5px">${this.esc(this.t("set_shader"))}</h3>
            <div class="shader-list">${shaders.map((sh) => `<button class="shader-tile ${this.settings.shader === sh.id ? "active" : ""}" data-shader="${this.esc(sh.id)}" type="button">${this.esc(this.t(sh.labelKey))}</button>`).join("")}</div>
          </div>
        </div>
        <div class="card" style="display:flex;flex-direction:column;gap:10px">
          <h3 style="font-size:14.5px">${this.esc(this.t("skins3d_title"))}</h3>
          <div class="asset-strip">
            <button class="asset-card ${this.settings.skin3d_id === "none" ? "active" : ""}" data-skin="none" type="button"><div class="asset-thumb">${this.esc(this.t("opt_none"))}</div><strong style="font-size:12px">${this.esc(this.t("opt_none"))}</strong></button>
            ${this.skins3d.map((sk) => {
              const raw = sk.thumb || sk.landscapeAssetFile || sk.file || sk.assetFile || sk.portraitAssetFile || sk.landscape || sk.image || "";
              const src = raw ? (raw.startsWith("/") || raw.startsWith("http") ? raw : "/assets/skins3d/" + raw) : "";
              const label = sk.name || (sk.platform && sk.style ? sk.platform + " - " + sk.style.replace(/_/g, " ") : sk.id);
              return `<button class="asset-card ${this.settings.skin3d_id === sk.id ? "active" : ""}" data-skin="${this.esc(sk.id)}" type="button"><img class="asset-thumb" src="${this.esc(src)}" alt="" onerror="this.style.opacity='0.25'"/><strong style="font-size:12px">${this.esc(label)}</strong></button>`;
            }).join("")}
          </div>
        </div>
        <div class="card" style="display:flex;flex-direction:column;gap:10px">
          <h3 style="font-size:14.5px">${this.esc(this.t("bezels_title"))}</h3>
          <div class="asset-strip">
            <button class="asset-card ${this.settings.bezel_id === "none" ? "active" : ""}" data-bezel="none" type="button"><div class="asset-thumb">${this.esc(this.t("opt_none"))}</div><strong style="font-size:12px">${this.esc(this.t("opt_none"))}</strong></button>
            ${this.bezels.map((bz) => {
              const raw = bz.thumb || bz.assetFile || bz.portraitAssetFile || bz.landscape || bz.image || "";
              const src = raw ? (raw.startsWith("/") || raw.startsWith("http") ? raw : "/assets/bezels/" + raw) : "";
              return `<button class="asset-card ${this.settings.bezel_id === bz.id ? "active" : ""}" data-bezel="${this.esc(bz.id)}" type="button"><img class="asset-thumb" src="${this.esc(src)}" alt="" onerror="this.style.opacity='0.25'"/><strong style="font-size:12px">${this.esc(bz.name || bz.id)}</strong></button>`;
            }).join("")}
          </div>
        </div>`;

      const pc = document.getElementById("studioPreviewCanvas");
      if (pc && window.STORM_VIEWPORT) window.STORM_VIEWPORT.mountPreview(pc);

      const bindSlider = (id, key, labelId) => {
        const el = document.getElementById(id);
        if (!el) return;
        el.oninput = () => {
          const val = Number(el.value);
          this.settings[key] = val;
          const lbl = document.getElementById(labelId);
          if (lbl) lbl.textContent = val.toFixed(2);
          this.syncViewportVisuals();
        };
        el.onchange = () => this.saveSettings({ [key]: Number(el.value) });
      };
      bindSlider("stBright", "brightness", "stBVal");
      bindSlider("stCont", "contrast", "stCVal");
      bindSlider("stSat", "saturation", "stSVal");
      bindSlider("stScan", "scan_strength", "stScVal");

      root.querySelectorAll("[data-shader]").forEach((b) => {
        b.onclick = () => {
          this.saveSettings({ shader: b.dataset.shader });
          root.querySelectorAll("[data-shader]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      root.querySelectorAll("[data-skin]").forEach((b) => {
        b.onclick = () => {
          this.saveSettings({ skin3d_id: b.dataset.skin });
          root.querySelectorAll("[data-skin]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      root.querySelectorAll("[data-bezel]").forEach((b) => {
        b.onclick = () => {
          this.saveSettings({ bezel_id: b.dataset.bezel });
          root.querySelectorAll("[data-bezel]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      const calBg = document.getElementById("btnTvCalibBg");
      if (calBg) calBg.onclick = () => {
        const next = !this.settings.tv_calibration_background;
        this.saveSettings({ tv_calibration_background: next });
        calBg.classList.toggle("btn-primary", next);
      };
      const cal = document.getElementById("btnTvCalib");
      if (cal) cal.onclick = () => {
        this.showPlayer({ id: "calib", title: this.t("tv_calibration") });
        if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.setCalibration(true);
      };
    },

    /* ==================== NETPLAY 4-MODE CARD ==================== */
    renderNetplayView(root) {
      const modes = [
        { id: "local", t: "np_mode_local", d: "np_mode_local_d" },
        { id: "lan", t: "np_mode_lan", d: "np_mode_lan_d" },
        { id: "online", t: "np_mode_online", d: "np_mode_online_d" },
        { id: "link", t: "np_mode_link", d: "np_mode_link_d" }
      ];
      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t("nav_netplay"))}</h1>
            <p class="page-sub">${this.esc(this.t("np_sub"))}</p>
          </div>
        </div>
        <div class="netplay-modes">${modes.map((m) => `
          <button class="netplay-mode-card ${this.netplayMode === m.id ? "active" : ""}" data-npmode="${m.id}" type="button">
            <h3>${this.esc(this.t(m.t))}</h3>
            <p>${this.esc(this.t(m.d))}</p>
          </button>`).join("")}</div>
        <div class="card" style="display:flex;flex-direction:column;gap:12px">
          <div class="form-grid-2">
            <div class="field-block"><label>${this.esc(this.t("np_nick"))}</label><input class="storm-input" id="npNick" type="text" value="${this.esc(this.settings.netplay_nick)}"/></div>
            <div class="field-block"><label>${this.esc(this.t("np_host_ip"))}</label><input class="storm-input" id="npHost" type="text" placeholder="192.168.1.10:${this.esc(this.settings.netplay_port)}"/></div>
          </div>
          <div style="display:flex;gap:10px;flex-wrap:wrap">
            <button class="btn-3d btn-primary" id="btnNpHost" type="button">${this.esc(this.t("np_host_btn"))}</button>
            <button class="btn-3d btn-emerald" id="btnNpJoin" type="button">${this.esc(this.t("np_join_btn"))}</button>
            <button class="btn-3d btn-ghost" id="btnNpStop" type="button">${this.esc(this.t("np_stop_btn"))}</button>
          </div>
        </div>`;

      root.querySelectorAll("[data-npmode]").forEach((b) => {
        b.onclick = () => { this.netplayMode = b.dataset.npmode; this.render(); };
      });
      const send = async (action) => {
        try {
          await this.api("/api/netplay/action", {
            method: "POST",
            body: JSON.stringify({
              action,
              mode: this.netplayMode,
              nick: (document.getElementById("npNick") || {}).value || this.settings.netplay_nick,
              host: (document.getElementById("npHost") || {}).value || ""
            })
          });
          this.toast(this.t("toast_saved"), "success");
        } catch (err) { this.toast(err.message, "error"); }
      };
      const bh = document.getElementById("btnNpHost"); if (bh) bh.onclick = () => send("host");
      const bj = document.getElementById("btnNpJoin"); if (bj) bj.onclick = () => send("join");
      const bs = document.getElementById("btnNpStop"); if (bs) bs.onclick = () => send("stop");
    },

    /* ==================== STATISTICS (Animated SVG Bezier Spline) ==================== */
    async renderStatsView(root) {
      try {
        const data = await this.api("/api/stats");
        if (data && typeof data === "object") this.stats = Object.assign({}, this.stats, data);
      } catch (_e) {}
      const st = this.stats;
      const activity = (st.activity && st.activity.length) ? st.activity : [1, 2.4, 1.8, 3.2, 4.1, 2.9, 5.0];
      const labels = ["D1", "D2", "D3", "D4", "D5", "D6", "D7"];

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t("nav_stats"))}</h1>
            <p class="page-sub">${this.esc(this.t("stats_sub"))}</p>
          </div>
        </div>
        <div class="stats-kpis">
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_games"))}</span><span class="kpi-val tabular">${st.total_games || this.library.length}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_hours"))}</span><span class="kpi-val tabular">${Number(st.total_hours || 0).toFixed(1)}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_sessions"))}</span><span class="kpi-val tabular">${st.sessions || 0}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("nav_favorites"))}</span><span class="kpi-val tabular">${st.favorites || this.library.filter((g) => g.favorite).length}</span></div>
        </div>
        <div class="stats-row">
          <div class="card"><h3 style="margin-bottom:10px;font-size:14px">${this.esc(this.t("stats_chart_title"))}</h3>${this.renderBezierChart(activity, labels)}</div>
          <div class="card"><h3 style="margin-bottom:10px;font-size:14px">${this.esc(this.t("stats_formats"))}</h3>${this.renderStatsFormats()}</div>
        </div>`;
    },

    renderStatsFormats() {
      const counts = {};
      this.library.forEach((g) => {
        const k = String(g.format || "ROM").toUpperCase();
        counts[k] = (counts[k] || 0) + 1;
      });
      const entries = Object.entries(counts);
      if (!entries.length) return `<p style="color:var(--muted);font-size:12.5px">${this.esc(this.t("empty_title"))}</p>`;
      const max = Math.max(1, ...entries.map((e) => e[1]));
      return entries.map(([k, v]) => `
        <div style="display:flex;align-items:center;gap:10px;margin-bottom:8px;font-size:12px">
          <strong style="width:56px">${this.esc(k)}</strong>
          <div class="progress-track" style="flex:1;margin:0"><div class="progress-fill" style="width:${Math.round((v / max) * 100)}%"></div></div>
          <span class="tabular" style="width:28px;text-align:right">${v}</span>
        </div>`).join("");
    },

    renderBezierChart(values, labels) {
      const w = 520;
      const h = 200;
      const padL = 32;
      const padR = 16;
      const padT = 18;
      const padB = 28;
      const max = Math.max(1, ...values);
      const pts = values.map((v, i) => ({
        x: padL + (i * (w - padL - padR)) / Math.max(1, values.length - 1),
        y: padT + (1 - v / max) * (h - padT - padB),
        v
      }));
      let d = `M ${pts[0].x.toFixed(1)} ${pts[0].y.toFixed(1)}`;
      for (let i = 0; i < pts.length - 1; i++) {
        const p0 = pts[i];
        const p1 = pts[i + 1];
        const cx = ((p0.x + p1.x) / 2).toFixed(1);
        d += ` C ${cx} ${p0.y.toFixed(1)}, ${cx} ${p1.y.toFixed(1)}, ${p1.x.toFixed(1)} ${p1.y.toFixed(1)}`;
      }
      const area = `${d} L ${pts[pts.length - 1].x.toFixed(1)} ${h - padB} L ${pts[0].x.toFixed(1)} ${h - padB} Z`;
      const gid = "grad" + Math.floor(Math.random() * 99999);
      return `<svg class="chart-svg" viewBox="0 0 ${w} ${h}">
        <defs><linearGradient id="${gid}" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="var(--accent)" stop-opacity="0.45"/><stop offset="100%" stop-color="var(--accent)" stop-opacity="0"/></linearGradient></defs>
        <path d="${area}" fill="url(#${gid})"/>
        <path d="${d}" fill="none" stroke="var(--accent)" stroke-width="3" stroke-linecap="round"/>
        ${pts.map((p, i) => `<circle cx="${p.x.toFixed(1)}" cy="${p.y.toFixed(1)}" r="4.5" fill="var(--bg)" stroke="var(--accent)" stroke-width="2.5"/>
          <text x="${p.x.toFixed(1)}" y="${h - 8}" text-anchor="middle" fill="var(--muted)" font-size="11">${this.esc(labels[i] || "")}</text>`).join("")}
      </svg>`;
    },

    /* ==================== GAMEPLAY, HOTKEYS & 2-BLOCK PAUSE ==================== */
    async launchGame(game) {
      try {
        await this.api("/api/game/launch", { method: "POST", body: JSON.stringify({ id: game.id, path: game.path }) });
        this.state.running = true;
        this.state.paused = false;
        this.state.game_id = game.id;
        this.state.game_title = game.title;
        this.showPlayer(game);
        if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.connect(this.token);
      } catch (err) {
        this.toast(err.message, "error");
      }
    },

    showPlayer(game) {
      const sh = document.getElementById("playerShell");
      if (!sh) return;
      sh.classList.remove("hidden");
      const title = document.getElementById("playerGameTitle");
      if (title) title.textContent = game.title || this.spec.name;
      const dl = document.getElementById("dualLayoutBar");
      if (dl) dl.classList.toggle("hidden", !this.spec.has_dual_screen);
      const vmu = document.getElementById("vmuWidget");
      if (vmu) vmu.classList.toggle("hidden", !this.spec.has_vmu);
      const pad = document.getElementById("padOverlay");
      if (pad) pad.classList.toggle("hidden", !this.settings.show_pad);
      if (window.STORM_VIEWPORT) {
        window.STORM_VIEWPORT.renderPad(this.spec, this.settings.dpad_style);
        window.STORM_VIEWPORT.fitStage();
      }
      this.renderHotkeyBar();
      this.togglePauseOverlay(false);
    },

    hidePlayer() {
      const sh = document.getElementById("playerShell");
      if (sh) sh.classList.add("hidden");
      if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.disconnect();
    },

    async stopGame() {
      try { await this.api("/api/game/stop", { method: "POST", body: "{}" }); } catch (_e) {}
      this.state.running = false;
      this.state.paused = false;
      this.hidePlayer();
      this.loadLibrary().then(() => this.render()).catch(() => {});
    },

    async togglePause() {
      const next = !this.state.paused;
      this.state.paused = next;
      try { await this.api("/api/game/pause", { method: "POST", body: JSON.stringify({ paused: next }) }); } catch (_e) {}
      this.togglePauseOverlay(next);
    },

    togglePauseOverlay(show) {
      const ov = document.getElementById("pauseOverlay");
      if (!ov) return;
      ov.classList.toggle("hidden", !show);
      if (!show) { ov.style.display = ""; return; }
      ov.style.display = "flex";
      const plat = document.getElementById("pausePlatformLabel");
      const title = document.getElementById("pauseGameTitle");
      if (plat) plat.textContent = this.spec.name || "STORM";
      if (title) title.textContent = this.state.game_title || "-";

      const p1 = document.getElementById("pauseBlockPrimary");
      const p2 = document.getElementById("pauseBlockTools");
      const qb = document.getElementById("pauseQuickBar");
      if (p1) {
        p1.innerHTML = `
          <button class="btn-3d btn-primary" data-pa="resume" type="button">${ICON.play}<span>${this.esc(this.t("pause_resume"))}</span></button>
          <button class="btn-3d btn-ghost" data-pa="save" type="button">${ICON.save}<span>${this.esc(this.t("hk_save"))}</span></button>
          <button class="btn-3d btn-ghost" data-pa="load" type="button">${ICON.load}<span>${this.esc(this.t("hk_load"))}</span></button>
          <button class="btn-3d btn-ghost" data-pa="reset" type="button">${ICON.reset}<span>${this.esc(this.t("pause_reset"))}</span></button>
        `;
      }
      if (p2) {
        p2.innerHTML = `
          <button class="btn-3d btn-ghost" data-pa="screenshot" type="button">${ICON.cam}<span>${this.esc(this.t("hk_screenshot"))}</span></button>
          <button class="btn-3d btn-ghost" data-pa="cheats" type="button">${ICON.cheats}<span>${this.esc(this.t("hk_cheats"))}</span></button>
          <button class="btn-3d btn-ghost" data-pa="settings" type="button">${ICON.sliders}<span>${this.esc(this.t("settings_title"))}</span></button>
          <button class="btn-3d btn-danger" data-pa="exit" type="button">${ICON.exit}<span>${this.esc(this.t("pause_exit"))}</span></button>
        `;
      }
      if (qb) {
        const shList = (window.STORM_SHADERS && window.STORM_SHADERS.LIST) || [];
        qb.innerHTML = shList.slice(0, 5).map((sh) => `<button class="chip ${this.settings.shader === sh.id ? "active" : ""}" data-psh="${sh.id}" type="button">${this.esc(this.t(sh.labelKey))}</button>`).join("");
        qb.querySelectorAll("[data-psh]").forEach((b) => {
          b.onclick = () => {
            this.saveSettings({ shader: b.dataset.psh });
            qb.querySelectorAll("[data-psh]").forEach((x) => x.classList.toggle("active", x === b));
          };
        });
      }
      ov.querySelectorAll("[data-pa]").forEach((b) => {
        b.onclick = async () => {
          const a = b.dataset.pa;
          if (a === "resume") this.togglePause();
          else if (a === "reset") { await this.api("/api/game/reset", { method: "POST", body: "{}" }).catch(() => {}); this.togglePause(); }
          else if (a === "settings") this.openSettingsModal("video");
          else if (a === "exit") this.stopGame();
          else this.gameAction(a);
        };
      });
    },

    renderHotkeyBar() {
      const bar = document.getElementById("hotkeyBar");
      if (!bar) return;
      const items = [
        { act: "save", icon: ICON.save, title: "hk_save" },
        { act: "load", icon: ICON.load, title: "hk_load" },
        { act: "rewind", icon: ICON.rewind, title: "hk_rewind" },
        { act: "ff", icon: ICON.ff, title: "hk_ff" },
        { act: "screenshot", icon: ICON.cam, title: "hk_screenshot" }
      ];
      if (this.spec.has_disc || this.spec.has_disc_swap) items.push({ act: "swap_disc", icon: ICON.disc, title: "hk_swap_disc" });
      if (this.spec.has_lid || this.spec.has_lid_close) items.push({ act: "lid", icon: ICON.lid, title: "hk_lid" });
      if (this.spec.has_mic) items.push({ act: "mic", icon: ICON.mic, title: "hk_mic" });
      if (this.spec.has_amiibo || this.spec.has_nfc) items.push({ act: "amiibo", icon: ICON.amiibo, title: "hk_amiibo" });
      if (this.spec.has_vmu) items.push({ act: "vmu", icon: ICON.vmu, title: "hk_vmu" });
      if (this.spec.has_cheats) items.push({ act: "cheats", icon: ICON.cheats, title: "hk_cheats" });
      items.push({ act: "pause", icon: ICON.pause, title: "pause_title" });

      bar.innerHTML = items.map((it) => `<button class="hk-btn" data-hk="${it.act}" type="button" title="${this.esc(this.t(it.title))}" aria-label="${this.esc(this.t(it.title))}">${it.icon}</button>`).join("");
      bar.querySelectorAll("[data-hk]").forEach((b) => {
        b.onclick = () => {
          const a = b.dataset.hk;
          if (a === "pause") this.togglePause();
          else if (a === "vmu") {
            const w = document.getElementById("vmuWidget");
            if (w) w.classList.toggle("hidden");
          } else this.gameAction(a);
        };
      });
    },

    async gameAction(action, extra) {
      try {
        await this.api("/api/game/action", { method: "POST", body: JSON.stringify(Object.assign({ action }, extra || {})) });
        this.toast(this.t("toast_action_ok", { action }), "info");
      } catch (err) { this.toast(err.message, "error"); }
    },

    handleTelemetry(tel) {
      if (typeof tel.fps === "number") {
        this.state.fps = tel.fps;
        const pill = document.getElementById("playerFpsPill");
        if (pill) pill.textContent = tel.fps.toFixed(1) + " FPS";
      }
      if (typeof tel.disc_index === "number") this.state.disc_index = tel.disc_index;
      if (typeof tel.disc_count === "number") this.state.disc_count = tel.disc_count;
      if (typeof tel.rewind_frames === "number") this.state.rewind_frames = tel.rewind_frames;
    },

    /* ==================== MODALS ==================== */
    openModal(html, cls) {
      const mb = document.getElementById("modalBackdrop");
      const card = document.getElementById("modalCard");
      if (!mb || !card) return;
      if (this.modalCleanup) { this.modalCleanup(); this.modalCleanup = null; }
      card.className = "modal-card " + (cls || "");
      card.innerHTML = html;
      mb.classList.remove("hidden");
      this.enhanceRanges(card);
      this.enhanceSelects(card);
    },

    closeModal() {
      const mb = document.getElementById("modalBackdrop");
      if (mb) mb.classList.add("hidden");
      if (this.modalCleanup) { this.modalCleanup(); this.modalCleanup = null; }
    },

    openCommandPalette() {
      this.openModal(`<div class="modal-head"><h3>${this.esc(this.t("cmd_title"))}</h3></div>
        <div class="modal-body">
          <input class="storm-input cmd-input" id="cmdInput" type="text" placeholder="${this.esc(this.t("cmd_ph"))}"/>
          <div class="cmd-list" id="cmdList"></div>
        </div>
        <div class="modal-foot"><button class="btn-3d btn-ghost" id="btnCmdClose" type="button">${this.esc(this.t("btn_close"))}</button></div>`, "cmd-modal");

      const close = document.getElementById("btnCmdClose"); if (close) close.onclick = () => this.closeModal();
      const input = document.getElementById("cmdInput");
      const listEl = document.getElementById("cmdList");
      const actions = [
        { sec: this.t("section_library"), label: this.t("nav_library"), fn: () => { this.nav = "library"; this.render(); } },
        { sec: this.t("section_ecosystem"), label: this.t("nav_sgw"), fn: () => { this.nav = "sgw"; this.render(); } },
        { sec: this.t("section_ecosystem"), label: this.t("nav_skins"), fn: () => { this.nav = "skins"; this.render(); } },
        { sec: this.t("section_tools"), label: this.t("settings_title"), fn: () => this.openSettingsModal() },
        { sec: this.t("section_tools"), label: this.t("nav_guide"), fn: () => { this.nav = "guide"; this.render(); } },
        ...this.library.slice(0, 12).map((g) => ({ sec: this.t("nav_library"), label: g.title, sub: g.platform || "", fn: () => this.launchGame(g) }))
      ];
      const paint = (q) => {
        const hits = actions.filter((a) => !q || a.label.toLowerCase().includes(q));
        listEl.innerHTML = hits.map((a, i) => `<button class="cmd-item" data-ci="${i}" type="button"><span>${this.esc(a.label)}</span><small>${this.esc(a.sub || a.sec)}</small></button>`).join("");
        listEl.querySelectorAll("[data-ci]").forEach((b) => {
          b.onclick = () => { this.closeModal(); hits[Number(b.dataset.ci)].fn(); };
        });
      };
      paint("");
      if (input) {
        input.oninput = () => paint(input.value.trim().toLowerCase());
        setTimeout(() => input.focus(), 20);
      }
    },

    openPerGameModal(g) {
      this.openModal(`<div class="modal-head"><h3>${this.esc(this.t("per_game_title"))}: ${this.esc(g.title)}</h3></div>
        <div class="modal-body">
          <div class="form-grid-2">
            <div class="field-block"><label>${this.esc(this.t("set_shader"))}</label>
              <select class="storm-select" id="pgShader">
                <option value="inherit">${this.esc(this.t("opt_default"))}</option>
                ${(window.STORM_SHADERS ? window.STORM_SHADERS.LIST : []).map((sh) => `<option value="${sh.id}">${this.esc(this.t(sh.labelKey))}</option>`).join("")}
              </select>
            </div>
            <div class="field-block"><label>${this.esc(this.t("set_aspect"))}</label>
              <select class="storm-select" id="pgAspect">
                <option value="inherit">${this.esc(this.t("opt_default"))}</option>
                <option value="4:3">4:3</option><option value="16:9">16:9</option><option value="native">Native</option><option value="stretch">Stretch</option>
              </select>
            </div>
            <div class="field-block"><label>${this.esc(this.t("set_region"))}</label>
              <select class="storm-select" id="pgRegion">
                <option value="auto">Auto</option><option value="ntsc-u">NTSC-U</option><option value="ntsc-j">NTSC-J</option><option value="pal">PAL</option>
              </select>
            </div>
            <div class="field-block"><label>${this.esc(this.t("bezels_title"))}</label>
              <select class="storm-select" id="pgBezel">
                <option value="inherit">${this.esc(this.t("opt_default"))}</option>
                <option value="none">${this.esc(this.t("opt_none"))}</option>
                ${this.bezels.map((bz) => `<option value="${this.esc(bz.id)}">${this.esc(bz.name || bz.id)}</option>`).join("")}
              </select>
            </div>
          </div>
        </div>
        <div class="modal-foot">
          <button class="btn-3d btn-primary" id="btnPgSave" type="button">${this.esc(this.t("btn_save"))}</button>
          <button class="btn-3d btn-ghost" id="btnPgClose" type="button">${this.esc(this.t("btn_close"))}</button>
        </div>`);

      document.getElementById("btnPgClose").onclick = () => this.closeModal();
      document.getElementById("btnPgSave").onclick = async () => {
        try {
          await this.api("/api/library/per_game", {
            method: "POST",
            body: JSON.stringify({
              id: g.id,
              shader: document.getElementById("pgShader").value,
              aspect_mode: document.getElementById("pgAspect").value,
              region: document.getElementById("pgRegion").value,
              bezel_id: document.getElementById("pgBezel").value
            })
          });
          this.toast(this.t("toast_saved"), "success");
          this.closeModal();
        } catch (err) { this.toast(err.message, "error"); }
      };
    },

    /* ==================== RESIZABLE 12-TAB SETTINGS MODAL ==================== */
    openSettingsModal(initialTab) {
      if (initialTab) this.activeSettingsTab = initialTab;
      const tabs = [
        ["general", "tab_general"], ["appearance", "tab_appearance"], ["video", "tab_video"],
        ["audio", "tab_audio"], ["controls", "tab_controls"], ["emulation", "tab_emulation"],
        ["skins", "tab_skins"], ["paths", "tab_paths"], ["ra", "tab_ra"],
        ["netplay", "tab_netplay"], ["hotkeys", "tab_hotkeys"], ["about", "tab_about"]
      ];
      const s = this.settings;
      const html = `
        <div class="modal-head"><h3>${this.esc(this.t("settings_title"))}</h3></div>
        <div class="modal-tabs">${tabs.map(([id, k]) => `<button class="modal-tab ${this.activeSettingsTab === id ? "active" : ""}" data-stab="${id}" type="button">${this.esc(this.t(k))}</button>`).join("")}</div>
        <div class="modal-body" id="settingsTabBody">${this.renderSettingsTab(this.activeSettingsTab)}</div>
        <div class="modal-foot">
          <button class="btn-3d btn-primary" id="btnSetSave" type="button">${this.esc(this.t("btn_save"))}</button>
          <button class="btn-3d btn-ghost" id="btnSetClose" type="button">${this.esc(this.t("btn_close"))}</button>
        </div>
        <div class="m-resize mrg-se" id="settingsResizeHandle"></div>`;

      this.openModal(html, "modal-settings");
      const card = document.getElementById("modalCard");
      if (card) {
        card.style.width = Math.max(560, Math.min(window.innerWidth - 40, Number(s.settings_modal_w) || 760)) + "px";
        card.style.height = Math.max(440, Math.min(window.innerHeight - 40, Number(s.settings_modal_h) || 580)) + "px";
        const ro = new ResizeObserver(() => {
          if (card.classList.contains("modal-settings")) {
            this.settings.settings_modal_w = Math.round(card.offsetWidth);
            this.settings.settings_modal_h = Math.round(card.offsetHeight);
          }
        });
        ro.observe(card);
        this.modalCleanup = () => ro.disconnect();
      }

      const wireTabBody = () => {
        const body = document.getElementById("settingsTabBody");
        if (!body) return;
        this.enhanceRanges(body);
        this.enhanceSelects(body);

        const langSel = document.getElementById("setLang");
        if (langSel) langSel.onchange = () => { this.settings.lang = langSel.value; this.applyTheme(); this.openSettingsModal(this.activeSettingsTab); };
        const themeSel = document.getElementById("setTheme");
        if (themeSel) themeSel.onchange = () => { this.settings.theme = themeSel.value; this.applyTheme(); };
        const fontSel = document.getElementById("setFont");
        if (fontSel) fontSel.onchange = () => { this.settings.font = fontSel.value; this.applyTheme(); };
        const scaleR = document.getElementById("setScale");
        if (scaleR) scaleR.oninput = () => { this.settings.ui_scale = Number(scaleR.value); document.getElementById("setScaleVal").textContent = Math.round(this.settings.ui_scale * 100) + "%"; this.applyTheme(); };
        body.querySelectorAll("[data-set-acc]").forEach((sw) => {
          sw.onclick = () => {
            this.settings.accent = sw.dataset.setAcc;
            this.applyTheme();
            body.querySelectorAll("[data-set-acc]").forEach((x) => x.classList.toggle("active", x === sw));
          };
        });
        body.querySelectorAll("[data-bind]").forEach((el) => {
          const key = el.dataset.bind;
          el.addEventListener(el.type === "range" ? "input" : "change", () => {
            this.settings[key] = el.type === "checkbox" ? el.checked : (el.type === "range" || el.type === "number" ? Number(el.value) : el.value);
            this.syncViewportVisuals();
          });
        });
        body.querySelectorAll("[data-pick-dir]").forEach((b) => {
          b.onclick = async () => {
            try {
              const res = await this.api("/api/dialog/open_folder", { method: "POST", body: "{}" });
              const p = res && (res.path || res.folder);
              if (p) {
                this.settings[b.dataset.pickDir] = p;
                const inp = body.querySelector(`[data-bind="${b.dataset.pickDir}"]`);
                if (inp) inp.value = p;
              }
            } catch (_e) {}
          };
        });
        const updBtn = document.getElementById("btnAboutCheckUpd");
        if (updBtn) updBtn.onclick = () => this.checkUpdates(false);
      };

      document.querySelectorAll("[data-stab]").forEach((tb) => {
        tb.onclick = () => {
          this.activeSettingsTab = tb.dataset.stab;
          document.querySelectorAll("[data-stab]").forEach((x) => x.classList.toggle("active", x === tb));
          document.getElementById("settingsTabBody").innerHTML = this.renderSettingsTab(this.activeSettingsTab);
          wireTabBody();
        };
      });
      wireTabBody();

      document.getElementById("btnSetSave").onclick = async () => {
        await this.saveSettings(this.settings);
        this.toast(this.t("toast_saved"), "success");
        this.closeModal();
        this.render();
      };
      document.getElementById("btnSetClose").onclick = () => this.closeModal();
    },

    renderSettingsTab(tab) {
      const s = this.settings;
      if (tab === "general") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_lang"))} ${this.hintBtn("hint_lang")}</label>
            <select class="storm-select" id="setLang">${(window.STORM_LANGS || []).map((l) => `<option value="${l.code}" ${this.lang() === l.code ? "selected" : ""}>${this.esc(l.label)}</option>`).join("")}</select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_region"))} ${this.hintBtn("hint_region")}</label>
            <select class="storm-select" data-bind="region">
              <option value="auto" ${s.region === "auto" ? "selected" : ""}>Auto</option>
              <option value="ntsc-u" ${s.region === "ntsc-u" ? "selected" : ""}>NTSC-U</option>
              <option value="ntsc-j" ${s.region === "ntsc-j" ? "selected" : ""}>NTSC-J</option>
              <option value="pal" ${s.region === "pal" ? "selected" : ""}>PAL</option>
            </select>
          </div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="close_to_tray" ${s.close_to_tray ? "checked" : ""}/>${this.esc(this.t("set_tray"))}</label>${this.hintBtn("hint_tray")}</div>
        <div class="check-row"><label><input type="checkbox" data-bind="check_updates" ${s.check_updates ? "checked" : ""}/>${this.esc(this.t("set_auto_update"))}</label>${this.hintBtn("hint_auto_update")}</div>
        <div class="check-row"><label><input type="checkbox" data-bind="start_minimized" ${s.start_minimized ? "checked" : ""}/>${this.esc(this.t("set_start_min"))}</label>${this.hintBtn("hint_start_min")}</div>`;
      }
      if (tab === "appearance") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_theme"))}</label>
            <select class="storm-select" id="setTheme">${(window.STORM_THEMES || []).map((th) => `<option value="${th.id}" ${s.theme === th.id ? "selected" : ""}>${this.esc(th.label)}</option>`).join("")}</select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_font"))}</label>
            <select class="storm-select" id="setFont">${(window.STORM_UI_FONTS || []).map((f) => `<option value="${f.id}" ${s.font === f.id ? "selected" : ""}>${this.esc(f.label)}</option>`).join("")}</select>
          </div>
        </div>
        <div class="field-block"><label>${this.esc(this.t("set_accent"))}</label>
          <div class="color-swatches">${(window.STORM_ACCENTS || []).map((a) => `<button class="swatch ${a.hex.toLowerCase() === String(s.accent || "").toLowerCase() ? "active" : ""}" data-set-acc="${a.hex}" style="background:${a.hex}" title="${this.esc(a.label)}" type="button"></button>`).join("")}</div>
        </div>
        <div class="field-block"><label>${this.esc(this.t("set_ui_scale"))} <span class="tabular" id="setScaleVal">${Math.round((Number(s.ui_scale) || 1) * 100)}%</span></label>
          <input type="range" id="setScale" min="0.8" max="1.3" step="0.05" value="${s.ui_scale || 1}"/>
        </div>`;
      }
      if (tab === "video") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_shader"))} ${this.hintBtn("hint_shader")}</label>
            <select class="storm-select" data-bind="shader">${(window.STORM_SHADERS ? window.STORM_SHADERS.LIST : []).map((sh) => `<option value="${sh.id}" ${s.shader === sh.id ? "selected" : ""}>${this.esc(this.t(sh.labelKey))}</option>`).join("")}</select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_aspect"))}</label>
            <select class="storm-select" data-bind="aspect_mode">
              <option value="4:3" ${s.aspect_mode === "4:3" ? "selected" : ""}>4:3</option>
              <option value="16:9" ${s.aspect_mode === "16:9" ? "selected" : ""}>16:9</option>
              <option value="native" ${s.aspect_mode === "native" ? "selected" : ""}>Native</option>
              <option value="stretch" ${s.aspect_mode === "stretch" ? "selected" : ""}>Stretch</option>
            </select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_brightness"))}</label><input type="range" data-bind="brightness" min="0.5" max="1.6" step="0.02" value="${s.brightness}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_contrast"))}</label><input type="range" data-bind="contrast" min="0.5" max="1.6" step="0.02" value="${s.contrast}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_saturation"))}</label><input type="range" data-bind="saturation" min="0" max="2" step="0.05" value="${s.saturation}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_scanlines"))}</label><input type="range" data-bind="scan_strength" min="0" max="0.8" step="0.02" value="${s.scan_strength}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="integer_scale" ${s.integer_scale ? "checked" : ""}/>${this.esc(this.t("set_integer_scale"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="tv_calibration_background" ${s.tv_calibration_background ? "checked" : ""}/>${this.esc(this.t("set_tv_calib_bg"))}</label>${this.hintBtn("hint_tv_calib_bg")}</div>`;
      }
      if (tab === "audio") {
        return `<div class="field-block"><label>${this.esc(this.t("set_volume"))} (${s.volume}%)</label><input type="range" data-bind="volume" min="0" max="100" step="1" value="${s.volume}"/></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_sample_rate"))}</label>
            <select class="storm-select" data-bind="sample_rate"><option value="44100" ${s.sample_rate === "44100" ? "selected" : ""}>44100 Hz</option><option value="48000" ${s.sample_rate === "48000" ? "selected" : ""}>48000 Hz</option></select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_latency"))} (${s.audio_latency} ms)</label><input type="range" data-bind="audio_latency" min="16" max="160" step="8" value="${s.audio_latency}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="muted" ${s.muted ? "checked" : ""}/>${this.esc(this.t("set_mute"))}</label></div>`;
      }
      if (tab === "controls") {
        return `<div class="check-row"><label><input type="checkbox" data-bind="show_pad" ${s.show_pad ? "checked" : ""}/>${this.esc(this.t("set_show_pad"))}</label></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_dpad_style"))}</label>
            <select class="storm-select" data-bind="dpad_style">
              <option value="cross" ${s.dpad_style === "cross" ? "selected" : ""}>Cross</option>
              <option value="stick" ${s.dpad_style === "stick" ? "selected" : ""}>Stick</option>
              <option value="floating" ${s.dpad_style === "floating" ? "selected" : ""}>Floating</option>
            </select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("set_turbo_hz"))} (${s.turbo_hz} Hz)</label><input type="range" data-bind="turbo_hz" min="5" max="30" step="1" value="${s.turbo_hz}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="rumble" ${s.rumble ? "checked" : ""}/>${this.esc(this.t("set_rumble"))}</label></div>`;
      }
      if (tab === "emulation") {
        return `<div class="field-block"><label>${this.esc(this.t("set_bios"))}</label><div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="bios_path" value="${this.esc(s.bios_path)}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="bios_path" type="button">...</button></div></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_ff_speed"))} (${s.ff_speed}x)</label><input type="range" data-bind="ff_speed" min="2" max="8" step="1" value="${s.ff_speed}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_run_ahead"))} (${s.run_ahead})</label><input type="range" data-bind="run_ahead" min="0" max="4" step="1" value="${s.run_ahead}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="rewind_enabled" ${s.rewind_enabled ? "checked" : ""}/>${this.esc(this.t("set_rewind"))}</label>${this.hintBtn("hint_rewind")}</div>
        <div class="check-row"><label><input type="checkbox" data-bind="auto_save_sram" ${s.auto_save_sram ? "checked" : ""}/>${this.esc(this.t("set_autosave"))}</label></div>`;
      }
      if (tab === "skins") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("skins3d_title"))}</label>
            <select class="storm-select" data-bind="skin3d_id"><option value="none">${this.esc(this.t("opt_none"))}</option>${this.skins3d.map((k) => `<option value="${this.esc(k.id)}" ${s.skin3d_id === k.id ? "selected" : ""}>${this.esc(k.name || k.id)}</option>`).join("")}</select>
          </div>
          <div class="field-block"><label>${this.esc(this.t("bezels_title"))}</label>
            <select class="storm-select" data-bind="bezel_id"><option value="none">${this.esc(this.t("opt_none"))}</option>${this.bezels.map((b) => `<option value="${this.esc(b.id)}" ${s.bezel_id === b.id ? "selected" : ""}>${this.esc(b.name || b.id)}</option>`).join("")}</select>
          </div>
        </div>`;
      }
      if (tab === "paths") {
        return ["roms_dir", "saves_dir", "states_dir", "screenshots_dir", "cheats_dir"].map((k) => `
          <div class="field-block"><label>${this.esc(this.t("path_" + k))}</label>
            <div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="${k}" value="${this.esc(s[k] || "")}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="${k}" type="button">...</button></div>
          </div>`).join("");
      }
      if (tab === "ra") {
        return `<div class="check-row"><label><input type="checkbox" data-bind="ra_hardcore" ${s.ra_hardcore ? "checked" : ""}/>Hardcore Mode</label>${this.hintBtn("hint_hardcore")}</div>
        <div class="check-row"><label><input type="checkbox" data-bind="ra_presence" ${s.ra_presence ? "checked" : ""}/>Rich Presence</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="ra_notify" ${s.ra_notify ? "checked" : ""}/>${this.esc(this.t("set_ra_notify"))}</label></div>`;
      }
      if (tab === "netplay") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("np_nick"))}</label><input class="storm-input" data-bind="netplay_nick" value="${this.esc(s.netplay_nick)}"/></div>
          <div class="field-block"><label>Port</label><input class="storm-input" type="number" data-bind="netplay_port" value="${this.esc(s.netplay_port)}"/></div>
          <div class="field-block"><label>Rollback (${s.netplay_rollback})</label><input type="range" data-bind="netplay_rollback" min="0" max="8" step="1" value="${s.netplay_rollback}"/></div>
          <div class="field-block"><label>Relay URL</label><input class="storm-input" data-bind="netplay_relay" value="${this.esc(s.netplay_relay)}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="netplay_upnp" ${s.netplay_upnp ? "checked" : ""}/>UPnP</label></div>`;
      }
      if (tab === "hotkeys") {
        const rows = [
          ["hk_save", "F5"], ["hk_load", "F8"], ["hk_rewind", "Backspace"],
          ["hk_ff", "Tab"], ["hk_screenshot", "F12"], ["pause_title", "Esc"]
        ];
        return `<div class="table-wrap"><table class="storm-table"><thead><tr><th>${this.esc(this.t("col_actions"))}</th><th>Key</th></tr></thead>
          <tbody>${rows.map(([k, key]) => `<tr><td>${this.esc(this.t(k))}</td><td class="mono">${key}</td></tr>`).join("")}</tbody></table></div>`;
      }
      const cleanVer = String(this.spec.version || "1.0.0").replace(/^[vV]+/, "");
      return `<div class="card" style="display:flex;flex-direction:column;gap:8px">
        <strong style="font-size:16px">${this.esc(this.spec.name)}</strong>
        <span class="mono" style="color:var(--accent)">${this.esc(cleanVer)}</span>
        <p style="font-size:12.5px;color:var(--muted)">${this.esc(this.t("about_desc"))}</p>
        <div style="margin-top:8px"><button class="btn-3d btn-primary" id="btnAboutCheckUpd" type="button">${this.esc(this.t("upd_check"))}</button></div>
      </div>`;
    },

    /* ==================== CANONICAL UPDATE MODAL ==================== */
    async checkUpdates(silent) {
      try {
        const info = await this.api("/api/updater/check", { method: "POST", body: "{}" });
        if (info && info.available) {
          this.updateInfo = info;
          const pill = document.getElementById("btnUpdatePill");
          if (pill) {
            pill.textContent = String(info.latest || "").replace(/^[vV]+/, "");
            pill.classList.remove("hidden");
          }
          if (!silent) this.openUpdateModal();
        } else if (!silent) {
          this.toast(this.t("upd_up_to_date"), "info");
        }
      } catch (_e) {
        if (!silent) this.toast(this.t("err_network"), "error");
      }
    },

    openUpdateModal() {
      const info = this.updateInfo || { current: this.spec.version, latest: this.spec.version, notes: "" };
      const cur = String(info.current || this.spec.version || "1.0.0").replace(/^[vV]+/, "");
      const lat = String(info.latest || cur).replace(/^[vV]+/, "");
      let mirror = "github";
      const mdHtml = String(info.notes || this.t("upd_no_notes"))
        .split(/\r?\n/)
        .map((line) => {
          const t = line.trim();
          if (t.startsWith("## ")) return `<h4>${this.esc(t.slice(3))}</h4>`;
          if (t.startsWith("- ")) return `<ul><li>${this.esc(t.slice(2))}</li></ul>`;
          return t ? `<p>${this.esc(t)}</p>` : "";
        }).join("");

      this.openModal(`<div class="storm-upd-head">
          <div class="storm-upd-icon-box">${ICON.dl}</div>
          <div class="storm-upd-title-col"><h3>${this.esc(this.t("upd_title"))}</h3><span class="storm-upd-sub">${this.esc(this.spec.name)}</span></div>
        </div>
        <div class="modal-body storm-upd-body">
          <div class="storm-upd-ver-card">
            <div class="storm-upd-ver-col"><span class="storm-upd-kicker">${this.esc(this.t("upd_current"))}</span><span class="storm-upd-ver">${this.esc(cur)}</span></div>
            <div class="storm-upd-arrow">${ICON.arrow}</div>
            <div class="storm-upd-ver-col right"><span class="storm-upd-kicker">${this.esc(this.t("upd_new"))}</span><span class="storm-upd-ver accent">${this.esc(lat)}</span></div>
          </div>
          <div class="storm-upd-mirrors">
            <button class="storm-upd-mirror active" data-mir="github" type="button">GitHub</button>
            <button class="storm-upd-mirror" data-mir="sgw" type="button">STORM GAMES WORLD</button>
          </div>
          <div class="upd-md">${mdHtml}</div>
          <button class="btn-3d btn-primary full-width storm-upd-cta" id="btnUpdNow" type="button">${ICON.dl}<span>${this.esc(this.t("upd_now"))}</span></button>
          <div class="storm-upd-secondary">
            <button class="btn-3d btn-ghost" id="btnUpdLater" type="button">${this.esc(this.t("upd_later"))}</button>
            <button class="btn-3d btn-ghost" id="btnUpdSkip" type="button">${this.esc(this.t("upd_skip"))}</button>
          </div>
        </div>`, "storm-upd-modal");

      document.querySelectorAll("[data-mir]").forEach((b) => {
        b.onclick = () => {
          mirror = b.dataset.mir;
          document.querySelectorAll("[data-mir]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      document.getElementById("btnUpdNow").onclick = async () => {
        try {
          this.setBanner(true, this.t("downloading"), 0, 1);
          await this.api("/api/updater/download", { method: "POST", body: JSON.stringify({ mirror }) });
          await this.api("/api/updater/install", { method: "POST", body: "{}" });
          this.setBanner(false);
          this.closeModal();
        } catch (err) {
          this.setBanner(false);
          this.toast(err.message, "error");
        }
      };
      document.getElementById("btnUpdLater").onclick = () => this.closeModal();
      document.getElementById("btnUpdSkip").onclick = () => { this.updateInfo = null; this.closeModal(); };
    },

    fmtSize(bytes) {
      const b = Number(bytes) || 0;
      if (!b) return "-";
      if (b < 1024 * 1024) return (b / 1024).toFixed(0) + " KB";
      if (b < 1024 * 1024 * 1024) return (b / (1024 * 1024)).toFixed(1) + " MB";
      return (b / (1024 * 1024 * 1024)).toFixed(2) + " GB";
    },

    fmtHours(sec) {
      const s = Number(sec) || 0;
      if (!s) return "0m";
      if (s < 3600) return Math.max(1, Math.round(s / 60)) + "m";
      return (s / 3600).toFixed(1) + "h";
    }
  };

  window.STORM_APP = App;
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => App.boot());
  } else {
    App.boot();
  }
})();
