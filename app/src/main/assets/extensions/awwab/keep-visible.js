// Sound that keeps playing when the browser is left. Sites like YouTube pause themselves when the page
// reports "hidden" (which it does once the app is in the background). The page is told it is still visible,
// so only the person's own pause stops it. Runs in the page's own world, before the page's scripts.
(() => {
  if (window.__awwabVisible) return;
  window.__awwabVisible = true;
  const fake = (name, value) => {
    try { Object.defineProperty(Document.prototype, name, { configurable: true, get: () => value }); } catch (_) {}
  };
  fake('hidden', false);
  fake('visibilityState', 'visible');
  fake('webkitHidden', false);
  fake('webkitVisibilityState', 'visible');
  // The page's own "visibilitychange" listeners are dropped (Awwab's other scripts live in their own world and
  // still hear the real event).
  const add = EventTarget.prototype.addEventListener;
  EventTarget.prototype.addEventListener = function (type, ...rest) {
    if (type === 'visibilitychange' || type === 'webkitvisibilitychange') return;
    return add.call(this, type, ...rest);
  };
})();
