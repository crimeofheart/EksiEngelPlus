/*
 * Page-side scroll detection for the app's pull-to-refresh guard.
 *
 * Injected by BridgeHost alongside bridge.js through the same document-start
 * script, and asked once per touch from the native side. No listeners, timers,
 * observers, DOM writes or network: it only answers "is there anything under
 * this point that can still scroll up?". The native side is the only reader
 * and the answer is a bare boolean -- no page data leaves the page.
 *
 * A downward drag starts on whatever element is under the finger. If that
 * element, any ancestor, or the document itself can still move toward its
 * visual top and can be scrolled by the user, the gesture belongs to that
 * scroller. Walking the whole ancestor chain (through shadow hosts) covers
 * nested scrollers: the browser's scroll chaining would reach the outer one
 * anyway. A chat-style `flex-direction: column-reverse` scroller uses
 * scrollTop 0 at the bottom and negative values when scrolled up, so its
 * visual top is `-(scrollHeight - clientHeight)`; it blocks refresh while
 * scrollTop is above that and allows refresh only at its visual top.
 *
 * Decisions on the edge cases:
 *  - overflow hidden + scrolled by script: scrollTop > 0, but Chromium does not
 *    hand touch scrolling to an overflow:hidden box, so it is not counted; the
 *    drag keeps its old behaviour instead of becoming a dead gesture.
 *  - cross-origin iframe: its document is unreadable from here. The iframe
 *    element itself is not a scroller, so a drag starting inside one falls back
 *    to the parent's scroll state (same as before this guard existed).
 *  - root scroller (html/body/scrollingElement): counted by its scrollTop so
 *    the page being part-way down blocks refresh even without native help.
 */
(function () {
  "use strict";

  if (window.__eksiEngelPullGuard) return;

  function isRootScroller(el) {
    var doc = document;
    return el === doc.scrollingElement || el === doc.documentElement || el === doc.body;
  }

  function computedStyle(el) {
    try {
      return window.getComputedStyle ? window.getComputedStyle(el) : null;
    } catch (e) {
      return null;
    }
  }

  function canMoveTowardTop(el, style) {
    var direction = style && style.flexDirection ? String(style.flexDirection).toLowerCase() : "";
    if (direction === "column-reverse") {
      // Visual top is the most negative scrollTop; 0 is the bottom.
      var top = -(el.scrollHeight - el.clientHeight);
      return el.scrollTop > top;
    }
    return el.scrollTop > 0;
  }

  function canScrollUp(el) {
    if (!el || el.nodeType !== 1) return false;
    var style = computedStyle(el);
    var oy = style && style.overflowY ? String(style.overflowY) : "";
    if (!isRootScroller(el) && oy !== "auto" && oy !== "scroll" && oy !== "overlay") return false;
    if (el.scrollHeight <= el.clientHeight) return false;
    return canMoveTowardTop(el, style);
  }

  function parentOf(node) {
    if (!node) return null;
    if (node.parentElement) return node.parentElement;
    // A shadow root's host: keep walking up past the shadow boundary.
    if (node.parentNode && node.parentNode.host) return node.parentNode.host;
    return null;
  }

  function canPullAt(x, y) {
    var hit = null;
    try {
      hit = document.elementFromPoint ? document.elementFromPoint(x, y) : null;
    } catch (e) {
      hit = null;
    }
    if (!hit) hit = document.body || document.documentElement;
    for (var node = hit; node; node = parentOf(node)) {
      if (canScrollUp(node)) return false;
    }
    var scroller = document.scrollingElement || document.documentElement;
    if (canScrollUp(scroller)) return false;
    return true;
  }

  window.__eksiEngelPullGuard = { canPullAt: canPullAt, canScrollUp: canScrollUp };
})();
