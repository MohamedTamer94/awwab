// Awwab music filter: the tap (runs in the page's own world, before its scripts). It copies the audio bytes the
// page's player appends to Media Source buffers and passes them to music.js (Awwab's content script) over a
// MessagePort. Adapted from Music Filter's mse-tap.js (Apache-2.0, github.com/HighWatersDev/music-filter).
// It does nothing for the page and changes nothing it sees; when the filter is off it stops copying at once.
(() => {
  if (window.__awwabMusicTap) return;
  window.__awwabMusicTap = true;
  const CONNECT = "awwab-music:connect";
  const OFF = "awwab-music:off";
  const MAX_QUEUED = 32 * 1024 * 1024;
  const WAIT_MS = 15000; // no answer from music.js by then: the filter is off here
  const ATTR = "data-awwab-ms";

  const ids = new WeakMap();
  let nextId = 1;
  const idOf = (o) => { if (!ids.has(o)) ids.set(o, nextId++); return ids.get(o); };
  const tapped = new WeakMap(); // SourceBuffer → stream id
  let queue = [], queued = 0, port = null, off = false;
  setTimeout(() => { if (!port) { off = true; queue = []; queued = 0; } }, WAIT_MS);

  // Bytes leave this world as base64 text: an ArrayBuffer from the page can't be read by the content script
  // (Firefox's wrappers between the two worlds), but a string crosses as is.
  function b64(d) {
    const u = ArrayBuffer.isView(d) ? new Uint8Array(d.buffer, d.byteOffset, d.byteLength) : new Uint8Array(d);
    if (typeof u.toBase64 === "function") return { b: u.toBase64(), n: u.length }; // native, no string building
    let s = "";
    for (let i = 0; i < u.length; i += 0x8000) s += String.fromCharCode.apply(null, u.subarray(i, i + 0x8000));
    return { b: btoa(s), n: u.length };
  }

  function emit(ev) {
    if (off) return;
    if (port) { port.postMessage(ev); return; }
    if (ev.n) { if (queued + ev.n > MAX_QUEUED) return; queued += ev.n; }
    queue.push(ev);
  }

  function owner(proto, name) {
    for (let p = proto; p && p !== Object.prototype; p = Object.getPrototypeOf(p)) if (Object.prototype.hasOwnProperty.call(p, name)) return p;
    return null;
  }
  const done = new WeakSet();
  const claim = (p) => { if (!p || done.has(p)) return false; done.add(p); return true; };

  // Audio buffers, and muxed buffers that carry sound (one buffer for picture and sound, as some players use).
  const hasSound = (mime) => /^audio\//i.test(mime) || /mp4a|opus|vorbis|flac|ac-3|ec-3/i.test(mime);

  function wrapMediaSource(MS) {
    const proto = owner(MS && MS.prototype, "addSourceBuffer");
    if (!claim(proto)) return;
    const add = proto.addSourceBuffer;
    proto.addSourceBuffer = function (mime) {
      const sb = add.call(this, mime);
      if (!off && hasSound(String(mime))) {
        const id = idOf(sb);
        tapped.set(sb, id);
        emit({ k: "sb", id, ms: idOf(this), mime: String(mime) });
      }
      return sb;
    };
  }

  function wrapSourceBuffer(SB) {
    const proto = owner(SB && SB.prototype, "appendBuffer");
    if (!claim(proto)) return;
    const append = proto.appendBuffer, abort = proto.abort;
    proto.appendBuffer = function (data) {
      const id = !off && tapped.get(this);
      if (id) { try { const e = b64(data); emit({ k: "ap", id, b: e.b, n: e.n }); } catch (_) {} }
      return append.call(this, data);
    };
    proto.abort = function () {
      const id = !off && tapped.get(this);
      if (id) emit({ k: "ab", id });
      return abort.call(this);
    };
    if (typeof proto.changeType === "function") {
      const change = proto.changeType;
      proto.changeType = function (mime) {
        const r = change.call(this, mime);
        const id = !off && tapped.get(this);
        if (id) emit({ k: "ct", id, mime: String(mime) });
        return r;
      };
    }
    const o = owner(proto, "timestampOffset");
    const d = o && Object.getOwnPropertyDescriptor(o, "timestampOffset");
    if (d && d.set && d.configurable) {
      Object.defineProperty(o, "timestampOffset", {
        ...d,
        set(v) {
          d.set.call(this, v);
          const id = !off && tapped.get(this);
          if (id) emit({ k: "to", id, v: d.get.call(this) });
        },
      });
    }
  }

  // Which video plays which MediaSource: through an object URL, or srcObject.
  const createObjectURL = URL.createObjectURL;
  URL.createObjectURL = function (obj) {
    const url = createObjectURL.call(URL, obj);
    if (!off && obj && typeof obj.addSourceBuffer === "function") emit({ k: "url", ms: idOf(obj), url });
    return url;
  };
  const media = window.HTMLMediaElement && window.HTMLMediaElement.prototype;
  const so = media && Object.getOwnPropertyDescriptor(media, "srcObject");
  if (so && so.set && so.configurable) {
    Object.defineProperty(media, "srcObject", {
      ...so,
      set(v) {
        so.set.call(this, v);
        if (v && typeof v.addSourceBuffer === "function") this.setAttribute(ATTR, String(idOf(v)));
        else this.removeAttribute(ATTR);
      },
    });
  }

  wrapMediaSource(window.MediaSource);
  wrapMediaSource(window.ManagedMediaSource);
  wrapSourceBuffer(window.SourceBuffer);
  wrapSourceBuffer(window.ManagedSourceBuffer);

  window.addEventListener("message", (e) => {
    if (e.source !== window || !e.data) return;
    if (e.data.type === OFF) { off = true; queue = []; queued = 0; return; }
    if (e.data.type !== CONNECT || port || off || !e.ports[0]) return;
    port = e.ports[0];
    for (const ev of queue) port.postMessage(ev);
    queue = []; queued = 0;
  });
})();
