// Awwab image filter (content side). Images and videos are blurred by filter.css until checked.
// Each visible image is shrunk to at most 320px and sent to the app, which runs the models on the phone
// and answers "show", "blur" (tap to reveal) or "block". Nothing leaves the phone.
(() => {
  const APP = "awwab";
  const MIN = 48;          // smaller images (icons) are shown without a check
  const MAX_SIDE = 320;
  const PARALLEL = 3;
  const root = document.documentElement;

  let cfg = { holdS: 3000, holdP: 1500, text: "", locked: "" };
  let queue = [];
  let running = 0;
  const seen = new WeakMap(); // img → src it was checked for

  function mark(img, v) {
    img.dataset.aw = v;
    if (regionImgs.has(img) && v !== "region") { regionImgs.delete(img); drawRegions(); }
    if (v === "region") regionImgs.add(img);
  }

  // ---- person-area patches ----
  const regions = new WeakMap();   // img → [[x, y, w, h], …] as fractions of the picture
  const regionImgs = new Set();    // images currently showing patches
  let layer = null, drawQueued = false;

  /** Where the picture itself is drawn inside the <img> box (object-fit: cover / contain change it). */
  function pictureRect(img, r) {
    const nw = img.naturalWidth || r.width, nh = img.naturalHeight || r.height;
    const fit = getComputedStyle(img).objectFit;
    if (fit !== "cover" && fit !== "contain") return { x: r.left, y: r.top, w: r.width, h: r.height };
    const sc = fit === "cover" ? Math.max(r.width / nw, r.height / nh) : Math.min(r.width / nw, r.height / nh);
    const w = nw * sc, h = nh * sc;
    return { x: r.left + (r.width - w) / 2, y: r.top + (r.height - h) / 2, w, h };
  }

  function patchRects(img) {
    const r = img.getBoundingClientRect();
    if (!r.width || !r.height) return [];
    const p = pictureRect(img, r);
    return (regions.get(img) || []).map(([x, y, w, h]) => {
      const left = Math.max(r.left, p.x + x * p.w), top = Math.max(r.top, p.y + y * p.h);
      const right = Math.min(r.right, p.x + (x + w) * p.w), bottom = Math.min(r.bottom, p.y + (y + h) * p.h);
      return { left, top, width: right - left, height: bottom - top };
    }).filter((q) => q.width > 0 && q.height > 0);
  }

  /** Redraws all patches (cheap: a handful of divs), on scroll, resize and layout changes. */
  function drawRegions() {
    if (drawQueued) return;
    drawQueued = true;
    requestAnimationFrame(() => { drawQueued = false; drawNow(); });
  }

  /** Synchronous draw: used when an image switches to patches, so it never shows unpatched for a frame. */
  function drawNow() {
    {
      for (const img of regionImgs) if (!img.isConnected || img.dataset.aw !== "region") regionImgs.delete(img);
      if (!regionImgs.size) { if (layer) layer.replaceChildren(); return; }
      if (!layer || !layer.isConnected) { layer = document.createElement("div"); layer.id = "aw-layer"; root.appendChild(layer); }
      const frag = document.createDocumentFragment();
      for (const img of regionImgs) {
        for (const q of patchRects(img)) {
          if (q.top > innerHeight || q.top + q.height < 0) continue;
          // Cut away whatever of the page is on top (its bars, menus): the patch becomes the pieces left over.
          const pieces = subtract([{ left: q.left, top: q.top, right: q.left + q.width, bottom: q.top + q.height }], covers(img, q));
          for (const c of pieces) {
            const d = document.createElement("div");
            d.className = "aw-patch";
            Object.assign(d.style, { left: c.left + "px", top: c.top + "px", width: (c.right - c.left) + "px", height: (c.bottom - c.top) + "px" });
            if (pieces.length > 1) d.style.borderRadius = "0";
            frag.appendChild(d);
          }
        }
      }
      layer.replaceChildren(frag);
    }
  }

  /** The page's own things on top of a patch (a fixed header, a bottom bar, a search menu), as screen boxes:
   *  found by sampling points, each traced up to the block it belongs to. */
  function covers(img, q) {
    const found = new Set();
    const N = 3; // 16 points per patch: enough for bars and menus, cheap enough to run while scrolling
    for (let i = 0; i <= N; i++) {
      for (let j = 0; j <= N; j++) {
        const x = q.left + Math.min(q.width - 1, Math.max(1, (q.width * i) / N));
        const y = q.top + Math.min(q.height - 1, Math.max(1, (q.height * j) / N));
        let el = document.elementFromPoint(x, y);
        if (!el || el === img || img.contains(el) || el.contains(img) || el.closest("#aw-layer, #aw-hold, #aw-toast")) continue;
        // Part of the picture's own card (Facebook-style layers)? Then it isn't covering it.
        if (!coveredAt(img, { clientX: x, clientY: y })) continue;
        // Up to the whole block: stop before an ancestor that holds the picture or doesn't contain this box.
        for (let up = el.parentElement; up && !up.contains(img); up = up.parentElement) {
          const a = up.getBoundingClientRect(), b = el.getBoundingClientRect();
          if (a.left > b.left + 1 || a.top > b.top + 1 || a.right < b.right - 1 || a.bottom < b.bottom - 1) break;
          el = up;
        }
        found.add(el);
      }
    }
    return [...found].map((el) => el.getBoundingClientRect());
  }

  /** Boxes minus holes, as the boxes left over (slivers under 3px dropped). */
  function subtract(boxes, holes) {
    for (const h of holes) {
      const next = [];
      for (const b of boxes) {
        if (h.right <= b.left || h.left >= b.right || h.bottom <= b.top || h.top >= b.bottom) { next.push(b); continue; }
        const midTop = Math.max(b.top, h.top), midBottom = Math.min(b.bottom, h.bottom);
        next.push({ left: b.left, top: b.top, right: b.right, bottom: h.top });          // above
        next.push({ left: b.left, top: h.bottom, right: b.right, bottom: b.bottom });    // below
        next.push({ left: b.left, top: midTop, right: h.left, bottom: midBottom });      // left
        next.push({ left: h.right, top: midTop, right: b.right, bottom: midBottom });    // right
      }
      boxes = next.filter((b) => b.right - b.left >= 3 && b.bottom - b.top >= 3);
    }
    return boxes;
  }

  /** Is the point inside one of this image's patches? (Taps elsewhere on the picture work normally.) */
  function inPatch(img, p) {
    return patchRects(img).some((q) => p.clientX >= q.left && p.clientX <= q.left + q.width && p.clientY >= q.top && p.clientY <= q.top + q.height);
  }

  async function pixels(img) {
    const w = img.naturalWidth, h = img.naturalHeight;
    const s = Math.min(1, MAX_SIDE / Math.max(w, h));
    const c = document.createElement("canvas");
    c.width = Math.max(1, Math.round(w * s));
    c.height = Math.max(1, Math.round(h * s));
    const ctx = c.getContext("2d");
    ctx.fillStyle = "#fff"; // transparent images are judged on white, as most pages show them
    ctx.fillRect(0, 0, c.width, c.height);
    try {
      ctx.drawImage(img, 0, 0, c.width, c.height);
      return c.toDataURL("image/jpeg", 0.85); // throws if the canvas is cross-origin tainted
    } catch (_) {
      // Cross-origin image: the add-on may fetch it itself, then decode the copy.
      const res = await fetch(img.currentSrc || img.src, { credentials: "include" });
      const bmp = await createImageBitmap(await res.blob());
      ctx.fillRect(0, 0, c.width, c.height);
      ctx.drawImage(bmp, 0, 0, c.width, c.height);
      bmp.close && bmp.close();
      return c.toDataURL("image/jpeg", 0.85);
    }
  }

  async function check(img) {
    const src = img.currentSrc || img.src;
    if (!src) return;
    if (img.naturalWidth < MIN || img.naturalHeight < MIN) { mark(img, "ok"); return; }
    seen.set(img, src);
    try {
      const data = await pixels(img);
      const v = await browser.runtime.sendNativeMessage(APP, { type: "classify", key: src.slice(0, 2000), img: data });
      if (seen.get(img) !== src) return; // the image changed meanwhile
      if (v === "show") mark(img, "ok");
      else if (v === "block") mark(img, "block");
      else if (typeof v === "string" && v.startsWith("blur:r:")) {
        regions.set(img, v.slice(7).split(";").map((b) => b.split(",").map(Number)));
        img.dataset.awKind = "p";
        mark(img, "region");
        drawNow();
      } else { img.dataset.awKind = v === "blur:s" ? "s" : "p"; mark(img, "blur"); }
    } catch (_) {
      img.dataset.awKind = "p";
      mark(img, "blur"); // couldn't check: keep it blurred
    }
  }

  // ---- videos ----
  // The app follows the people in a playing video (about five frames a second, captured from the engine, since
  // pages can't read video frames on Android) and covers those of the target gender with patches it draws itself.
  // The page blurs the whole video until the app is ready, and while the page moves (the patches can't follow).
  // States (data-aw): none / "blur" = the page's blur; "track" = the app's patches; "ok" = empty player; "block".
  const VIDEO_EVERY = 400;
  let VIDEO_FILTER = true; // from the app's settings (filterConfig "video")
  const onScreen = new Set();
  const vstate = new WeakMap(); // video → { src, busy, blocked, empty }
  const vids = new WeakMap();   // video → short id for the app
  let vidSeq = 0, lastScroll = 0;
  const send = (m) => browser.runtime.sendNativeMessage(APP, m);
  const vid = (v) => { if (!vids.has(v)) vids.set(v, "v" + (++vidSeq)); return vids.get(v); };
  const still = () => performance.now() - lastScroll > 300;

  /** The video's area in the page view's device pixels (pinch zoom included). */
  function screenRect(v) {
    const r = v.getBoundingClientRect(), vv = window.visualViewport;
    const k = (vv ? vv.scale : 1) * devicePixelRatio, ox = vv ? vv.offsetLeft : 0, oy = vv ? vv.offsetTop : 0;
    return { x: Math.round((r.left - ox) * k), y: Math.round((r.top - oy) * k), w: Math.round(r.width * k), h: Math.round(r.height * k) };
  }

  /** Back to the page's own blur (instant); the app stops drawing patches until the page is still again. */
  function toBlur(v) {
    if (v.dataset.aw !== "track") return;
    mark(v, "blur");
    send({ type: "vtrack", id: vid(v), moving: true }).catch(() => {});
  }

  async function follow(v) {
    let st = vstate.get(v);
    if (!st) { st = {}; vstate.set(v, st); }
    const src = v.currentSrc || v.src || (v.srcObject ? "stream" : "");
    if (st.src !== src) {
      toBlur(v);
      Object.assign(st, { src, blocked: false, empty: false });
      delete v.dataset.aw;
    }
    if (v.dataset.aw === "revealed") { send({ type: "vstop", id: vid(v) }).catch(() => {}); return; }
    const hasFrames = v.readyState >= 2 && v.videoWidth;
    // An empty player (no picture, no poster) shows nothing: leave it usable, and blur it once it has frames.
    if (!hasFrames && !v.poster) { if (!v.dataset.aw || st.empty) { st.empty = true; mark(v, "ok"); } return; }
    if (st.empty) { st.empty = false; delete v.dataset.aw; }
    if (!hasFrames || st.busy || st.blocked || document.hidden || !still()) return;
    st.busy = true;
    try {
      const r = await send({ type: "vtrack", id: vid(v), playing: !v.paused && !v.ended, ...screenRect(v) });
      if (st.src !== src) return;
      if (r === "block") { st.blocked = true; mark(v, "block"); v.pause(); showStop(v); return; }
      if (r === "ready" && still() && !document.hidden && v.dataset.aw !== "track" && v.dataset.aw !== "revealed") mark(v, "track");
    } catch (_) {
    } finally { st.busy = false; }
  }

  // ---- a stopped video: never a dead end. Skipping ahead checks again from there; "back" leaves the page. ----
  let stopBox = null, stopVideo = null;
  function placeStop() {
    if (!stopBox || !stopVideo) return;
    if (!stopVideo.isConnected) { hideStop(); return; }
    const r = stopVideo.getBoundingClientRect();
    const left = Math.max(0, r.left), top = Math.max(0, r.top);
    const w = Math.max(0, Math.min(innerWidth, r.right) - left), h = Math.max(0, Math.min(innerHeight, r.bottom) - top);
    Object.assign(stopBox.style, { left: left + "px", top: top + "px", width: w + "px", height: h + "px", display: w < 40 || h < 40 ? "none" : "flex" });
  }
  function hideStop() { stopBox && stopBox.remove(); stopBox = null; stopVideo = null; }
  function showStop(v) {
    hideStop();
    stopVideo = v;
    stopBox = document.createElement("div");
    stopBox.id = "aw-vstop";
    const text = document.createElement("div");
    text.textContent = cfg.vstop || "";
    const row = document.createElement("div");
    row.className = "row";
    const skip = document.createElement("button");
    skip.textContent = cfg.vskip || "+10";
    skip.addEventListener("click", (e) => {
      e.preventDefault(); e.stopPropagation();
      const st = vstate.get(v) || {};
      st.blocked = false;
      hideStop();
      try { v.currentTime = Math.min(isFinite(v.duration) ? v.duration : Infinity, v.currentTime + 10); } catch (_) {}
      mark(v, "blur"); // the page's blur until the app has checked the new place
      send({ type: "vresume", id: vid(v) }).catch(() => {});
      v.play().catch(() => {});
      follow(v);
    });
    const back = document.createElement("button");
    back.className = "back";
    back.textContent = cfg.vback || "←";
    back.addEventListener("click", (e) => {
      e.preventDefault(); e.stopPropagation();
      if (history.length > 1) history.back(); else hideStop();
    });
    row.append(skip, back);
    stopBox.append(text, row);
    root.appendChild(stopBox);
    placeStop();
  }

  const videoSeen = new IntersectionObserver((entries) => {
    for (const e of entries) {
      const v = e.target;
      if (e.isIntersecting) { onScreen.add(v); follow(v); }
      else {
        onScreen.delete(v);
        if (v.dataset.aw === "track") mark(v, "blur");
        send({ type: "vstop", id: vid(v) }).catch(() => {});
      }
    }
  });

  function watchVideo(v) {
    if (vstate.has(v)) return;
    vstate.set(v, {});
    videoSeen.observe(v);
  }

  function startVideos() {
    for (const n of ["loadeddata", "seeked", "play", "pause"]) {
      document.addEventListener(n, (e) => {
        const v = e.target;
        if (v.tagName !== "VIDEO") return;
        const st = vstate.get(v);
        if (n === "play" && st && st.blocked) { v.pause(); return; }
        follow(v);
      }, true);
    }
    const moved = () => { lastScroll = performance.now(); for (const v of onScreen) toBlur(v); placeStop(); };
    window.addEventListener("scroll", moved, { capture: true, passive: true });
    if (window.visualViewport) { visualViewport.addEventListener("scroll", moved); visualViewport.addEventListener("resize", moved); }
    window.addEventListener("resize", moved);
    document.addEventListener("fullscreenchange", moved);
    // A hidden tab loses the app's patches: blur until it's followed again.
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) for (const v of onScreen) if (v.dataset.aw === "track") mark(v, "blur");
    });
    window.addEventListener("pagehide", () => send({ type: "vstop", id: "" }).catch(() => {}));
    setInterval(() => {
      if (document.hidden) return;
      for (const v of onScreen) {
        if (!v.isConnected) { onScreen.delete(v); send({ type: "vstop", id: vid(v) }).catch(() => {}); continue; }
        follow(v);
      }
    }, VIDEO_EVERY);
  }

  function pump() {
    while (running < PARALLEL && queue.length) {
      const img = queue.pop(); // newest first
      if (!img.isConnected) continue;
      running++;
      check(img).finally(() => { running--; pump(); });
    }
  }

  function want(img) {
    if (img.dataset.aw && seen.get(img) === (img.currentSrc || img.src)) return;
    if (!img.complete || !img.naturalWidth) {
      img.addEventListener("load", () => want(img), { once: true });
      img.addEventListener("error", () => mark(img, "ok"), { once: true });
      return;
    }
    if (!queue.includes(img)) queue.push(img);
    pump();
  }

  const visible = new IntersectionObserver((entries) => {
    for (const e of entries) if (e.isIntersecting) want(e.target);
  }, { rootMargin: "800px 0px" });

  function watch(img) {
    visible.observe(img);
  }

  function scan(node) {
    if (node.tagName === "IMG") watch(node);
    else if (node.tagName === "VIDEO") { if (VIDEO_FILTER) watchVideo(node); }
    else if (node.querySelectorAll) {
      node.querySelectorAll("img").forEach(watch);
      if (VIDEO_FILTER) node.querySelectorAll("video").forEach(watchVideo);
    }
  }

  /** The touch point of a pointer or touch event. */
  const point = (e) => (e.touches && e.touches[0]) || (e.changedTouches && e.changedTouches[0]) || e;
  let revealedWatcher = null;
  let debugCount = 0;
  /** Debug builds only (the app ignores it otherwise): what was under the finger, as tag names and states. */
  function debugLog(e, img) {
    if (debugCount++ > 30) return;
    const p = point(e);
    const stack = p.clientX == null ? [] : document.elementsFromPoint(p.clientX, p.clientY).slice(0, 6)
      .map((el) => el.tagName + (el.dataset && el.dataset.aw ? "[" + el.dataset.aw + "]" : "") + (getComputedStyle(el).pointerEvents === "none" ? "{pe:none}" : ""));
    browser.runtime.sendNativeMessage(APP, { type: "log", msg: `${e.type} target=${e.target && e.target.tagName} found=${img ? "yes" : "no"} stack=${stack.join(">")} blurred=${document.querySelectorAll('img[data-aw="blur"]').length}` }).catch(() => {});
  }
  let overlay = null;

  function reveal(img) {
    browser.runtime.sendNativeMessage(APP, { type: "reveal", kind: img.dataset.awKind || "p" }).then((ok) => {
      if (ok === true) {
        if (regionImgs.has(img)) img.dataset.awRegion = "1"; // so it can come back as patches
        mark(img, "revealed");
        revealedWatcher && revealedWatcher.observe(img);
      }
    }, () => {});
  }

  /** The hold ring over the visible part of the image; on small images the ring shrinks and the text is left out. */
  function showOverlay(img, text) {
    const r = img.getBoundingClientRect();
    overlay = document.createElement("div");
    overlay.id = "aw-hold";
    const left = Math.max(0, r.left), top = Math.max(0, r.top);
    const w = Math.max(0, Math.min(innerWidth, r.right) - left), h = Math.max(0, Math.min(innerHeight, r.bottom) - top);
    Object.assign(overlay.style, { left: left + "px", top: top + "px", width: w + "px", height: h + "px" });
    const size = Math.max(22, Math.min(64, Math.min(w, h) * 0.45));
    const ring = document.createElement("div");
    ring.className = "ring";
    const hole = Math.round(size * 0.39);
    Object.assign(ring.style, {
      width: size + "px", height: size + "px",
      mask: `radial-gradient(circle, transparent ${hole}px, #000 ${hole + 1}px)`,
      webkitMask: `radial-gradient(circle, transparent ${hole}px, #000 ${hole + 1}px)`,
    });
    overlay.append(ring);
    if (w >= 180 && h >= 150) {
      const label = document.createElement("div");
      label.textContent = text;
      overlay.append(label);
    }
    root.appendChild(overlay);
    return ring;
  }

  let toastTimer = 0;
  /** One short message at the bottom of the screen (never over the page content, never stacking). */
  function toast(text) {
    let t = document.getElementById("aw-toast");
    if (!t) { t = document.createElement("div"); t.id = "aw-toast"; root.appendChild(t); }
    t.textContent = text;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.remove(), 2000);
  }

  function hideOverlay() { overlay && overlay.remove(); overlay = null; }

  /** Hold for the configured time to reveal; moving, lifting or scrolling cancels. */
  function hold(img, down) {
    const ms = img.dataset.awKind === "s" ? cfg.holdS : cfg.holdP;
    if (ms < 0) { toast(cfg.locked); return; } // strict: not revealable
    if (ms === 0) { reveal(img); return; }
    toBlur(img); // the ring is drawn by the page, so it must not be under the app's cover
    hideOverlay();
    const ring = showOverlay(img, cfg.text);
    const t0 = performance.now();
    let raf = 0, done = false;
    const sx = window.scrollX, sy = window.scrollY;
    const ends = ["pointerup", "pointercancel", "touchend", "touchcancel", "scroll", "blur"];
    const stop = () => {
      cancelAnimationFrame(raf); clearTimeout(safety); hideOverlay();
      for (const n of ends) removeEventListener(n, stop, true);
      removeEventListener("pointermove", move, true); removeEventListener("touchmove", move, true);
    };
    // Any movement (or the page scrolling) cancels: a hold must be still.
    const move = (e) => {
      const p = e.touches ? e.touches[0] : e;
      if (Math.hypot(p.clientX - down.clientX, p.clientY - down.clientY) > 14) stop();
    };
    for (const n of ends) addEventListener(n, stop, true);
    addEventListener("pointermove", move, true); addEventListener("touchmove", move, { capture: true, passive: true });
    const safety = setTimeout(stop, ms + 1500);
    const tick = () => {
      if (window.scrollX !== sx || window.scrollY !== sy) { stop(); return; }
      const p = Math.min(1, (performance.now() - t0) / ms);
      ring.style.background = `conic-gradient(#8fcdae ${p * 360}deg, rgba(255,255,255,0.25) 0)`;
      if (p >= 1 && !done) { done = true; stop(); reveal(img); return; }
      raf = requestAnimationFrame(tick);
    };
    tick();
  }

  /** Is something else of the page on top of this picture at the point (a search box, its suggestions, a menu)?
   *  Then the tap is for that, not for the picture. Layers that are part of the picture's own card don't count
   *  (Facebook covers its pictures with them). */
  function coveredAt(img, p) {
    const top = document.elementFromPoint(p.clientX, p.clientY);
    if (!top || top === img || img.contains(top) || top.contains(img)) return false;
    const control = top.closest("input, textarea, select, button, [contenteditable=''], [contenteditable='true'], [role=option], [role=listbox], [role=menu], [role=menuitem], [role=dialog], [role=combobox]");
    if (control && !control.contains(img)) return true;
    let shared = top.parentElement;
    while (shared && !shared.contains(img)) shared = shared.parentElement;
    if (!shared) return true;
    const a = shared.getBoundingClientRect(), r = img.getBoundingClientRect();
    return a.width * a.height > 3 * Math.max(1, r.width * r.height);
  }

  function start() {
    if (VIDEO_FILTER) { root.setAttribute("data-aw-video", ""); startVideos(); }
    scan(document);
    new MutationObserver((muts) => {
      for (const m of muts) {
        if (m.type === "attributes" && m.target.tagName === "IMG") {
          delete m.target.dataset.aw; // new picture → blurred again until checked
          watch(m.target);
          if (m.target.complete) want(m.target);
        }
        for (const n of m.addedNodes) if (n.nodeType === 1) scan(n);
      }
    }).observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ["src", "srcset"] });

    // The image under the finger, found by position: sites like Facebook cover images with other layers
    // and mark them pointer-events:none, so neither the event target nor elementsFromPoint sees them.
    const under = (e, ok) => {
      const direct = e.target && e.target.closest && e.target.closest("img, video");
      if (direct && ok(direct)) return direct;
      const p = point(e);
      if (p.clientX == null) return null;
      let best = null, bestArea = Infinity;
      for (const img of document.querySelectorAll("img[data-aw]:not([data-aw='ok']), img:not([data-aw]), video[data-aw]:not([data-aw='ok']), video:not([data-aw])")) {
        if (!ok(img)) continue;
        const r = img.getBoundingClientRect();
        if (p.clientX < r.left || p.clientX > r.right || p.clientY < r.top || p.clientY > r.bottom) continue;
        if (coveredAt(img, p)) continue;
        const area = r.width * r.height;
        if (area > 0 && area < bestArea) { best = img; bestArea = area; }
      }
      return best;
    };
    const isBlurred = (img) => img.dataset.aw === "blur" || img.dataset.aw === "region";
    const isHidden = (img) => img.dataset.aw !== "ok" && img.dataset.aw !== "revealed" && (img.tagName === "VIDEO" || img.naturalWidth >= MIN);

    // Listen on window in the capture phase: the earliest point, before any page script can stop the event.
    // Blurred images never follow their link; revealing takes a deliberate hold.
    window.addEventListener("click", (e) => {
      const img = under(e, isBlurred);
      // Videos keep their taps (play / pause); a blurred picture never follows its link.
      if (img && img.tagName !== "VIDEO" && (img.dataset.aw === "blur" || inPatch(img, point(e)))) { e.preventDefault(); e.stopImmediatePropagation(); }
    }, true);
    // No long-press menu (open / save / share image) for anything not cleared: that would bypass the filter.
    window.addEventListener("contextmenu", (e) => {
      if (under(e, isHidden)) { e.preventDefault(); e.stopImmediatePropagation(); }
    }, true);
    let lastDown = 0;
    const onDown = (e) => {
      const now = performance.now();
      if (now - lastDown < 400) return; // pointerdown and touchstart for the same finger
      let img = null;
      try { img = under(e, isBlurred); } catch (err) { browser.runtime.sendNativeMessage(APP, { type: "log", msg: "under failed: " + err }).catch(() => {}); }
      try { debugLog(e, img); } catch (err) { browser.runtime.sendNativeMessage(APP, { type: "log", msg: "debugLog failed: " + err }).catch(() => {}); }
      if (!img) return;
      lastDown = now;
      hold(img, point(e));
    };
    window.addEventListener("pointerdown", onDown, true);
    window.addEventListener("touchstart", onDown, { capture: true, passive: true });

    // A revealed image blurs again once it leaves the screen.
    const away = new IntersectionObserver((entries) => {
      for (const e of entries) {
        if (e.isIntersecting || e.target.dataset.aw !== "revealed") continue;
        if (e.target.dataset.awRegion) { delete e.target.dataset.awRegion; mark(e.target, "region"); drawNow(); }
        else mark(e.target, "blur");
      }
    });
    revealedWatcher = away;

    // Keep patches on their people while the page moves.
    window.addEventListener("scroll", drawRegions, { capture: true, passive: true });
    window.addEventListener("resize", drawRegions, { passive: true });
    setInterval(() => { if (regionImgs.size) drawRegions(); }, 400);
  }

  browser.runtime.sendNativeMessage(APP, { type: "filterConfig" }).then((raw) => {
    const c = typeof raw === "string" ? JSON.parse(raw) : raw;
    if (!c || c.enabled !== true) { root.setAttribute("data-aw-off", ""); return; }
    cfg = Object.assign(cfg, c);
    VIDEO_FILTER = c.video !== false;
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", start, { once: true });
    else start();
  }, () => root.setAttribute("data-aw-off", ""));
})();
