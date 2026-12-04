// s2c frozen-state capture. Usage: node capture.mjs [label]
const label = process.argv[2] || 'frozen';
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const page = list.find(p => p.type === 'page');
if (!page) { console.log(JSON.stringify({ error: 'no page' })); process.exit(1); }
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener('open', r));
let id = 0;
const pending = new Map();
ws.addEventListener('message', ev => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
});
function call(method, params = {}) {
  const mid = ++id;
  return new Promise((resolve, reject) => {
    pending.set(mid, resolve);
    ws.send(JSON.stringify({ id: mid, method, params }));
    setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); resolve({ error: 'timeout ' + method }); } }, 10000);
  });
}
async function evalJs(expression) {
  const r = await call('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: false });
  return r.result?.result?.value;
}
const metrics = `JSON.stringify((function(){
  var se = document.scrollingElement || document.documentElement;
  var vv = window.visualViewport;
  var hs = getComputedStyle(document.documentElement);
  var bs = document.body ? getComputedStyle(document.body) : null;
  var px = Math.round(innerWidth / 2), py = Math.round(innerHeight / 2);
  var stack = document.elementsFromPoint(px, py).slice(0, 8).map(function(e){
    var s = getComputedStyle(e);
    return e.tagName + (e.id ? '#' + e.id : '') + (e.className ? '.' + String(e.className).slice(0, 30) : '') +
      ' (' + s.position + ', z=' + s.zIndex + ', pe=' + s.pointerEvents + ', h=' + Math.round(e.getBoundingClientRect().height) + ')';
  });
  var inner = [];
  var all = document.querySelectorAll('body *');
  for (var i = 0; i < all.length && inner.length < 6; i++) {
    var e = all[i], s = getComputedStyle(e);
    if (e !== se && e.scrollHeight > e.clientHeight + 20 && s.overflowY !== 'visible' && e.clientHeight > 200) {
      inner.push(e.tagName + (e.id ? '#' + e.id : '') + ' ' + e.scrollTop + '/' + (e.scrollHeight - e.clientHeight));
    }
  }
  var banners = [].slice.call(document.querySelectorAll('[class*=banner],[class*=modal],[class*=consent],[id*=banner],[id*=modal],.app-download-banner,.smart-app-banner')).slice(0,6).map(function(e){ return e.className || e.id; });
  return {
    url: location.href, readyState: document.readyState, title: document.title.slice(0, 60),
    scrollTop: Math.round(se.scrollTop), scrollHeight: se.scrollHeight, innerHeight: innerHeight, innerWidth: innerWidth,
    max: Math.round(se.scrollHeight - innerHeight),
    visualViewport: vv ? { height: Math.round(vv.height), offsetTop: Math.round(vv.offsetTop), scale: vv.scale } : null,
    html: { overflow: hs.overflow, overflowY: hs.overflowY, position: hs.position, touchAction: hs.touchAction, height: hs.height },
    body: bs ? { overflow: bs.overflow, overflowY: bs.overflowY, position: bs.position, touchAction: bs.touchAction, height: bs.height } : null,
    stack: stack, innerScrollables: inner, banners: banners,
    active: document.activeElement ? (document.activeElement.tagName + '#' + (document.activeElement.id || '')) : null,
    challenge: !!(document.querySelector('#challenge-form,#challenge-running,.cf-browser-verification,#cf-challenge-running')),
    lock: document.documentElement.className,
    appSuggestion: (function () { var b = document.getElementById('app-suggestion-container'); return b ? getComputedStyle(b).display : null; })(),
    bridge: typeof window.__eksiEngelBridgeLoaded
  };
})())`;
const state = { label, page: page.url };
// Is the main thread answering? Everything below is meaningless on a hung page:
// a touch swipe that moves nothing is then the expected outcome, not a layout fault.
const probeStart = Date.now();
const probe = await call('Runtime.evaluate', {
  expression: 'new Promise(function (r) { setTimeout(function () { r("alive"); }, 0); })',
  returnByValue: true, awaitPromise: true,
});
state.mainThread = probe.error ? 'hung' : 'alive';
state.mainThreadWaitMs = Date.now() - probeStart;
if (probe.error) {
  console.log(JSON.stringify(state, null, 2));
  ws.close();
  process.exit(0);
}
state.metrics = JSON.parse(await evalJs(metrics));
const before = state.metrics.scrollTop;
await evalJs('window.scrollBy(0,600); 1');
await new Promise(r => setTimeout(r, 300));
state.programmaticAfter = JSON.parse(await evalJs(`JSON.stringify({scrollTop: Math.round((document.scrollingElement||document.documentElement).scrollTop)})`)).scrollTop;
state.programmaticMoved = state.programmaticAfter !== before;
await evalJs('window.scrollTo(0,' + before + '); 1');
const g = await call('Input.synthesizeScrollGesture', {
  x: Math.round(state.metrics.innerWidth / 2), y: Math.round(state.metrics.innerHeight / 2),
  yDistance: -600, gestureSourceType: 'touch', speed: 800, preventFling: true,
});
await new Promise(r => setTimeout(r, 500));
state.synthGestureError = g.error || null;
state.afterSynth = JSON.parse(await evalJs(`JSON.stringify({scrollTop: Math.round((document.scrollingElement||document.documentElement).scrollTop)})`)).scrollTop;
state.synthMoved = state.afterSynth !== before;
console.log(JSON.stringify(state, null, 2));
ws.close();
