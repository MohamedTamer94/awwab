// Site icons: finds the page's best icon, shrinks it to 96px, and hands it to the app (top frame only).
// Nothing is sent anywhere else; the app keeps one small PNG per site.
(() => {
  const APP = "awwab";
  const SIZE = 96;
  if (!/^https?:$/.test(location.protocol)) return;

  function candidates() {
    const out = [];
    for (const l of document.querySelectorAll("link[rel][href]")) {
      const rel = l.rel.toLowerCase();
      if (!/(^|\s)(icon|apple-touch-icon|apple-touch-icon-precomposed)(\s|$)/.test(rel)) continue;
      let size = 0;
      const s = (l.getAttribute("sizes") || "").toLowerCase();
      if (s === "any") size = 512;
      else for (const m of s.matchAll(/(\d+)x(\d+)/g)) size = Math.max(size, +m[1]);
      if (!size) size = rel.includes("apple") ? 180 : 32;
      if ((l.type || "").includes("svg") || /\.svg(\?|$)/i.test(l.href)) size = Math.max(size, 256);
      out.push({ href: l.href, size });
    }
    // Prefer the smallest icon that is at least SIZE, else the largest one.
    out.sort((a, b) => {
      const ab = a.size >= SIZE, bb = b.size >= SIZE;
      if (ab !== bb) return ab ? -1 : 1;
      return ab ? a.size - b.size : b.size - a.size;
    });
    out.push({ href: location.origin + "/favicon.ico", size: 16 });
    return out;
  }

  async function toPng(href) {
    const res = await fetch(href, { credentials: "omit" });
    if (!res.ok) throw new Error("http " + res.status);
    const blob = await res.blob();
    if (!/^image\//.test(blob.type) && !/\.(ico|png|svg|jpe?g|webp|gif)(\?|$)/i.test(href)) throw new Error("not an image");
    const url = URL.createObjectURL(blob);
    try {
      const img = new Image();
      img.src = url;
      await img.decode();
      const c = document.createElement("canvas");
      c.width = c.height = SIZE;
      const ctx = c.getContext("2d");
      ctx.imageSmoothingQuality = "high";
      ctx.drawImage(img, 0, 0, SIZE, SIZE);
      return c.toDataURL("image/png");
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  async function run() {
    const host = location.hostname;
    const need = await browser.runtime.sendNativeMessage(APP, { type: "iconNeeded", host });
    if (!need) return;
    for (const c of candidates()) {
      try {
        const png = await toPng(c.href);
        await browser.runtime.sendNativeMessage(APP, { type: "icon", host, png });
        return;
      } catch (_) { /* try the next one */ }
    }
  }
  run().catch(() => {});
})();
