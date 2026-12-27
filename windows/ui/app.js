/* STORM Unified Aurora Fluid Desktop Host Controller (app.js) - Items 1-15 */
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
    rec: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="2" y="4" width="15" height="16" rx="2"/><polygon points="22 7 17 12 22 17 22 7"/></svg>`,
    note: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>`,
    disc: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="3"/></svg>`,
    lid: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="4" width="18" height="7" rx="1"/><rect x="3" y="13" width="18" height="7" rx="1"/></svg>`,
    mic: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/></svg>`,
    amiibo: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 2l3 7h7l-5.5 4.2 2 7L12 16l-6.5 4.2 2-7L2 9h7z"/></svg>`,
    vmu: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="5" y="2" width="14" height="20" rx="2"/><rect x="8" y="5" width="8" height="6" rx="1"/></svg>`,
    cheats: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>`,
    pause: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><line x1="9" y1="5" x2="9" y2="19"/><line x1="15" y1="5" x2="15" y2="19"/></svg>`,
    reset: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/></svg>`,
    exit: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>`,
    dl: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>`,
    arrow: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/></svg>`,
    trophy: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M18 2H6v7a6 6 0 0 0 12 0V2z"/><path d="M4 22h16"/></svg>`,
    chev: `<svg class="ss-chev" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><polyline points="6 9 12 15 18 9"/></svg>`,
    sliders: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/></svg>`
  };

  const DEFAULT_HOTKEYS = {
    pause: "Escape", reset: "Ctrl+R", hard_reset: "Ctrl+Shift+R", stop_game: "Ctrl+Q",
    frame_advance: "Period", fast_forward_hold: "Tab", fast_forward_toggle: "Shift+Tab",
    slow_motion: "Backquote", rewind: "Backspace",
    quick_save: "F5", quick_load: "F8", undo_load_state: "Ctrl+Z",
    slot_prev: "F6", slot_next: "F7", slot_1: "Digit1", slot_2: "Digit2",
    slot_3: "Digit3", slot_4: "Digit4", slot_5: "Digit5", open_saves_manager: "Ctrl+S",
    screenshot: "F12", screenshot_raw: "Shift+F12", record_video_toggle: "F9",
    open_walkthrough: "F1", open_notes: "F3", open_cheats: "F4", open_ra: "Ctrl+A", open_netplay: "Ctrl+N",
    fullscreen: "F11", mute: "KeyM", volume_up: "Equal", volume_down: "Minus",
    shader_next: "PageDown", shader_prev: "PageUp", bezel_toggle: "Ctrl+B",
    skin3d_toggle: "Ctrl+Shift+S", depth3d_toggle: "Ctrl+D", neural_toggle: "Ctrl+U",
    overlay_toggle: "Ctrl+O", dual_layout_cycle: "F2", dual_screen_swap: "Shift+F2",
    vmu_toggle: "F10", disc_swap_next: "Ctrl+Shift+D", fds_flip_side: "Ctrl+F",
    mic_hold: "KeyV", lid_toggle: "KeyL", turbo_toggle: "KeyT"
  };

  const DEFAULT_SETTINGS = {
    language: "auto", lang: "auto", theme: "midnight", accent: "#8b5cf6", font: "Century Gothic", ui_scale: 1.0,
    close_to_tray: false, check_updates: true, auto_fetch_metadata: true,
    shader: "sharp_bilinear", aspect_mode: "4:3", integer_scale: false,
    brightness: 1.0, contrast: 1.0, saturation: 1.0, scan_strength: 0.28,
    tv_calibration_background: false, dual_layout: "vertical",
    neural_mode: "off", neural_sharpness: 0.6, neural_denoise: 0.25, neural_detail: 0.5,
    depth3d_mode: "off", depth3d_strength: 0.5, depth3d_convergence: 0.0, depth3d_antighost: 0.35, depth3d_swap_eyes: false,
    volume: 85, muted: false, sample_rate: "48000", audio_latency: 40,
    show_pad: false, overlay_opacity: 0.72, overlay_scale: 1.0, dpad_style: "cross", overlay_animations: true, rumble: true, turbo_hz: 15,
    region: "auto", bios_path: "", rewind_enabled: true, rewind_buffer_mb: 32, ff_speed: 2, run_ahead: 0, auto_save_sram: true,
    skin3d_id: "none", bezel_id: "none",
    roms_dir: "", saves_dir: "", states_dir: "", cheats_dir: "",
    screenshots_dir: "", screenshot_format: "png", screenshot_quality: 92, screenshot_mode: "processed", screenshot_auto_game_folder: true, screenshot_template: "{game}_{date}_{time}",
    videos_dir: "", video_format: "webm_vp9", video_fps: 60, video_bitrate_mbps: 12, video_resolution: "native", video_record_audio: true, video_auto_game_folder: true, video_template: "{game}_{date}_{time}",
    ra_hardcore: false, ra_presence: true, ra_notify: true,
    netplay_nick: "STORM Player", netplay_port: 55435, netplay_rollback: 2, netplay_relay: "https://stormgamesworld.ru/api/emulator/netplay", netplay_upnp: true,
    hotkey_map: Object.assign({}, DEFAULT_HOTKEYS),
    settings_modal_w: 880, settings_modal_h: 620
  };

  const App = {
    token: "",
    spec: { name: "STORM", short_name: "EMU", slug: "", platforms: [], sgw_platform_ids: [], buttons: [] },
    settings: Object.assign({}, DEFAULT_SETTINGS),
    state: { running: false, paused: false, game_id: null, game_title: "", fps: 60, disc_index: 0, disc_count: 1, rewind_frames: 0, current_slot: 0 },
    library: [],
    collections: [],
    skins3d: [],
    bezels: [],
    sgwCatalog: [],
    sgwShownCount: 48,
    sgwSearchTimer: null,
    raStatus: { logged_in: false, username: "", points: 0, softcore_points: 0, achievements: [], leaderboards: [] },
    raFilter: "all",
    npStatus: { active: false, mode: "idle", chat: [] },
    npRooms: [],
    npLanRooms: [],
    stats: { total_games: 0, total_hours: 0, sessions: 0, favorites: 0 },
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
    studioGroupFilter: "all",
    splitCompareActive: false,
    netplayMode: "local",
    activeSettingsTab: "general",
    activeHotkeysVisible: true,
    modalCleanup: null,
    _keyDownSet: new Set(),
    _capturingHotkey: null,
    _hintTimer: null,
    _saveTimer: null,

    esc(s) {
      return String(s == null ? "" : s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");
    },
    detectOsLang() {
      return this.settings.os_language || (this.spec && this.spec.os_language) || (window.detectBrowserLang ? window.detectBrowserLang() : "en");
    },
    lang() {
      const raw = this.settings.language || this.settings.lang || "auto";
      if (raw === "auto") return this.detectOsLang();
      return raw === "pt" ? "pt-BR" : raw;
    },
    t(key, vars) {
      let str = window.t ? window.t(this.lang(), key) : key;
      if (vars && typeof vars === "object") {
        Object.keys(vars).forEach((k) => { str = str.replace(new RegExp("\\{" + k + "\\}", "g"), String(vars[k])); });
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
      return ct.includes("json") ? res.json() : res.text();
    },
    ipcSend(payload) {
      try {
        if (window.ipc && typeof window.ipc.postMessage === "function") { window.ipc.postMessage(JSON.stringify(payload)); return true; }
        if (window.chrome && window.chrome.webview && typeof window.chrome.webview.postMessage === "function") { window.chrome.webview.postMessage(payload); return true; }
      } catch (_e) {}
      return false;
    },
    async windowAction(action, extra) {
      const body = Object.assign({ action }, extra || {});
      if (!this.ipcSend(Object.assign({ type: "window" }, body))) {
        try { await this.api("/api/window/" + encodeURIComponent(action), { method: "POST", body: JSON.stringify(extra || {}) }); } catch (_e) {}
      }
    },
    toast(msg, kind) {
      const stack = document.getElementById("toastStack");
      if (!stack) return;
      const el = document.createElement("div");
      el.className = "toast " + (kind || "info");
      el.textContent = String(msg);
      stack.appendChild(el);
      setTimeout(() => { el.style.opacity = "0"; el.style.transition = "opacity 0.25s ease"; setTimeout(() => el.remove(), 260); }, 3200);
    },
    handleRaEvent(ev) {
      if (!ev || !this.settings.ra_notify) return;
      const el = document.getElementById("raPopupToast");
      if (!el) return;
      el.innerHTML = `${ICON.trophy}<span>${this.esc(ev.title || "Achievement")} (+${ev.points || 0})${ev.hardcore ? " [HC]" : ""}</span>`;
      el.classList.remove("hidden");
      setTimeout(() => el.classList.add("hidden"), 4500);
    },

    applyTheme() {
      const s = this.settings;
      (window.STORM_THEMES || []).forEach((t) => document.body.classList.remove("theme-" + t.id));
      document.body.classList.add("theme-" + (s.theme || "midnight"));
      const acc = (window.STORM_ACCENTS || []).find((a) => a.hex.toLowerCase() === String(s.accent || "").toLowerCase()) || (window.STORM_ACCENTS || [])[0];
      if (acc) {
        document.documentElement.style.setProperty("--accent", acc.hex);
        document.documentElement.style.setProperty("--accent-rgb", acc.rgb);
        document.documentElement.style.setProperty("--accent-fg", acc.hex.toLowerCase() === "#e2e8f0" ? "#0f172a" : "#ffffff");
      }
      const sf = String(s.font || "Century Gothic").toLowerCase();
      const f = (window.STORM_UI_FONTS || []).find((x) => x.id.toLowerCase() === sf) || (window.STORM_UI_FONTS || [])[0];
      if (f) document.documentElement.style.setProperty("--font-family", f.css);
      document.documentElement.style.setProperty("--ui-scale", String(Math.max(0.8, Math.min(1.35, Number(s.ui_scale) || 1))));
      this.applyTvCalibrationBackground();
      const lm = (window.STORM_LANGS || []).find((l) => l.code === this.lang());
      document.documentElement.lang = this.lang();
      document.documentElement.dir = (lm && lm.rtl) ? "rtl" : "ltr";
      this.syncViewportVisuals();
      this.applyStaticI18n();
    },

    applyTvCalibrationBackground() {
      const on = Boolean(this.settings.tv_calibration_background);
      document.body.classList.toggle("tv-calib-bg-on", on);
      const layer = document.getElementById("tvCalibrationBackgroundLayer");
      if (layer) layer.classList.toggle("hidden", !on);
      document.documentElement.style.setProperty("--tv-bg-b", String(this.settings.brightness ?? 1));
      document.documentElement.style.setProperty("--tv-bg-c", String(this.settings.contrast ?? 1));
      document.documentElement.style.setProperty("--tv-bg-s", String(this.settings.saturation ?? 1));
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
        pointerKind: this.spec.has_lightgun ? "lightgun" : "touch",
        neural_mode: s.neural_mode || "off",
        neural_sharpness: Number(s.neural_sharpness ?? 0.6),
        neural_denoise: Number(s.neural_denoise ?? 0.25),
        neural_detail: Number(s.neural_detail ?? 0.5),
        depth3d_mode: s.depth3d_mode || "off",
        depth3d_strength: Number(s.depth3d_strength ?? 0.5),
        depth3d_convergence: Number(s.depth3d_convergence ?? 0.0),
        depth3d_antighost: Number(s.depth3d_antighost ?? 0.35),
        depth3d_swap_eyes: Boolean(s.depth3d_swap_eyes),
        splitPos: this.splitCompareActive ? 0.5 : -1.0
      });
      window.STORM_VIEWPORT.applySkin(s.skin3d_id || "none");
      window.STORM_VIEWPORT.applyBezel(s.bezel_id || "none");
      const pad = document.getElementById("padOverlay");
      if (pad) {
        pad.style.opacity = String(Number(s.overlay_opacity ?? 0.72));
        pad.style.transform = `scale(${Number(s.overlay_scale ?? 1.0)})`;
      }
    },

    applyStaticI18n() {
      const suffix = (this.spec.short_name || this.spec.name || "").replace(/^STORM\s+/i, "").trim().toUpperCase();
      ["titleAppSuffix", "brandAppSuffix"].forEach((id) => { const el = document.getElementById(id); if (el) el.textContent = suffix; });
      const bSub = document.getElementById("brandSubtitle");
      if (bSub) bSub.textContent = this.spec.subtitle || this.t("subtitle");
      document.title = suffix ? ("STORM " + suffix) : "STORM";
      document.querySelectorAll("[data-i18n]").forEach((el) => { const k = el.getAttribute("data-i18n"); if (k) el.textContent = this.t(k); });
      document.querySelectorAll("[data-i18n-title]").forEach((el) => { const k = el.getAttribute("data-i18n-title"); if (k) el.setAttribute("title", this.t(k)); });
      document.querySelectorAll("[data-i18n-aria]").forEach((el) => { const k = el.getAttribute("data-i18n-aria"); if (k) el.setAttribute("aria-label", this.t(k)); });
      this.updateBadges();
      this.updateStatusBar();
    },

    updateBadges() {
      const total = this.library.length;
      const favs = this.library.filter((g) => g.favorite).length;
      const rec = this.library.filter((g) => g.last_played_at || g.last_played).length;
      const setTxt = (id, v) => { const el = document.getElementById(id); if (el) el.textContent = String(v); };
      setTxt("headerGameCount", total);
      setTxt("headerGameWord", window.formatGamesCount ? window.formatGamesCount(this.lang(), total) : this.t("live_games"));
      setTxt("badgeLibrary", total);
      setTxt("badgeFav", favs);
      setTxt("badgeRecent", rec);
    },

    async boot() {
      const urlParams = new URLSearchParams(location.search);
      this.token = urlParams.get("token") || window.__STORM_TOKEN__ || "";
      try { const sp = await this.api("/api/spec"); if (sp && sp.name) this.spec = Object.assign({}, this.spec, sp); } catch (_e) {}
      try {
        const st = await this.api("/api/settings");
        if (st && typeof st === "object") {
          const hk = Object.assign({}, DEFAULT_HOTKEYS, st.hotkey_map || {});
          this.settings = Object.assign({}, DEFAULT_SETTINGS, st, { hotkey_map: hk });
        }
      } catch (_e) {}
      try { const sk = await this.api("/api/assets/skins3d"); this.skins3d = Array.isArray(sk) ? sk : (sk.skins || sk.items || []); } catch (_e) {}
      try { const bz = await this.api("/api/assets/bezels"); this.bezels = Array.isArray(bz) ? bz : (bz.bezels || bz.items || []); } catch (_e) {}
      await Promise.all([this.loadLibrary(), this.loadCollections(), this.loadRaStatus()]);

      if (window.STORM_VIEWPORT) {
        window.STORM_VIEWPORT.init({ token: this.token, onTelemetry: (tel) => this.handleTelemetry(tel) });
      }
      this.bindChrome();
      this.bindGlobalKeys();
      this.bindHintEngine();
      if (this.settings.sidebar_collapsed) document.getElementById("sidebar")?.classList.add("collapsed");
      this.applyTheme();
      this.renderSidebarCollections();
      if (window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.init(this);
      this.render();
      if (this.settings.check_updates) setTimeout(() => this.checkUpdates(true), 2500);
      if (this.settings.auto_fetch_metadata && this.library.some((g) => !g.cover_url || !g.metadata_fetched)) {
        setTimeout(() => {
          this.api("/api/library/fetch_metadata", { method: "POST", body: "{}" })
            .then(() => setTimeout(() => this.loadLibrary().then(() => { if (this.nav === "library") this.render(); }), 3000))
            .catch(() => {});
        }, 1200);
      }
      this.exposeDebug();
    },

    exposeDebug() {
      window.__STORM_DEBUG__ = {
        showView: (v) => { this.closeModal(); this.nav = v; this.hidePlayer(); this.render(); },
        openSettings: (tab) => { this.closeModal(); this.openSettingsModal(tab || "general"); },
        openPlayer: () => { this.closeModal(); this.showPlayer({ id: "preview", title: this.spec.name || "Preview" }); },
        openPause: () => { this.closeModal(); this.showPlayer({ id: "preview", title: this.spec.name || "Preview" }); this.togglePauseOverlay(true); },
        openWalkthrough: (title) => { this.closeModal(); this.showPlayer({ id: "preview", title: title || "Battletoads" }); if (window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.open(this, { id: "preview", title: title || "Battletoads" }); },
        openGuide: (step) => { this.closeModal(); this.nav = "guide"; this.hidePlayer(); this.render(); if (window.STORM_GUIDE && typeof step === "number") window.STORM_GUIDE.setStep(step, this); }
      };
    },

    async loadLibrary() {
      try { const d = await this.api("/api/library"); this.library = Array.isArray(d) ? d : (d.items || d.games || []); } catch (_e) { this.library = []; }
      this.updateBadges();
    },
    async loadCollections() {
      try { const d = await this.api("/api/collections"); this.collections = (d && d.collections) || []; } catch (_e) { this.collections = []; }
    },
    async loadRaStatus() {
      try { const d = await this.api("/api/ra/status"); if (d && typeof d === "object") this.raStatus = Object.assign({}, this.raStatus, d); } catch (_e) {}
    },

    saveSettings(patch) {
      Object.assign(this.settings, patch || {});
      this.applyTheme();
      clearTimeout(this._saveTimer);
      this._saveTimer = setTimeout(async () => {
        try { await this.api("/api/settings", { method: "POST", body: JSON.stringify(this.settings) }); } catch (_e) {}
      }, 120);
    },

    renderSidebarCollections() {
      const box = document.getElementById("sidebarCollectionsList");
      if (!box) return;
      box.innerHTML = this.collections.map((c) => `
        <button class="nav-pill ${this.nav === "col:" + c.id ? "active" : ""}" data-nav="col:${this.esc(c.id)}" data-col-drop="${this.esc(c.id)}" type="button">
          <span style="color:${this.esc(c.color || "var(--accent)")};display:inline-flex">${window.getStormIconSvg ? window.getStormIconSvg(c.icon_id) : ICON.star}</span>
          <span class="nav-label">${this.esc(c.name)}</span>
          <span class="nav-badge">${(c.game_ids || []).length}</span>
        </button>`).join("");
      box.querySelectorAll("[data-nav]").forEach((btn) => {
        btn.onclick = () => { this.nav = btn.dataset.nav; this.hidePlayer(); this.render(); };
        btn.oncontextmenu = (ev) => {
          ev.preventDefault();
          const cid = btn.dataset.colDrop;
          const col = this.collections.find((x) => x.id === cid);
          if (col && window.STORM_MANAGERS) window.STORM_MANAGERS.openCollectionModal(this, col);
        };
        btn.ondragover = (ev) => { ev.preventDefault(); btn.classList.add("drag-over"); };
        btn.ondragleave = () => btn.classList.remove("drag-over");
        btn.ondrop = async (ev) => {
          ev.preventDefault();
          btn.classList.remove("drag-over");
          const gid = ev.dataTransfer.getData("text/storm-game-id");
          if (!gid) return;
          const r = await this.api("/api/collections/toggle_game", {
            method: "POST",
            body: JSON.stringify({ collection_id: btn.dataset.colDrop, game_id: gid, mode: "add" })
          });
          this.collections = r.collections || this.collections;
          this.renderSidebarCollections();
          this.toast(this.t("toast_saved"), "success");
        };
      });
    },

    bindChrome() {
      const bind = (id, fn) => { const el = document.getElementById(id); if (el) el.onclick = fn; };
      document.querySelectorAll(".resize-grip").forEach((g) => {
        g.addEventListener("pointerdown", (ev) => { if (ev.button === 0) this.windowAction("resize", { dir: g.dataset.dir }); });
      });
      ["titleDragLeft", "titleDragMid"].forEach((id) => {
        const el = document.getElementById(id);
        if (!el) return;
        el.addEventListener("mousedown", (ev) => { if (ev.button === 0 && !ev.target.closest("button")) this.windowAction("drag"); });
        el.addEventListener("dblclick", (ev) => { if (!ev.target.closest("button")) this.windowAction("maximize"); });
      });
      bind("btnWinMin", () => this.windowAction("minimize"));
      bind("btnWinMax", () => this.windowAction("maximize"));
      // Item 14: Closing exits directly (never traps in tray).
      bind("btnWinClose", () => this.windowAction("exit"));
      bind("btnToggleSidebar", () => { const sb = document.getElementById("sidebar"); if (!sb) return; const c = sb.classList.toggle("collapsed"); this.saveSettings({ sidebar_collapsed: c }); });
      bind("btnPlayerWalkthrough", () => window.STORM_WALKTHROUGH && window.STORM_WALKTHROUGH.toggle(this));
      bind("btnOpenSettings", () => this.openSettingsModal("general"));
      bind("btnCmdPalette", () => this.openCommandPalette());
      bind("btnOpenGuide", () => { this.nav = "guide"; this.hidePlayer(); this.render(); });
      bind("btnUpdatePill", () => this.openUpdateModal());
      bind("btnAddRoms", () => this.actionAddRoms());
      bind("btnScanFolder", () => this.actionScanFolder());
      bind("btnAddCollection", () => window.STORM_MANAGERS && window.STORM_MANAGERS.openCollectionModal(this, null));
      bind("btnPlayerBack", () => this.stopGame());
      bind("btnPlayerPause", () => this.togglePause());
      bind("btnTogglePad", () => {
        const next = !this.settings.show_pad;
        this.saveSettings({ show_pad: next });
        document.getElementById("padOverlay")?.classList.toggle("hidden", !next);
      });
      bind("btnToggleHotkeys", () => {
        this.activeHotkeysVisible = !this.activeHotkeysVisible;
        document.getElementById("hotkeyBar")?.classList.toggle("hidden", !this.activeHotkeysVisible);
      });
      document.querySelectorAll(".nav-pill[data-nav]").forEach((btn) => {
        btn.onclick = () => { this.nav = btn.dataset.nav; this.hidePlayer(); this.render(); };
      });
      document.querySelectorAll("#dualLayoutBar .chip").forEach((c) => {
        c.onclick = () => {
          const lay = c.dataset.layout;
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.setDualLayout(lay);
          if (lay !== "swap") this.saveSettings({ dual_layout: lay });
        };
      });
      document.getElementById("modalBackdrop")?.addEventListener("click", (ev) => { if (ev.target.id === "modalBackdrop") this.closeModal(); });
      document.addEventListener("click", (ev) => {
        const ctx = document.getElementById("ctxMenu");
        if (ctx && !ctx.classList.contains("hidden") && !ev.target.closest("#ctxMenu")) ctx.classList.add("hidden");
      });
    },

    eventToCombo(ev) {
      const parts = [];
      if (ev.ctrlKey) parts.push("Ctrl");
      if (ev.shiftKey) parts.push("Shift");
      if (ev.altKey) parts.push("Alt");
      const code = ev.code || ev.key;
      if (!["ControlLeft","ControlRight","ShiftLeft","ShiftRight","AltLeft","AltRight","MetaLeft","MetaRight"].includes(code)) {
        parts.push(code);
      }
      return parts.join("+");
    },

    bindGlobalKeys() {
      const KEY_TO_BTN = {
        ArrowUp: "UP", ArrowDown: "DOWN", ArrowLeft: "LEFT", ArrowRight: "RIGHT",
        KeyZ: "B", KeyX: "A", KeyA: "Y", KeyS: "X", KeyQ: "L", KeyW: "R",
        Enter: "START", ShiftRight: "SELECT", Backspace: "SELECT"
      };
      window.addEventListener("keydown", (ev) => {
        if (this._capturingHotkey) {
          ev.preventDefault(); ev.stopPropagation();
          const combo = this.eventToCombo(ev);
          if (combo && !["Ctrl","Shift","Alt"].includes(combo)) {
            this._capturingHotkey(combo);
            this._capturingHotkey = null;
          }
          return;
        }
        if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === "k") { ev.preventDefault(); this.openCommandPalette(); return; }
        if (ev.key === "Escape") {
          const portal = document.getElementById("stormSelectPortal");
          if (portal) { portal.remove(); return; }
          const mb = document.getElementById("modalBackdrop");
          if (mb && !mb.classList.contains("hidden")) { this.closeModal(); return; }
          const ctx = document.getElementById("ctxMenu");
          if (ctx && !ctx.classList.contains("hidden")) { ctx.classList.add("hidden"); return; }
        }
        if (ev.target && ["INPUT", "TEXTAREA", "SELECT"].includes(ev.target.tagName)) return;

        // Dispatch all 35+ configurable hotkeys (Item 13)
        const combo = this.eventToCombo(ev);
        const hk = this.settings.hotkey_map || DEFAULT_HOTKEYS;
        const hit = Object.entries(hk).find(([, val]) => val && val.toLowerCase() === combo.toLowerCase());
        if (hit && (this.state.running || ["fullscreen","open_saves_manager","open_notes","open_ra","open_netplay","shader_next","shader_prev","bezel_toggle","skin3d_toggle"].includes(hit[0]))) {
          ev.preventDefault();
          this.dispatchHotkey(hit[0]);
          return;
        }

        if (!this.state.running || this.state.paused) return;
        const btn = KEY_TO_BTN[ev.code];
        if (btn && !this._keyDownSet.has(btn)) {
          this._keyDownSet.add(btn);
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.sendKeys(this._keyDownSet, 0);
          document.querySelector(`.pad-btn[data-btn="${btn}"]`)?.classList.add("pressed");
        }
      });
      window.addEventListener("keyup", (ev) => {
        const btn = KEY_TO_BTN[ev.code];
        if (btn && this._keyDownSet.has(btn)) {
          this._keyDownSet.delete(btn);
          if (window.STORM_VIEWPORT) window.STORM_VIEWPORT.sendKeys(this._keyDownSet, 0);
          document.querySelector(`.pad-btn[data-btn="${btn}"]`)?.classList.remove("pressed");
        }
      });
    },

    dispatchHotkey(name) {
      if (name === "pause") this.togglePause();
      else if (name === "reset") this.gameAction("reset");
      else if (name === "hard_reset") this.gameAction("hard_reset");
      else if (name === "stop_game") this.stopGame();
      else if (name === "quick_save") this.gameAction("save", { slot: this.state.current_slot });
      else if (name === "quick_load") this.gameAction("load", { slot: this.state.current_slot });
      else if (name === "undo_load_state") this.api("/api/saves/undo", { method: "POST", body: "{}" }).catch(() => {});
      else if (name === "slot_next") { this.state.current_slot = (this.state.current_slot + 1) % 10; this.toast("Slot " + this.state.current_slot, "info"); }
      else if (name === "slot_prev") { this.state.current_slot = (this.state.current_slot + 9) % 10; this.toast("Slot " + this.state.current_slot, "info"); }
      else if (name.startsWith("slot_")) { this.state.current_slot = Number(name.split("_")[1]) || 0; this.toast("Slot " + this.state.current_slot, "info"); }
      else if (name === "fast_forward_hold" || name === "fast_forward_toggle") this.gameAction("ff");
      else if (name === "rewind") this.gameAction("rewind");
      else if (name === "screenshot") this.captureScreenshot("processed");
      else if (name === "screenshot_raw") this.captureScreenshot("raw");
      else if (name === "record_video_toggle" && window.STORM_RECORDER) window.STORM_RECORDER.toggle(this);
      else if (name === "fullscreen") this.windowAction("fullscreen");
      else if (name === "mute") this.saveSettings({ muted: !this.settings.muted });
      else if (name === "volume_up") this.saveSettings({ volume: Math.min(100, Number(this.settings.volume) + 5) });
      else if (name === "volume_down") this.saveSettings({ volume: Math.max(0, Number(this.settings.volume) - 5) });
      else if (name === "shader_next" || name === "shader_prev") {
        const list = (window.STORM_SHADERS && window.STORM_SHADERS.LIST) || [];
        if (list.length) {
          const i = Math.max(0, list.findIndex((s) => s.id === this.settings.shader));
          const n = (i + (name === "shader_next" ? 1 : -1) + list.length) % list.length;
          this.saveSettings({ shader: list[n].id });
          this.toast(list[n].name || list[n].id, "info");
        }
      } else if (name === "depth3d_toggle") {
        const modes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.DEPTH_MODES) || ["off", "anaglyph_rc"];
        const i = Math.max(0, modes.indexOf(this.settings.depth3d_mode));
        const next = modes[(i + 1) % modes.length];
        this.saveSettings({ depth3d_mode: next });
        this.toast("3D: " + next, "info");
      } else if (name === "neural_toggle") {
        const modes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.NEURAL_MODES) || ["off", "neural_hd"];
        const i = Math.max(0, modes.indexOf(this.settings.neural_mode));
        const next = modes[(i + 1) % modes.length];
        this.saveSettings({ neural_mode: next });
        this.toast("Neural: " + next, "info");
      } else if (name === "overlay_toggle") {
        const next = !this.settings.show_pad;
        this.saveSettings({ show_pad: next });
        document.getElementById("padOverlay")?.classList.toggle("hidden", !next);
      } else if (name === "open_saves_manager") { this.nav = "saves"; this.hidePlayer(); this.render(); }
      else if (name === "open_walkthrough") { if (window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.toggle(this); }
      else if (name === "open_notes") { this.nav = "notes"; this.hidePlayer(); this.render(); }
      else if (name === "open_ra") { this.nav = "ra"; this.hidePlayer(); this.render(); }
      else if (name === "open_netplay") { this.nav = "netplay"; this.hidePlayer(); this.render(); }
      else if (name === "disc_swap_next") this.gameAction("swap_disc");
      else if (name === "fds_flip_side") this.gameAction("fds_flip");
      else if (name === "mic_hold") this.gameAction("mic");
      else if (name === "lid_toggle") this.gameAction("lid");
      else if (name === "vmu_toggle") document.getElementById("vmuWidget")?.classList.toggle("hidden");
    },

    async captureScreenshot(modeOverride) {
      const mode = modeOverride || this.settings.screenshot_mode || "processed";
      let image_b64 = "";
      if (mode !== "raw" && window.STORM_VIEWPORT) {
        image_b64 = window.STORM_VIEWPORT.captureProcessedCanvas(this.settings.screenshot_format, this.settings.screenshot_quality);
      }
      try {
        await this.api("/api/media/screenshots/capture", {
          method: "POST",
          body: JSON.stringify({ game_id: this.state.game_id || "", game_title: this.state.game_title || "", mode, image_b64 })
        });
        this.toast(this.t("toast_screenshot_saved"), "success");
      } catch (e) { this.toast(e.message, "error"); }
    },

    bindHintEngine() {
      const tip = document.getElementById("stormHintTip");
      if (!tip) return;
      const show = (anchor) => {
        const key = anchor.getAttribute("data-hint");
        const text = anchor.getAttribute("data-hint-text") || (key ? this.t(key) : "");
        if (!text || text === key) return;
        tip.textContent = text;
        tip.classList.remove("hidden");
        const r = anchor.getBoundingClientRect();
        const tw = tip.offsetWidth || 240, th = tip.offsetHeight || 48;
        let x = Math.max(8, Math.min(window.innerWidth - tw - 8, r.left + r.width / 2 - tw / 2));
        let y = r.top - th - 10; if (y < 8) y = r.bottom + 10;
        tip.style.left = x + "px"; tip.style.top = y + "px";
      };
      const hide = () => tip.classList.add("hidden");
      document.addEventListener("pointerover", (ev) => { const el = ev.target.closest("[data-hint],[data-hint-text]"); if (!el) return; clearTimeout(this._hintTimer); this._hintTimer = setTimeout(() => show(el), 180); });
      document.addEventListener("pointerout", (ev) => { if (ev.target.closest("[data-hint],[data-hint-text]")) { clearTimeout(this._hintTimer); hide(); } });
      document.addEventListener("focusin", (ev) => { const el = ev.target.closest("[data-hint],[data-hint-text]"); if (el) show(el); });
      document.addEventListener("focusout", hide);
    },
    hintBtn(key) { return `<button class="hint-btn" type="button" data-hint="${this.esc(key)}" aria-label="?">?</button>`; },
    enhanceRanges(root) {
      (root || document).querySelectorAll('input[type="range"]').forEach((r) => {
        const sync = () => { const min = Number(r.min) || 0, max = Number(r.max) || 100, v = Number(r.value) || 0; r.style.setProperty("--range-pct", (max > min ? ((v - min) * 100) / (max - min) : 0).toFixed(1) + "%"); };
        sync(); r.addEventListener("input", sync);
      });
    },
    enhanceSelects(root) {
      (root || document).querySelectorAll("select.storm-select").forEach((sel) => {
        if (sel.dataset.stormEnhanced === "1") return;
        sel.dataset.stormEnhanced = "1";
        const wrap = document.createElement("div"); wrap.className = "storm-select-wrap";
        if (sel.style.width) wrap.style.width = sel.style.width;
        sel.parentNode.insertBefore(wrap, sel); wrap.appendChild(sel);
        sel.classList.add("storm-select-native");
        const trig = document.createElement("button"); trig.type = "button"; trig.className = "storm-select-trigger";
        const lbl = document.createElement("span"); lbl.className = "ss-trig-label";
        trig.appendChild(lbl); trig.insertAdjacentHTML("beforeend", ICON.chev); wrap.appendChild(trig);
        const sync = () => { const o = sel.options[sel.selectedIndex]; lbl.textContent = o ? o.textContent : ""; };
        sync(); sel.addEventListener("change", sync);
        trig.onclick = (ev) => { ev.stopPropagation(); this.openSelectPortal(sel, trig); };
      });
    },
    openSelectPortal(sel, trig) {
      const old = document.getElementById("stormSelectPortal");
      if (old) { old.remove(); if (old._owner === sel) return; }
      const portal = document.createElement("div"); portal.id = "stormSelectPortal"; portal.className = "ss-portal"; portal._owner = sel;
      const menu = document.createElement("div"); menu.className = "ss-menu";
      Array.from(sel.options).forEach((opt, idx) => {
        const it = document.createElement("button"); it.type = "button";
        it.className = "ss-item" + (idx === sel.selectedIndex ? " active" : "");
        it.innerHTML = `<span class="ss-mark"></span><span class="ss-label">${this.esc(opt.textContent)}</span>`;
        it.onclick = () => { sel.selectedIndex = idx; sel.dispatchEvent(new Event("change", { bubbles: true })); trig.classList.remove("open"); portal.remove(); };
        menu.appendChild(it);
      });
      portal.appendChild(menu); document.body.appendChild(portal); trig.classList.add("open");
      const r = trig.getBoundingClientRect(), mw = Math.max(r.width, 190);
      menu.style.minWidth = mw + "px"; menu.style.left = Math.max(8, Math.min(window.innerWidth - mw - 8, r.left)) + "px";
      const mh = Math.min(menu.scrollHeight || 220, Math.round(window.innerHeight * 0.56));
      menu.style.top = (window.innerHeight - r.bottom - 12 >= mh || window.innerHeight - r.bottom - 12 >= 160 ? r.bottom + 6 : Math.max(8, r.top - mh - 6)) + "px";
      portal.onclick = (ev) => { if (ev.target === portal) { trig.classList.remove("open"); portal.remove(); } };
    },
    setBanner(v, label, cur, total) {
      const b = document.getElementById("importProgressBanner"); if (!b) return;
      b.classList.toggle("hidden", !v); if (!v) return;
      document.getElementById("importBannerLabel").textContent = label || "-";
      document.getElementById("importBannerCount").textContent = `${cur} / ${total}`;
      document.getElementById("importBannerFill").style.width = (total > 0 ? Math.min(100, Math.round((cur / total) * 100)) : 0) + "%";
    },
    async actionAddRoms() {
      try {
        const res = await this.api("/api/dialog/open_roms", { method: "POST", body: "{}" });
        const paths = (res && res.paths) || []; if (!paths.length) return;
        await this.api("/api/library/add", { method: "POST", body: JSON.stringify({ paths }) });
        await this.loadLibrary(); this.render();
        this.toast(this.t("toast_added_count", { count: paths.length }), "success");
      } catch (e) { this.toast(e.message, "error"); }
    },
    async actionScanFolder() {
      try {
        const res = await this.api("/api/dialog/open_folder", { method: "POST", body: "{}" });
        const folder = res && (res.path || res.folder); if (!folder) return;
        this.setBanner(true, this.t("scanning_folder"), 0, 1);
        await this.api("/api/library/scan", { method: "POST", body: JSON.stringify({ path: folder }) });
        await this.loadLibrary(); this.setBanner(false); this.render();
        this.toast(this.t("toast_scan_done"), "success");
      } catch (e) { this.setBanner(false); this.toast(e.message, "error"); }
    },

    /* ==================== ROUTER ==================== */
    render() {
      document.querySelectorAll(".nav-pill[data-nav]").forEach((btn) => btn.classList.toggle("active", btn.dataset.nav === this.nav));
      const root = document.getElementById("mainScroll"); if (!root) return;
      if (this.nav === "library" || this.nav === "favorites" || this.nav === "recent" || this.nav.startsWith("col:")) this.renderLibraryView(root);
      else if (this.nav === "sgw") this.renderSgwView(root);
      else if (this.nav === "ra") this.renderRaView(root);
      else if (this.nav === "skins") this.renderSkinsStudioView(root);
      else if (this.nav === "netplay") this.renderNetplayView(root);
      else if (this.nav === "saves" && window.STORM_MANAGERS) window.STORM_MANAGERS.renderSavesView(root, this);
      else if (this.nav === "screenshots" && window.STORM_MANAGERS) window.STORM_MANAGERS.renderMediaView(root, this, "screenshots");
      else if (this.nav === "videos" && window.STORM_MANAGERS) window.STORM_MANAGERS.renderMediaView(root, this, "videos");
      else if (this.nav === "notes" && window.STORM_MANAGERS) window.STORM_MANAGERS.renderNotesView(root, this);
      else if (this.nav === "stats") this.renderStatsView(root);
      else if (this.nav === "guide" && window.STORM_GUIDE) window.STORM_GUIDE.render(root, this);
      this.enhanceRanges(root); this.enhanceSelects(root);
    },

    filteredLibrary() {
      let list = this.library.slice();
      if (this.nav === "favorites") list = list.filter((g) => g.favorite);
      else if (this.nav === "recent") list = list.filter((g) => g.last_played_at || g.last_played);
      else if (this.nav.startsWith("col:")) {
        const cid = this.nav.slice(4);
        const col = this.collections.find((c) => c.id === cid);
        const set = new Set((col && col.game_ids) || []);
        list = list.filter((g) => set.has(g.id));
      }
      if (this.filterPlatform !== "all") list = list.filter((g) => (g.platform || "") === this.filterPlatform);
      if (this.filterMod === "translated") list = list.filter((g) => g.is_translated || g.translated);
      if (this.filterMod === "vanilla") list = list.filter((g) => !g.is_translated && !g.translated);
      const q = this.searchQ.trim().toLowerCase();
      if (q) list = list.filter((g) => String(g.title || "").toLowerCase().includes(q) || String(g.file_name || "").toLowerCase().includes(q));
      return list;
    },

    renderLibraryView(root) {
      const items = this.filteredLibrary();
      const platforms = Array.from(new Set(this.library.map((g) => g.platform).filter(Boolean)));
      const colObj = this.nav.startsWith("col:") ? this.collections.find((c) => c.id === this.nav.slice(4)) : null;
      const title = colObj ? colObj.name : this.t(this.nav === "favorites" ? "nav_favorites" : (this.nav === "recent" ? "nav_recent" : "nav_library"));

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(title)}</h1>
            <p class="page-sub">${this.esc(this.t("filter_all_games"))}: <strong class="tabular">${items.length}</strong></p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            ${this.library.length ? `<button class="btn-3d btn-ghost btn-sm" id="btnFetchAllMeta" type="button">${this.esc(this.t("btn_fetch_meta"))}</button>` : ""}
            ${colObj ? `<button class="btn-3d btn-ghost btn-sm" id="btnEditCurCol" type="button">${this.esc(this.t("btn_edit"))}</button>` : ""}
          </div>
        </div>
        <div class="lib-toolbar">
          <div class="search-box">${ICON.search}<input class="storm-input" id="libSearch" type="text" placeholder="${this.esc(this.t("search_ph"))}" value="${this.esc(this.searchQ)}"/></div>
          <select class="storm-select" id="libFilterPlatform" style="width:175px">
            <option value="all">${this.esc(this.t("filter_all_platforms"))}</option>
            ${platforms.map((p) => `<option value="${this.esc(p)}" ${this.filterPlatform === p ? "selected" : ""}>${this.esc(p)}</option>`).join("")}
          </select>
          <select class="storm-select" id="libFilterMod" style="width:160px">
            <option value="all" ${this.filterMod === "all" ? "selected" : ""}>${this.esc(this.t("filter_all_mods"))}</option>
            <option value="translated" ${this.filterMod === "translated" ? "selected" : ""}>${this.esc(this.t("filter_translated"))}</option>
            <option value="vanilla" ${this.filterMod === "vanilla" ? "selected" : ""}>${this.esc(this.t("filter_vanilla"))}</option>
          </select>
          <div class="view-toggle">
            <button class="view-btn ${this.viewMode === "grid" ? "active" : ""}" data-vmode="grid" type="button">${ICON.grid}</button>
            <button class="view-btn ${this.viewMode === "table" ? "active" : ""}" data-vmode="table" type="button">${ICON.table}</button>
          </div>
        </div>
        ${items.length ? (this.viewMode === "table" ? `<div class="table-wrap"><table class="storm-table"><thead><tr>
          <th>${this.esc(this.t("col_cover"))}</th><th>${this.esc(this.t("col_title"))}</th><th>${this.esc(this.t("col_platform"))}</th><th>${this.esc(this.t("col_region"))}</th><th>${this.esc(this.t("col_format"))}</th><th>${this.esc(this.t("col_size"))}</th><th>${this.esc(this.t("col_actions"))}</th>
        </tr></thead><tbody>${items.map((g) => `<tr>
          <td><img class="tbl-cover" src="/api/library/cover/${encodeURIComponent(g.id)}" alt="" onerror="this.style.visibility='hidden'"/></td>
          <td><strong>${this.esc(g.title)}</strong></td><td>${this.esc(g.platform)}</td><td>${this.esc(g.region || "-")}</td><td>${this.esc((g.ext || "ROM").toUpperCase())}</td>
          <td class="tabular">${this.esc(this.fmtSize(g.size_bytes))}</td>
          <td><button class="btn-3d btn-primary btn-xs" data-play="${this.esc(g.id)}" type="button">${this.esc(this.t("play_now"))}</button></td>
        </tr>`).join("")}</tbody></table></div>`
        : `<div class="games-grid">${items.map((g) => `
          <div class="game-card" draggable="true" data-gid="${this.esc(g.id)}">
            <div class="game-cover-wrap">
              <img src="/api/library/cover/${encodeURIComponent(g.id)}" alt="${this.esc(g.title)}" onerror="this.style.display='none';this.nextElementSibling.classList.remove('hidden')"/>
              <div class="game-cover-fallback hidden"><span class="fb-title">${this.esc(g.title)}</span><span class="fb-meta">${this.esc(g.platform)}</span></div>
              <span class="fmt-badge">${this.esc((g.ext || "ROM").toUpperCase())}</span>
              <button class="fav-star-btn ${g.favorite ? "active" : ""}" data-fav="${this.esc(g.id)}" type="button">${g.favorite ? ICON.star : ICON.starO}</button>
            </div>
            <div class="game-info">
              <div class="game-title">${this.esc(g.title)}</div>
              <div class="game-sub">${this.esc([g.region, g.year, g.platform].filter(Boolean).join(" - "))}</div>
              <div class="game-meta-row">
                <span class="game-tag ${g.is_translated ? "ok" : ""}">${this.esc(g.is_translated ? "RU" : (g.edition || g.ext || "ROM").toUpperCase())}</span>
                <span class="tabular" style="font-size:10.5px;color:var(--muted)">${this.esc(this.fmtHours(g.playtime_secs))}</span>
              </div>
            </div>
          </div>`).join("")}</div>`) : `<div class="empty-state"><h2>${this.esc(this.t("empty_title"))}</h2><p>${this.esc(this.t("empty_desc"))}</p></div>`}`;

      const fa = document.getElementById("btnFetchAllMeta");
      if (fa) fa.onclick = async () => { await this.api("/api/library/fetch_metadata", { method: "POST", body: "{}" }); this.toast(this.t("meta_fetching"), "info"); setTimeout(() => this.loadLibrary().then(() => this.render()), 3500); };
      const ec = document.getElementById("btnEditCurCol");
      if (ec && colObj && window.STORM_MANAGERS) ec.onclick = () => window.STORM_MANAGERS.openCollectionModal(this, colObj);
      const si = document.getElementById("libSearch");
      if (si) si.oninput = () => { this.searchQ = si.value; this.renderLibraryView(root); const n = document.getElementById("libSearch"); if (n) { n.focus(); n.setSelectionRange(n.value.length, n.value.length); } };
      document.getElementById("libFilterPlatform")?.addEventListener("change", (e) => { this.filterPlatform = e.target.value; this.render(); });
      document.getElementById("libFilterMod")?.addEventListener("change", (e) => { this.filterMod = e.target.value; this.render(); });
      root.querySelectorAll("[data-vmode]").forEach((b) => { b.onclick = () => { this.viewMode = b.dataset.vmode; this.render(); }; });
      root.querySelectorAll("[data-fav]").forEach((b) => {
        b.onclick = async (ev) => {
          ev.stopPropagation();
          await this.api("/api/library/favorite", { method: "POST", body: JSON.stringify({ id: b.dataset.fav }) });
          const g = this.library.find((x) => x.id === b.dataset.fav); if (g) g.favorite = !g.favorite;
          this.updateBadges(); this.render();
        };
      });
      root.querySelectorAll("[data-play]").forEach((b) => { b.onclick = () => { const g = this.library.find((x) => x.id === b.dataset.play); if (g) this.launchGame(g); }; });
      root.querySelectorAll(".game-card[data-gid]").forEach((card) => {
        card.ondragstart = (ev) => ev.dataTransfer.setData("text/storm-game-id", card.dataset.gid);
        card.onclick = () => { const g = this.library.find((x) => x.id === card.dataset.gid); if (g) this.launchGame(g); };
        card.oncontextmenu = (ev) => { ev.preventDefault(); const g = this.library.find((x) => x.id === card.dataset.gid); if (g) this.openGameContextMenu(ev.clientX, ev.clientY, g); };
      });
    },

    openGameContextMenu(x, y, g) {
      const ctx = document.getElementById("ctxMenu"); if (!ctx) return;
      ctx.innerHTML = `
        <button class="ctx-item" data-act="play" type="button">${this.esc(this.t("play_now"))}</button>
        <button class="ctx-item" data-act="walkthrough" type="button">${this.esc(this.t("wt_title"))}</button>
        <button class="ctx-item" data-act="details" type="button">${this.esc(this.t("btn_details"))}</button>
        <button class="ctx-item" data-act="fav" type="button">${this.esc(g.favorite ? this.t("ctx_unfav") : this.t("ctx_fav"))}</button>
        <button class="ctx-item" data-act="meta" type="button">${this.esc(this.t("btn_fetch_meta"))}</button>
        <button class="ctx-item" data-act="per_game" type="button">${this.esc(this.t("per_game_title"))}</button>
        <div class="ctx-sep"></div>
        <button class="ctx-item danger" data-act="remove" type="button">${this.esc(this.t("ctx_remove"))}</button>`;
      ctx.style.left = Math.min(x, window.innerWidth - 220) + "px"; ctx.style.top = Math.min(y, window.innerHeight - 230) + "px";
      ctx.classList.remove("hidden");
      ctx.querySelectorAll("[data-act]").forEach((b) => {
        b.onclick = async () => {
          ctx.classList.add("hidden"); const a = b.dataset.act;
          if (a === "play") this.launchGame(g);
          else if (a === "walkthrough") { if (window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.open(this, g); }
          else if (a === "details") this.openGameDetailsModal(g);
          else if (a === "fav") { await this.api("/api/library/favorite", { method: "POST", body: JSON.stringify({ id: g.id }) }); g.favorite = !g.favorite; this.updateBadges(); this.render(); }
          else if (a === "meta") { await this.api("/api/library/fetch_metadata", { method: "POST", body: JSON.stringify({ id: g.id }) }); await this.loadLibrary(); this.render(); this.toast(this.t("toast_saved"), "success"); }
          else if (a === "per_game") this.openPerGameModal(g);
          else if (a === "remove") { await this.api("/api/library/remove", { method: "POST", body: JSON.stringify({ id: g.id }) }); this.library = this.library.filter((i) => i.id !== g.id); this.updateBadges(); this.render(); }
        };
      });
    },

    openGameDetailsModal(g) {
      this.openModal(`<div class="modal-head"><h3>${this.esc(g.title)}</h3></div>
        <div class="modal-body">
          <div class="detail-hero">
            <img src="/api/library/cover/${encodeURIComponent(g.id)}" alt="" onerror="this.style.opacity='0.2'"/>
            <div>
              <p style="font-size:12.5px;color:var(--muted);line-height:1.5">${this.esc(g.description || this.t("meta_no_desc"))}</p>
              <div class="meta-kv">
                <div><span>${this.esc(this.t("col_platform"))}</span>${this.esc(g.platform || "-")}</div>
                <div><span>${this.esc(this.t("col_region"))}</span>${this.esc(g.region || "-")}</div>
                <div><span>${this.esc(this.t("meta_edition"))}</span>${this.esc(g.edition || "-")}</div>
                <div><span>${this.esc(this.t("meta_version"))}</span>${this.esc(g.version || "-")}</div>
                <div><span>${this.esc(this.t("meta_year"))}</span>${this.esc(g.year || "-")}</div>
                <div><span>${this.esc(this.t("meta_dev"))}</span>${this.esc(g.developer || "-")}</div>
                <div><span>${this.esc(this.t("meta_pub"))}</span>${this.esc(g.publisher || "-")}</div>
                <div><span>${this.esc(this.t("meta_genre"))}</span>${this.esc(g.genre || "-")}</div>
                <div><span>CRC32</span><span class="mono">${this.esc(g.crc32 || "-")}</span></div>
                <div><span>MD5</span><span class="mono" style="font-size:9.5px">${this.esc(g.md5 || "-")}</span></div>
              </div>
              <div style="margin-top:12px;display:flex;gap:8px;flex-wrap:wrap">
                ${this.collections.map((c) => {
                  const has = (c.game_ids || []).includes(g.id);
                  return `<button class="chip ${has ? "active" : ""}" data-det-col="${this.esc(c.id)}" type="button">${this.esc(c.name)}</button>`;
                }).join("")}
              </div>
            </div>
          </div>
        </div>
        <div class="modal-foot">
          <button class="btn-3d btn-primary" id="detPlay" type="button">${this.esc(this.t("play_now"))}</button>
          <button class="btn-3d btn-ghost" id="detMeta" type="button">${this.esc(this.t("btn_fetch_meta"))}</button>
          <button class="btn-3d btn-ghost" id="detClose" type="button">${this.esc(this.t("btn_close"))}</button>
        </div>`, "modal-wide");
      document.getElementById("detPlay").onclick = () => { this.closeModal(); this.launchGame(g); };
      document.getElementById("detClose").onclick = () => this.closeModal();
      document.getElementById("detMeta").onclick = async () => {
        const r = await this.api("/api/library/fetch_metadata", { method: "POST", body: JSON.stringify({ id: g.id }) });
        await this.loadLibrary();
        if (r && r.game) this.openGameDetailsModal(r.game);
      };
      document.querySelectorAll("[data-det-col]").forEach((b) => {
        b.onclick = async () => {
          const r = await this.api("/api/collections/toggle_game", { method: "POST", body: JSON.stringify({ collection_id: b.dataset.detCol, game_id: g.id }) });
          this.collections = r.collections || this.collections;
          b.classList.toggle("active");
          this.renderSidebarCollections();
        };
      });
    },

    /* ==================== STORM GAMES WORLD (STRICT PLATFORM SCOPE - Item 1) ==================== */
    paintSgwView(root) {
      const getPlat = (i) => i.platform_name || i.platform || "";
      const getLang = (i) => i.is_translated ? "RU" : ((i.text_langs && i.text_langs[0]) || "EN");
      const getCover = (i) => {
        const raw = i.cover_url || i.cover || "";
        return raw ? `/api/sgw/cover?url=${encodeURIComponent(raw)}` : "";
      };
      const platforms = Array.from(new Set(this.sgwCatalog.map(getPlat).filter(Boolean))).sort();
      let list = this.sgwCatalog.slice();
      if (this.sgwPlatform !== "all") list = list.filter((i) => getPlat(i) === this.sgwPlatform);
      if (this.sgwLang !== "all") list = list.filter((i) => getLang(i).toLowerCase().includes(this.sgwLang) || (this.sgwLang === "ru" && i.is_translated));
      const q = this.sgwQ.trim().toLowerCase();
      if (q) list = list.filter((i) => String(i.title || "").toLowerCase().includes(q) || String(i.original_title || "").toLowerCase().includes(q));
      if (this.sgwSort === "name") list.sort((a, b) => String(a.title).localeCompare(String(b.title)));
      const shown = list.slice(0, this.sgwShownCount);

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${this.esc(this.t("sgw_title"))}</h1>
            <p class="page-sub">${this.esc((this.spec.platforms || []).join(" / "))} (${list.length})</p>
          </div>
          <button class="btn-3d btn-ghost" id="btnSgwRefresh" type="button">${ICON.reset}<span>${this.esc(this.t("btn_refresh"))}</span></button>
        </div>
        <div class="card sgw-filters">
          <div class="search-box">${ICON.search}<input class="storm-input" id="sgwSearch" type="text" placeholder="${this.esc(this.t("search_ph"))}" value="${this.esc(this.sgwQ)}"/></div>
          <select class="storm-select" id="sgwPlatform">
            <option value="all">${this.esc(this.t("filter_all_platforms"))}</option>
            ${platforms.map((p) => `<option value="${this.esc(p)}" ${this.sgwPlatform === p ? "selected" : ""}>${this.esc(p)}</option>`).join("")}
          </select>
          <select class="storm-select" id="sgwLang">
            <option value="all">${this.esc(this.t("sgw_all_langs"))}</option>
            <option value="ru" ${this.sgwLang === "ru" ? "selected" : ""}>Русский</option>
            <option value="en" ${this.sgwLang === "en" ? "selected" : ""}>English</option>
            <option value="jp" ${this.sgwLang === "jp" ? "selected" : ""}>日本語</option>
          </select>
          <select class="storm-select" id="sgwSort">
            <option value="popular" ${this.sgwSort === "popular" ? "selected" : ""}>${this.esc(this.t("sort_popular"))}</option>
            <option value="name" ${this.sgwSort === "name" ? "selected" : ""}>${this.esc(this.t("sort_title"))}</option>
          </select>
        </div>
        ${shown.length ? `<div class="sgw-grid">${shown.map((it) => {
          const cov = getCover(it);
          const origTitle = String(it.original_title || "");
          const regMatch = origTitle.match(/\[(US|USA|EU|EUR|JP|JPN|RU|RUS|W|World)\]/i);
          const regionTag = (it.regions && it.regions[0]) || (regMatch ? regMatch[1].toUpperCase() : "");
          const isModTag = /\[MOD\b/i.test(origTitle);
          return `<div class="card sgw-card">
            <div class="sgw-cover-wrap">
              ${cov ? `<img src="${this.esc(cov)}" alt="" loading="lazy" onerror="this.style.display='none';this.nextElementSibling.classList.remove('hidden')"/>` : ""}
              <div class="sgw-cover-fallback ${cov ? "hidden" : ""}"><strong>${this.esc(it.title)}</strong><span>${this.esc(getPlat(it))}</span></div>
            </div>
            <strong title="${this.esc(origTitle || it.title)}" style="font-size:13.2px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${this.esc(it.title)}</strong>
            <div class="sgw-meta">
              <span class="sgw-pill">${this.esc(getPlat(it))}</span>
              ${regionTag ? `<span class="sgw-pill">${this.esc(regionTag)}</span>` : ""}
              ${isModTag ? `<span class="sgw-pill amber">MOD</span>` : ""}
              <span class="sgw-pill emerald">${this.esc(getLang(it))}</span>
              ${it.year ? `<span class="sgw-pill">${this.esc(it.year)}</span>` : ""}
            </div>
            <button class="btn-3d btn-primary btn-sm full-width" data-sgw-dl="${this.esc(it.id)}" type="button">${ICON.dl}<span>${this.esc(this.t("btn_download"))}</span></button>
          </div>`;
        }).join("")}</div>
        ${list.length > shown.length ? `<div style="text-align:center;margin-top:16px"><button class="btn-3d btn-ghost" id="btnSgwMore" type="button">${this.esc(this.t("btn_load_more"))} (${list.length - shown.length})</button></div>` : ""}`
        : `<div class="empty-state"><h2>${this.esc(this.t("sgw_empty_title"))}</h2><p>${this.esc(this.t("sgw_empty_desc"))}</p></div>`}`;

      document.getElementById("btnSgwRefresh")?.addEventListener("click", () => { this.sgwCatalog = []; this._sgwFetching = false; this.renderSgwView(root, true); });
      document.getElementById("btnSgwMore")?.addEventListener("click", () => { this.sgwShownCount += 48; this.paintSgwView(root); });
      const s = document.getElementById("sgwSearch");
      if (s) s.oninput = () => {
        this.sgwQ = s.value; clearTimeout(this.sgwSearchTimer);
        this.sgwSearchTimer = setTimeout(() => { this.paintSgwView(root); const ni = document.getElementById("sgwSearch"); if (ni) { ni.focus(); ni.setSelectionRange(ni.value.length, ni.value.length); } }, 180);
      };
      document.getElementById("sgwPlatform")?.addEventListener("change", (e) => { this.sgwPlatform = e.target.value; this.paintSgwView(root); });
      document.getElementById("sgwLang")?.addEventListener("change", (e) => { this.sgwLang = e.target.value; this.paintSgwView(root); });
      document.getElementById("sgwSort")?.addEventListener("change", (e) => { this.sgwSort = e.target.value; this.paintSgwView(root); });
      root.querySelectorAll("[data-sgw-dl]").forEach((b) => {
        b.onclick = async () => {
          const id = b.dataset.sgwDl;
          const item = this.sgwCatalog.find((x) => x.id === id);
          try {
            this.setBanner(true, this.t("downloading"), 0, 1);
            await this.api("/api/sgw/download", { method: "POST", body: JSON.stringify({ id, release_id: item && item.release_id, file_name: item && item.file_name }) });
            this.setBanner(false); await this.loadLibrary();
            this.toast(this.t("toast_download_done"), "success");
          } catch (err) { this.setBanner(false); this.toast(err.message, "error"); }
        };
      });
      this.enhanceSelects(root);
    },

    async renderSgwView(root, force) {
      this.paintSgwView(root);
      if ((!this.sgwCatalog.length || force) && !this._sgwFetching) {
        this._sgwFetching = true;
        try {
          const data = await this.api("/api/sgw/catalog" + (force ? "?refresh=1" : ""));
          this.sgwCatalog = Array.isArray(data) ? data : (data.items || data.games || []);
        } catch (_e) { this.sgwCatalog = []; } finally { this._sgwFetching = false; }
        if (this.nav === "sgw") {
          const curRoot = document.getElementById("mainScroll");
          if (curRoot) this.paintSgwView(curRoot);
        }
      }
    },

    /* ==================== FULL RETROACHIEVEMENTS (Item 4) ==================== */
    renderRaView(root) {
      const ra = this.raStatus;
      const achs = ra.achievements || [];
      const unlocked = achs.filter((a) => a.unlocked).length;
      const pct = achs.length ? Math.round((unlocked * 100) / achs.length) : 0;
      const shownAchs = achs.filter((a) => this.raFilter === "all" || (this.raFilter === "unlocked" && a.unlocked) || (this.raFilter === "locked" && !a.unlocked) || (this.raFilter === "missable" && a.ach_type === "missable"));

      root.innerHTML = `<div class="page-head">
          <div><h1 class="page-title">RetroAchievements</h1><p class="page-sub">${this.esc(this.t("ra_sub"))}</p></div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost btn-sm" id="btnRaDiag" type="button">${this.esc(this.t("ra_test_conn"))}</button>
            ${ra.logged_in ? `<button class="btn-3d btn-ghost btn-sm" id="btnRaRefresh" type="button">${this.esc(this.t("btn_refresh"))}</button><button class="btn-3d btn-danger btn-sm" id="btnRaLogout" type="button">${this.esc(this.t("ra_logout"))}</button>` : ""}
          </div>
        </div>
        ${ra.logged_in ? `
          <div class="card ra-profile-bar">
            <img class="ra-avatar" src="${this.esc(ra.avatar_url || "")}" alt="" onerror="this.style.visibility='hidden'"/>
            <div style="flex:1">
              <strong style="font-size:17px">${this.esc(ra.username)}</strong>
              <div style="font-size:12px;color:var(--muted)">${this.esc(ra.game_title || this.t("ra_no_game"))} ${ra.rich_presence_text ? " - " + this.esc(ra.rich_presence_text) : ""}</div>
              <div class="ra-progress-bar"><div style="width:${pct}%"></div></div>
            </div>
            <span class="sgw-pill ${this.settings.ra_hardcore ? "amber" : "emerald"}">${this.settings.ra_hardcore ? this.esc(this.t("ra_hardcore")) : this.esc(this.t("ra_softcore"))}</span>
          </div>
          <div class="stats-kpis">
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_points"))}</span><span class="kpi-val tabular">${ra.points || 0}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_unlocked"))}</span><span class="kpi-val tabular">${unlocked} / ${achs.length}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_leaderboards"))}</span><span class="kpi-val tabular">${(ra.leaderboards || []).length}</span></div>
            <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("ra_queue"))}</span><span class="kpi-val tabular">${ra.pending_queue_len || 0}</span></div>
          </div>
          <div class="shader-filter-row">
            ${["all","unlocked","locked","missable"].map((f) => `<button class="chip ${this.raFilter === f ? "active" : ""}" data-raf="${f}" type="button">${this.esc(this.t("ra_filter_" + f))}</button>`).join("")}
          </div>
          <div class="ra-grid">${shownAchs.map((a) => `<div class="card ra-ach-card">
            ${a.badge_url ? `<img src="${this.esc(a.badge_url)}" width="48" height="48" style="border-radius:8px" alt=""/>` : `<div class="ra-badge ${a.unlocked ? "" : "locked"}">${ICON.trophy}</div>`}
            <div><strong style="font-size:13px">${this.esc(a.title)} (${a.points || 0})</strong><div style="font-size:11.5px;color:var(--muted)">${this.esc(a.description || "")}</div></div>
          </div>`).join("")}</div>`
        : `<div class="card" style="max-width:460px;display:flex;flex-direction:column;gap:12px">
          <h3 style="font-size:15.5px">${this.esc(this.t("ra_login_title"))}</h3>
          <div class="field-block"><label>${this.esc(this.t("ra_user"))}</label><input class="storm-input" id="raUser" type="text"/></div>
          <div class="field-block"><label>${this.esc(this.t("ra_password"))}</label><input class="storm-input" id="raPass" type="password"/></div>
          <button class="btn-3d btn-primary" id="btnRaLogin" type="button">${this.esc(this.t("ra_login"))}</button>
        </div>`}`;

      document.getElementById("btnRaDiag")?.addEventListener("click", async () => {
        const d = await this.api("/api/ra/test", { method: "POST", body: "{}" });
        this.toast(d.message || "OK", d.server_reachable ? "success" : "error");
      });
      document.getElementById("btnRaRefresh")?.addEventListener("click", async () => {
        await this.api("/api/ra/refresh", { method: "POST", body: "{}" }).catch(() => {});
        await this.loadRaStatus(); this.render();
      });
      document.getElementById("btnRaLogin")?.addEventListener("click", async () => {
        try {
          await this.api("/api/ra/login", { method: "POST", body: JSON.stringify({ username: document.getElementById("raUser").value.trim(), password: document.getElementById("raPass").value }) });
          await this.loadRaStatus(); this.render(); this.toast(this.t("toast_saved"), "success");
        } catch (err) { this.toast(err.message, "error"); }
      });
      document.getElementById("btnRaLogout")?.addEventListener("click", async () => {
        await this.api("/api/ra/logout", { method: "POST", body: "{}" }).catch(() => {});
        this.raStatus = { logged_in: false, username: "", points: 0, achievements: [], leaderboards: [] };
        this.render();
      });
      root.querySelectorAll("[data-raf]").forEach((b) => { b.onclick = () => { this.raFilter = b.dataset.raf; this.render(); }; });
    },

    /* ==================== VISUAL STUDIO: ALL SHADERS, NEURAL-SR, 3D DEPTH, SKINS & BEZELS (Items 2, 3, 15) ==================== */
    renderSkinsStudioView(root) {
      const shaders = (window.STORM_SHADERS && window.STORM_SHADERS.LIST) || [];
      const groups = ["all", "upscaling", "crt", "handheld", "pixel", "upscale_aa", "analog_fx"];
      const filtered = this.studioGroupFilter === "all" ? shaders : shaders.filter((sh) => sh.group === this.studioGroupFilter);
      const neuralModes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.NEURAL_MODES) || [];
      const depthModes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.DEPTH_MODES) || [];

      root.innerHTML = `<div class="page-head">
          <div><h1 class="page-title">${this.esc(this.t("nav_skins"))}</h1><p class="page-sub">${this.esc(this.t("skins_sub"))}</p></div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost ${this.splitCompareActive ? "btn-primary" : ""}" id="btnSplitCompare" type="button">${this.esc(this.t("btn_split_compare"))}</button>
            <button class="btn-3d btn-ghost ${this.settings.tv_calibration_background ? "btn-primary" : ""}" id="btnTvCalibBg" type="button">${this.esc(this.t("set_tv_calib_bg"))}</button>
            <button class="btn-3d btn-ghost" id="btnTvCalib" type="button">${this.esc(this.t("tv_calibration"))}</button>
          </div>
        </div>
        <div class="studio-grid">
          <div class="card" style="display:flex;flex-direction:column;gap:10px">
            <h3 style="font-size:14.5px">${this.esc(this.t("shader_preview"))}</h3>
            <div class="shader-preview-box"><canvas id="studioPreviewCanvas" width="512" height="384"></canvas></div>
            <div class="form-grid-2">
              <div class="field-block"><label>${this.esc(this.t("set_brightness"))} <span class="tabular" id="stBVal">${Number(this.settings.brightness).toFixed(2)}</span></label><input type="range" id="stBright" min="0.5" max="1.6" step="0.02" value="${this.settings.brightness}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_contrast"))} <span class="tabular" id="stCVal">${Number(this.settings.contrast).toFixed(2)}</span></label><input type="range" id="stCont" min="0.5" max="1.6" step="0.02" value="${this.settings.contrast}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_saturation"))} <span class="tabular" id="stSVal">${Number(this.settings.saturation).toFixed(2)}</span></label><input type="range" id="stSat" min="0" max="2" step="0.05" value="${this.settings.saturation}"/></div>
              <div class="field-block"><label>${this.esc(this.t("set_scanlines"))} <span class="tabular" id="stScVal">${Number(this.settings.scan_strength).toFixed(2)}</span></label><input type="range" id="stScan" min="0" max="0.8" step="0.02" value="${this.settings.scan_strength}"/></div>
            </div>
            <div class="settings-group-title">${this.esc(this.t("neural_title"))}</div>
            <div class="form-grid-2">
              <div class="field-block"><label>${this.esc(this.t("neural_mode"))}</label><select class="storm-select" id="stNeural">${neuralModes.map((m) => `<option value="${m}" ${this.settings.neural_mode === m ? "selected" : ""}>${this.esc(this.t("neural_" + m))}</option>`).join("")}</select></div>
              <div class="field-block"><label>${this.esc(this.t("depth_mode"))}</label><select class="storm-select" id="stDepth">${depthModes.map((m) => `<option value="${m}" ${this.settings.depth3d_mode === m ? "selected" : ""}>${this.esc(this.t("depth_" + m))}</option>`).join("")}</select></div>
              <div class="field-block"><label>${this.esc(this.t("neural_sharpness"))} <span class="tabular" id="stNSharpVal">${Number(this.settings.neural_sharpness).toFixed(2)}</span></label><input type="range" id="stNSharp" min="0" max="1" step="0.05" value="${this.settings.neural_sharpness}"/></div>
              <div class="field-block"><label>${this.esc(this.t("depth_strength"))} <span class="tabular" id="stDStrVal">${Number(this.settings.depth3d_strength).toFixed(2)}</span></label><input type="range" id="stDStr" min="0" max="1.5" step="0.05" value="${this.settings.depth3d_strength}"/></div>
            </div>
          </div>
          <div class="card" style="display:flex;flex-direction:column;gap:10px">
            <h3 style="font-size:14.5px">${this.esc(this.t("set_shader"))} (${shaders.length})</h3>
            <div class="shader-filter-row">${groups.map((g) => `<button class="chip ${this.studioGroupFilter === g ? "active" : ""}" data-shg="${g}" type="button">${this.esc(this.t("shg_" + g))}</button>`).join("")}</div>
            <div class="shader-list" style="max-height:360px;overflow-y:auto">${filtered.map((sh) => `<button class="shader-tile ${this.settings.shader === sh.id ? "active" : ""}" data-shader="${this.esc(sh.id)}" type="button">${this.esc(sh.name || this.t(sh.labelKey))}</button>`).join("")}</div>
          </div>
        </div>
        <div class="card" style="display:flex;flex-direction:column;gap:10px">
          <h3 style="font-size:14.5px">${this.esc(this.t("skins3d_title"))} (${this.skins3d.length})</h3>
          <div class="asset-strip">
            <button class="asset-card ${this.settings.skin3d_id === "none" ? "active" : ""}" data-skin="none" type="button"><div class="asset-thumb">${this.esc(this.t("opt_none"))}</div><strong style="font-size:12px">${this.esc(this.t("opt_none"))}</strong></button>
            ${this.skins3d.map((sk) => {
              const raw = sk.thumb || sk.landscapeAssetFile || sk.file || sk.assetFile || sk.portraitAssetFile || "";
              const src = raw ? (raw.startsWith("/") ? raw : "/assets/skins3d/" + raw) : "";
              const lbl = sk.name || (sk.platform && sk.style ? sk.platform + " - " + sk.style.replace(/_/g, " ") : sk.id);
              return `<button class="asset-card ${this.settings.skin3d_id === sk.id ? "active" : ""}" data-skin="${this.esc(sk.id)}" type="button"><img class="asset-thumb" src="${this.esc(src)}" alt="" onerror="this.style.opacity='0.2'"/><strong style="font-size:12px">${this.esc(lbl)}</strong></button>`;
            }).join("")}
          </div>
        </div>
        <div class="card" style="display:flex;flex-direction:column;gap:10px">
          <h3 style="font-size:14.5px">${this.esc(this.t("bezels_title"))} (${this.bezels.length})</h3>
          <div class="asset-strip">
            <button class="asset-card ${this.settings.bezel_id === "none" ? "active" : ""}" data-bezel="none" type="button"><div class="asset-thumb">${this.esc(this.t("opt_none"))}</div><strong style="font-size:12px">${this.esc(this.t("opt_none"))}</strong></button>
            ${this.bezels.map((bz) => {
              const raw = bz.thumb || bz.assetFile || bz.portraitAssetFile || "";
              const src = raw ? (raw.startsWith("/") ? raw : "/assets/bezels/" + raw) : "";
              return `<button class="asset-card ${this.settings.bezel_id === bz.id ? "active" : ""}" data-bezel="${this.esc(bz.id)}" type="button"><img class="asset-thumb" src="${this.esc(src)}" alt="" onerror="this.style.opacity='0.2'"/><strong style="font-size:12px">${this.esc(bz.name || bz.id)}</strong></button>`;
            }).join("")}
          </div>
        </div>`;

      const pc = document.getElementById("studioPreviewCanvas");
      if (pc && window.STORM_VIEWPORT) window.STORM_VIEWPORT.mountPreview(pc);
      const bindR = (id, key, lbl) => {
        const el = document.getElementById(id); if (!el) return;
        el.oninput = () => { const v = Number(el.value); this.settings[key] = v; if (lbl) document.getElementById(lbl).textContent = v.toFixed(2); this.syncViewportVisuals(); };
        el.onchange = () => this.saveSettings({ [key]: Number(el.value) });
      };
      bindR("stBright", "brightness", "stBVal"); bindR("stCont", "contrast", "stCVal"); bindR("stSat", "saturation", "stSVal"); bindR("stScan", "scan_strength", "stScVal");
      bindR("stNSharp", "neural_sharpness", "stNSharpVal"); bindR("stDStr", "depth3d_strength", "stDStrVal");
      document.getElementById("stNeural")?.addEventListener("change", (e) => this.saveSettings({ neural_mode: e.target.value }));
      document.getElementById("stDepth")?.addEventListener("change", (e) => this.saveSettings({ depth3d_mode: e.target.value }));
      root.querySelectorAll("[data-shg]").forEach((b) => { b.onclick = () => { this.studioGroupFilter = b.dataset.shg; this.render(); }; });
      root.querySelectorAll("[data-shader]").forEach((b) => { b.onclick = () => { this.saveSettings({ shader: b.dataset.shader }); root.querySelectorAll("[data-shader]").forEach((x) => x.classList.toggle("active", x === b)); }; });
      root.querySelectorAll("[data-skin]").forEach((b) => { b.onclick = () => { this.saveSettings({ skin3d_id: b.dataset.skin }); root.querySelectorAll("[data-skin]").forEach((x) => x.classList.toggle("active", x === b)); }; });
      root.querySelectorAll("[data-bezel]").forEach((b) => { b.onclick = () => { this.saveSettings({ bezel_id: b.dataset.bezel }); root.querySelectorAll("[data-bezel]").forEach((x) => x.classList.toggle("active", x === b)); }; });
      document.getElementById("btnSplitCompare")?.addEventListener("click", () => { this.splitCompareActive = !this.splitCompareActive; this.syncViewportVisuals(); this.render(); });
      document.getElementById("btnTvCalibBg")?.addEventListener("click", () => { this.saveSettings({ tv_calibration_background: !this.settings.tv_calibration_background }); this.render(); });
      document.getElementById("btnTvCalib")?.addEventListener("click", () => { this.showPlayer({ id: "calib", title: this.t("tv_calibration") }); window.STORM_VIEWPORT?.setCalibration(true); });
    },

    /* ==================== FULL NETPLAY 4-MODE (Item 4) ==================== */
    async renderNetplayView(root) {
      try { this.npStatus = await this.api("/api/netplay/status"); } catch (_e) {}
      const modes = [
        { id: "local", t: "np_mode_local", d: "np_mode_local_d" },
        { id: "lan", t: "np_mode_lan", d: "np_mode_lan_d" },
        { id: "online", t: "np_mode_online", d: "np_mode_online_d" },
        { id: "link", t: "np_mode_link", d: "np_mode_link_d" }
      ];
      const ns = this.npStatus || {};
      root.innerHTML = `<div class="page-head">
          <div><h1 class="page-title">${this.esc(this.t("nav_netplay"))}</h1><p class="page-sub">${this.esc(ns.status_text || this.t("np_sub"))}</p></div>
          <span class="sgw-pill ${ns.active ? "emerald" : ""}">${ns.active ? `${this.esc(ns.mode)} - ${ns.ping_ms || 0} ms - ${ns.player_count || 1}P` : this.esc(this.t("np_idle"))}</span>
        </div>
        <div class="netplay-modes">${modes.map((m) => `<button class="netplay-mode-card ${this.netplayMode === m.id ? "active" : ""}" data-npmode="${m.id}" type="button"><h3>${this.esc(this.t(m.t))}</h3><p>${this.esc(this.t(m.d))}</p></button>`).join("")}</div>
        <div class="card" style="display:flex;flex-direction:column;gap:12px">
          <div class="form-grid-2">
            <div class="field-block"><label>${this.esc(this.t("np_nick"))}</label><input class="storm-input" id="npNick" type="text" value="${this.esc(this.settings.netplay_nick)}"/></div>
            <div class="field-block"><label>${this.esc(this.t("np_host_ip"))}</label><input class="storm-input" id="npHost" type="text" value="${this.esc(ns.room_code || "")}" placeholder="CODE / 192.168.1.10:${this.esc(this.settings.netplay_port)}"/></div>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-primary" id="btnNpHost" type="button">${this.esc(this.t("np_host_btn"))}</button>
            <button class="btn-3d btn-emerald" id="btnNpJoin" type="button">${this.esc(this.t("np_join_btn"))}</button>
            <button class="btn-3d btn-ghost" id="btnNpDiscover" type="button">${this.esc(this.t("np_discover_btn"))}</button>
            <button class="btn-3d btn-danger" id="btnNpStop" type="button">${this.esc(this.t("np_stop_btn"))}</button>
          </div>
          <div class="np-chat-box">${(ns.chat || []).map((c) => `<div><strong>${this.esc(c.sender)}:</strong> ${this.esc(c.text)}</div>`).join("") || `<span style="color:var(--muted)">${this.esc(this.t("np_chat_empty"))}</span>`}</div>
          <div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" id="npChatInput" placeholder="${this.esc(this.t("np_chat_ph"))}"/><button class="btn-3d btn-ghost btn-sm" id="btnNpChatSend" type="button">${this.esc(this.t("btn_send"))}</button></div>
        </div>
        ${this.npRooms.length ? `<div class="card"><h3 style="font-size:14px;margin-bottom:8px">${this.esc(this.t("np_online_rooms"))}</h3>${this.npRooms.map((rm) => `<div style="display:flex;justify-content:space-between;align-items:center;padding:6px 0;border-bottom:1px solid var(--border)"><div><strong>${this.esc(rm.code)}</strong> - ${this.esc(rm.game_title)} (${rm.player_count || 1}P)</div><button class="btn-3d btn-primary btn-xs" data-np-join-code="${this.esc(rm.code)}" type="button">${this.esc(this.t("np_join_btn"))}</button></div>`).join("")}</div>` : ""}`;

      root.querySelectorAll("[data-npmode]").forEach((b) => { b.onclick = () => { this.netplayMode = b.dataset.npmode; this.render(); }; });
      const send = async (action, extraCode) => {
        try {
          const r = await this.api("/api/netplay/action", {
            method: "POST",
            body: JSON.stringify({
              action, mode: this.netplayMode,
              nick: document.getElementById("npNick")?.value || this.settings.netplay_nick,
              host: document.getElementById("npHost")?.value || "",
              room_code: extraCode || document.getElementById("npHost")?.value || ""
            })
          });
          this.npStatus = r.status || this.npStatus;
          this.toast(this.t("toast_saved"), "success");
          this.renderNetplayView(root);
        } catch (err) { this.toast(err.message, "error"); }
      };
      document.getElementById("btnNpHost")?.addEventListener("click", () => send("host"));
      document.getElementById("btnNpJoin")?.addEventListener("click", () => send("join"));
      document.getElementById("btnNpStop")?.addEventListener("click", () => send("stop"));
      document.getElementById("btnNpDiscover")?.addEventListener("click", async () => {
        try {
          const lan = await this.api("/api/netplay/lan_discover", { method: "POST", body: "{}" });
          const ol = await this.api("/api/netplay/rooms").catch(() => ({ rooms: [] }));
          this.npRooms = [...(lan.rooms || []).map((x) => ({ code: `${x.host_ip}:${x.port}`, game_title: x.game_title || x.room_name, player_count: x.player_count })), ...(ol.rooms || [])];
          this.renderNetplayView(root);
        } catch (e) { this.toast(e.message, "error"); }
      });
      document.getElementById("btnNpChatSend")?.addEventListener("click", async () => {
        const txt = document.getElementById("npChatInput")?.value.trim(); if (!txt) return;
        const r = await this.api("/api/netplay/chat", { method: "POST", body: JSON.stringify({ sender: this.settings.netplay_nick, text: txt }) });
        this.npStatus = r.status || this.npStatus;
        this.renderNetplayView(root);
      });
      root.querySelectorAll("[data-np-join-code]").forEach((b) => { b.onclick = () => send("join", b.dataset.npJoinCode); });
    },

    /* ==================== STATS ==================== */
    async renderStatsView(root) {
      try { const d = await this.api("/api/stats"); if (d && typeof d === "object") this.stats = Object.assign({}, this.stats, d); } catch (_e) {}
      const st = this.stats;
      root.innerHTML = `<div class="page-head"><div><h1 class="page-title">${this.esc(this.t("nav_stats"))}</h1><p class="page-sub">${this.esc(this.t("stats_sub"))}</p></div></div>
        <div class="stats-kpis">
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_games"))}</span><span class="kpi-val tabular">${st.total_games || this.library.length}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_hours"))}</span><span class="kpi-val tabular">${Number(st.total_hours || 0).toFixed(1)}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("stats_sessions"))}</span><span class="kpi-val tabular">${st.sessions || 0}</span></div>
          <div class="card kpi-card"><span class="kpi-label">${this.esc(this.t("nav_favorites"))}</span><span class="kpi-val tabular">${st.favorites || this.library.filter((g) => g.favorite).length}</span></div>
        </div>`;
    },

    /* ==================== PLAYER, HOTKEYS & PAUSE ==================== */
    async launchGame(game) {
      try {
        await this.api("/api/game/launch", { method: "POST", body: JSON.stringify({ id: game.id, path: game.path }) });
        this.state.running = true; this.state.paused = false; this.state.game_id = game.id; this.state.game_title = game.title;
        this.showPlayer(game);
        window.STORM_VIEWPORT?.connect(this.token);
      } catch (err) { this.toast(err.message, "error"); }
    },
    showPlayer(game) {
      document.getElementById("playerShell")?.classList.remove("hidden");
      document.getElementById("playerGameTitle").textContent = game.title || this.spec.name;
      document.getElementById("dualLayoutBar")?.classList.toggle("hidden", !this.spec.has_dual_screen);
      document.getElementById("vmuWidget")?.classList.toggle("hidden", !this.spec.has_vmu);
      document.getElementById("padOverlay")?.classList.toggle("hidden", !this.settings.show_pad);
      window.STORM_VIEWPORT?.renderPad(this.spec, this.settings.dpad_style);
      window.STORM_VIEWPORT?.fitStage();
      this.renderHotkeyBar();
      this.togglePauseOverlay(false);
    },
    hidePlayer() {
      if (window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.hide();
      if (window.STORM_RECORDER && window.STORM_RECORDER.active) window.STORM_RECORDER.stop();
      document.getElementById("playerShell")?.classList.add("hidden");
      window.STORM_VIEWPORT?.disconnect();
    },
    async stopGame() {
      await this.api("/api/game/stop", { method: "POST", body: "{}" }).catch(() => {});
      this.state.running = false; this.state.paused = false;
      this.hidePlayer();
      this.loadLibrary().then(() => this.render()).catch(() => {});
    },
    async togglePause() {
      this.state.paused = !this.state.paused;
      await this.api("/api/game/pause", { method: "POST", body: JSON.stringify({ paused: this.state.paused }) }).catch(() => {});
      this.togglePauseOverlay(this.state.paused);
    },
    togglePauseOverlay(show) {
      const ov = document.getElementById("pauseOverlay"); if (!ov) return;
      ov.classList.toggle("hidden", !show);
      if (!show) { ov.style.display = ""; return; }
      ov.style.display = "flex";
      document.getElementById("pausePlatformLabel").textContent = this.spec.name || "STORM";
      document.getElementById("pauseGameTitle").textContent = this.state.game_title || "-";
      document.getElementById("pauseBlockPrimary").innerHTML = `
        <button class="btn-3d btn-primary" data-pa="resume" type="button">${ICON.play}<span>${this.esc(this.t("pause_resume"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="save" type="button">${ICON.save}<span>${this.esc(this.t("hk_save"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="load" type="button">${ICON.load}<span>${this.esc(this.t("hk_load"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="reset" type="button">${ICON.reset}<span>${this.esc(this.t("pause_reset"))}</span></button>`;
      document.getElementById("pauseBlockTools").innerHTML = `
        <button class="btn-3d btn-ghost" data-pa="screenshot" type="button">${ICON.cam}<span>${this.esc(this.t("hk_screenshot"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="record" type="button">${ICON.rec}<span>${this.esc(this.t("rec_toggle"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="walkthrough" type="button">${ICON.note}<span>${this.esc(this.t("wt_title"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="note" type="button">${ICON.note}<span>${this.esc(this.t("nav_notes"))}</span></button>
        <button class="btn-3d btn-ghost" data-pa="settings" type="button">${ICON.sliders}<span>${this.esc(this.t("settings_title"))}</span></button>
        <button class="btn-3d btn-danger" data-pa="exit" type="button" style="grid-column:1 / -1">${ICON.exit}<span>${this.esc(this.t("pause_exit"))}</span></button>`;
      const shList = (window.STORM_SHADERS && window.STORM_SHADERS.LIST) || [];
      const qb = document.getElementById("pauseQuickBar");
      qb.innerHTML = shList.slice(0, 6).map((sh) => `<button class="chip ${this.settings.shader === sh.id ? "active" : ""}" data-psh="${sh.id}" type="button">${this.esc(sh.name || sh.id)}</button>`).join("");
      qb.querySelectorAll("[data-psh]").forEach((b) => { b.onclick = () => { this.saveSettings({ shader: b.dataset.psh }); qb.querySelectorAll("[data-psh]").forEach((x) => x.classList.toggle("active", x === b)); }; });
      ov.querySelectorAll("[data-pa]").forEach((b) => {
        b.onclick = () => {
          const a = b.dataset.pa;
          if (a === "resume") this.togglePause();
          else if (a === "reset") { this.gameAction("reset"); this.togglePause(); }
          else if (a === "screenshot") this.captureScreenshot();
          else if (a === "record" && window.STORM_RECORDER) { this.togglePause(); window.STORM_RECORDER.toggle(this); }
          else if (a === "walkthrough" && window.STORM_WALKTHROUGH) window.STORM_WALKTHROUGH.toggle(this);
          else if (a === "walkthrough" && window.STORM_WALKTHROUGH) { this.togglePause(); window.STORM_WALKTHROUGH.open(this, { id: this.state.game_id || "preview", title: this.state.game_title || "Game" }); }
          else if (a === "note" && window.STORM_MANAGERS) window.STORM_MANAGERS.openNoteEditor(this, { id: "", title: this.state.game_title, content: "", color: "#8b5cf6", pinned: false, tags: [], game_id: this.state.game_id, game_title: this.state.game_title });
          else if (a === "settings") this.openSettingsModal("video");
          else if (a === "exit") this.stopGame();
          else this.gameAction(a);
        };
      });
    },
    renderHotkeyBar() {
      const bar = document.getElementById("hotkeyBar"); if (!bar) return;
      const items = [
        { act: "save", icon: ICON.save, title: "hk_save" },
        { act: "load", icon: ICON.load, title: "hk_load" },
        { act: "rewind", icon: ICON.rewind, title: "hk_rewind" },
        { act: "ff", icon: ICON.ff, title: "hk_ff" },
        { act: "screenshot", icon: ICON.cam, title: "hk_screenshot" },
        { act: "record", icon: ICON.rec, title: "rec_toggle" },
        { act: "note", icon: ICON.note, title: "nav_notes" },
        { act: "walkthrough", icon: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"/><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/></svg>`, title: "wt_title" }
      ];
      if (this.spec.has_disc_swap) items.push({ act: "swap_disc", icon: ICON.disc, title: "hk_swap_disc" });
      if (this.spec.has_lid_close) items.push({ act: "lid", icon: ICON.lid, title: "hk_lid" });
      if (this.spec.has_mic) items.push({ act: "mic", icon: ICON.mic, title: "hk_mic" });
      if (this.spec.has_nfc) items.push({ act: "amiibo", icon: ICON.amiibo, title: "hk_amiibo" });
      if (this.spec.has_vmu) items.push({ act: "vmu", icon: ICON.vmu, title: "hk_vmu" });
      items.push({ act: "pause", icon: ICON.pause, title: "pause_title" });
      bar.innerHTML = items.map((it) => `<button class="hk-btn" data-hk="${it.act}" type="button" title="${this.esc(this.t(it.title))}">${it.icon}</button>`).join("");
      bar.querySelectorAll("[data-hk]").forEach((b) => {
        b.onclick = () => {
          const a = b.dataset.hk;
          if (a === "pause") this.togglePause();
          else if (a === "screenshot") this.captureScreenshot();
          else if (a === "record" && window.STORM_RECORDER) window.STORM_RECORDER.toggle(this);
          else if (a === "note" && window.STORM_MANAGERS) window.STORM_MANAGERS.openNoteEditor(this, { id: "", title: this.state.game_title, content: "", color: "#8b5cf6", pinned: false, tags: [], game_id: this.state.game_id, game_title: this.state.game_title });
          else if (a === "vmu") document.getElementById("vmuWidget")?.classList.toggle("hidden");
          else this.gameAction(a);
        };
      });
    },
    async gameAction(action, extra) {
      try { await this.api("/api/game/action", { method: "POST", body: JSON.stringify(Object.assign({ action }, extra || {})) }); } catch (e) { this.toast(e.message, "error"); }
    },
    handleTelemetry(tel) {
      if (typeof tel.fps === "number") {
        this.state.fps = tel.fps;
        const p = document.getElementById("playerFpsPill"); if (p) p.textContent = tel.fps.toFixed(1) + " FPS";
      }
    },

    /* ==================== MODALS & DYNAMIC GROUPED SETTINGS (Items 2, 13, 15) ==================== */
    openModal(html, cls) {
      const mb = document.getElementById("modalBackdrop"), card = document.getElementById("modalCard");
      if (!mb || !card) return;
      if (this.modalCleanup) { this.modalCleanup(); this.modalCleanup = null; }
      card.className = "modal-card " + (cls || ""); card.innerHTML = html; mb.classList.remove("hidden");
      this.enhanceRanges(card); this.enhanceSelects(card);
    },
    closeModal() {
      this._capturingHotkey = null;
      document.getElementById("modalBackdrop")?.classList.add("hidden");
      this.closeSettingsModal();
      if (this.modalCleanup) { this.modalCleanup(); this.modalCleanup = null; }
    },
    openCommandPalette() {
      this.openModal(`<div class="modal-head"><h3>${this.esc(this.t("cmd_title"))}</h3></div>
        <div class="modal-body"><input class="storm-input cmd-input" id="cmdInput" type="text" placeholder="${this.esc(this.t("cmd_ph"))}"/><div class="cmd-list" id="cmdList"></div></div>
        <div class="modal-foot"><button class="btn-3d btn-ghost" id="btnCmdClose" type="button">${this.esc(this.t("btn_close"))}</button></div>`, "cmd-modal");
      document.getElementById("btnCmdClose").onclick = () => this.closeModal();
      const acts = [
        ["nav_library", () => { this.nav = "library"; this.render(); }],
        ["nav_sgw", () => { this.nav = "sgw"; this.render(); }],
        ["nav_skins", () => { this.nav = "skins"; this.render(); }],
        ["nav_saves", () => { this.nav = "saves"; this.render(); }],
        ["nav_screenshots", () => { this.nav = "screenshots"; this.render(); }],
        ["nav_videos", () => { this.nav = "videos"; this.render(); }],
        ["nav_notes", () => { this.nav = "notes"; this.render(); }],
        ["nav_ra", () => { this.nav = "ra"; this.render(); }],
        ["nav_netplay", () => { this.nav = "netplay"; this.render(); }],
        ["settings_title", () => this.openSettingsModal("general")]
      ].map(([k, fn]) => ({ label: this.t(k), fn }));
      const paint = (q) => {
        const hits = acts.filter((a) => !q || a.label.toLowerCase().includes(q));
        const le = document.getElementById("cmdList");
        le.innerHTML = hits.map((a, i) => `<button class="cmd-item" data-ci="${i}" type="button"><span>${this.esc(a.label)}</span></button>`).join("");
        le.querySelectorAll("[data-ci]").forEach((b) => { b.onclick = () => { this.closeModal(); hits[Number(b.dataset.ci)].fn(); }; });
      };
      paint("");
      const inp = document.getElementById("cmdInput");
      if (inp) { inp.oninput = () => paint(inp.value.trim().toLowerCase()); setTimeout(() => inp.focus(), 20); }
    },
    openPerGameModal(g) {
      this.openModal(`<div class="modal-head"><h3>${this.esc(this.t("per_game_title"))}: ${this.esc(g.title)}</h3></div>
        <div class="modal-body"><div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_shader"))}</label><select class="storm-select" id="pgShader"><option value="inherit">${this.esc(this.t("opt_default"))}</option>${(window.STORM_SHADERS ? window.STORM_SHADERS.LIST : []).map((sh) => `<option value="${sh.id}">${this.esc(sh.name || sh.id)}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("set_aspect"))}</label><select class="storm-select" id="pgAspect"><option value="inherit">${this.esc(this.t("opt_default"))}</option><option value="4:3">4:3</option><option value="16:9">16:9</option><option value="native">Native</option><option value="stretch">Stretch</option></select></div>
          <div class="field-block"><label>${this.esc(this.t("neural_title"))}</label><select class="storm-select" id="pgNeural"><option value="inherit">${this.esc(this.t("opt_default"))}</option>${((window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.NEURAL_MODES) || []).map((m) => `<option value="${m}">${this.esc(this.t("neural_" + m))}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("depth_title"))}</label><select class="storm-select" id="pgDepth"><option value="inherit">${this.esc(this.t("opt_default"))}</option>${((window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.DEPTH_MODES) || []).map((m) => `<option value="${m}">${this.esc(this.t("depth_" + m))}</option>`).join("")}</select></div>
        </div></div>
        <div class="modal-foot"><button class="btn-3d btn-primary" id="btnPgSave" type="button">${this.esc(this.t("btn_save"))}</button><button class="btn-3d btn-ghost" id="btnPgClose" type="button">${this.esc(this.t("btn_close"))}</button></div>`);
      document.getElementById("btnPgClose").onclick = () => this.closeModal();
      document.getElementById("btnPgSave").onclick = async () => {
        await this.api("/api/library/per_game", { method: "POST", body: JSON.stringify({ id: g.id, shader: document.getElementById("pgShader").value, aspect_mode: document.getElementById("pgAspect").value, neural_mode: document.getElementById("pgNeural").value, depth3d_mode: document.getElementById("pgDepth").value }) });
        this.toast(this.t("toast_saved"), "success"); this.closeModal();
      };
    },

    updateStatusBar() {
      const sbBrand = document.getElementById("sbBrand");
      const sbState = document.getElementById("sbStateText");
      const sbSum = document.getElementById("sbSummary");
      const sbTel = document.getElementById("sbTelemetry");
      const ver = String((this.spec && this.spec.version) || "1.0.0").replace(/^[vV]+/, "");
      if (sbBrand) sbBrand.textContent = `${this.spec.name || "STORM"} ${ver}`;
      if (sbState) sbState.textContent = this.state.running ? (this.state.paused ? this.t("pause_badge") : "LIVE") : this.t("status_ready");
      if (sbSum) sbSum.textContent = this.state.running ? `${this.state.game_title || "-"} - ${this.settings.shader || "sharp_bilinear"}` : `${this.library.length} ${window.formatGamesCount ? window.formatGamesCount(this.lang(), this.library.length) : "GAMES"}`;
      if (sbTel) {
        const mode = (this.spec && this.spec.is_portable) ? this.t("mode_portable") : this.t("mode_installed");
        sbTel.textContent = `${Number(this.state.fps || 60).toFixed(1)} FPS - ${mode}`;
      }
    },

    closeSettingsModal() {
      this._capturingHotkey = null;
      document.getElementById("settingsModal")?.classList.add("hidden");
    },

    openSettingsModal(initialTab) {
      if (initialTab) this.activeSettingsTab = initialTab;
      if (this.activeSettingsTab === "general") this.activeSettingsTab = "appearance";
      const modal = document.getElementById("settingsModal");
      const card = document.getElementById("settingsModalCard");
      if (!modal || !card) return;
      modal.classList.remove("hidden");
      card.style.width = Math.min(window.innerWidth - 36, Number(this.settings.settings_modal_w) || 900) + "px";
      card.style.height = Math.min(window.innerHeight - 32, Math.max(Number(this.settings.settings_modal_h) || 700, 680)) + "px";

      const tabs = [
        ["appearance", "tab_appearance"], ["system", "tab_general"], ["video", "tab_video"],
        ["neural3d", "tab_neural3d"], ["audio", "tab_audio"], ["controls", "tab_controls"],
        ["emulation", "tab_emulation"], ["media", "tab_media"], ["skins", "tab_skins"],
        ["paths", "tab_paths"], ["ra", "tab_ra"], ["netplay", "tab_netplay"],
        ["hotkeys", "tab_hotkeys"], ["about", "tab_about"]
      ];
      const tabsEl = document.getElementById("settingsTabs");
      if (tabsEl) {
        tabsEl.innerHTML = tabs.map(([id, k]) => `<button class="modal-tab ${this.activeSettingsTab === id ? "active" : ""}" data-stab="${id}" type="button">${this.esc(this.t(k))}</button>`).join("");
        tabsEl.querySelectorAll("[data-stab]").forEach((tb) => {
          tb.onclick = () => { this.activeSettingsTab = tb.dataset.stab; this.openSettingsModal(this.activeSettingsTab); };
        });
      }

      const spApp = document.getElementById("spAppearance");
      const spDyn = document.getElementById("spDynamic");
      const spAbout = document.getElementById("spAbout");
      [spApp, spDyn, spAbout].forEach((el) => el && el.classList.remove("active"));

      if (this.activeSettingsTab === "appearance") {
        spApp?.classList.add("active");
        this.populateAppearancePane();
      } else if (this.activeSettingsTab === "about") {
        spAbout?.classList.add("active");
        this.populateAboutPane();
      } else {
        spDyn?.classList.add("active");
        const mappedTab = this.activeSettingsTab === "system" ? "general" : this.activeSettingsTab;
        if (spDyn) {
          spDyn.innerHTML = this.renderSettingsTab(mappedTab);
          this.wireDynamicSettingsPane(spDyn);
        }
      }

      document.getElementById("btnCloseSettingsModal").onclick = () => this.closeSettingsModal();
      modal.onclick = (ev) => { if (ev.target === modal) this.closeSettingsModal(); };
      if (!modal.dataset.resizeWired) {
        modal.dataset.resizeWired = "1";
        card.querySelectorAll(".m-resize").forEach((g) => {
          g.addEventListener("pointerdown", (ev) => {
            ev.preventDefault();
            const dir = g.dataset.resize || "se";
            const sx = ev.clientX, sy = ev.clientY, sw = card.offsetWidth, sh = card.offsetHeight;
            const onMv = (m) => {
              let nw = sw, nh = sh;
              if (dir.includes("e")) nw = Math.max(580, Math.min(window.innerWidth - 32, sw + (m.clientX - sx)));
              if (dir.includes("w")) nw = Math.max(580, Math.min(window.innerWidth - 32, sw - (m.clientX - sx)));
              if (dir.includes("s")) nh = Math.max(440, Math.min(window.innerHeight - 32, sh + (m.clientY - sy)));
              if (dir.includes("n")) nh = Math.max(440, Math.min(window.innerHeight - 32, sh - (m.clientY - sy)));
              card.style.width = nw + "px";
              card.style.height = nh + "px";
            };
            const onUp = () => {
              document.removeEventListener("pointermove", onMv);
              document.removeEventListener("pointerup", onUp);
              this.saveSettings({ settings_modal_w: Math.round(card.offsetWidth), settings_modal_h: Math.round(card.offsetHeight) });
            };
            document.addEventListener("pointermove", onMv);
            document.addEventListener("pointerup", onUp);
          });
        });
      }
      this.applyStaticI18n();
    },

    populateAppearancePane() {
      const s = this.settings;
      const setLang = document.getElementById("setLang");
      if (setLang) {
        const osCode = this.detectOsLang();
        const osPack = (window.STORM_LANGS || []).find((l) => l.code === osCode) || { label: "English" };
        const autoBase = this.t("lang_auto_label") || "Auto (OS)";
        const curLang = s.language || s.lang || "auto";
        setLang.innerHTML = `<option value="auto" ${curLang === "auto" ? "selected" : ""}>${this.esc(autoBase + " - " + osPack.label)}</option>`
          + (window.STORM_LANGS || []).map((l) => `<option value="${l.code}" ${curLang === l.code ? "selected" : ""}>${this.esc(l.label)}</option>`).join("");
        setLang.onchange = () => { this.saveSettings({ language: setLang.value, lang: setLang.value }); this.openSettingsModal("appearance"); };
      }
      const setScale = document.getElementById("setScale");
      if (setScale) {
        const curPct = String(Math.round((Number(s.ui_scale) || 1) * 100));
        setScale.value = ["75", "85", "100", "115", "125", "150", "175", "200"].includes(curPct) ? curPct : "100";
        setScale.onchange = () => {
          const val = setScale.value === "auto" ? 1.0 : Number(setScale.value) / 100;
          this.saveSettings({ ui_scale: val });
        };
      }
      const themeSwatches = {
        midnight: "linear-gradient(135deg,#1e1b4b,#6366f1)", night: "linear-gradient(135deg,#0f172a,#38bdf8)",
        dark: "linear-gradient(135deg,#27272a,#71717a)", day: "linear-gradient(135deg,#ffffff,#94a3b8)",
        fantasy: "linear-gradient(135deg,#2e1065,#86198f)", cyberpunk: "linear-gradient(135deg,#090d16,#ec4899)",
        warhammer: "linear-gradient(135deg,#1c1917,#b91c1c)", elemental: "linear-gradient(135deg,#064e3b,#0284c7)",
        storm: "linear-gradient(135deg,#0f172a,#7c3aed)"
      };
      const updatePreview = (th, acc, fnt) => {
        const ap = document.getElementById("appearancePreview");
        const badge = document.getElementById("previewStateBadge");
        const fsamp = document.getElementById("previewFontSample");
        const pbn = document.getElementById("previewBrandName");
        if (pbn) pbn.textContent = this.spec.name || "STORM";
        if (ap) {
          ap.setAttribute("data-preview-theme", th);
          ap.style.setProperty("--prev-accent", acc);
          const fo = (window.STORM_UI_FONTS || []).find((x) => x.id === fnt);
          if (fo) ap.style.fontFamily = fo.css;
        }
        if (badge) badge.textContent = `${String(th).toUpperCase()} - ${String(acc).toUpperCase()} - ${fnt}`;
        if (fsamp) fsamp.textContent = fnt;
      };
      updatePreview(s.theme || "midnight", s.accent || "#8b5cf6", s.font || "Century Gothic");

      const tWrap = document.getElementById("themeChips");
      if (tWrap) {
        tWrap.innerHTML = (window.STORM_THEMES || []).map((th) => `<button type="button" class="theme-chip ${s.theme === th.id ? "active" : ""}" data-tch="${th.id}"><span class="theme-swatch" style="background:${themeSwatches[th.id] || "#312e81"}"></span><span>${this.esc(th.label)}</span></button>`).join("");
        tWrap.querySelectorAll("[data-tch]").forEach((b) => {
          b.onmouseenter = () => updatePreview(b.dataset.tch, s.accent || "#8b5cf6", s.font || "Century Gothic");
          b.onmouseleave = () => updatePreview(s.theme || "midnight", s.accent || "#8b5cf6", s.font || "Century Gothic");
          b.onclick = () => { this.saveSettings({ theme: b.dataset.tch }); this.populateAppearancePane(); };
        });
      }
      const aWrap = document.getElementById("accentDots");
      if (aWrap) {
        aWrap.innerHTML = (window.STORM_ACCENTS || []).map((a) => `<button type="button" class="accent-dot ${a.hex.toLowerCase() === String(s.accent || "").toLowerCase() ? "active" : ""}" data-adot="${a.hex}" title="${this.esc(a.label)}" style="background:${a.hex}"></button>`).join("");
        aWrap.querySelectorAll("[data-adot]").forEach((b) => {
          b.onmouseenter = () => updatePreview(s.theme || "midnight", b.dataset.adot, s.font || "Century Gothic");
          b.onmouseleave = () => updatePreview(s.theme || "midnight", s.accent || "#8b5cf6", s.font || "Century Gothic");
          b.onclick = () => { this.saveSettings({ accent: b.dataset.adot }); this.populateAppearancePane(); };
        });
      }
      const fWrap = document.getElementById("fontPills");
      if (fWrap) {
        fWrap.innerHTML = (window.STORM_UI_FONTS || []).map((f) => `<button type="button" class="font-pill ${String(s.font || "").toLowerCase() === f.id.toLowerCase() ? "active" : ""}" data-fpill="${this.esc(f.id)}" style="font-family:${f.css}">${this.esc(f.label)}</button>`).join("");
        fWrap.querySelectorAll("[data-fpill]").forEach((b) => {
          b.onmouseenter = () => updatePreview(s.theme || "midnight", s.accent || "#8b5cf6", b.dataset.fpill);
          b.onmouseleave = () => updatePreview(s.theme || "midnight", s.accent || "#8b5cf6", s.font || "Century Gothic");
          b.onclick = () => { this.saveSettings({ font: b.dataset.fpill }); this.populateAppearancePane(); };
        });
      }
    },

    populateAboutPane() {
      const sp = this.spec || {};
      const cleanVer = String(sp.version || "1.0.0").replace(/^[vV]+/, "");
      const suffix = String(sp.short_name || sp.name || "EMU").replace(/^STORM\s+/i, "").trim().toUpperCase();
      const sfxEl = document.getElementById("aboutAppSuffix"); if (sfxEl) sfxEl.textContent = suffix;
      const verEl = document.getElementById("aboutVersion"); if (verEl) verEl.textContent = cleanVer;
      const sgwSlug = sp.sgw_slug || sp.gh_repo || "STORM";
      const ghRepo = sp.gh_repo || "STORM";
      const btnSgw = document.getElementById("btnAboutSgw");
      const btnGh = document.getElementById("btnAboutGithub");
      if (btnSgw) {
        const u = `https://stormgamesworld.ru/programs?repo=${encodeURIComponent(sgwSlug)}`;
        btnSgw.setAttribute("data-open-url", u);
        btnSgw.onclick = () => this.api("/api/open-url", { method: "POST", body: JSON.stringify({ url: u }) }).catch(() => {});
      }
      if (btnGh) {
        const u = `https://github.com/ReiKatari/${encodeURIComponent(ghRepo)}`;
        btnGh.setAttribute("data-open-url", u);
        btnGh.onclick = () => this.api("/api/open-url", { method: "POST", body: JSON.stringify({ url: u }) }).catch(() => {});
      }
      const btnUpd = document.getElementById("btnCheckUpdatesAbout");
      if (btnUpd) btnUpd.onclick = () => this.checkUpdates(false);
      const platLabel = Array.isArray(sp.platforms) && sp.platforms.length ? sp.platforms.slice(0, 2).join(", ") : suffix;
      const modeLabel = sp.is_portable ? this.t("mode_portable") : this.t("mode_installed");
      document.getElementById("aboutSysCard").innerHTML = `
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_platform"))}</span><strong>${this.esc(platLabel)}</strong></div>
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_version"))}</span><strong class="tabular">${this.esc(cleanVer)}</strong></div>
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_mode"))}</span><strong>${this.esc(modeLabel)}</strong></div>
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_engine"))}</span><strong>Rust + ${this.esc(sp.abi === "Standard" ? "STORM Core" : (sp.abi || "STORM Core"))}</strong></div>
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_os"))}</span><strong>${this.esc((sp.os_name || "windows").toUpperCase() + " " + (sp.os_arch || "x86_64"))}</strong></div>
        <div class="about-sys-tile"><span>${this.esc(this.t("about_sys_ui"))}</span><strong>WebView2 / Aurora</strong></div>`;
    },

    wireDynamicSettingsPane(body) {
      this.enhanceRanges(body); this.enhanceSelects(body);
      const lp = document.getElementById("setLivePreviewCanvas");
      if (lp && window.STORM_VIEWPORT) window.STORM_VIEWPORT.mountPreview(lp);
      body.querySelectorAll("[data-bind]").forEach((el) => {
        const k = el.dataset.bind;
        el.addEventListener(el.type === "range" ? "input" : "change", () => {
          const val = el.type === "checkbox" ? el.checked : (el.type === "range" || el.type === "number" ? Number(el.value) : el.value);
          this.saveSettings({ [k]: val });
          if (k === "lang" || k === "language") this.openSettingsModal(this.activeSettingsTab);
        });
      });
      body.querySelectorAll("[data-pick-dir]").forEach((b) => {
        b.onclick = async () => {
          const res = await this.api("/api/dialog/open_folder", { method: "POST", body: "{}" }).catch(() => null);
          const p = res && (res.path || res.folder);
          if (p) { this.saveSettings({ [b.dataset.pickDir]: p }); const inp = body.querySelector(`[data-bind="${b.dataset.pickDir}"]`); if (inp) inp.value = p; }
        };
      });
      body.querySelectorAll("[data-hk-cap]").forEach((b) => {
        b.onclick = () => {
          const act = b.dataset.hkCap;
          body.querySelectorAll("[data-hk-cap]").forEach((x) => x.classList.remove("listening"));
          b.classList.add("listening"); b.textContent = this.t("hk_press_key");
          this._capturingHotkey = (combo) => {
            const hk = Object.assign({}, this.settings.hotkey_map || DEFAULT_HOTKEYS);
            hk[act] = combo;
            this.saveSettings({ hotkey_map: hk });
            b.classList.remove("listening"); b.textContent = combo;
          };
        };
      });
      document.getElementById("btnHkReset")?.addEventListener("click", () => {
        this.saveSettings({ hotkey_map: Object.assign({}, DEFAULT_HOTKEYS) });
        body.innerHTML = this.renderSettingsTab("hotkeys"); this.wireDynamicSettingsPane(body);
      });
    },

    renderSettingsTab(tab) {
      const s = this.settings;
      if (tab === "general") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_lang"))} ${this.hintBtn("hint_lang")}</label><select class="storm-select" data-bind="lang">${(window.STORM_LANGS || []).map((l) => `<option value="${l.code}" ${this.lang() === l.code ? "selected" : ""}>${this.esc(l.label)}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("set_region"))}</label><select class="storm-select" data-bind="region"><option value="auto" ${s.region === "auto" ? "selected" : ""}>Auto</option><option value="ntsc-u" ${s.region === "ntsc-u" ? "selected" : ""}>NTSC-U</option><option value="ntsc-j" ${s.region === "ntsc-j" ? "selected" : ""}>NTSC-J</option><option value="pal" ${s.region === "pal" ? "selected" : ""}>PAL</option></select></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="auto_fetch_metadata" ${s.auto_fetch_metadata ? "checked" : ""}/>${this.esc(this.t("set_auto_meta"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="check_updates" ${s.check_updates ? "checked" : ""}/>${this.esc(this.t("set_auto_update"))}</label></div>`;
      }
      if (tab === "appearance") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_theme"))}</label><select class="storm-select" data-bind="theme">${(window.STORM_THEMES || []).map((th) => `<option value="${th.id}" ${s.theme === th.id ? "selected" : ""}>${this.esc(th.label)}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("set_font"))}</label><select class="storm-select" data-bind="font">${(window.STORM_UI_FONTS || []).map((f) => `<option value="${f.id}" ${s.font === f.id ? "selected" : ""}>${this.esc(f.label)}</option>`).join("")}</select></div>
        </div>
        <div class="field-block"><label>${this.esc(this.t("set_accent"))}</label><div class="color-swatches">${(window.STORM_ACCENTS || []).map((a) => `<button class="swatch ${a.hex.toLowerCase() === String(s.accent || "").toLowerCase() ? "active" : ""}" data-set-acc="${a.hex}" style="background:${a.hex}" type="button"></button>`).join("")}</div></div>
        <div class="field-block"><label>${this.esc(this.t("set_ui_scale"))} (${Math.round((Number(s.ui_scale) || 1) * 100)}%)</label><input type="range" data-bind="ui_scale" min="0.8" max="1.3" step="0.05" value="${s.ui_scale || 1}"/></div>`;
      }
      if (tab === "video") {
        return `<div class="settings-live-preview"><canvas id="setLivePreviewCanvas" width="384" height="288"></canvas></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_shader"))}</label><select class="storm-select" data-bind="shader">${(window.STORM_SHADERS ? window.STORM_SHADERS.LIST : []).map((sh) => `<option value="${sh.id}" ${s.shader === sh.id ? "selected" : ""}>${this.esc(sh.name || sh.id)}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("set_aspect"))}</label><select class="storm-select" data-bind="aspect_mode"><option value="4:3" ${s.aspect_mode === "4:3" ? "selected" : ""}>4:3</option><option value="16:9" ${s.aspect_mode === "16:9" ? "selected" : ""}>16:9</option><option value="native" ${s.aspect_mode === "native" ? "selected" : ""}>Native</option><option value="stretch" ${s.aspect_mode === "stretch" ? "selected" : ""}>Stretch</option></select></div>
          <div class="field-block"><label>${this.esc(this.t("set_brightness"))}</label><input type="range" data-bind="brightness" min="0.5" max="1.6" step="0.02" value="${s.brightness}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_contrast"))}</label><input type="range" data-bind="contrast" min="0.5" max="1.6" step="0.02" value="${s.contrast}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_saturation"))}</label><input type="range" data-bind="saturation" min="0" max="2" step="0.05" value="${s.saturation}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_scanlines"))}</label><input type="range" data-bind="scan_strength" min="0" max="0.8" step="0.02" value="${s.scan_strength}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="integer_scale" ${s.integer_scale ? "checked" : ""}/>${this.esc(this.t("set_integer_scale"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="tv_calibration_background" ${s.tv_calibration_background ? "checked" : ""}/>${this.esc(this.t("set_tv_calib_bg"))}</label></div>`;
      }
      if (tab === "neural3d") {
        const nModes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.NEURAL_MODES) || [];
        const dModes = (window.STORM_NEURAL_DEPTH && window.STORM_NEURAL_DEPTH.DEPTH_MODES) || [];
        return `<div class="settings-live-preview"><canvas id="setLivePreviewCanvas" width="384" height="288"></canvas></div>
        <div class="settings-group-title">${this.esc(this.t("neural_title"))}</div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("neural_mode"))}</label><select class="storm-select" data-bind="neural_mode">${nModes.map((m) => `<option value="${m}" ${s.neural_mode === m ? "selected" : ""}>${this.esc(this.t("neural_" + m))}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("neural_sharpness"))}</label><input type="range" data-bind="neural_sharpness" min="0" max="1" step="0.05" value="${s.neural_sharpness}"/></div>
          <div class="field-block"><label>${this.esc(this.t("neural_denoise"))}</label><input type="range" data-bind="neural_denoise" min="0" max="1" step="0.05" value="${s.neural_denoise}"/></div>
          <div class="field-block"><label>${this.esc(this.t("neural_detail"))}</label><input type="range" data-bind="neural_detail" min="0" max="1" step="0.05" value="${s.neural_detail}"/></div>
        </div>
        <div class="settings-group-title">${this.esc(this.t("depth_title"))}</div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("depth_mode"))}</label><select class="storm-select" data-bind="depth3d_mode">${dModes.map((m) => `<option value="${m}" ${s.depth3d_mode === m ? "selected" : ""}>${this.esc(this.t("depth_" + m))}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("depth_strength"))}</label><input type="range" data-bind="depth3d_strength" min="0" max="1.5" step="0.05" value="${s.depth3d_strength}"/></div>
          <div class="field-block"><label>${this.esc(this.t("depth_conv"))}</label><input type="range" data-bind="depth3d_convergence" min="-1" max="1" step="0.05" value="${s.depth3d_convergence}"/></div>
          <div class="field-block"><label>${this.esc(this.t("depth_antighost"))}</label><input type="range" data-bind="depth3d_antighost" min="0" max="1" step="0.05" value="${s.depth3d_antighost}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="depth3d_swap_eyes" ${s.depth3d_swap_eyes ? "checked" : ""}/>${this.esc(this.t("depth_swap_eyes"))}</label></div>`;
      }
      if (tab === "audio") {
        return `<div class="field-block"><label>${this.esc(this.t("set_volume"))} (${s.volume}%)</label><input type="range" data-bind="volume" min="0" max="100" step="1" value="${s.volume}"/></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_sample_rate"))}</label><select class="storm-select" data-bind="sample_rate"><option value="44100" ${s.sample_rate === "44100" ? "selected" : ""}>44100 Hz</option><option value="48000" ${s.sample_rate === "48000" ? "selected" : ""}>48000 Hz</option></select></div>
          <div class="field-block"><label>${this.esc(this.t("set_latency"))} (${s.audio_latency} ms)</label><input type="range" data-bind="audio_latency" min="16" max="160" step="8" value="${s.audio_latency}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="muted" ${s.muted ? "checked" : ""}/>${this.esc(this.t("set_mute"))}</label></div>`;
      }
      if (tab === "controls") {
        return `<div class="check-row"><label><input type="checkbox" data-bind="show_pad" ${s.show_pad ? "checked" : ""}/>${this.esc(this.t("set_show_pad"))}</label></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_dpad_style"))}</label><select class="storm-select" data-bind="dpad_style"><option value="cross" ${s.dpad_style === "cross" ? "selected" : ""}>${this.esc(this.t("dpad_cross"))}</option><option value="stick" ${s.dpad_style === "stick" ? "selected" : ""}>${this.esc(this.t("dpad_stick"))}</option><option value="floating" ${s.dpad_style === "floating" ? "selected" : ""}>${this.esc(this.t("dpad_floating"))}</option></select></div>
          <div class="field-block"><label>${this.esc(this.t("set_turbo_hz"))} (${s.turbo_hz} Hz)</label><input type="range" data-bind="turbo_hz" min="5" max="30" step="1" value="${s.turbo_hz}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_overlay_opacity"))}</label><input type="range" data-bind="overlay_opacity" min="0.2" max="1" step="0.05" value="${s.overlay_opacity ?? 0.72}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_overlay_scale"))}</label><input type="range" data-bind="overlay_scale" min="0.6" max="1.5" step="0.05" value="${s.overlay_scale ?? 1.0}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="rumble" ${s.rumble ? "checked" : ""}/>${this.esc(this.t("set_rumble"))}</label></div>`;
      }
      if (tab === "emulation") {
        return `<div class="field-block"><label>${this.esc(this.t("set_bios"))}</label><div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="bios_path" value="${this.esc(s.bios_path)}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="bios_path" type="button">...</button></div></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("set_ff_speed"))} (${s.ff_speed}x)</label><input type="range" data-bind="ff_speed" min="2" max="8" step="1" value="${s.ff_speed}"/></div>
          <div class="field-block"><label>${this.esc(this.t("set_run_ahead"))} (${s.run_ahead})</label><input type="range" data-bind="run_ahead" min="0" max="4" step="1" value="${s.run_ahead}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="rewind_enabled" ${s.rewind_enabled ? "checked" : ""}/>${this.esc(this.t("set_rewind"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="auto_save_sram" ${s.auto_save_sram ? "checked" : ""}/>${this.esc(this.t("set_autosave"))}</label></div>`;
      }
      if (tab === "media") {
        return `<div class="settings-group-title">${this.esc(this.t("nav_screenshots"))}</div>
        <div class="field-block"><label>${this.esc(this.t("path_screenshots_dir"))}</label><div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="screenshots_dir" value="${this.esc(s.screenshots_dir || "")}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="screenshots_dir" type="button">...</button></div></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("media_format"))}</label><select class="storm-select" data-bind="screenshot_format"><option value="png" ${s.screenshot_format === "png" ? "selected" : ""}>PNG</option><option value="webp" ${s.screenshot_format === "webp" ? "selected" : ""}>WebP</option><option value="jpeg" ${s.screenshot_format === "jpeg" ? "selected" : ""}>JPEG</option></select></div>
          <div class="field-block"><label>${this.esc(this.t("media_quality"))} (${s.screenshot_quality}%)</label><input type="range" data-bind="screenshot_quality" min="40" max="100" step="2" value="${s.screenshot_quality || 92}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="screenshot_auto_game_folder" ${s.screenshot_auto_game_folder ? "checked" : ""}/>${this.esc(this.t("media_auto_folder"))}</label></div>
        <div class="settings-group-title">${this.esc(this.t("nav_videos"))}</div>
        <div class="field-block"><label>${this.esc(this.t("path_videos_dir"))}</label><div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="videos_dir" value="${this.esc(s.videos_dir || "")}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="videos_dir" type="button">...</button></div></div>
        <div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("media_format"))}</label><select class="storm-select" data-bind="video_format"><option value="webm_vp9" ${s.video_format === "webm_vp9" ? "selected" : ""}>WebM VP9</option><option value="webm_vp8" ${s.video_format === "webm_vp8" ? "selected" : ""}>WebM VP8</option><option value="mp4" ${s.video_format === "mp4" ? "selected" : ""}>MP4 (FFmpeg)</option></select></div>
          <div class="field-block"><label>FPS (${s.video_fps})</label><input type="range" data-bind="video_fps" min="24" max="60" step="6" value="${s.video_fps || 60}"/></div>
          <div class="field-block"><label>${this.esc(this.t("vid_bitrate"))} (${s.video_bitrate_mbps} Mbps)</label><input type="range" data-bind="video_bitrate_mbps" min="2" max="40" step="2" value="${s.video_bitrate_mbps || 12}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="video_record_audio" ${s.video_record_audio ? "checked" : ""}/>${this.esc(this.t("vid_rec_audio"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="video_auto_game_folder" ${s.video_auto_game_folder ? "checked" : ""}/>${this.esc(this.t("media_auto_folder"))}</label></div>`;
      }
      if (tab === "skins") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("skins3d_title"))}</label><select class="storm-select" data-bind="skin3d_id"><option value="none">${this.esc(this.t("opt_none"))}</option>${this.skins3d.map((k) => `<option value="${this.esc(k.id)}" ${s.skin3d_id === k.id ? "selected" : ""}>${this.esc(k.name || (k.platform + " - " + (k.style || "")))}</option>`).join("")}</select></div>
          <div class="field-block"><label>${this.esc(this.t("bezels_title"))}</label><select class="storm-select" data-bind="bezel_id"><option value="none">${this.esc(this.t("opt_none"))}</option>${this.bezels.map((b) => `<option value="${this.esc(b.id)}" ${s.bezel_id === b.id ? "selected" : ""}>${this.esc(b.name || b.id)}</option>`).join("")}</select></div>
        </div>`;
      }
      if (tab === "paths") {
        return ["roms_dir", "saves_dir", "states_dir", "screenshots_dir", "videos_dir", "cheats_dir"].map((k) => `<div class="field-block"><label>${this.esc(this.t("path_" + k))}</label><div style="display:flex;gap:8px"><input class="storm-input" style="flex:1" data-bind="${k}" value="${this.esc(s[k] || "")}"/><button class="btn-3d btn-sm btn-ghost" data-pick-dir="${k}" type="button">...</button></div></div>`).join("");
      }
      if (tab === "ra") {
        return `<div class="check-row"><label><input type="checkbox" data-bind="ra_hardcore" ${s.ra_hardcore ? "checked" : ""}/>${this.esc(this.t("ra_hardcore"))}</label>${this.hintBtn("hint_hardcore")}</div>
        <div class="check-row"><label><input type="checkbox" data-bind="ra_presence" ${s.ra_presence ? "checked" : ""}/>${this.esc(this.t("ra_presence"))}</label></div>
        <div class="check-row"><label><input type="checkbox" data-bind="ra_notify" ${s.ra_notify ? "checked" : ""}/>${this.esc(this.t("set_ra_notify"))}</label></div>`;
      }
      if (tab === "netplay") {
        return `<div class="form-grid-2">
          <div class="field-block"><label>${this.esc(this.t("np_nick"))}</label><input class="storm-input" data-bind="netplay_nick" value="${this.esc(s.netplay_nick)}"/></div>
          <div class="field-block"><label>${this.esc(this.t("np_port"))}</label><input class="storm-input" type="number" data-bind="netplay_port" value="${this.esc(s.netplay_port)}"/></div>
          <div class="field-block"><label>${this.esc(this.t("np_rollback"))} (${s.netplay_rollback})</label><input type="range" data-bind="netplay_rollback" min="0" max="8" step="1" value="${s.netplay_rollback}"/></div>
          <div class="field-block"><label>${this.esc(this.t("np_relay"))}</label><input class="storm-input" data-bind="netplay_relay" value="${this.esc(s.netplay_relay)}"/></div>
        </div>
        <div class="check-row"><label><input type="checkbox" data-bind="netplay_upnp" ${s.netplay_upnp ? "checked" : ""}/>${this.esc(this.t("np_upnp"))}</label></div>`;
      }
      if (tab === "hotkeys") {
        const hk = Object.assign({}, DEFAULT_HOTKEYS, s.hotkey_map || {});
        return `<div style="display:flex;justify-content:flex-end;margin-bottom:8px"><button class="btn-3d btn-ghost btn-sm" id="btnHkReset" type="button">${this.esc(this.t("hk_reset_defaults"))}</button></div>
        <div class="table-wrap" style="max-height:390px;overflow-y:auto"><table class="storm-table"><thead><tr><th>${this.esc(this.t("col_actions"))}</th><th>${this.esc(this.t("hk_key_col"))}</th></tr></thead>
          <tbody>${Object.keys(DEFAULT_HOTKEYS).map((k) => `<tr><td>${this.esc(this.t("hka_" + k))}</td><td><button class="btn-3d btn-ghost btn-xs hk-capture-btn" data-hk-cap="${k}" type="button">${this.esc(hk[k] || "-")}</button></td></tr>`).join("")}</tbody>
        </table></div>`;
      }
      const cleanVer = String(this.spec.version || "1.0.0").replace(/^[vV]+/, "");
      return `<div class="card" style="display:flex;flex-direction:column;gap:8px"><strong style="font-size:16px">${this.esc(this.spec.name)}</strong><span class="mono" style="color:var(--accent)">${this.esc(cleanVer)}</span><p style="font-size:12.5px;color:var(--muted)">${this.esc(this.t("about_desc"))}</p><div><button class="btn-3d btn-primary" id="btnAboutCheckUpd" type="button">${this.esc(this.t("upd_check"))}</button></div></div>`;
    },

    async checkUpdates(silent) {
      try {
        const info = await this.api("/api/updater/check", { method: "POST", body: "{}" });
        if (info && info.available) {
          this.updateInfo = info;
          const pill = document.getElementById("btnUpdatePill");
          if (pill) { pill.textContent = String(info.latest || "").replace(/^[vV]+/, ""); pill.classList.remove("hidden"); }
          if (!silent) this.openUpdateModal();
        } else if (!silent) this.toast(this.t("upd_up_to_date"), "info");
      } catch (_e) { if (!silent) this.toast(this.t("err_network"), "error"); }
    },
    openUpdateModal() {
      const info = this.updateInfo || { current: this.spec.version, latest: this.spec.version, notes: "", published_at: "" };
      const cur = String(info.current || this.spec.version || "1.0.0").replace(/^[vV]+/, "");
      const lat = String(info.latest || cur).replace(/^[vV]+/, "");
      let dateLbl = "";
      try { if (info.published_at) dateLbl = new Intl.DateTimeFormat(this.lang(), { year: "numeric", month: "short", day: "numeric" }).format(new Date(info.published_at)); } catch (_e) {}
      const relUrl = `https://github.com/ReiKatari/${encodeURIComponent(this.spec.gh_repo || "STORM")}/releases/tag/${encodeURIComponent(lat)}`;
      let mirror = "github";
      this.openModal(`<div class="storm-upd-head"><div class="storm-upd-icon-box">${ICON.dl}</div><div class="storm-upd-title-col"><h3>${this.esc(this.t("upd_title"))}</h3><span class="storm-upd-sub">${this.esc(this.spec.name)}</span></div></div>
        <div class="modal-body storm-upd-body">
          <div class="storm-upd-ver-card"><div class="storm-upd-ver-col"><span class="storm-upd-kicker">${this.esc(this.t("upd_current"))}</span><span class="storm-upd-ver">${this.esc(cur)}</span></div><div class="storm-upd-arrow">${ICON.arrow}</div><div class="storm-upd-ver-col right"><span class="storm-upd-kicker">${this.esc(this.t("upd_new"))}</span><span class="storm-upd-ver accent">${this.esc(lat)}</span></div></div>
          <div class="upd-meta-chips">${dateLbl ? `<span class="upd-chip">${this.esc(dateLbl)}</span>` : ""}<span class="upd-chip">win-x64</span></div>
          ${info.notes ? `<div class="upd-md">${this.esc(String(info.notes)).replace(/\n/g, "<br/>")}</div>` : ""}
          <div class="storm-upd-mirrors"><button class="storm-upd-mirror active" data-mir="github" type="button">GitHub</button><button class="storm-upd-mirror" data-mir="sgw" type="button">STORM GAMES WORLD</button></div>
          <div class="storm-upd-prog hidden" id="updProgWrap"><div class="storm-upd-prog-fill" id="updProgFill" style="width:0%"></div></div>
          <button class="btn-3d btn-primary full-width storm-upd-cta" id="btnUpdNow" type="button">${ICON.dl}<span>${this.esc(this.t("upd_now"))}</span></button>
          <div class="storm-upd-secondary">
            <button class="btn-3d btn-ghost" id="btnUpdLater" type="button">${this.esc(this.t("upd_later"))}</button>
            <button class="btn-3d btn-ghost" id="btnSkipUpdate" type="button">${this.esc(this.t("upd_skip"))}</button>
          </div>
          <button class="btn-3d btn-ghost btn-sm" id="btnOpenReleasePage" type="button">${this.esc(this.t("upd_open_page"))}</button>
        </div>`, "storm-upd-modal");
      document.querySelectorAll("[data-mir]").forEach((b) => { b.onclick = () => { mirror = b.dataset.mir; document.querySelectorAll("[data-mir]").forEach((x) => x.classList.toggle("active", x === b)); }; });
      document.getElementById("btnUpdNow").onclick = async () => {
        try {
          document.getElementById("updProgWrap")?.classList.remove("hidden");
          const pf = document.getElementById("updProgFill"); if (pf) pf.style.width = "35%";
          this.setBanner(true, this.t("downloading"), 0, 1);
          await this.api("/api/updater/download", { method: "POST", body: JSON.stringify({ mirror }) });
          if (pf) pf.style.width = "90%";
          await this.api("/api/updater/install", { method: "POST", body: "{}" });
          this.setBanner(false); this.closeModal();
        } catch (err) { this.setBanner(false); this.toast(err.message, "error"); }
      };
      document.getElementById("btnUpdLater").onclick = () => this.closeModal();
      document.getElementById("btnSkipUpdate").onclick = () => { try { localStorage.setItem("storm_skip_ver", lat); } catch (_e) {} this.closeModal(); };
      document.getElementById("btnOpenReleasePage").onclick = () => this.api("/api/open-url", { method: "POST", body: JSON.stringify({ url: relUrl }) }).catch(() => {});
    },

    fmtSize(bytes) {
      const b = Number(bytes) || 0; if (!b) return "-";
      if (b < 1024 * 1024) return (b / 1024).toFixed(0) + " KB";
      if (b < 1024 * 1024 * 1024) return (b / (1024 * 1024)).toFixed(1) + " MB";
      return (b / (1024 * 1024 * 1024)).toFixed(2) + " GB";
    },
    fmtHours(sec) {
      const s = Number(sec) || 0; if (!s) return "0m";
      if (s < 3600) return Math.max(1, Math.round(s / 60)) + "m";
      return (s / 3600).toFixed(1) + "h";
    }
  };

  window.STORM_APP = App;
  window.__STORM_APP__ = App;
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => App.boot());
  else App.boot();
})();
