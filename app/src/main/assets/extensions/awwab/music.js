// Awwab music filter (content side). When the user has it on, the audio a page's player appends (copied by
// music-tap.js) goes to the app, which filters it on the phone a few seconds ahead of the playhead with
// DPDFNet (keeps voices, removes music) and sends it back. Here the video's own sound is silenced and the
// filtered audio is played in sync with it. When filtered audio isn't ready yet, the video waits (like
// buffering) rather than play the original. Nothing leaves the phone.
// Playback design proven in Awwab's prototype; ideas from Music Filter (Apache-2.0).
(() => {
  const APP = "awwab";
  const CONNECT = "awwab-music:connect";
  const OFF = "awwab-music:off";
  const ATTR = "data-awwab-ms";
  const SR = 48000;
  const XF = 960;           // each window's 20 ms fade-out tail overlaps the next one's fade-in
  const TICK_MS = 250;
  const HOLD_BELOW = 0.5;   // s of filtered audio ahead: less → the video waits
  const RESUME_AT = 3.0;    // s ready → it goes on (enough to absorb a slow first window)
  const MAX_RESUME = 9;     // s: the most cushion it will ask for after running dry
  const GIVE_UP_S = 30;     // waiting this long → stop trying (fall back to the video's own sound)
  const KEEP_BEHIND = 60;   // s of filtered audio kept behind the playhead (the app forgets after 50)
  const DRIFT = 0.25;       // s between the audio clock and the video before re-aligning
  const SCHEDULE_AHEAD = 20; // s of audio queued in Web Audio: keeps playing if Android throttles our timers
  const FADE = 0.02;        // s: queued audio is faded out, never cut, when it must stop (a cut clicks)
  const DRIFT_TICKS = 3;    // consecutive ticks over DRIFT before re-aligning: the video clock jumps, don't chase it
  const STALL_MS = 2000;    // the video's clock stuck this long while "playing": really buffering

  let cfg = null;
  const streams = new Map();   // SourceBuffer id → { id, ms, created, seenAt, chunks: Map(start → AudioBuffer), ready, err }
  const urls = new Map();      // MediaSource id → object URL
  let port = null;

  // Ask the app first; the tap queues meanwhile and drops everything when told the filter is off.
  browser.runtime.sendNativeMessage(APP, { type: "musicConfig" }).then((raw) => {
    cfg = typeof raw === "string" ? JSON.parse(raw) : raw;
    if (!cfg || !cfg.on) { window.postMessage({ type: OFF }, "*"); cfg = null; return; }
    start();
  }, () => window.postMessage({ type: OFF }, "*"));

  function start() {
    port = browser.runtime.connectNative(APP);
    port.onMessage.addListener(fromApp);
    port.onDisconnect.addListener(() => { port = null; for (const s of streams.values()) s.err = s.err || "app"; });
    const ch = new MessageChannel();
    ch.port1.onmessage = (e) => { try { fromTap(e.data); } catch (err) { log("tap message failed: " + err); } };
    window.postMessage({ type: CONNECT }, "*", [ch.port2]);
    log("started");
    setInterval(safeTick, TICK_MS);
    for (const t of ["play", "playing", "waiting", "loadedmetadata", "seeking", "pause", "ratechange", "emptied"]) document.addEventListener(t, onMediaEvent, true);
    for (const t of ["pointerdown", "touchend", "click", "keydown"]) document.addEventListener(t, onGesture, true);
    document.addEventListener("visibilitychange", () => {
      if (!document.hidden && ctx && ctx.state !== "running") ctx.resume().catch(() => {});
    });
  }

  const send = (m) => { try { if (port) port.postMessage(m); } catch (_) {} };
  const log = (msg) => send({ t: "log", msg: location.host + " " + msg });

  // ---- from the tap ----
  function fromTap(ev) {
    if (!ev) return;
    const id = String(ev.id);
    switch (ev.k) {
      case "url": urls.set(ev.ms, ev.url); break;
      case "sb": {
        const now = performance.now();
        streams.set(id, { id, ms: ev.ms, created: now, seenAt: now, chunks: new Map(), ready: false, err: null });
        send({ t: "sb", id, mime: ev.mime });
        log("tap: source buffer " + id + " " + ev.mime);
        break;
      }
      case "ap": if (streams.has(id)) send({ t: "ap", id, b: String(ev.b) }); break;
      case "ab": if (streams.has(id)) send({ t: "ab", id }); break;
      case "ct": if (streams.has(id)) send({ t: "ct", id, mime: ev.mime }); break;
      case "to": if (streams.has(id)) send({ t: "to", id, v: ev.v }); break;
    }
  }

  // ---- from the app ----
  function fromApp(m) {
    const s = streams.get(String(m.id));
    if (!s) return;
    if (m.t === "ready") { s.ready = true; log("stream " + s.id + " ready"); }
    else if (m.t === "err") { s.err = m.why || "error"; log("stream " + s.id + " error " + s.err); }
    else if (m.t === "win") addWindow(s, m.s, m.pcm).catch(() => {});
  }

  async function addWindow(s, start, pcm) {
    // Base64 → bytes natively where Gecko has it (no fetch round trip), then 16-bit little-endian → float.
    let u8;
    if (typeof Uint8Array.fromBase64 === "function") u8 = Uint8Array.fromBase64(pcm);
    else { const bin = atob(pcm); u8 = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u8[i] = bin.charCodeAt(i); }
    const n = u8.length >> 1;
    const i16 = new Int16Array(u8.buffer, u8.byteOffset, n); // Android is little-endian, as the app's PCM is
    const f = new Float32Array(n);
    for (let i = 0; i < n; i++) f[i] = i16[i] / 32768;
    const buf = ensureCtx().createBuffer(1, n, SR);
    buf.copyToChannel(f, 0);
    // A redo of a region (after seeking back) replaces the windows it covers.
    const end = start + n - XF;
    for (const k of [...s.chunks.keys()]) if (k >= start && k < end && k !== start) { s.chunks.delete(k); if (player) player.unschedule(s, k); }
    if (player) player.unschedule(s, start);
    s.chunks.set(start, buf);
    log("window " + (start / SR).toFixed(2) + " s +" + buf.duration.toFixed(2) + " s; playhead " + (player ? player.el.currentTime.toFixed(2) : "-") + " ctx " + ctx.state);
    s.ready = true;
    if (player) player.schedule();
  }

  /** Samples of filtered audio ready from position p (in samples), following windows that touch. */
  function covered(s, p) {
    const spans = [...s.chunks].map(([k, b]) => [k, k + b.length - XF]).sort((a, b) => a[0] - b[0]);
    const slack = 0.05 * SR; // a stream may start a few ms after 0
    let reach = p, found = false;
    for (const [a, b] of spans) if (a <= reach + slack && b > reach) { reach = b; found = true; }
    return found ? reach - p : 0;
  }

  // ---- audio graph ----
  let ctx = null;
  function ensureCtx() {
    if (!ctx) ctx = new AudioContext({ sampleRate: SR, latencyHint: "playback" });
    return ctx;
  }
  function onGesture() { if (ctx && ctx.state !== "running") ctx.resume().catch(() => {}); }

  const silenced = new WeakSet();
  const mutedByUs = new WeakSet();
  const gains = new WeakMap();
  const noticed = new WeakSet();
  /**
   * The element's own sound goes through a gain node: 0 while filtered audio plays, restored to its volume
   * when filtering can't be done. The source must stay connected: one nobody pulls stalls the video.
   */
  function silence(el) {
    if (silenced.has(el)) return;
    silenced.add(el);
    const c = ensureCtx();
    try {
      const gain = c.createGain();
      gain.gain.value = 0;
      gains.set(el, gain);
      c.createMediaElementSource(el).connect(gain).connect(c.destination);
    } catch (_) {
      el.muted = true; // the page routed it already: mute it instead
      mutedByUs.add(el);
    }
  }
  /** Fall back to the video's own sound when a stream can't be filtered. */
  function originalAudio(el, on) {
    const g = gains.get(el);
    if (g) g.gain.value = on ? (el.muted ? 0 : el.volume) : 0;
    if (on && mutedByUs.has(el)) { el.muted = false; mutedByUs.delete(el); }
  }

  // ---- which media element ----
  function msOf(el) {
    const tag = el.getAttribute(ATTR);
    if (tag) return Number(tag);
    const src = el.currentSrc || el.src;
    if (!src || !src.startsWith("blob:")) return null;
    for (const [ms, url] of urls) if (url === src) return ms;
    return null;
  }

  function streamsFor(el) {
    const ms = msOf(el);
    return ms == null ? [] : [...streams.values()].filter((s) => s.ms === ms);
  }

  /** The element to follow: the playing one fed by Media Source, else the one we're holding, else the biggest. */
  function pickMedia() {
    const all = [...document.querySelectorAll("video, audio")].filter((v) => streamsFor(v).length);
    const playing = all.find((v) => !v.paused && !v.ended);
    if (playing) return playing;
    if (player && player.held && player.el.isConnected) return player.el;
    let best = null, area = -1;
    for (const v of all) { const r = v.getBoundingClientRect(), a = r.width * r.height; if (a > area) { best = v; area = a; } }
    return best;
  }

  // ---- playing the filtered audio in sync ----
  let player = null;

  class Player {
    constructor(el) {
      this.el = el;
      this.streams = [];
      this.sources = new Map(); // "<stream id>:<start>" → { src: AudioBufferSourceNode, g: GainNode }
      this.driftTicks = 0; this.lates = 0; this.resumeAt = RESUME_AT;
      this.held = false; this.heldSince = 0; this.failed = false; this.key = "";
      this.originalAudio = false;
      this.anchor = null;       // { ctxT, mediaT, rate }: audio clock ↔ media time
      this.seeked = true;
      this.stalled = false;    // the video is buffering or dropping behind (a busy phone): no audio meanwhile
      this.lastT = -1; this.lastMoveAt = performance.now(); this.resyncs = 0;
      this.out = ensureCtx().createGain();
      this.out.connect(ctx.destination);
      silence(el);
      // The player's own volume and mute buttons still work: they move the filtered audio (or the fallback).
      this.volume = () => {
        const v = el.muted && !mutedByUs.has(el) ? 0 : el.volume;
        this.out.gain.value = v;
        if (this.originalAudio) { const g = gains.get(el); if (g) g.gain.value = v; }
      };
      this.volume();
      el.addEventListener("volumechange", this.volume);
    }

    /** The stream to play: one with audio at the playhead, else the newest. */
    current() {
      const p = this.el.currentTime * SR;
      return this.streams.find((s) => covered(s, p) > 0) ||
        this.streams.reduce((a, b) => (!a || b.created > a.created ? b : a), null);
    }

    /** Fade a queued source out over FADE and stop it (it may not have started yet: then it never plays). */
    fadeOut(e) {
      try {
        const t = ctx.currentTime;
        e.g.gain.cancelScheduledValues(t);
        e.g.gain.setValueAtTime(e.g.gain.value, t);
        e.g.gain.linearRampToValueAtTime(0, t + FADE);
        e.src.stop(t + FADE + 0.005);
      } catch (_) {}
    }

    stopAll() {
      for (const e of this.sources.values()) this.fadeOut(e);
      this.sources.clear();
      this.anchor = null;
    }

    unschedule(s, start) {
      const k = s.id + ":" + start, e = this.sources.get(k);
      if (e) { this.fadeOut(e); this.sources.delete(k); }
    }

    reanchor() {
      this.stopAll();
      this.anchor = { ctxT: ctx.currentTime, mediaT: this.el.currentTime, rate: this.el.playbackRate || 1 };
      this.schedule();
    }

    schedule() {
      const s = this.current();
      if (!s || !this.anchor || this.el.paused || ctx.state !== "running" || this.failed) return;
      const { ctxT, mediaT, rate } = this.anchor;
      const now = this.el.currentTime;
      const latency = (ctx.outputLatency || 0) + (ctx.baseLatency || 0);
      for (const [start, buf] of s.chunks) {
        const k = s.id + ":" + start;
        if (this.sources.has(k)) continue;
        const t0 = start / SR;
        if (t0 + buf.duration <= now || t0 > now + SCHEDULE_AHEAD) continue;
        const when = ctxT + (t0 - mediaT) / rate - latency;
        // Already played to its end (the video clock lags the audio clock a little): nothing left to play.
        if ((ctx.currentTime - when) * rate >= buf.duration) continue;
        const src = ctx.createBufferSource();
        src.buffer = buf;
        src.playbackRate.value = rate;
        const g = ctx.createGain();
        src.connect(g); g.connect(this.out);
        if (when >= ctx.currentTime) src.start(when);
        else {
          // Joining a window already under way: a short fade-in instead of a hard start in mid-wave.
          const t = ctx.currentTime;
          g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(1, t + 0.005);
          src.start(t, (t - when) * rate);
          if (t - when > 0.05) { this.lates++; log("late start " + k + " by " + ((t - when) * 1000).toFixed(0) + " ms (#" + this.lates + ")"); }
        }
        const e = { src, g };
        src.onended = () => { if (this.sources.get(k) === e) this.sources.delete(k); try { g.disconnect(); } catch (_) {} };
        this.sources.set(k, e);
      }
    }

    tick() {
      const el = this.el;
      this.streams = streamsFor(el);
      const ids = this.streams.map((s) => s.id);
      if (ids.length) send({ t: "ph", ids, time: el.currentTime, playing: !el.paused, seeked: this.seeked });
      this.seeked = false;
      const key = ids.join();
      if (key !== this.key) { // new source (an ad, the next video)
        this.key = key; this.stopAll(); this.failed = false; this.resumeAt = RESUME_AT;
        if (this.originalAudio) { this.originalAudio = false; originalAudio(el, false); }
      }

      const t = el.currentTime;
      for (const x of this.streams) for (const [k, b] of x.chunks) if (k / SR + b.duration < t - KEEP_BEHIND) x.chunks.delete(k);

      const s = this.current();
      if (!s) { this.release(); return; }
      if (s.err) { this.fail(s.err); return; }
      if (this.failed) return;

      const ahead = covered(s, t * SR) / SR;
      const end = isFinite(el.duration) ? el.duration - 0.25 : Infinity;
      const audioOk = ctx.state === "running";
      if (!el.paused && !this.held && (ahead < HOLD_BELOW || !audioOk) && t + ahead < end) {
        // Ran dry mid-stream: the filter is slower than this stretch needs, so next time wait for a bigger cushion.
        if (audioOk && t > 1) this.resumeAt = Math.min(MAX_RESUME, this.resumeAt + 2);
        this.held = true; this.heldSince = performance.now(); el.pause();
        log("hold (" + (!audioOk ? "audio " + ctx.state : "buffer thin") + ") at " + t.toFixed(2) + " ahead " + ahead.toFixed(2) + " audio " + ctx.state + " streams " + this.streams.map((x) => x.id + ":" + x.chunks.size).join());
      } else if (this.held && audioOk && (ahead >= this.resumeAt || t + ahead >= end)) {
        this.held = false; el.play().catch(() => {});
        log("resume at " + t.toFixed(2) + " ahead " + ahead.toFixed(2));
      }
      if (this.held && performance.now() - this.heldSince > GIVE_UP_S * 1000) { this.fail("slow"); return; }
      if (this.held) status(el, !audioOk ? cfg.text.tap : !s.ready ? cfg.text.loading : cfg.text.waiting);
      else status(null);

      if (el.paused) { if (this.sources.size) this.stopAll(); this.lastT = -1; this.lastMoveAt = performance.now(); return; }
      // A video that stopped moving while "playing" (buffering, or frames late on a busy phone): silence the
      // filtered audio until it moves again, instead of re-aligning to a frozen picture over and over. Time,
      // not a tick count: a fresh play or seek can leave currentTime unchanged for a couple of ticks.
      if (t !== this.lastT) this.lastMoveAt = performance.now();
      this.lastT = t;
      const frozen = this.stalled || performance.now() - this.lastMoveAt > STALL_MS;
      if (frozen) return; // a briefly frozen timecode (status bar, UI throttle) must not cut queued audio
      if (!this.anchor) { this.reanchor(); return; }
      const { ctxT, mediaT, rate } = this.anchor;
      const expected = mediaT + (ctx.currentTime - ctxT) * rate;
      const drift = expected - t;
      this.driftTicks = Math.abs(drift) > DRIFT ? this.driftTicks + 1 : 0;
      if (rate !== (el.playbackRate || 1) || this.driftTicks >= DRIFT_TICKS) {
        this.resyncs++; this.driftTicks = 0;
        log("resync #" + this.resyncs + " at " + t.toFixed(2) + " drift " + (drift * 1000).toFixed(0) + " ms");
        this.reanchor();
      } else this.schedule();
    }

    release() { if (this.held) { this.held = false; this.el.play().catch(() => {}); } status(null); }

    /** Can't filter this one: it goes on silent (the original never plays while the filter is on). */
    fail(why) {
      if (this.failed) return;
      log("FAIL " + why + " at " + this.el.currentTime.toFixed(2) + " audio " + ctx.state + " ready " + this.streams.map((x) => x.id + ":" + x.ready + ":" + x.chunks.size).join());
      this.stopAll();
      this.release();
      this.failed = true;
      this.originalAudio = true;
      originalAudio(this.el, true);
      notice(this.el, why === "codec" ? cfg.text.unsupported : cfg.text.failed);
    }

    onEvent(type) {
      if (type === "seeking" || type === "emptied") { this.stopAll(); this.seeked = true; this.lastMoveAt = performance.now(); }
      if (type === "waiting") { this.stalled = true; this.stopAll(); }
      if (type === "playing" || type === "seeking") { this.stalled = false; this.lastMoveAt = performance.now(); }
      if (type === "pause" && !this.held) this.stopAll();
      if ((type === "play" || type === "playing") && ctx.state !== "running") ctx.resume().catch(() => {});
      this.tick();
    }
  }

  /** Media without Media Source (a plain file) can't be filtered yet: it stays silent while the filter is on. */
  function silenceOthers() {
    for (const el of document.querySelectorAll("video, audio")) {
      if (el.paused || silenced.has(el) || streamsFor(el).length) continue;
      if (ctx.state !== "running") ctx.resume().catch(() => {});
      // No SourceBuffer to tap: keep the video's own sound rather than play it silent. Tell the user once.
      if (!(el.currentSrc || el.src || "").startsWith("blob:") && !el.getAttribute(ATTR) && !noticed.has(el)) {
        noticed.add(el); notice(el, cfg.text.plain);
      }
    }
  }

  function onMediaEvent(e) {
    const el = e.target;
    if (!el || typeof el.currentTime !== "number") return;
    safeTick();
    if (player && player.el === el) player.onEvent(e.type);
  }

  function safeTick() {
    try { tick(); } catch (err) { browser.runtime.sendNativeMessage(APP, { type: "log", msg: "music: " + err }).catch(() => {}); }
  }

  function tick() {
    if (!cfg) return;
    const el = pickMedia();
    if (el && (!player || player.el !== el)) {
      if (player) { player.stopAll(); player.release(); }
      player = new Player(el);
      log("following " + el.tagName + " src " + String(el.currentSrc || el.src).slice(0, 60) + " streams " + streamsFor(el).map((x) => x.id).join());
    }
    if (player) player.tick();
    silenceOthers();
    // A stream whose MediaSource no element plays any more, for a while: the app lets it go.
    const live = new Set([...document.querySelectorAll("video, audio")].map(msOf).filter((x) => x != null));
    const now = performance.now();
    for (const [id, s] of streams) {
      if (live.has(s.ms)) s.seenAt = now;
      else if (now - s.seenAt > 20000) { streams.delete(id); send({ t: "gone", id }); }
    }
  }

  // ---- a small status line over the video ----
  let pill = null, noticeUntil = 0;
  function pillAt(el, text) {
    if (!pill) {
      const host = document.createElement("div");
      host.style.cssText = "position:fixed;z-index:2147483647;pointer-events:none;left:0;top:0;";
      const p = document.createElement("div");
      p.style.cssText = "position:fixed;transform:translateX(-50%);max-width:90vw;padding:6px 14px;border-radius:16px;" +
        "background:rgba(20,40,30,.88);color:#fff;font:14px/1.4 system-ui,sans-serif;direction:rtl;text-align:center;";
      host.attachShadow({ mode: "closed" }).appendChild(p);
      pill = { host, p };
    }
    if (!pill.host.isConnected) (document.body || document.documentElement).appendChild(pill.host);
    const r = el.getBoundingClientRect();
    pill.p.textContent = text;
    pill.p.style.left = Math.max(60, Math.min(innerWidth - 60, r.left + r.width / 2)) + "px";
    pill.p.style.top = Math.max(8, Math.min(innerHeight - 48, r.top + 12)) + "px";
    pill.host.style.display = "";
  }
  /** While waiting: shown until cleared (null). A notice outlasts it for a few seconds. */
  function status(el, text) {
    if (performance.now() < noticeUntil) return;
    if (el && text) pillAt(el, text); else if (pill) pill.host.style.display = "none";
  }
  function notice(el, text) {
    noticeUntil = performance.now() + 5000;
    pillAt(el, text);
    setTimeout(() => { if (performance.now() >= noticeUntil && pill) pill.host.style.display = "none"; }, 5100);
  }
})();
