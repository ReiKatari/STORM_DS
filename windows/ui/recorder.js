/* STORM Video Recorder (WebGL2 Canvas + Live /ws/audio_tap PCM -> MediaRecorder -> /api/media/videos/save) */
(function () {
  "use strict";

  const Recorder = {
    mediaRecorder: null,
    chunks: [],
    audioWs: null,
    audioCtx: null,
    destNode: null,
    nextPlayTime: 0,
    startedAt: 0,
    timerId: null,
    posterB64: "",
    active: false,

    async start(app) {
      if (this.active) return;
      const canvas = window.STORM_VIEWPORT ? window.STORM_VIEWPORT.canvas : document.getElementById("glCanvas");
      if (!canvas) {
        app.toast(app.t("rec_err_no_canvas"), "error");
        return;
      }
      const s = app.settings || {};
      const fps = Number(s.video_fps) || 60;
      const bitrate = (Number(s.video_bitrate_mbps) || 12) * 1000 * 1000;

      // Grab poster thumbnail at recording start
      try { this.posterB64 = canvas.toDataURL("image/png"); } catch (_e) { this.posterB64 = ""; }

      const vStream = canvas.captureStream(fps);
      const tracks = vStream.getVideoTracks().slice();

      // Optional live game audio tap via /ws/audio_tap
      if (s.video_record_audio !== false && app.token) {
        try {
          const actx = new (window.AudioContext || window.webkitAudioContext)({ sampleRate: 48000 });
          const dest = actx.createMediaStreamDestination();
          this.audioCtx = actx;
          this.destNode = dest;
          this.nextPlayTime = actx.currentTime;
          const proto = location.protocol === "https:" ? "wss:" : "ws:";
          const ws = new WebSocket(`${proto}//${location.host}/ws/audio_tap?token=${encodeURIComponent(app.token)}`);
          ws.binaryType = "arraybuffer";
          ws.onmessage = (ev) => {
            if (!(ev.data instanceof ArrayBuffer) || ev.data.byteLength < 4) return;
            const i16 = new Int16Array(ev.data);
            const frames = Math.floor(i16.length / 2);
            if (!frames || !this.audioCtx) return;
            const abuf = this.audioCtx.createBuffer(2, frames, 48000);
            const ch0 = abuf.getChannelData(0);
            const ch1 = abuf.getChannelData(1);
            for (let i = 0; i < frames; i++) {
              ch0[i] = i16[i * 2] / 32768;
              ch1[i] = i16[i * 2 + 1] / 32768;
            }
            const src = this.audioCtx.createBufferSource();
            src.buffer = abuf;
            src.connect(this.destNode);
            const t = Math.max(this.audioCtx.currentTime, this.nextPlayTime);
            src.start(t);
            this.nextPlayTime = t + abuf.duration;
          };
          this.audioWs = ws;
          dest.stream.getAudioTracks().forEach((t) => tracks.push(t));
        } catch (_e) {}
      }

      const combined = new MediaStream(tracks);
      const preferVp8 = s.video_format === "webm_vp8";
      const candidates = preferVp8
        ? ["video/webm;codecs=vp8,opus", "video/webm;codecs=vp8", "video/webm"]
        : ["video/webm;codecs=vp9,opus", "video/webm;codecs=vp8,opus", "video/webm"];
      const mimeType = candidates.find((m) => MediaRecorder.isTypeSupported(m)) || "";

      this.chunks = [];
      this.mediaRecorder = new MediaRecorder(combined, Object.assign({ videoBitsPerSecond: bitrate }, mimeType ? { mimeType } : {}));
      this.mediaRecorder.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) this.chunks.push(ev.data);
      };
      this.mediaRecorder.onstop = () => this.finishUpload(app);
      this.mediaRecorder.start(400);
      this.active = true;
      this.startedAt = performance.now();

      const pill = document.getElementById("recHudPill");
      if (pill) pill.classList.remove("hidden");
      this.timerId = setInterval(() => this.updateHud(), 250);
      app.toast(app.t("rec_started"), "info");
    },

    updateHud() {
      const el = document.getElementById("recHudTime");
      if (!el) return;
      const secs = Math.floor((performance.now() - this.startedAt) / 1000);
      const m = String(Math.floor(secs / 60)).padStart(2, "0");
      const s = String(secs % 60).padStart(2, "0");
      el.textContent = `${m}:${s}`;
    },

    stop() {
      if (!this.active) return;
      this.active = false;
      clearInterval(this.timerId);
      const pill = document.getElementById("recHudPill");
      if (pill) pill.classList.add("hidden");
      if (this.mediaRecorder && this.mediaRecorder.state !== "inactive") {
        this.mediaRecorder.stop();
      }
      if (this.audioWs) { try { this.audioWs.close(); } catch (_e) {} this.audioWs = null; }
      if (this.audioCtx) { try { this.audioCtx.close(); } catch (_e) {} this.audioCtx = null; }
    },

    toggle(app) {
      if (this.active) this.stop();
      else this.start(app);
    },

    async finishUpload(app) {
      try {
        const blob = new Blob(this.chunks, { type: "video/webm" });
        this.chunks = [];
        const dur = (performance.now() - this.startedAt) / 1000;
        const b64 = await new Promise((res, rej) => {
          const r = new FileReader();
          r.onload = () => res(String(r.result || ""));
          r.onerror = rej;
          r.readAsDataURL(blob);
        });
        await app.api("/api/media/videos/save", {
          method: "POST",
          body: JSON.stringify({
            game_id: app.state.game_id || "",
            game_title: app.state.game_title || "",
            duration_secs: dur,
            video_b64: b64,
            poster_b64: this.posterB64
          })
        });
        app.toast(app.t("rec_saved"), "success");
      } catch (err) {
        app.toast(String(err.message || err), "error");
      }
    }
  };

  window.STORM_RECORDER = Recorder;
})();
