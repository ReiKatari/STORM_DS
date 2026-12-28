/* STORM In-Game Walkthrough Floating Overlay (SGW Parity - Wave 2)
 * Floating draggable & resizable window directly over live gameplay without pausing.
 * Auto-loads full guides, levels/chapters (lazy +12), bosses, secrets, cheats (1-click apply),
 * mods, manuals, and stage maps from STORM GAMES WORLD via local /api/walkthrough.
 * Strictly ASCII hyphen '-'.
 */
(function () {
  "use strict";

  const DEFAULT_PREFS = {
    x: null,
    y: null,
    w: 410,
    h: 540,
    opacity: 0.88,
    blur: true,
    fontSize: 13,
    tab: "guide",
    minimized: false
  };

  const WT = {
    app: null,
    visible: false,
    minimized: false,
    loading: false,
    loadingBatch: false,
    error: "",
    gameId: "",
    gameTitle: "",
    platform: "",
    data: null,
    progress: { chapters: [], secrets: [] },
    prefs: Object.assign({}, DEFAULT_PREFS),
    search: "",
    settingsOpen: false,
    expandedChapters: new Set(),
    _root: null,
    _pill: null,
    _saveTimer: null,

    t(key, fallback) {
      if (this.app && typeof this.app.t === "function") {
        const val = this.app.t(key);
        if (val && val !== key) return val;
      }
      return fallback || key;
    },

    esc(s) {
      return String(s == null ? "" : s)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
    },

    init(app) {
      this.app = app;
      this.loadLocalPrefs();
      this.ensureDom();
      this.applyPrefs();
    },

    loadLocalPrefs() {
      try {
        const raw = localStorage.getItem("storm_wt_prefs_v1");
        if (raw) {
          this.prefs = Object.assign({}, DEFAULT_PREFS, JSON.parse(raw));
          this.minimized = Boolean(this.prefs.minimized);
        }
      } catch (_e) {}
    },

    savePrefs() {
      try {
        this.prefs.minimized = this.minimized;
        localStorage.setItem("storm_wt_prefs_v1", JSON.stringify(this.prefs));
      } catch (_e) {}
      if (this.gameId && this.app) {
        clearTimeout(this._saveTimer);
        this._saveTimer = setTimeout(() => {
          this.app.api("/api/walkthrough/progress/" + encodeURIComponent(this.gameId), {
            method: "POST",
            body: JSON.stringify({
              chapters: this.progress.chapters,
              secrets: this.progress.secrets,
              prefs: this.prefs
            })
          }).catch(() => {});
        }, 250);
      }
    },

    ensureDom() {
      const stage = document.getElementById("playerStage") || document.body;
      let root = document.getElementById("walkthroughFloat");
      if (!root) {
        root = document.createElement("div");
        root.id = "walkthroughFloat";
        root.className = "wt-floating hidden";
        root.setAttribute("role", "dialog");
        root.setAttribute("aria-label", this.t("wt_title", "Walkthrough"));
        stage.appendChild(root);
      }
      let pill = document.getElementById("walkthroughPill");
      if (!pill) {
        pill = document.createElement("button");
        pill.id = "walkthroughPill";
        pill.type = "button";
        pill.className = "wt-pill hidden";
        stage.appendChild(pill);
      }
      this._root = root;
      this._pill = pill;
      this.wireDrag(pill, true);
    },

    async toggle(app, game) {
      this.app = app || this.app;
      this.ensureDom();
      if (this.visible && !this.minimized && (!game || game.title === this.gameTitle)) {
        this.hide();
        return;
      }
      if (this.visible && this.minimized) {
        this.minimized = false;
        this.applyPrefs();
        this.savePrefs();
        this.render();
        return;
      }
      const g = game || {
        id: (this.app && this.app.state && this.app.state.game_id) || "preview",
        title: (this.app && this.app.state && this.app.state.game_title) || (this.app && this.app.spec && this.app.spec.name) || "Game"
      };
      await this.open(this.app, g);
    },

    async open(app, game, forceRefresh) {
      this.app = app || this.app;
      this.ensureDom();
      const targetStage = document.getElementById("playerStage");
      const inPlayer = targetStage && !document.getElementById("playerShell")?.classList.contains("hidden");
      const desiredParent = inPlayer ? targetStage : document.body;
      if (this._root.parentElement !== desiredParent) desiredParent.appendChild(this._root);
      if (this._pill.parentElement !== desiredParent) desiredParent.appendChild(this._pill);

      const newTitle = String((game && game.title) || (this.app && this.app.state && this.app.state.game_title) || "").trim();
      const newId = String((game && game.id) || (this.app && this.app.state && this.app.state.game_id) || newTitle || "game");
      const plat = (this.app && this.app.spec && Array.isArray(this.app.spec.platforms) && this.app.spec.platforms[0]) || "NES";

      const changedGame = newTitle !== this.gameTitle || newId !== this.gameId;
      this.gameId = newId;
      this.gameTitle = newTitle;
      this.platform = plat;
      this.visible = true;
      this.minimized = false;
      this.error = "";
      if (changedGame) {
        this.data = null;
        this.expandedChapters.clear();
        this.search = "";
        this.progress = { chapters: [], secrets: [] };
      }
      this.applyPrefs();
      this.render();

      if (changedGame || !this.data || forceRefresh) {
        await this.loadProgress();
        await this.fetchGuide(Boolean(forceRefresh));
      }
    },

    hide() {
      this.visible = false;
      this.settingsOpen = false;
      if (this._root) this._root.classList.add("hidden");
      if (this._pill) this._pill.classList.add("hidden");
    },

    minimize() {
      this.minimized = true;
      this.settingsOpen = false;
      this.applyPrefs();
      this.savePrefs();
      this.renderPill();
    },

    async loadProgress() {
      if (!this.app || !this.gameId) return;
      try {
        const res = await this.app.api("/api/walkthrough/progress/" + encodeURIComponent(this.gameId));
        if (res && typeof res === "object") {
          this.progress = {
            chapters: Array.isArray(res.chapters) ? res.chapters : [],
            secrets: Array.isArray(res.secrets) ? res.secrets : []
          };
        }
      } catch (_e) {}
    },

    async fetchGuide(refresh) {
      if (!this.app || !this.gameTitle) return;
      this.loading = true;
      this.error = "";
      this.render();
      try {
        const qs = new URLSearchParams({
          title: this.gameTitle,
          platform: this.platform,
          game_id: this.gameId || "",
          refresh: refresh ? "1" : "0"
        });
        const res = await this.app.api("/api/walkthrough?" + qs.toString());
        if (res && typeof res === "object") {
          this.data = res;
          if (Array.isArray(res.chapters) && res.chapters.length > 0 && this.expandedChapters.size === 0) {
            this.expandedChapters.add(String(res.chapters[0].id || 0));
          }
          if (res.success === false && res.error) {
            this.error = String(res.error);
          }
        }
      } catch (err) {
        this.error = String((err && err.message) || err || this.t("err_network", "Network error"));
      } finally {
        this.loading = false;
        this.render();
      }
    },

    async loadChapter(wikiPage, btnEl) {
      if (!wikiPage || !this.app || !this.data) return;
      if (btnEl) { btnEl.disabled = true; btnEl.textContent = this.t("wt_loading", "Loading..."); }
      try {
        const qs = new URLSearchParams({
          chapter_page: wikiPage,
          title: this.gameTitle,
          platform: this.platform
        });
        const res = await this.app.api("/api/walkthrough/chapter?" + qs.toString());
        const content = (res && (res.content || (res.chapter && res.chapter.content))) || "";
        const chs = this.data.chapters || [];
        const hit = chs.find((c) => c.wikiPage === wikiPage);
        if (hit) {
          hit.content = content || hit.content || this.t("wt_empty_chapter", "Chapter content unavailable.");
          hit.loaded = true;
          this.expandedChapters.add(String(hit.id || chs.indexOf(hit)));
        }
      } catch (_e) {
        if (this.app) this.app.toast(this.t("err_network", "Network error"), "error");
      }
      this.render();
    },

    async loadBatchChapters(count) {
      if (!this.data || this.loadingBatch) return;
      const pending = (this.data.chapters || []).filter((c) => !c.loaded && c.wikiPage).slice(0, count || 12);
      if (!pending.length) return;
      this.loadingBatch = true;
      this.render();
      for (const ch of pending) {
        await this.loadChapter(ch.wikiPage, null);
      }
      this.loadingBatch = false;
      this.render();
    },

    snap(pos) {
      const parent = (this._root && this._root.parentElement) || document.body;
      const pw = parent.clientWidth || window.innerWidth;
      const ph = parent.clientHeight || window.innerHeight;
      const w = Math.min(this.prefs.w, Math.max(300, pw - 24));
      const h = Math.min(this.prefs.h, Math.max(300, ph - 24));
      this.prefs.w = w;
      this.prefs.h = h;
      if (pos === "left") { this.prefs.x = 12; this.prefs.y = 12; }
      else if (pos === "right") { this.prefs.x = Math.max(12, pw - w - 12); this.prefs.y = 12; }
      else if (pos === "center") { this.prefs.x = Math.round((pw - w) / 2); this.prefs.y = Math.round((ph - h) / 2); }
      else if (pos === "top") { this.prefs.x = Math.round((pw - w) / 2); this.prefs.y = 12; }
      else if (pos === "bottom") { this.prefs.x = Math.round((pw - w) / 2); this.prefs.y = Math.max(12, ph - h - 12); }
      this.applyPrefs();
      this.savePrefs();
    },

    applyPrefs() {
      if (!this._root || !this._pill) return;
      if (!this.visible) {
        this._root.classList.add("hidden");
        this._pill.classList.add("hidden");
        return;
      }
      if (this.minimized) {
        this._root.classList.add("hidden");
        this._pill.classList.remove("hidden");
        this.renderPill();
        return;
      }
      this._pill.classList.add("hidden");
      this._root.classList.remove("hidden");

      const parent = this._root.parentElement || document.body;
      const pw = parent.clientWidth || window.innerWidth;
      const ph = parent.clientHeight || window.innerHeight;
      const w = Math.max(290, Math.min(this.prefs.w || 410, pw - 16));
      const h = Math.max(260, Math.min(this.prefs.h || 540, ph - 16));
      let x = this.prefs.x == null ? Math.max(10, pw - w - 14) : this.prefs.x;
      let y = this.prefs.y == null ? 14 : this.prefs.y;
      x = Math.max(6, Math.min(x, Math.max(6, pw - w - 6)));
      y = Math.max(6, Math.min(y, Math.max(6, ph - h - 6)));

      this._root.style.width = w + "px";
      this._root.style.height = h + "px";
      this._root.style.left = x + "px";
      this._root.style.top = y + "px";
      this._root.style.setProperty("--wt-opacity", String(this.prefs.opacity ?? 0.88));
      this._root.style.setProperty("--wt-blur", this.prefs.blur ? "14px" : "0px");
      this._root.style.setProperty("--wt-font", (this.prefs.fontSize || 13) + "px");
      this._root.classList.toggle("wt-low-opacity", (this.prefs.opacity ?? 0.88) < 0.70);
    },

    renderPill() {
      if (!this._pill) return;
      const totalCh = (this.data && Array.isArray(this.data.chapters) ? this.data.chapters.length : 0);
      const doneCh = this.progress.chapters.length;
      const pct = totalCh > 0 ? ` ${doneCh}/${totalCh}` : "";
      this._pill.innerHTML = `<svg viewBox="0 0 24 24" fill="var(--ico-cyan)" fill-opacity="0.18" stroke="var(--ico-cyan)" stroke-width="2" width="15" height="15"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"/><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/></svg><span>${this.esc(this.t("wt_title", "Walkthrough"))}${this.esc(pct)}</span>`;
      this._pill.onclick = () => {
        if (this._pill.dataset.dragged === "1") { this._pill.dataset.dragged = "0"; return; }
        this.minimized = false;
        this.applyPrefs();
        this.savePrefs();
        this.render();
      };
    },

    wireDrag(handle, isPill) {
      if (!handle) return;
      let dragging = false, sx = 0, sy = 0, ox = 0, oy = 0, moved = false;
      const onDown = (ev) => {
        if (ev.button !== 0) return;
        if (!isPill && ev.target.closest("button,input,select")) return;
        const target = isPill ? handle : this._root;
        if (!target) return;
        dragging = true;
        moved = false;
        sx = ev.clientX;
        sy = ev.clientY;
        const rect = target.getBoundingClientRect();
        const pr = (target.parentElement || document.body).getBoundingClientRect();
        ox = rect.left - pr.left;
        oy = rect.top - pr.top;
        document.addEventListener("pointermove", onMove);
        document.addEventListener("pointerup", onUp);
        ev.preventDefault();
      };
      const onMove = (ev) => {
        if (!dragging) return;
        const dx = ev.clientX - sx;
        const dy = ev.clientY - sy;
        if (Math.abs(dx) > 3 || Math.abs(dy) > 3) moved = true;
        const target = isPill ? handle : this._root;
        const pr = (target.parentElement || document.body).getBoundingClientRect();
        const nx = Math.max(6, Math.min(ox + dx, pr.width - target.offsetWidth - 6));
        const ny = Math.max(6, Math.min(oy + dy, pr.height - target.offsetHeight - 6));
        target.style.left = nx + "px";
        target.style.top = ny + "px";
        target.style.right = "auto";
        target.style.bottom = "auto";
        if (!isPill) {
          this.prefs.x = Math.round(nx);
          this.prefs.y = Math.round(ny);
        }
      };
      const onUp = () => {
        dragging = false;
        document.removeEventListener("pointermove", onMove);
        document.removeEventListener("pointerup", onUp);
        if (isPill && moved) handle.dataset.dragged = "1";
        if (!isPill && moved) this.savePrefs();
      };
      handle.addEventListener("pointerdown", onDown);
    },

    wireResize(grip) {
      if (!grip) return;
      grip.addEventListener("pointerdown", (ev) => {
        if (ev.button !== 0 || !this._root) return;
        ev.preventDefault();
        ev.stopPropagation();
        const sx = ev.clientX, sy = ev.clientY;
        const sw = this._root.offsetWidth, sh = this._root.offsetHeight;
        const onMove = (mv) => {
          const nw = Math.max(300, Math.min(window.innerWidth - 20, sw + (mv.clientX - sx)));
          const nh = Math.max(280, Math.min(window.innerHeight - 20, sh + (mv.clientY - sy)));
          this.prefs.w = Math.round(nw);
          this.prefs.h = Math.round(nh);
          this._root.style.width = nw + "px";
          this._root.style.height = nh + "px";
        };
        const onUp = () => {
          document.removeEventListener("pointermove", onMove);
          document.removeEventListener("pointerup", onUp);
          this.savePrefs();
        };
        document.addEventListener("pointermove", onMove);
        document.addEventListener("pointerup", onUp);
      });
    },

    toggleCheck(kind, id) {
      const arr = this.progress[kind] || (this.progress[kind] = []);
      const sid = String(id);
      const idx = arr.indexOf(sid);
      if (idx >= 0) arr.splice(idx, 1);
      else arr.push(sid);
      this.savePrefs();
      this.render();
    },

    async applyCheatCode(title, code) {
      if (!this.app) return;
      if (this.data && this.data.raHardcore) {
        this.app.toast(this.t("wt_cheat_blocked_hc", "Cheats disabled in RetroAchievements Hardcore mode"), "error");
        return;
      }
      const gid = this.gameId || (this.app.state && this.app.state.game_id) || "default";
      try {
        const cur = await this.app.api("/api/cheats/" + encodeURIComponent(gid));
        const list = (cur && Array.isArray(cur.cheats)) ? cur.cheats.slice() : [];
        const existing = list.find((c) => String(c.code || "").trim().toUpperCase() === String(code).trim().toUpperCase());
        if (existing) {
          existing.enabled = true;
        } else {
          list.push({
            id: "wt_" + Date.now(),
            name: String(title || "SGW Code"),
            code: String(code || "").trim(),
            enabled: true
          });
        }
        await this.app.api("/api/cheats/" + encodeURIComponent(gid), {
          method: "POST",
          body: JSON.stringify({ cheats: list })
        });
        this.app.toast(this.t("wt_cheat_applied", "Cheat applied live"), "success");
      } catch (err) {
        this.app.toast(String(err.message || err), "error");
      }
    },

    renderSettingsPopover() {
      if (!this.settingsOpen) return "";
      const opPct = Math.round((this.prefs.opacity ?? 0.88) * 100);
      return `<div class="wt-settings-pop" id="wtSettingsPop">
        <div class="wt-sp-row">
          <span>${this.esc(this.t("wt_opacity", "Opacity"))}: <strong class="tabular">${opPct}%</strong></span>
          <div class="wt-sp-chips">
            <button type="button" data-wtop="0.45">45%</button>
            <button type="button" data-wtop="0.75">75%</button>
            <button type="button" data-wtop="0.95">95%</button>
          </div>
        </div>
        <input type="range" id="wtOpacityRange" min="25" max="100" step="1" value="${opPct}"/>
        <div class="wt-sp-row">
          <span>${this.esc(this.t("wt_font_size", "Font size"))}: <strong class="tabular">${this.prefs.fontSize || 13}px</strong></span>
          <div class="wt-sp-chips">
            <button type="button" id="wtFontMinus">A-</button>
            <button type="button" id="wtFontPlus">A+</button>
            <button type="button" id="wtBlurToggle" class="${this.prefs.blur ? "active" : ""}">${this.esc(this.t("wt_blur", "Blur"))}</button>
          </div>
        </div>
        <div class="wt-sp-row">
          <span>${this.esc(this.t("wt_position", "Position"))}</span>
          <div class="wt-sp-chips">
            <button type="button" data-wtsnap="left">L</button>
            <button type="button" data-wtsnap="center">C</button>
            <button type="button" data-wtsnap="right">R</button>
            <button type="button" data-wtsnap="top">T</button>
            <button type="button" data-wtsnap="bottom">B</button>
          </div>
        </div>
        <div class="wt-sp-row">
          <button type="button" class="btn-3d btn-ghost btn-xs" id="wtResetPrefs">${this.esc(this.t("wt_reset", "Reset"))}</button>
        </div>
      </div>`;
    },

    matchesSearch(obj) {
      const q = this.search.trim().toLowerCase();
      if (!q) return true;
      return JSON.stringify(obj || {}).toLowerCase().includes(q);
    },

    renderTabContent() {
      if (this.loading) {
        return `<div class="wt-empty"><div class="wt-spinner"></div><p>${this.esc(this.t("wt_loading_full", "Loading full walkthrough from STORM GAMES WORLD..."))}</p></div>`;
      }
      if (this.error && !this.data) {
        return `<div class="wt-empty"><p>${this.esc(this.error)}</p><button class="btn-3d btn-primary btn-sm" id="wtRetryBtn" type="button">${this.esc(this.t("btn_refresh", "Refresh"))}</button></div>`;
      }
      const d = this.data || {};
      const tab = this.prefs.tab || "guide";

      if (tab === "guide") {
        const chapters = (Array.isArray(d.chapters) ? d.chapters : []).filter((c) => this.matchesSearch(c));
        const maps = (Array.isArray(d.maps) ? d.maps : []).filter((m) => this.matchesSearch(m));
        const pendingCount = (Array.isArray(d.chapters) ? d.chapters : []).filter((c) => !c.loaded && c.wikiPage).length;
        const totalCh = Array.isArray(d.chapters) ? d.chapters.length : 0;
        const doneCh = this.progress.chapters.length;
        const pct = totalCh > 0 ? Math.round((doneCh / totalCh) * 100) : 0;
        let html = "";
        if (d.summary) {
          html += `<div class="wt-card"><div class="wt-card-kicker">${this.esc(d.sourceLabel || "STORM GAMES WORLD")}${d.cached ? " - cache" : ""}</div><p>${this.esc(d.summary)}</p></div>`;
        }
        if (Array.isArray(d.tips) && d.tips.length) {
          html += `<div class="wt-card"><strong>${this.esc(this.t("wt_tips", "Tips"))}</strong><ul class="wt-list">${d.tips.map((x) => `<li>${this.esc(x)}</li>`).join("")}</ul></div>`;
        }
        if (totalCh > 0) {
          html += `<div class="wt-prog-bar"><div class="wt-prog-meta"><span>${this.esc(this.t("wt_progress", "Progress"))}: ${doneCh}/${totalCh}</span><span class="tabular">${pct}%</span></div><div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div></div>`;
        }
        if (chapters.length) {
          html += chapters.map((ch, idx) => {
            const cid = String(ch.id || idx);
            const open = this.expandedChapters.has(cid);
            const done = this.progress.chapters.includes(cid);
            return `<div class="wt-acc ${open ? "open" : ""} ${done ? "done" : ""}">
              <div class="wt-acc-head" data-wtch="${this.esc(cid)}">
                <input type="checkbox" class="wt-chk" data-wtchk-ch="${this.esc(cid)}" ${done ? "checked" : ""}/>
                <span class="wt-acc-title">${ch.stage ? `<em class="wt-tag">${this.esc(ch.stage)}</em>` : ""}${this.esc(ch.title || ("Chapter " + (idx + 1)))}</span>
                <span class="wt-acc-caret">${open ? "-" : "+"}</span>
              </div>
              ${open ? `<div class="wt-acc-body">
                ${ch.loaded !== false && ch.content ? `<div class="wt-prose">${this.esc(ch.content).replace(/\n/g, "<br/>")}</div>` : ""}
                ${ch.bossTip ? `<div class="wt-boss-tip"><strong>${this.esc(this.t("wt_boss_tip", "Boss"))}:</strong> ${this.esc(ch.bossTip)}</div>` : ""}
                ${ch.loaded === false && ch.wikiPage ? `<button class="btn-3d btn-primary btn-xs" data-wtload="${this.esc(ch.wikiPage)}" type="button">${this.esc(this.t("wt_load_chapter", "Load chapter"))}</button>` : ""}
              </div>` : ""}
            </div>`;
          }).join("");
        } else if (!d.summary) {
          html += `<div class="wt-empty"><p>${this.esc(this.t("wt_no_guide", "No full walkthrough found yet."))}</p></div>`;
        }
        if (pendingCount > 0) {
          html += `<button class="btn-3d btn-ghost btn-sm full-width" id="wtLoadBatchBtn" type="button" ${this.loadingBatch ? "disabled" : ""}>${this.loadingBatch ? this.esc(this.t("wt_loading", "Loading...")) : this.esc(this.t("wt_load_more_12", "+12 chapters") + " (" + pendingCount + ")")}</button>`;
        }
        if (maps.length) {
          html += `<div class="wt-card"><strong>${this.esc(this.t("wt_maps", "Maps & Checkpoints"))}</strong>${maps.map((m) => `<div class="wt-map-item"><em class="wt-tag">${this.esc(m.stage || "")}</em> <strong>${this.esc(m.title || "")}</strong><p>${this.esc(m.desc || "")}</p></div>`).join("")}</div>`;
        }
        return html;
      }

      if (tab === "bosses") {
        const list = (Array.isArray(d.bosses) ? d.bosses : []).filter((b) => this.matchesSearch(b));
        if (!list.length) return `<div class="wt-empty"><p>${this.esc(this.t("wt_no_bosses", "No boss tactics found."))}</p></div>`;
        return list.map((b) => `<div class="wt-card">
          <div class="wt-card-head"><strong>${this.esc(b.name || "Boss")}</strong>${b.stage ? `<em class="wt-tag">${this.esc(b.stage)}</em>` : ""}</div>
          ${b.weakness ? `<div class="wt-weak"><strong>${this.esc(this.t("wt_weakness", "Weakness"))}:</strong> ${this.esc(b.weakness)}</div>` : ""}
          <p>${this.esc(b.tactics || "")}</p>
        </div>`).join("");
      }

      if (tab === "secrets") {
        const raw = Array.isArray(d.secrets) ? d.secrets : [];
        const list = raw.filter((s) => this.matchesSearch(s));
        if (!list.length) return `<div class="wt-empty"><p>${this.esc(this.t("wt_no_secrets", "No secrets found."))}</p></div>`;
        const pct = raw.length ? Math.round((this.progress.secrets.length / raw.length) * 100) : 0;
        return `<div class="wt-prog-bar"><div class="wt-prog-meta"><span>${this.esc(this.t("wt_found", "Found"))}: ${this.progress.secrets.length}/${raw.length}</span><span class="tabular">${pct}%</span></div><div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div></div>`
          + list.map((s, i) => {
            const sid = String(s.id || i);
            const found = this.progress.secrets.includes(sid);
            return `<div class="wt-card ${found ? "done" : ""}">
              <div class="wt-card-head">
                <label class="wt-chk-lbl"><input type="checkbox" class="wt-chk" data-wtchk-sec="${this.esc(sid)}" ${found ? "checked" : ""}/><strong>${this.esc(s.title || "Secret")}</strong></label>
                ${s.difficulty ? `<em class="wt-tag">${this.esc(s.difficulty)}</em>` : ""}
              </div>
              ${s.location ? `<p><strong>${this.esc(this.t("wt_location", "Location"))}:</strong> ${this.esc(s.location)}</p>` : ""}
              ${s.condition ? `<p><strong>${this.esc(this.t("wt_condition", "Condition"))}:</strong> ${this.esc(s.condition)}</p>` : ""}
              ${s.reward ? `<p><strong>${this.esc(this.t("wt_reward", "Reward"))}:</strong> ${this.esc(s.reward)}</p>` : ""}
            </div>`;
          }).join("");
      }

      if (tab === "codes") {
        const list = (Array.isArray(d.codes) ? d.codes : []).filter((c) => this.matchesSearch(c));
        if (!list.length) return `<div class="wt-empty"><p>${this.esc(this.t("wt_no_codes", "No cheat codes found."))}</p></div>`;
        const hcBanner = d.raHardcore ? `<div class="wt-hc-warn">${this.esc(this.t("wt_cheat_blocked_hc", "Cheats disabled in RetroAchievements Hardcore mode"))}</div>` : "";
        return hcBanner + list.map((c, i) => `<div class="wt-card">
          <div class="wt-card-head"><strong>${this.esc(c.title || "Code")}</strong>${c.type ? `<em class="wt-tag">${this.esc(c.type)}</em>` : ""}</div>
          <div class="wt-code-box mono">${this.esc(c.code || "")}</div>
          ${c.effect ? `<p>${this.esc(c.effect)}</p>` : ""}
          <div class="wt-code-actions">
            <button class="btn-3d btn-ghost btn-xs" data-wtcopy="${this.esc(c.code || "")}" type="button">${this.esc(this.t("wt_copy", "Copy"))}</button>
            <button class="btn-3d btn-primary btn-xs" data-wtapply="${i}" type="button" ${d.raHardcore ? "disabled" : ""}>${this.esc(this.t("wt_apply", "Apply"))}</button>
          </div>
        </div>`).join("");
      }

      if (tab === "mods") {
        const mods = (Array.isArray(d.mods) ? d.mods : []).filter((m) => this.matchesSearch(m));
        const manuals = (Array.isArray(d.manuals) ? d.manuals : []).filter((m) => this.matchesSearch(m));
        let html = "";
        if (d.retroachievementsUrl) {
          html += `<div class="wt-card"><div class="wt-card-head"><strong>RetroAchievements</strong><button class="btn-3d btn-ghost btn-xs" data-wturl="${this.esc(d.retroachievementsUrl)}" type="button">${this.esc(this.t("wt_open", "Open"))}</button></div></div>`;
        }
        if (mods.length) {
          html += `<div class="wt-card"><strong>${this.esc(this.t("wt_mods_list", "Mods, Hacks & Translations"))}</strong>`
            + mods.map((m) => `<div class="wt-mod-row"><div><strong>${this.esc(m.title || m.name || "Mod")}</strong>${m.author ? ` <small>${this.esc(m.author)}</small>` : ""}${m.description ? `<p>${this.esc(m.description)}</p>` : ""}</div>${m.url ? `<button class="btn-3d btn-ghost btn-xs" data-wturl="${this.esc(m.url)}" type="button">${this.esc(this.t("wt_open", "Open"))}</button>` : ""}</div>`).join("")
            + `</div>`;
        }
        if (manuals.length) {
          html += `<div class="wt-card"><strong>${this.esc(this.t("wt_manuals", "Manuals"))}</strong>`
            + manuals.map((m) => `<div class="wt-mod-row"><div><strong>${this.esc(m.title || "Manual")}</strong>${m.language ? ` <em class="wt-tag">${this.esc(m.language)}</em>` : ""}</div>${m.url ? `<button class="btn-3d btn-ghost btn-xs" data-wturl="${this.esc(m.url)}" type="button">${this.esc(this.t("wt_open", "Open"))}</button>` : ""}</div>`).join("")
            + `</div>`;
        }
        if (!html) return `<div class="wt-empty"><p>${this.esc(this.t("wt_no_mods", "No mods or manuals found."))}</p></div>`;
        return html;
      }
      return "";
    },

    render() {
      if (!this._root) return;
      if (!this.visible || this.minimized) { this.applyPrefs(); return; }
      const d = this.data || {};
      const tabs = [
        ["guide", this.t("wt_tab_guide", "Levels"), Array.isArray(d.chapters) ? d.chapters.length : 0],
        ["bosses", this.t("wt_tab_bosses", "Bosses"), Array.isArray(d.bosses) ? d.bosses.length : 0],
        ["secrets", this.t("wt_tab_secrets", "Secrets"), Array.isArray(d.secrets) ? d.secrets.length : 0],
        ["codes", this.t("wt_tab_codes", "Cheats"), Array.isArray(d.codes) ? d.codes.length : 0],
        ["mods", this.t("wt_tab_mods", "Mods"), (Array.isArray(d.mods) ? d.mods.length : 0) + (Array.isArray(d.manuals) ? d.manuals.length : 0)]
      ];
      this._root.innerHTML = `
        <div class="wt-head" id="wtDragHead">
          <div class="wt-head-title">
            <svg viewBox="0 0 24 24" fill="var(--ico-cyan)" fill-opacity="0.18" stroke="var(--ico-cyan)" stroke-width="2" width="15" height="15"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"/><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/></svg>
            <span>${this.esc(this.t("wt_title", "Walkthrough"))}</span>
            <small class="wt-game-sub">${this.esc(this.gameTitle || "")}</small>
          </div>
          <div class="wt-head-btns">
            <button type="button" id="wtBtnRefresh" title="${this.esc(this.t("btn_refresh", "Refresh"))}">&#x21bb;</button>
            <button type="button" id="wtBtnGear" title="${this.esc(this.t("settings_title", "Settings"))}">&#x2699;</button>
            <button type="button" id="wtBtnMin" title="${this.esc(this.t("tip_minimize", "Minimize"))}">_</button>
            <button type="button" id="wtBtnClose" title="${this.esc(this.t("btn_close", "Close"))}">x</button>
          </div>
        </div>
        ${this.renderSettingsPopover()}
        <div class="wt-search-wrap">
          <input type="text" class="storm-input wt-search" id="wtSearchInput" placeholder="${this.esc(this.t("wt_search_ph", "Search chapters, bosses, cheats..."))}" value="${this.esc(this.search)}"/>
        </div>
        <div class="wt-tabs">
          ${tabs.map(([id, label, cnt]) => `<button type="button" class="wt-tab ${this.prefs.tab === id ? "active" : ""}" data-wttab="${id}">${this.esc(label)}${cnt ? ` <span>${cnt}</span>` : ""}</button>`).join("")}
        </div>
        <div class="wt-body" id="wtBodyScroll">${this.renderTabContent()}</div>
        <div class="wt-resize-grip" id="wtResizeGrip"></div>`;

      this.wireDrag(document.getElementById("wtDragHead"), false);
      this.wireResize(document.getElementById("wtResizeGrip"));

      const bind = (id, fn) => { const el = document.getElementById(id); if (el) el.onclick = fn; };
      bind("wtBtnClose", () => this.hide());
      bind("wtBtnMin", () => this.minimize());
      bind("wtBtnRefresh", () => this.fetchGuide(true));
      bind("wtBtnGear", () => { this.settingsOpen = !this.settingsOpen; this.render(); });
      bind("wtRetryBtn", () => this.fetchGuide(true));
      bind("wtLoadBatchBtn", () => this.loadBatchChapters(12));

      const srch = document.getElementById("wtSearchInput");
      if (srch) {
        ["keydown", "keyup", "keypress"].forEach((evName) => srch.addEventListener(evName, (ev) => ev.stopPropagation()));
        srch.addEventListener("input", () => {
          this.search = srch.value;
          const b = document.getElementById("wtBodyScroll");
          if (b) { b.innerHTML = this.renderTabContent(); this.wireBodyHandlers(); }
        });
      }

      this._root.querySelectorAll("[data-wttab]").forEach((b) => {
        b.onclick = () => { this.prefs.tab = b.dataset.wttab; this.savePrefs(); this.render(); };
      });

      const opRange = document.getElementById("wtOpacityRange");
      if (opRange) opRange.oninput = () => { this.prefs.opacity = Number(opRange.value) / 100; this.applyPrefs(); this.savePrefs(); };
      this._root.querySelectorAll("[data-wtop]").forEach((b) => {
        b.onclick = () => { this.prefs.opacity = Number(b.dataset.wtop); this.applyPrefs(); this.savePrefs(); this.render(); };
      });
      this._root.querySelectorAll("[data-wtsnap]").forEach((b) => {
        b.onclick = () => { this.snap(b.dataset.wtsnap); };
      });
      bind("wtFontMinus", () => { this.prefs.fontSize = Math.max(11, (this.prefs.fontSize || 13) - 1); this.applyPrefs(); this.savePrefs(); this.render(); });
      bind("wtFontPlus", () => { this.prefs.fontSize = Math.min(18, (this.prefs.fontSize || 13) + 1); this.applyPrefs(); this.savePrefs(); this.render(); });
      bind("wtBlurToggle", () => { this.prefs.blur = !this.prefs.blur; this.applyPrefs(); this.savePrefs(); this.render(); });
      bind("wtResetPrefs", () => { this.prefs = Object.assign({}, DEFAULT_PREFS); this.applyPrefs(); this.savePrefs(); this.render(); });

      this.wireBodyHandlers();
      this.applyPrefs();
    },

    wireBodyHandlers() {
      if (!this._root) return;
      this._root.querySelectorAll("[data-wtch]").forEach((h) => {
        h.onclick = (ev) => {
          if (ev.target.closest("input")) return;
          const id = h.dataset.wtch;
          if (this.expandedChapters.has(id)) this.expandedChapters.delete(id);
          else this.expandedChapters.add(id);
          this.render();
        };
      });
      this._root.querySelectorAll("[data-wtchk-ch]").forEach((cb) => {
        cb.onchange = () => this.toggleCheck("chapters", cb.dataset.wtchkCh);
      });
      this._root.querySelectorAll("[data-wtchk-sec]").forEach((cb) => {
        cb.onchange = () => this.toggleCheck("secrets", cb.dataset.wtchkSec);
      });
      this._root.querySelectorAll("[data-wtload]").forEach((b) => {
        b.onclick = () => this.loadChapter(b.dataset.wtload, b);
      });
      this._root.querySelectorAll("[data-wtcopy]").forEach((b) => {
        b.onclick = () => {
          const code = b.dataset.wtcopy || "";
          if (navigator.clipboard) navigator.clipboard.writeText(code).catch(() => {});
          if (this.app) this.app.toast(this.t("wt_copied", "Copied"), "success");
        };
      });
      this._root.querySelectorAll("[data-wtapply]").forEach((b) => {
        b.onclick = () => {
          const list = ((this.data && this.data.codes) || []).filter((c) => this.matchesSearch(c));
          const c = list[Number(b.dataset.wtapply)];
          if (c) this.applyCheatCode(c.title, c.code);
        };
      });
      this._root.querySelectorAll("[data-wturl]").forEach((b) => {
        b.onclick = () => {
          const u = b.dataset.wturl;
          if (this.app && u) this.app.api("/api/open-url", { method: "POST", body: JSON.stringify({ url: u }) }).catch(() => {});
        };
      });
    }
  };

  window.STORM_WALKTHROUGH = WT;
})();
