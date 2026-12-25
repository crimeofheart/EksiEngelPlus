// Fake-DOM checks for android/webview/src/main/assets/pull_guard.js.
// No real browser, no network, no timers.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const here = fileURLToPath(new URL('.', import.meta.url));
const source = fs.readFileSync(`${here}../../main/assets/pull_guard.js`, 'utf8');

/** A fake element: geometry plus computed overflow. */
function el(tag, { top = 0, height = 100, scrollHeight = null, overflow = null, flexDirection = null, parent = null } = {}) {
  const node = {
    nodeType: 1,
    tagName: tag.toUpperCase(),
    scrollTop: top,
    clientHeight: height,
    scrollHeight: scrollHeight === null ? height : scrollHeight,
    parentElement: null,
    parentNode: null,
    _overflow: overflow,
    _flexDirection: flexDirection,
  };
  if (parent) {
    node.parentElement = parent;
    node.parentNode = parent;
  }
  return node;
}

function mount(hit, scrollingElement, pageTop = 0) {
  const styles = new Map();
  const collect = (n) => {
    for (let p = n; p; p = p.parentElement) {
      if (p._overflow || p._flexDirection) {
        styles.set(p, { overflowY: p._overflow || 'visible', flexDirection: p._flexDirection });
      }
    }
  };
  collect(hit);
  if (scrollingElement) {
    scrollingElement.scrollTop = pageTop;
    if (scrollingElement._overflow || scrollingElement._flexDirection) {
      styles.set(scrollingElement, {
        overflowY: scrollingElement._overflow || 'visible',
        flexDirection: scrollingElement._flexDirection,
      });
    }
  }
  const document = {
    documentElement: scrollingElement,
    body: el('body'),
    scrollingElement,
    elementFromPoint: () => hit,
  };
  const window = {
    getComputedStyle: (node) => styles.get(node) || { overflowY: 'visible', flexDirection: 'row' },
  };
  const context = vm.createContext({ window, document });
  vm.runInContext(source, context);
  return window.__eksiEngelPullGuard;
}

let checks = 0;
function check(name, fn) {
  fn();
  checks++;
  console.log(`ok: ${name}`);
}

check('page at top with nothing scrollable allows refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const hit = el('p', { parent: el('div', { parent: page }) });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), true);
});

check('inner scroller scrolled away from its top blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', { height: 400, scrollHeight: 1200, top: 120, overflow: 'auto', parent: page });
  const hit = el('p', { parent: scroller });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), false, 'inner scrollTop>0 must keep the drag');
});

check('inner scroller at its top allows refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', { height: 400, scrollHeight: 1200, top: 0, overflow: 'auto', parent: page });
  const hit = el('p', { parent: scroller });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), true, 'nothing above the content means refresh');
});

check('nested scroller whose outer ancestor can scroll up blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const outer = el('div', { height: 500, scrollHeight: 1500, top: 200, overflow: 'scroll', parent: page });
  const inner = el('div', { height: 300, scrollHeight: 900, top: 0, overflow: 'auto', parent: outer });
  const hit = el('p', { parent: inner });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), false, 'scroll chaining reaches the outer scroller');
});

check('page scroller away from top blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 2000 });
  const hit = el('p', { parent: el('div', { parent: page }) });
  const guard = mount(hit, page, 300);
  assert.equal(guard.canPullAt(100, 100), false, 'scrolled page must scroll, not refresh');
});

check('script-scrolled element with overflow hidden is not a touch scroller', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const hidden = el('div', { height: 400, scrollHeight: 1200, top: 180, overflow: 'hidden', parent: page });
  const hit = el('p', { parent: hidden });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), true, 'hidden overflow cannot be touch-scrolled back');
});

check('scrollable overflow but no overflowed content is not scrollable', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const box = el('div', { height: 400, scrollHeight: 400, top: 50, overflow: 'auto', parent: page });
  const hit = el('p', { parent: box });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), true, 'no overflow means nothing to scroll');
});

check('cross-origin iframe under the finger is opaque to the parent document', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const frame = el('iframe', { parent: page });
  const guard = mount(frame, page, 0);
  assert.equal(guard.canPullAt(100, 100), true, 'parent cannot see inside a cross-origin frame');
});

check('column-reverse scroller scrolled up blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', {
    height: 400,
    scrollHeight: 1000,
    top: -200,
    overflow: 'auto',
    flexDirection: 'column-reverse',
    parent: page,
  });
  const hit = el('p', { parent: scroller });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), false, 'negative scrollTop away from visual top must keep the drag');
});

check('column-reverse scroller at its visual top allows refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', {
    height: 400,
    scrollHeight: 1000,
    top: -600,
    overflow: 'auto',
    flexDirection: 'column-reverse',
    parent: page,
  });
  const hit = el('p', { parent: scroller });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), true, 'at the visual top nothing is left to scroll up');
});

check('column-reverse scroller at the bottom blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', {
    height: 400,
    scrollHeight: 1000,
    top: 0,
    overflow: 'auto',
    flexDirection: 'column-reverse',
    parent: page,
  });
  const hit = el('p', { parent: scroller });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), false, 'scrollTop 0 is the bottom; it can still scroll up');
});

check('message thread structure with fixed shell and auto body blocks refresh', () => {
  const page = el('html', { height: 800, scrollHeight: 800, overflow: 'hidden' });
  const body = el('body', { height: 800, scrollHeight: 800, overflow: 'hidden', parent: page });
  const threadPage = el('div', {
    height: 800,
    scrollHeight: 800,
    overflow: 'hidden',
    flexDirection: 'column',
    parent: body,
  });
  const view = el('div', {
    height: 800,
    scrollHeight: 800,
    overflow: 'hidden',
    flexDirection: 'column',
    parent: threadPage,
  });
  const threadBody = el('div', {
    height: 700,
    scrollHeight: 4000,
    top: 250,
    overflow: 'auto',
    flexDirection: 'column',
    parent: view,
  });
  const hit = el('div', { parent: threadBody });
  const guard = mount(hit, page, 0);
  assert.equal(guard.canPullAt(100, 100), false, 'msg-thread-body overflow-y:auto scrolled up must keep the drag');
});

check('shadow host is walked through its ancestry', () => {
  const page = el('html', { height: 800, scrollHeight: 800 });
  const scroller = el('div', { height: 500, scrollHeight: 1500, top: 240, overflow: 'scroll', parent: page });
  const host = el('x-host', { parent: scroller });
  const inner = el('span', { parent: null });
  inner.parentNode = { host };
  const document = {
    documentElement: page,
    body: el('body'),
    scrollingElement: page,
    elementFromPoint: () => inner,
  };
  const window = {
    getComputedStyle: (node) => ({
      overflowY: node === scroller ? 'scroll' : 'visible',
      flexDirection: 'row',
    }),
  };
  vm.runInNewContext(source, { window, document });
  assert.equal(window.__eksiEngelPullGuard.canPullAt(50, 50), false);
});

console.log(`all pull guard checks passed (${checks})`);
