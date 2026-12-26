/* STORM Unified Interactive Multilingual Visual Guide (Law #46) */
(function () {
  "use strict";

  const CHAPTERS = [
    {
      id: "library",
      titleKey: "guide_ch_library",
      img: "/guide/01_library.png",
      jumpNav: "library",
      jumpKey: "guide_jump_library",
      pins: [
        { n: 1, x: 10, y: 26, bx: 1, by: 12, bw: 16, bh: 44, tKey: "guide_l1_t", dKey: "guide_l1_d" },
        { n: 2, x: 48, y: 18, bx: 20, by: 14, bw: 56, bh: 9, tKey: "guide_l2_t", dKey: "guide_l2_d" },
        { n: 3, x: 88, y: 18, bx: 77, by: 14, bw: 21, bh: 9, tKey: "guide_l3_t", dKey: "guide_l3_d" },
        { n: 4, x: 9, y: 90, bx: 1, by: 84, bw: 16, bh: 14, tKey: "guide_l4_t", dKey: "guide_l4_d" }
      ]
    },
    {
      id: "gameplay",
      titleKey: "guide_ch_gameplay",
      img: "/guide/03_gameplay.png",
      jumpNav: "library",
      jumpKey: "guide_jump_gameplay",
      pins: [
        { n: 1, x: 50, y: 48, bx: 18, by: 14, bw: 64, bh: 68, tKey: "guide_g1_t", dKey: "guide_g1_d" },
        { n: 2, x: 50, y: 90, bx: 22, by: 84, bw: 56, bh: 12, tKey: "guide_g2_t", dKey: "guide_g2_d" },
        { n: 3, x: 84, y: 8, bx: 70, by: 3, bw: 28, bh: 10, tKey: "guide_g3_t", dKey: "guide_g3_d" },
        { n: 4, x: 16, y: 68, bx: 4, by: 48, bw: 24, bh: 38, tKey: "guide_g4_t", dKey: "guide_g4_d" }
      ]
    },
    {
      id: "sgw",
      titleKey: "guide_ch_sgw",
      img: "/guide/04_sgw.png",
      jumpNav: "sgw",
      jumpKey: "guide_jump_sgw",
      pins: [
        { n: 1, x: 46, y: 20, bx: 20, by: 14, bw: 54, bh: 11, tKey: "guide_w1_t", dKey: "guide_w1_d" },
        { n: 2, x: 84, y: 20, bx: 75, by: 14, bw: 22, bh: 11, tKey: "guide_w2_t", dKey: "guide_w2_d" },
        { n: 3, x: 48, y: 58, bx: 20, by: 30, bw: 76, bh: 54, tKey: "guide_w3_t", dKey: "guide_w3_d" },
        { n: 4, x: 50, y: 92, bx: 28, by: 86, bw: 44, bh: 10, tKey: "guide_w4_t", dKey: "guide_w4_d" }
      ]
    },
    {
      id: "skins",
      titleKey: "guide_ch_skins",
      img: "/guide/05_skins.png",
      jumpNav: "skins",
      jumpKey: "guide_jump_skins",
      pins: [
        { n: 1, x: 36, y: 34, bx: 20, by: 16, bw: 36, bh: 38, tKey: "guide_k1_t", dKey: "guide_k1_d" },
        { n: 2, x: 76, y: 34, bx: 58, by: 16, bw: 38, bh: 38, tKey: "guide_k2_t", dKey: "guide_k2_d" },
        { n: 3, x: 56, y: 74, bx: 20, by: 58, bw: 76, bh: 32, tKey: "guide_k3_t", dKey: "guide_k3_d" },
        { n: 4, x: 86, y: 12, bx: 74, by: 6, bw: 22, bh: 10, tKey: "guide_k4_t", dKey: "guide_k4_d" }
      ]
    },
    {
      id: "settings",
      titleKey: "guide_ch_settings",
      img: "/guide/02_settings.png",
      jumpAction: "settings",
      jumpKey: "guide_jump_settings",
      pins: [
        { n: 1, x: 48, y: 20, bx: 22, by: 14, bw: 56, bh: 11, tKey: "guide_s1_t", dKey: "guide_s1_d" },
        { n: 2, x: 38, y: 46, bx: 22, by: 28, bw: 34, bh: 38, tKey: "guide_s2_t", dKey: "guide_s2_d" },
        { n: 3, x: 70, y: 46, bx: 58, by: 28, bw: 22, bh: 38, tKey: "guide_s3_t", dKey: "guide_s3_d" },
        { n: 4, x: 76, y: 80, bx: 68, by: 72, bw: 12, bh: 14, tKey: "guide_s4_t", dKey: "guide_s4_d" }
      ]
    }
  ];

  const Guide = {
    chapterIdx: 0,
    pinIdx: 0,

    render(root, app) {
      const ch = CHAPTERS[this.chapterIdx] || CHAPTERS[0];
      const activePin = ch.pins[this.pinIdx] || ch.pins[0];
      const isRtl = document.documentElement.dir === "rtl";

      root.innerHTML = `<div class="guide-shell">
        <div class="page-head">
          <div>
            <h1 class="page-title">${app.esc(app.t("guide_title"))}</h1>
            <p class="page-sub">${app.esc(app.t("guide_sub"))}</p>
          </div>
          <button class="btn-3d btn-primary" id="btnGuideJump" type="button">${app.esc(app.t(ch.jumpKey))}</button>
        </div>

        <div class="guide-tabs">
          ${CHAPTERS.map((c, i) => `<button class="guide-tab ${i === this.chapterIdx ? "active" : ""}" data-gch="${i}" type="button">${app.esc(app.t(c.titleKey))}</button>`).join("")}
        </div>

        <div class="guide-grid">
          <div class="guide-shot-wrap">
            <img src="${ch.img}" alt="${app.esc(app.t(ch.titleKey))}" draggable="false" onerror="this.classList.add('guide-img-missing')"/>
            <div class="guide-shot-fallback hidden" id="guideShotFallback">
              <strong>${app.esc(app.t(ch.titleKey))}</strong>
              <span>${app.esc(ch.img)}</span>
            </div>
            ${ch.pins.map((p, i) => {
              const bx = isRtl ? 100 - p.bx - p.bw : p.bx;
              const px = isRtl ? 100 - p.x : p.x;
              return `<div class="guide-box ${i === this.pinIdx ? "active" : ""}" style="left:${bx}%;top:${p.by}%;width:${p.bw}%;height:${p.bh}%"></div>
                <button class="guide-pin ${i === this.pinIdx ? "active" : ""}" data-gpin="${i}" type="button" style="left:${px}%;top:${p.y}%" aria-label="${app.esc(app.t(p.tKey))}">${p.n}</button>`;
            }).join("")}
          </div>

          <div class="guide-steps">
            ${ch.pins.map((p, i) => `<div class="guide-step-card ${i === this.pinIdx ? "active" : ""}" data-gpin="${i}">
              <div class="guide-card-num">${p.n}</div>
              <div>
                <h4>${app.esc(app.t(p.tKey))}</h4>
                <p>${app.esc(app.t(p.dKey))}</p>
              </div>
            </div>`).join("")}
            <div class="guide-nav-row">
              <button class="btn-3d btn-sm btn-ghost" id="btnGuidePrev" type="button">${app.esc(app.t("guide_prev"))}</button>
              <span style="font-size:12px;color:var(--muted)" class="tabular">${activePin.n} / ${ch.pins.length}</span>
              <button class="btn-3d btn-sm btn-primary" id="btnGuideNext" type="button">${app.esc(app.t("guide_next"))}</button>
            </div>
          </div>
        </div>
      </div>`;

      const img = root.querySelector(".guide-shot-wrap img");
      const fb = document.getElementById("guideShotFallback");
      if (img && fb) {
        img.addEventListener("error", () => {
          img.style.display = "none";
          fb.classList.remove("hidden");
        });
      }

      root.querySelectorAll("[data-gch]").forEach((b) => {
        b.onclick = () => {
          this.chapterIdx = Number(b.dataset.gch);
          this.pinIdx = 0;
          this.render(root, app);
        };
      });
      root.querySelectorAll("[data-gpin]").forEach((el) => {
        el.onclick = () => {
          this.pinIdx = Number(el.dataset.gpin);
          this.render(root, app);
        };
      });
      const prev = document.getElementById("btnGuidePrev");
      if (prev) prev.onclick = () => {
        this.pinIdx = (this.pinIdx - 1 + ch.pins.length) % ch.pins.length;
        this.render(root, app);
      };
      const next = document.getElementById("btnGuideNext");
      if (next) next.onclick = () => {
        this.pinIdx = (this.pinIdx + 1) % ch.pins.length;
        this.render(root, app);
      };
      const jump = document.getElementById("btnGuideJump");
      if (jump) jump.onclick = () => {
        if (ch.jumpAction === "settings") app.openSettingsModal();
        else { app.nav = ch.jumpNav || "library"; app.render(); }
      };
    },

    step(delta, app) {
      const ch = CHAPTERS[this.chapterIdx] || CHAPTERS[0];
      this.pinIdx = (this.pinIdx + delta + ch.pins.length) % ch.pins.length;
      const root = document.getElementById("mainScroll");
      if (root) this.render(root, app);
    },

    setStep(idx, app) {
      const safe = Math.max(0, Math.min(CHAPTERS.length - 1, Number(idx) || 0));
      this.chapterIdx = safe;
      this.pinIdx = 0;
      const root = document.getElementById("mainScroll");
      if (root && app) this.render(root, app);
    }
  };

  window.STORM_GUIDE = Guide;
})();
