/* STORM Unified Managers UI: Saves, Screenshots, Videos, Notes, Collections (50 Icons) */
(function () {
  "use strict";

  const M = {
    mediaFolder: { screenshots: "", videos: "" },
    mediaList: { screenshots: [], videos: [] },
    mediaFolders: { screenshots: [], videos: [] },
    lightbox: null,
    selectedNoteId: null,
    savesFilterGame: "all",
    notesSearch: "",

    /* ==================== 1. SAVES MANAGER (Item 6) ==================== */
    async renderSavesView(root, app) {
      let data = { saves: [], states_dir: "", saves_dir: "" };
      try {
        const q = this.savesFilterGame !== "all" ? `?game_id=${encodeURIComponent(this.savesFilterGame)}` : "";
        data = await app.api("/api/saves" + q);
      } catch (_e) {}
      const saves = data.saves || [];
      const games = app.library || [];

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${app.esc(app.t("nav_saves"))}</h1>
            <p class="page-sub">${app.esc(app.t("saves_sub"))}</p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost btn-sm" id="btnSavesReveal" type="button">${app.esc(app.t("btn_open_folder"))}</button>
            <button class="btn-3d btn-ghost btn-sm ${app.settings && app.settings.ra_hardcore ? "disabled" : ""}" id="btnSavesUndo" type="button" ${app.settings && app.settings.ra_hardcore ? `aria-disabled="true" title="${app.esc(app.t("ra_hc_blocked"))}"` : ""}>${app.esc(app.t("btn_undo_load"))}</button>
            ${app.state.running ? `<button class="btn-3d btn-primary btn-sm" id="btnSavesNewManual" type="button">${app.esc(app.t("btn_new_save"))}</button>` : ""}
          </div>
        </div>
        <div class="lib-toolbar" style="margin-bottom:14px">
          <select class="storm-select" id="savesGameFilter" style="width:240px">
            <option value="all">${app.esc(app.t("filter_all_games"))}</option>
            ${games.map((g) => `<option value="${app.esc(g.id)}" ${this.savesFilterGame === g.id ? "selected" : ""}>${app.esc(g.title)}</option>`).join("")}
          </select>
        </div>
        ${saves.length ? `<div class="saves-grid">${saves.map((sv) => {
          const thumb = sv.thumb_file ? `<img class="save-thumb" src="/api/saves/thumb/${encodeURIComponent(sv.thumb_file)}" alt="" onerror="this.style.opacity='0.2'"/>`
            : `<div class="save-thumb save-thumb-sram">${sv.kind === "sram" ? "SRAM" : "STATE"}</div>`;
          const badgeCls = sv.kind === "quick" ? "emerald" : (sv.kind === "sram" ? "amber" : "");
          return `<div class="card save-card">
            ${thumb}
            <div class="save-meta">
              <div style="display:flex;align-items:center;gap:6px;justify-content:space-between">
                <strong style="font-size:13px">${app.esc(sv.label)}</strong>
                <span class="sgw-pill ${badgeCls}">${app.esc(sv.kind.toUpperCase())}</span>
              </div>
              <div style="font-size:11.5px;color:var(--muted)">${app.esc(sv.game_title)}</div>
              <div style="font-size:11px;color:var(--muted)" class="tabular">${app.esc(app.fmtSize(sv.size_bytes))} - ${app.esc((sv.created_at || "").slice(0, 16).replace("T", " "))}</div>
              <div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:6px">
                ${sv.kind !== "sram" ? `<button class="btn-3d btn-primary btn-xs ${app.settings && app.settings.ra_hardcore ? "disabled" : ""}" data-sv-load="${app.esc(sv.file_name)}" type="button" ${app.settings && app.settings.ra_hardcore ? `aria-disabled="true" title="${app.esc(app.t("ra_hc_blocked"))}"` : ""}>${app.esc(app.t("hk_load"))}</button>` : ""}
                ${sv.kind !== "sram" ? `<button class="btn-3d btn-ghost btn-xs" data-sv-ren="${app.esc(sv.file_name)}" type="button">${app.esc(app.t("btn_rename"))}</button>` : ""}
                ${sv.kind !== "sram" ? `<button class="btn-3d btn-ghost btn-xs" data-sv-dup="${app.esc(sv.file_name)}" type="button">${app.esc(app.t("btn_duplicate"))}</button>` : ""}
                <button class="btn-3d btn-ghost btn-xs" data-sv-rev="${app.esc(sv.id)}" type="button">${app.esc(app.t("btn_reveal"))}</button>
                <button class="btn-3d btn-danger btn-xs" data-sv-del="${app.esc(sv.id)}" type="button">${app.esc(app.t("btn_delete"))}</button>
              </div>
            </div>
          </div>`;
        }).join("")}</div>` : `<div class="empty-state"><h2>${app.esc(app.t("saves_empty"))}</h2><p>${app.esc(app.t("saves_empty_d"))}</p></div>`}`;

      const gf = document.getElementById("savesGameFilter");
      if (gf) gf.onchange = () => { this.savesFilterGame = gf.value; this.renderSavesView(root, app); };
      const rv = document.getElementById("btnSavesReveal");
      if (rv) rv.onclick = () => app.api("/api/saves/reveal", { method: "POST", body: "{}" }).catch(() => {});
      const un = document.getElementById("btnSavesUndo");
      if (un) un.onclick = async () => {
        if (app.settings && app.settings.ra_hardcore) { app.toast(app.t("ra_hc_blocked"), "error"); return; }
        const r = await app.api("/api/saves/undo", { method: "POST", body: "{}" }).catch(() => null);
        app.toast(r && r.ok ? app.t("toast_saved") : app.t("saves_no_undo"), r && r.ok ? "success" : "info");
      };
      const nm = document.getElementById("btnSavesNewManual");
      if (nm) nm.onclick = async () => {
        const label = await app.modalPrompt(app.t("prompt_save_name"), "Checkpoint");
        if (!label) return;
        app.api("/api/saves/save", { method: "POST", body: JSON.stringify({ label }) })
          .then(() => { app.toast(app.t("toast_saved"), "success"); this.renderSavesView(root, app); })
          .catch((e) => app.toast(e.message, "error"));
      };
      root.querySelectorAll("[data-sv-load]").forEach((b) => {
        b.onclick = () => {
          if (app.settings && app.settings.ra_hardcore) { app.toast(app.t("ra_hc_blocked"), "error"); return; }
          app.api("/api/saves/load", { method: "POST", body: JSON.stringify({ file_name: b.dataset.svLoad }) })
            .then(() => app.toast(app.t("hk_load"), "success"))
            .catch((e) => app.toast(e.message, "error"));
        };
      });
      root.querySelectorAll("[data-sv-ren]").forEach((b) => {
        b.onclick = async () => {
          const l = await app.modalPrompt(app.t("btn_rename"), "");
          if (!l) return;
          app.api("/api/saves/rename", { method: "POST", body: JSON.stringify({ file_name: b.dataset.svRen, label: l }) })
            .then(() => this.renderSavesView(root, app));
        };
      });
      root.querySelectorAll("[data-sv-dup]").forEach((b) => {
        b.onclick = () => app.api("/api/saves/duplicate", { method: "POST", body: JSON.stringify({ file_name: b.dataset.svDup }) })
          .then(() => this.renderSavesView(root, app));
      });
      root.querySelectorAll("[data-sv-rev]").forEach((b) => {
        b.onclick = () => app.api("/api/saves/reveal", { method: "POST", body: JSON.stringify({ id: b.dataset.svRev }) });
      });
      root.querySelectorAll("[data-sv-del]").forEach((b) => {
        b.onclick = async () => {
          if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
          app.api("/api/saves/delete", { method: "POST", body: JSON.stringify({ id: b.dataset.svDel }) })
            .then(() => this.renderSavesView(root, app));
        };
      });
      app.enhanceSelects(root);
    },

    /* ==================== 2 & 3. SCREENSHOTS / VIDEOS MANAGER (Items 7, 8) ==================== */
    async renderMediaView(root, app, kind) {
      const folder = this.mediaFolder[kind] || "";
      let data = { root: "", folder: "", folders: [], items: [] };
      try {
        data = await app.api(`/api/media/${kind}?folder=${encodeURIComponent(folder)}`);
      } catch (_e) {}
      const items = data.items || [];
      const folders = data.folders || [];
      this.mediaList[kind] = items.filter((i) => !i.is_dir);
      this.mediaFolders[kind] = folders;
      const isVid = kind === "videos";

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${app.esc(app.t(isVid ? "nav_videos" : "nav_screenshots"))}</h1>
            <p class="page-sub">${app.esc(app.t(isVid ? "videos_sub" : "screenshots_sub"))} <span class="mono" style="opacity:0.75">/${app.esc(folder)}</span></p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost btn-sm" id="btnMediaNewFolder" type="button">+ ${app.esc(app.t("btn_new_folder"))}</button>
            <button class="btn-3d btn-ghost btn-sm" id="btnMediaRevealRoot" type="button">${app.esc(app.t("btn_open_folder"))}</button>
            <button class="btn-3d btn-ghost btn-sm" id="btnMediaSettings" type="button">${app.esc(app.t("settings_title"))}</button>
            ${!isVid && app.state.running ? `<button class="btn-3d btn-primary btn-sm" id="btnMediaSnapNow" type="button">${app.esc(app.t("hk_screenshot"))}</button>` : ""}
            ${isVid && app.state.running ? `<button class="btn-3d btn-primary btn-sm" id="btnMediaRecNow" type="button">${app.esc(app.t(window.STORM_RECORDER && window.STORM_RECORDER.active ? "rec_stop" : "rec_start"))}</button>` : ""}
          </div>
        </div>
        <div class="media-shell">
          <aside class="card media-folders">
            <div class="sidebar-section-head" style="margin-bottom:6px">${app.esc(app.t("media_folders"))}</div>
            <button class="folder-drop-item ${folder === "" ? "active" : ""}" data-folder="" type="button">${window.getStormIconSvg("folder")}<span>${app.esc(app.t("media_root"))}</span></button>
            ${folders.map((f) => `<div class="folder-row">
              <button class="folder-drop-item ${folder === f ? "active" : ""}" data-folder="${app.esc(f)}" type="button">${window.getStormIconSvg("folder")}<span>${app.esc(f)}</span></button>
              <button class="col-act-btn" data-fdel="${app.esc(f)}" title="${app.esc(app.t("btn_delete"))}" type="button">x</button>
            </div>`).join("")}
            <div style="font-size:10.5px;color:var(--muted);margin-top:10px">${app.esc(app.t("media_drag_hint"))}</div>
          </aside>
          <div class="media-main">
            ${items.length ? `<div class="media-grid">${items.map((it) => {
              if (it.is_dir) {
                return `<div class="card media-card folder-card" data-open-dir="${app.esc(it.rel_path)}" data-folder="${app.esc(it.rel_path)}">
                  <div class="media-thumb folder-thumb">${window.getStormIconSvg("folder")}</div>
                  <div class="media-name">${app.esc(it.name)}</div>
                </div>`;
              }
              const src = it.thumb_rel ? `/api/media/${kind}/file?rel=${encodeURIComponent(it.thumb_rel)}` : "";
              return `<div class="card media-card" draggable="true" data-rel="${app.esc(it.rel_path)}">
                <div class="media-thumb" data-open-media="${app.esc(it.rel_path)}">
                  ${src ? `<img src="${src}" alt="" loading="lazy"/>` : `<div class="save-thumb-sram">${isVid ? "VIDEO" : "IMG"}</div>`}
                  ${it.favorite ? `<span class="media-fav-dot">*</span>` : ""}
                </div>
                <div class="media-info">
                  <div class="media-name" title="${app.esc(it.name)}">${app.esc(it.name)}</div>
                  <div style="font-size:10.5px;color:var(--muted)" class="tabular">${app.esc(app.fmtSize(it.size_bytes))}</div>
                  ${it.tags.length ? `<div class="media-tags">${it.tags.map((t) => `<span class="sgw-pill">${app.esc(t)}</span>`).join("")}</div>` : ""}
                  <div style="display:flex;gap:4px;margin-top:4px;flex-wrap:wrap">
                    <button class="btn-3d btn-ghost btn-xs" data-mfav="${app.esc(it.rel_path)}" data-mfav-cur="${it.favorite ? 1 : 0}" type="button">${it.favorite ? "★" : "☆"}</button>
                    <button class="btn-3d btn-ghost btn-xs" data-mren="${app.esc(it.rel_path)}" type="button">${app.esc(app.t("btn_rename"))}</button>
                    <button class="btn-3d btn-ghost btn-xs" data-mtag="${app.esc(it.rel_path)}" type="button">${app.esc(app.t("btn_tag"))}</button>
                    <button class="btn-3d btn-danger btn-xs" data-mdel="${app.esc(it.rel_path)}" type="button">×</button>
                  </div>
                </div>
              </div>`;
            }).join("")}</div>` : `<div class="empty-state"><h2>${app.esc(app.t("media_empty"))}</h2><p>${app.esc(app.t(isVid ? "videos_sub" : "screenshots_sub"))}</p></div>`}
          </div>
        </div>`;

      // Folder clicks + Drag-and-Drop targets
      root.querySelectorAll("[data-folder]").forEach((el) => {
        el.onclick = (ev) => {
          if (ev.target.closest("[data-fdel]")) return;
          this.mediaFolder[kind] = el.dataset.folder;
          this.renderMediaView(root, app, kind);
        };
        el.ondragover = (ev) => { ev.preventDefault(); el.classList.add("drag-over"); };
        el.ondragleave = () => el.classList.remove("drag-over");
        el.ondrop = async (ev) => {
          ev.preventDefault();
          el.classList.remove("drag-over");
          const rel = ev.dataTransfer.getData("text/storm-media-rel");
          if (!rel) return;
          await app.api(`/api/media/${kind}/move`, {
            method: "POST",
            body: JSON.stringify({ rel_path: rel, target_folder: el.dataset.folder })
          }).catch((e) => app.toast(e.message, "error"));
          this.renderMediaView(root, app, kind);
        };
      });
      root.querySelectorAll("[data-open-dir]").forEach((el) => {
        el.ondblclick = () => { this.mediaFolder[kind] = el.dataset.openDir; this.renderMediaView(root, app, kind); };
      });
      root.querySelectorAll(".media-card[draggable='true']").forEach((el) => {
        el.ondragstart = (ev) => { ev.dataTransfer.setData("text/storm-media-rel", el.dataset.rel); };
      });
      root.querySelectorAll("[data-fdel]").forEach((b) => {
        b.onclick = async (ev) => {
          ev.stopPropagation();
          if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
          await app.api(`/api/media/${kind}/delete`, { method: "POST", body: JSON.stringify({ rel_path: b.dataset.fdel }) });
          if (this.mediaFolder[kind] === b.dataset.fdel) this.mediaFolder[kind] = "";
          this.renderMediaView(root, app, kind);
        };
      });
      root.querySelectorAll("[data-open-media]").forEach((el) => {
        el.onclick = () => this.openMediaViewer(app, kind, el.dataset.openMedia);
      });
      root.querySelectorAll("[data-mfav]").forEach((b) => {
        b.onclick = async () => {
          await app.api(`/api/media/${kind}/meta`, {
            method: "POST",
            body: JSON.stringify({ rel_path: b.dataset.mfav, favorite: b.dataset.mfavCur !== "1" })
          });
          this.renderMediaView(root, app, kind);
        };
      });
      root.querySelectorAll("[data-mren]").forEach((b) => {
        b.onclick = async () => {
          const nn = await app.modalPrompt(app.t("btn_rename"), b.dataset.mren.split("/").pop());
          if (!nn) return;
          await app.api(`/api/media/${kind}/rename`, { method: "POST", body: JSON.stringify({ rel_path: b.dataset.mren, new_name: nn }) })
            .catch((e) => app.toast(e.message, "error"));
          this.renderMediaView(root, app, kind);
        };
      });
      root.querySelectorAll("[data-mtag]").forEach((b) => {
        b.onclick = async () => {
          const item = this.mediaList[kind].find((i) => i.rel_path === b.dataset.mtag);
          const raw = await app.modalPrompt(app.t("prompt_tags"), item ? item.tags.join(", ") : "");
          if (raw === null) return;
          const tags = raw.split(",").map((s) => s.trim()).filter(Boolean);
          await app.api(`/api/media/${kind}/meta`, { method: "POST", body: JSON.stringify({ rel_path: b.dataset.mtag, tags }) });
          this.renderMediaView(root, app, kind);
        };
      });
      root.querySelectorAll("[data-mdel]").forEach((b) => {
        b.onclick = async () => {
          if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
          await app.api(`/api/media/${kind}/delete`, { method: "POST", body: JSON.stringify({ rel_path: b.dataset.mdel }) });
          this.renderMediaView(root, app, kind);
        };
      });

      const nf = document.getElementById("btnMediaNewFolder");
      if (nf) nf.onclick = async () => {
        const name = await app.modalPrompt(app.t("btn_new_folder"), "");
        if (!name) return;
        await app.api(`/api/media/${kind}/folder`, { method: "POST", body: JSON.stringify({ parent: folder, name }) });
        this.renderMediaView(root, app, kind);
      };
      const rr = document.getElementById("btnMediaRevealRoot");
      if (rr) rr.onclick = () => app.api(`/api/media/${kind}/reveal`, { method: "POST", body: "{}" });
      const ms = document.getElementById("btnMediaSettings");
      if (ms) ms.onclick = () => app.openSettingsModal("media");
      const sn = document.getElementById("btnMediaSnapNow");
      if (sn) sn.onclick = async () => {
        await app.captureScreenshot();
        this.renderMediaView(root, app, kind);
      };
      const rn = document.getElementById("btnMediaRecNow");
      if (rn && window.STORM_RECORDER) rn.onclick = () => {
        window.STORM_RECORDER.toggle(app);
        this.renderMediaView(root, app, kind);
      };
    },

    openMediaViewer(app, kind, relPath) {
      const list = this.mediaList[kind] || [];
      let idx = Math.max(0, list.findIndex((i) => i.rel_path === relPath));
      const isVid = kind === "videos";

      const render = () => {
        const item = list[idx];
        if (!item) return app.closeModal();
        const url = `/api/media/${kind}/file?rel=${encodeURIComponent(item.rel_path)}`;
        app.openModal(`<div class="modal-head"><h3>${app.esc(item.name)}</h3></div>
          <div class="modal-body" style="display:flex;flex-direction:column;align-items:center;gap:12px">
            ${isVid ? `<video id="mediaPlayerEl" src="${url}" controls autoplay style="max-width:100%;max-height:60vh;border-radius:10px;background:#000"></video>`
              : `<img id="mediaLightImg" src="${url}" style="max-width:100%;max-height:64vh;border-radius:10px;object-fit:contain"/>`}
            <div style="display:flex;gap:8px;flex-wrap:wrap;justify-content:center">
              <button class="btn-3d btn-ghost btn-sm" id="mvPrev" type="button">&lt; ${app.esc(app.t("btn_prev"))}</button>
              <button class="btn-3d btn-ghost btn-sm" id="mvNext" type="button">${app.esc(app.t("btn_next"))} &gt;</button>
              <button class="btn-3d btn-ghost btn-sm" id="mvReveal" type="button">${app.esc(app.t("btn_reveal"))}</button>
              ${isVid ? `<button class="btn-3d btn-primary btn-sm" id="mvExtractFrame" type="button">${app.esc(app.t("btn_extract_frame"))}</button>` : ""}
              ${!isVid && app.library.length ? `<button class="btn-3d btn-primary btn-sm" id="mvSetCover" type="button">${app.esc(app.t("btn_set_cover"))}</button>` : ""}
              <button class="btn-3d btn-danger btn-sm" id="mvDel" type="button">${app.esc(app.t("btn_delete"))}</button>
            </div>
          </div>
          <div class="modal-foot"><button class="btn-3d btn-ghost" id="mvClose" type="button">${app.esc(app.t("btn_close"))}</button></div>`, "modal-wide");

        document.getElementById("mvClose").onclick = () => app.closeModal();
        document.getElementById("mvPrev").onclick = () => { idx = (idx - 1 + list.length) % list.length; render(); };
        document.getElementById("mvNext").onclick = () => { idx = (idx + 1) % list.length; render(); };
        document.getElementById("mvReveal").onclick = () => app.api(`/api/media/${kind}/reveal`, { method: "POST", body: JSON.stringify({ rel_path: item.rel_path }) });
        document.getElementById("mvDel").onclick = async () => {
          if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
          await app.api(`/api/media/${kind}/delete`, { method: "POST", body: JSON.stringify({ rel_path: item.rel_path }) });
          list.splice(idx, 1);
          if (!list.length) { app.closeModal(); app.render(); } else { idx = idx % list.length; render(); }
        };
        const sc = document.getElementById("mvSetCover");
        if (sc) sc.onclick = async () => {
          const gid = item.game_id || (app.library[0] && app.library[0].id);
          if (!gid) return;
          await app.api("/api/media/screenshots/set_cover", { method: "POST", body: JSON.stringify({ rel_path: item.rel_path, game_id: gid }) });
          app.toast(app.t("toast_saved"), "success");
        };
        const ef = document.getElementById("mvExtractFrame");
        if (ef) ef.onclick = async () => {
          const v = document.getElementById("mediaPlayerEl");
          if (!v || !v.videoWidth) return;
          const c = document.createElement("canvas");
          c.width = v.videoWidth; c.height = v.videoHeight;
          c.getContext("2d").drawImage(v, 0, 0);
          await app.api("/api/media/screenshots/capture", {
            method: "POST",
            body: JSON.stringify({ game_id: item.game_id, game_title: item.game_title, mode: "processed", image_b64: c.toDataURL("image/png") })
          });
          app.toast(app.t("toast_saved"), "success");
        };
        const onKey = (ev) => {
          if (ev.key === "ArrowLeft") { ev.preventDefault(); idx = (idx - 1 + list.length) % list.length; render(); }
          else if (ev.key === "ArrowRight") { ev.preventDefault(); idx = (idx + 1) % list.length; render(); }
          else if (ev.key === "Escape") { ev.preventDefault(); app.closeModal(); }
        };
        document.addEventListener("keydown", onKey);
        app.modalCleanup = () => document.removeEventListener("keydown", onKey);
      };
      render();
    },

    /* ==================== 4. NOTES MANAGER (Item 9) ==================== */
    async renderNotesView(root, app) {
      let notes = [];
      try {
        const res = await app.api(`/api/notes?q=${encodeURIComponent(this.notesSearch)}`);
        notes = res.notes || [];
      } catch (_e) {}
      const colors = ["#8b5cf6", "#06b6d4", "#10b981", "#f59e0b", "#ef4444", "#ec4899"];

      root.innerHTML = `<div class="page-head">
          <div>
            <h1 class="page-title">${app.esc(app.t("nav_notes"))}</h1>
            <p class="page-sub">${app.esc(app.t("notes_sub"))}</p>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-3d btn-ghost btn-sm" id="btnNoteExport" type="button">${app.esc(app.t("btn_export_md"))}</button>
            <button class="btn-3d btn-primary btn-sm" id="btnNoteNew" type="button">+ ${app.esc(app.t("btn_new_note"))}</button>
          </div>
        </div>
        <div class="lib-toolbar" style="margin-bottom:14px">
          <div class="search-box"><svg viewBox="0 0 24 24" fill="var(--ico-cyan)" fill-opacity="0.18" stroke="var(--ico-cyan)" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg><input class="storm-input" id="noteSearch" type="text" placeholder="${app.esc(app.t("search_ph"))}" value="${app.esc(this.notesSearch)}"/></div>
        </div>
        ${notes.length ? `<div class="notes-grid">${notes.map((n) => `
          <div class="card note-card" style="border-top:3px solid ${app.esc(n.color || "#8b5cf6")}">
            <div style="display:flex;justify-content:space-between;align-items:center;gap:6px">
              <strong style="font-size:14px">${n.pinned ? "📌 " : ""}${app.esc(n.title || app.t("untitled"))}</strong>
              <div style="display:flex;gap:4px">
                <button class="btn-3d btn-ghost btn-xs" data-nedit="${app.esc(n.id)}" type="button">${app.esc(app.t("btn_edit"))}</button>
                <button class="btn-3d btn-danger btn-xs" data-ndel="${app.esc(n.id)}" type="button">×</button>
              </div>
            </div>
            ${n.game_title ? `<span class="sgw-pill emerald" style="align-self:flex-start">${app.esc(n.game_title)}</span>` : ""}
            <pre class="note-body">${app.esc(n.content)}</pre>
            ${n.tags.length ? `<div class="media-tags">${n.tags.map((t) => `<span class="sgw-pill">${app.esc(t)}</span>`).join("")}</div>` : ""}
          </div>`).join("")}</div>` : `<div class="empty-state"><h2>${app.esc(app.t("notes_empty"))}</h2><p>${app.esc(app.t("notes_sub"))}</p></div>`}`;

      const ns = document.getElementById("noteSearch");
      if (ns) ns.oninput = () => { this.notesSearch = ns.value; this.renderNotesView(root, app); };
      const ne = document.getElementById("btnNoteExport");
      if (ne) ne.onclick = async () => {
        try {
          const md = await app.api("/api/notes/export");
          const blob = new Blob([typeof md === "string" ? md : JSON.stringify(md, null, 2)], { type: "text/markdown;charset=utf-8" });
          const url = URL.createObjectURL(blob);
          const a = document.createElement("a");
          a.href = url;
          a.download = "storm_notes.md";
          document.body.appendChild(a);
          a.click();
          a.remove();
          setTimeout(() => URL.revokeObjectURL(url), 1000);
          app.toast(app.t("notes_exported"), "success");
        } catch (err) { app.toast(err.message, "error"); }
      };
      const nn = document.getElementById("btnNoteNew");
      if (nn) nn.onclick = () => this.openNoteEditor(app, { id: "", title: "", content: "", color: colors[0], pinned: false, tags: [], game_id: app.state.game_id || "", game_title: app.state.game_title || "" }, () => this.renderNotesView(root, app));
      root.querySelectorAll("[data-nedit]").forEach((b) => {
        b.onclick = () => {
          const found = notes.find((x) => x.id === b.dataset.nedit);
          if (found) this.openNoteEditor(app, found, () => this.renderNotesView(root, app));
        };
      });
      root.querySelectorAll("[data-ndel]").forEach((b) => {
        b.onclick = async () => {
          if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
          await app.api("/api/notes/delete", { method: "POST", body: JSON.stringify({ id: b.dataset.ndel }) });
          this.renderNotesView(root, app);
        };
      });
    },

    openNoteEditor(app, note, onDone) {
      const colors = ["#8b5cf6", "#06b6d4", "#10b981", "#f59e0b", "#ef4444", "#ec4899"];
      let pickedColor = note.color || colors[0];
      app.openModal(`<div class="modal-head"><h3>${app.esc(app.t(note.id ? "btn_edit" : "btn_new_note"))}</h3></div>
        <div class="modal-body" style="display:flex;flex-direction:column;gap:10px">
          <input class="storm-input" id="neTitle" placeholder="${app.esc(app.t("col_title"))}" value="${app.esc(note.title)}"/>
          <div class="form-grid-2">
            <select class="storm-select" id="neGame">
              <option value="">${app.esc(app.t("note_global"))}</option>
              ${(app.library || []).map((g) => `<option value="${app.esc(g.id)}" ${note.game_id === g.id ? "selected" : ""}>${app.esc(g.title)}</option>`).join("")}
            </select>
            <input class="storm-input" id="neTags" placeholder="${app.esc(app.t("prompt_tags"))}" value="${app.esc((note.tags || []).join(", "))}"/>
          </div>
          <div class="color-swatches">${colors.map((c) => `<button class="swatch ${pickedColor === c ? "active" : ""}" data-nc="${c}" style="background:${c}" type="button"></button>`).join("")}</div>
          <label class="check-row" style="padding:2px 0"><input type="checkbox" id="nePin" ${note.pinned ? "checked" : ""}/><span>${app.esc(app.t("note_pin"))}</span></label>
          <textarea class="storm-input" id="neContent" rows="8" style="resize:vertical;font-family:inherit">${app.esc(note.content)}</textarea>
        </div>
        <div class="modal-foot">
          <button class="btn-3d btn-primary" id="neSave" type="button">${app.esc(app.t("btn_save"))}</button>
          <button class="btn-3d btn-ghost" id="neCancel" type="button">${app.esc(app.t("btn_close"))}</button>
        </div>`);

      document.querySelectorAll("[data-nc]").forEach((sw) => {
        sw.onclick = () => {
          pickedColor = sw.dataset.nc;
          document.querySelectorAll("[data-nc]").forEach((x) => x.classList.toggle("active", x === sw));
        };
      });
      document.getElementById("neCancel").onclick = () => app.closeModal();
      document.getElementById("neSave").onclick = async () => {
        const gid = document.getElementById("neGame").value;
        const gObj = (app.library || []).find((x) => x.id === gid);
        await app.api("/api/notes", {
          method: "POST",
          body: JSON.stringify({
            id: note.id || "",
            title: document.getElementById("neTitle").value.trim(),
            content: document.getElementById("neContent").value,
            color: pickedColor,
            pinned: document.getElementById("nePin").checked,
            tags: document.getElementById("neTags").value.split(",").map((s) => s.trim()).filter(Boolean),
            game_id: gid || null,
            game_title: gObj ? gObj.title : ""
          })
        });
        app.closeModal();
        app.toast(app.t("toast_saved"), "success");
        if (onDone) onDone();
      };
    },

    /* ==================== 5. COLLECTIONS MODAL WITH 50 UNIQUE ICONS (Item 10) ==================== */
    openCollectionModal(app, col) {
      const existing = col || { id: "", name: "", description: "", icon_id: "star", color: "#8b5cf6", game_ids: [] };
      let iconId = existing.icon_id || "star";
      let color = existing.color || "#8b5cf6";
      const colors = ["#8b5cf6", "#06b6d4", "#10b981", "#f59e0b", "#ef4444", "#ec4899", "#3b82f6", "#e2e8f0"];
      const icons = window.STORM_ICONS_50 || [];

      app.openModal(`<div class="modal-head"><h3>${app.esc(app.t(existing.id ? "col_edit_title" : "col_new_title"))}</h3></div>
        <div class="modal-body" style="display:flex;flex-direction:column;gap:12px">
          <div class="form-grid-2">
            <div class="field-block"><label>${app.esc(app.t("col_name"))}</label><input class="storm-input" id="colName" value="${app.esc(existing.name)}"/></div>
            <div class="field-block"><label>${app.esc(app.t("set_accent"))}</label>
              <div class="color-swatches">${colors.map((c) => `<button class="swatch ${color === c ? "active" : ""}" data-cc="${c}" style="background:${c}" type="button"></button>`).join("")}</div>
            </div>
          </div>
          <div class="field-block"><label>${app.esc(app.t("col_desc"))}</label><input class="storm-input" id="colDesc" value="${app.esc(existing.description || "")}"/></div>
          <div class="field-block">
            <label>${app.esc(app.t("col_pick_icon"))} (${icons.length})</label>
            <div class="icons50-grid" id="icons50Grid">
              ${icons.map((ic) => `<button class="icon50-btn ${iconId === ic.id ? "active" : ""}" data-ic="${ic.id}" title="${app.esc(ic.name)}" type="button">${ic.svg}</button>`).join("")}
            </div>
          </div>
        </div>
        <div class="modal-foot">
          ${existing.id ? `<button class="btn-3d btn-danger" id="colDel" type="button">${app.esc(app.t("btn_delete"))}</button>` : ""}
          <button class="btn-3d btn-primary" id="colSave" type="button">${app.esc(app.t("btn_save"))}</button>
          <button class="btn-3d btn-ghost" id="colCancel" type="button">${app.esc(app.t("btn_close"))}</button>
        </div>`, "modal-wide");

      document.querySelectorAll("[data-ic]").forEach((b) => {
        b.onclick = () => {
          iconId = b.dataset.ic;
          document.querySelectorAll("[data-ic]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      document.querySelectorAll("[data-cc]").forEach((b) => {
        b.onclick = () => {
          color = b.dataset.cc;
          document.querySelectorAll("[data-cc]").forEach((x) => x.classList.toggle("active", x === b));
        };
      });
      document.getElementById("colCancel").onclick = () => app.closeModal();
      const cd = document.getElementById("colDel");
      if (cd) cd.onclick = async () => {
        if (!(await app.modalConfirm(app.t("btn_delete"), app.t("confirm_delete")))) return;
        const r = await app.api("/api/collections/delete", { method: "POST", body: JSON.stringify({ id: existing.id }) });
        app.collections = r.collections || [];
        if (app.nav === "col:" + existing.id) app.nav = "library";
        app.closeModal();
        app.renderSidebarCollections();
        app.render();
      };
      document.getElementById("colSave").onclick = async () => {
        const name = document.getElementById("colName").value.trim();
        if (!name) return;
        const r = await app.api("/api/collections", {
          method: "POST",
          body: JSON.stringify({
            id: existing.id || "",
            name,
            description: document.getElementById("colDesc").value.trim(),
            icon_id: iconId,
            color,
            game_ids: existing.game_ids || []
          })
        });
        app.collections = r.collections || [];
        app.closeModal();
        app.renderSidebarCollections();
        app.toast(app.t("toast_saved"), "success");
      };
    }
  };

  window.STORM_MANAGERS = M;
})();
