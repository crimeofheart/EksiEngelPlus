## Context

The browse surface is one `WebView` over `https://eksisozluk.com/`
(`android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt:210`
creates it, `:331` loads the address, `:288` starts the release-notes screen on
the first launch of a version). Between the finger and that document sit
`VerticalSwipeRefreshLayout` and the insets padding on `android.R.id.content`;
inside the document sits `bridge.js`, which injects the menus, hides ads and
promos, and drives the horizontal tab/title swipe.

"The main screen cannot be scrolled" can only be one of a small number of
things: the page is at its own end (not a bug), the document is not taller than
the viewport, a view above the WebView is consuming the drag, the document is
non-scrollable by style, a script calls `preventDefault`, or the WebView's input
path is not delivering the touch at all. Each was measured.

## What was observed

Two freezes, both on `emulator-5580` (1080×2400, dpr 2.625, WebView area 2096 px
tall starting at device y=241), both on a launch that had just replaced the
process.

The first, on the first launch after a fresh install:

- The gündem page was fully rendered, the session bar read "giriş yapılmadı".
- Six fast swipes (`input swipe 540 1900 540 600 180`), one slow swipe
  (`540 1800 540 900 800`) and `KEYCODE_PAGE_DOWN` left the page at `scrollY` 0;
  the screenshots before and after were identical.
- PAGE_DOWN moved the native focus ring to the app's `listeler` item, so key
  events reached the activity while the page did not move.
- WebView remote debugging was not enabled yet at that point, so the document
  could not be measured in the frozen state. That gap is the reason this change
  records a protocol instead of a root cause.

The second, after `adb install -r` and the release-notes screen:

- Nine swipes (`input swipe 540 1800 540 700 200`) moved the page partway into
  the gündem — entry "tek çocuk olmak", then title "23/24 sezonu bu haliyle
  tescil edilmelidir" cut at the bottom edge — and stopped there.
- Ten further identical swipes produced pixel-identical screenshots
  (`shots/s2-fixed-final.png`), so the page was not moving at all.
- A downward drag at that moment (`540 700 → 540 1800 400`) raised the
  pull-to-refresh spinner (`/tmp/opencode/s2-live-down.png`). The spinner is
  drawn by the native `webRefresh` only when the child reports it cannot scroll
  up, so the touch was reaching the layout while the WebView's own scroll
  position was 0 — the page was not scrolled, and would not scroll.
- `dumpsys activity activities` reported
  `topResumedActivity=org.duzgun.eksiengelplus/.BrowserActivity`, so no dialog or
  other window was taking the touches.
- `am force-stop` then relaunch scrolled the same app normally
  (`/tmp/opencode/s2-r1-after.png`), so the wedge belonged to that WebView
  instance and died with the process.

Everything between and after those two launches scrolled, and the page was
measured over DevTools (`Runtime.evaluate`) after eight swipes of
`input swipe 540 1800 540 700 200`:

| State | `scrollY` / `scrollHeight − innerHeight` |
| --- | --- |
| cold start (three runs) | 1575, 2000, 2005 of ~3400 |
| cold start, fresh install | 3614 / 3614, at the end |
| home, then launcher icon | 3614 / 3614, at the end |
| home, `am kill`, then icon | 3614 / 3614, at the end |
| pull-to-refresh, then swipes | 2019 / 2019, at the end |
| title opened, swiped, back | 2019 / 2019, at the end |
| entry "…" menu opened and dismissed | 1959 / 1959, at the end |
| search opened, BACK | 3052 / 3052, at the end |
| rotation at the bottom, portrait again | 3052 / 3052, unchanged |
| offline start, then back online | 3061 / 3061, at the end |
| 30-step fuzz (swipes both ways, taps, hold, BACK, rotation, home/relaunch) | no freeze |
| `install -r` then launch, eight rounds | 0 → the end every round (1954, 3454, 3177, 3916, 3378, 3903, 3375, 4085 of the same) |
| launch, HOME during load, relaunch, three rounds | 0 → 3050, 3220, 2821 of 3849, 4293, 3620 |

Screenshots: `s2-fixed-coldstart.png`, `s2-fixed-launcher.png`,
`s2-fixed-amkill.png`, `s2-ptr.png`, `s2-fixed-ptr.png`,
`s2-fixed-titlepage.png`, `s2-fixed-titleback.png`, `s2-menu-open.png`,
`s2-menu-closed.png`, `s2-fixed-menus.png`, `s2-search-open.png`,
`s2-search-closed.png`, `s2-fixed-search.png`, `s2-rot-landscape.png`,
`s2-fixed-rotation.png`, `s2-offline-start.png`, `s2-fixed-offline.png`.

## Decisions

### A page at its end is not a freeze

Half of the early "frozen" measurements were the page already at
`scrollHeight − innerHeight`: further swipes correctly do nothing. Any future
report has to distinguish the two, so the requirement defines a frozen surface
as one that does not move while the document is taller than the viewport, and
the probe used in the matrix parks 400 px above the end before each swipe.

### Each candidate, and what ruled it out

**The document is not scrollable by style.** Measured on the live page:
`document.documentElement.scrollHeight` 2558 against `innerHeight` 799;
`getComputedStyle` gives `overflow: visible` / `position: static` on `body` and
`auto` / `scroll` on `html`; `touch-action` is `auto` on `html`, `body` and
`#content`; no inline `overflow`/`position` on any of them; `window.scrollTo(0,
500)` put `scrollY` at 499.8 and it stayed there. A programmatic scroll working
while touch scrolling does not is the signature of a blocked input path, not of
a blocked document.

**A view above the WebView consuming the drag.** The layout is
`activity_browser.xml:98` `webRefresh` → `:101` the `web` WebView as its only
child, then `:105` `loadingCover` — a `TextView` with
`android:visibility="gone"`, `background="?android:attr/colorBackground"` and no
click/focus attributes, so when it is shown it still does not consume touches.
`fitContentInsideSystemBars`
(`android/core/ui/src/main/kotlin/org/duzgun/eksiengelplus/ui/Insets.kt:29`)
only pads `android.R.id.content`; padding does not take part in hit testing. A
grep of `android/` for touch handling finds exactly two listeners: the hidden
`resumeBar` bar (`BrowserActivity.kt:439`, bounds-limited) and
`VerticalSwipeRefreshLayout`.

**The pull-to-refresh container.** `VerticalSwipeRefreshLayout.kt:44` only ever
skips stock interception for a gesture it has judged horizontal
(`dx > touchSlop && dx > dy`); it never forces interception for a vertical one.
The stock class it extends intercepts a *downward* drag only when the child
reports it is at the top, and a downward drag at `scrollY` 1000 measured as a
scroll (to 447), not a refresh. Upward drags — the owner's gesture — cannot be
claimed by it at all: `SwipeRefreshLayout` requires `yDiff > touchSlop` where
`yDiff` is positive downward.

**A gesture detector for the swipe navigation swallowing moves.** `bridge.js`
touch handlers are `touchstart`/`touchend`/`touchcancel` at `:677`/`:727`/`:748`
and `:1581`/`:1587`, and two `touchmove` handlers at `:698` (the swipe) and
`:1620`. Only the swipe's `touchmove` can `preventDefault`, and only after
`axis === "x"` (`:708`, `preventDefault` at `:721`); the axis is reset on every `touchstart` (`:677`) and on
`touchend`/`touchcancel`, so one gesture cannot leave the axis latched for the
next.

**The site's own scripts.** `DOMDebugger.getEventListeners` on the live
document at depth 2 returned only the `bridge.js` listeners above — the site
registers no document-level `touchstart`/`touchmove`/`wheel` handler, so no
global `preventDefault` exists to suppress the drag.

**A script or CSS the app injects.** `bridge.js` never writes `overflow` on
`body`/`html`; the ad rule is a `<style>` element
(`android/webview/src/main/assets/bridge.js:132`), `hideAppPromo()` (`:1181`)
and `hideBadges()` (`:1209`) only set `display:none` on their own selectors, and
`collapseEmptyAdContainers()` (`:165`) hides only `.ads`, `.sticky-ad`,
`.bottom-ads`, `.under-top-ad` while they are empty. On the live page the ads
that were hidden were ad nodes, and no body-level fixed/sticky element taller
than 80 % of the viewport existed. The scanner is driven by a `childList`-only
`MutationObserver` (`:1761`) and every injector is marked, so the append-loop
that once grew a menu every frame cannot recur — and an append loop would burn
CPU, not stop scrolling.

**A WebView laid out at a stale height.** DevTools reports the page view as
height 2096 px at `screenY` 241 on a 2400 px screen, and `innerHeight` is 799 CSS
px = 2096 / 2.625. The viewport is exactly the visible area, the 63 px left over
is the navigation bar, and insets are applied by the listener above.

**The update gate, dialogs and banners.** `applyUpdateGate()`
(`BrowserActivity.kt:121`) shows a `Snackbar` anchored to `web`, which occupies
the bottom strip only, and the gate screen replaces the browser entirely rather
than covering it. The release-notes activity and the notification permission
dialog were replayed in the original order — release notes, Allow, then fast
swipes — and the page scrolled to the end.

**Scroll restoration fighting the user.** `restoreScroll()` (`bridge.js:1897`)
returns immediately for a target of 0, applies only to a back navigation or a
recreation, and is abandoned by the first `touchstart` (`:1906`); it cannot pin
the page under a finger.

### The two mechanisms that fit, and why neither is patched

Both freezes fit one of two stories, and neither could be told apart on the
device because the frozen instance was gone before remote debugging was in the
build.

**A page that never grew past the viewport.** The gündem feed appends rows as it
is scrolled, so a document whose `scrollHeight` never exceeds `innerHeight` is
unscrollable while still showing content cut at the bottom edge — and it looks
exactly like the owner's "cannot scroll past the visible screen". It also
explains the spinner: a viewport-tall page cannot be scrolled up either, so
`SwipeRefreshLayout` claims a downward drag. What is missing for this story is
the measurement (`scrollHeight` against `innerHeight`) in the frozen state, and
the page's own next-page request path (`EksiWebViewClient.shouldOverrideUrlLoading`
→ `fetchPartialInPage` in
`android/webview/src/main/kotlin/org/duzgun/eksiengelplus/webview/EksiWebView.kt:110`)
needs a failed or absent request to explain it, which logcat does not show.

**A WebView input path that stops delivering touches.** The same evidence fits
this: the page paints its last frame, the native layout still receives the
gesture, the document never moves, and the process restart clears it. This is
already written down for this product at
`openspec/changes/archive/2026-08-16-android-title-hold-menu/tasks.md:48`
("a swipe moving `scrollY` 0 → 567 without one `touchstart` reaching the
document. Cleared by updating Android System WebView") and in
`android/webview/src/main/assets/bridge.js:1504`. In that investigation three
code-side workarounds (suppressing the clipboard preview, restoring WebView
focus, pausing/resuming the input path) were implemented and each measured as
ineffective; they were reverted.

Supporting the second story rather than a page-level fault: `adb logcat -d` and
`dumpsys dropbox --print` around the runs show no ANR, no renderer crash, no
dropped-frame complaint and no entry for the package at all, and the renderer in
`:sandboxed_process0` was not restarted afterwards — the page kept its session
until the next launch. The one repeated log line worth noting is
`W/EksiWebView: HTTP 400 for https://eksisozluk.com/m/debe (mainFrame=false)`,
a subresource the site itself requested after a `/m/debe` link had been tapped;
it is the only failing request in the log and it is not proven related.

The emulator's WebView is 124.0.6367.219, old enough that the input-path fault is
plausible there, while the owner's phone may carry a different version — which is
exactly the fact `OWNER TESTS` asks for.

A patch here would have to guess which of the two stories is true, and every
component of both is currently measured as correct. Instead the requirement is
written down so a freeze is a testable failure, and the next occurrence can be
captured with the protocol below, which tells the two apart in one measurement.

### Protocol for the next occurrence

On a debug build with `WebView.setWebContentsDebuggingEnabled(true)`:

```bash
adb -s <serial> shell cat /proc/net/unix | grep webview_devtools_remote
adb -s <serial> forward tcp:9222 localabstract:webview_devtools_remote_<pid>
node -e 'fetch("http://127.0.0.1:9222/json").then(r=>r.json()).then(j=>console.log(j[0].webSocketDebuggerUrl))'
```

then evaluate in the page: `scrollY`, `scrollHeight`, `innerHeight`,
`getComputedStyle(body|html).overflow`, `elementsFromPoint(x, y)` at the centre,
`window.scrollTo(0, 500)` and read `scrollY` again, and count
`touchstart`/`touchmove` with capture listeners. If `scrollTo` moves the page and
`touchstart` never fires, it is the input-path fault: record the WebView version
(`adb shell dumpsys package com.google.android.webview | grep versionName`) and
whether a restart clears it. If `touchstart` fires, capture which element
`elementsFromPoint` returns and whether the moves are `defaultPrevented`.

### Fixup s2d: the cause, measured

Ekşi's interstitial is the lock. On a fresh install, nine seconds after launch with no
interaction at all, the page read `html.className === "scroll-lock"`,
`getComputedStyle(html).overflowY === "hidden"`, `scrollHeight 2578`, `innerHeight 806`,
`scrollY 0`, and three `input swipe` gestures moved nothing while the app's own bars and
the pull-to-refresh container still answered (`shots/s2d-busy-frozen.png`). Matched CSS
for `<html>` (`CSS.getMatchedStylesForNode`) is `html{overflow-y:scroll}` plus, from the
site's stylesheet, `.scroll-lock{overflow-y:hidden}`; the inline style is empty. The
element holding it is `body > div#app-suggestion-container` (inline `display: block`,
computed `position: fixed`, `z-index: 10001`, full viewport) with
`#app-suggestion-choices` ("ekşi sözlük'e devam et / ekşi sözlük uygulaması / tarayıcı")
and `button#close-app-suggestion`. Clicking that button over CDP cleared the class,
hides the container and restores `overflow-y: scroll` — the site's own close path
releases the lock, so any other way of dismissing the interstitial leaves it behind.

Why the app's promo hider never caught it: `APP_PROMO_SELECTORS`
(`bridge.js:1149`) held only class-based names (`[class*=promo]`, `#app-banner`,
`.smart-app-banner`, …) and did not contain either id; the content-anchored fallback
marks a candidate once with `dataset.eksiengelPromoChecked`, and the observer watched
`childList` only (`bridge.js:1832`), so a node the site re-shows by toggling a class is
never looked at again. `hideAppPromo()` (`bridge.js:1244`) had no notion of the lock at
all.

The fix, all in `bridge.js`:

- `APP_PROMO_SELECTORS` gained `#app-suggestion-container` and
  `#app-suggestion-choices` (`bridge.js:1154-1155`).
- `hasVisiblePageOverlay()` (`bridge.js:1174`) — a fixed/sticky `z-index >= 100` element
  at least half a viewport tall — decides whether a lock still belongs to something.
- `releaseOrphanedScrollLock()` (`bridge.js:1197`) removes `scroll-lock` from `<html>`
  and clears an inline `overflow-y: hidden` only when no such overlay is visible, and
  returns early while `document.readyState === "loading"` (the overlay may not be
  parsed yet; the first version of this fix stripped a legitimate dialog's lock and
  `aScrollLockUnderAVisibleDialogIsKept` caught it).
- `dismissAppSuggestion()` (`bridge.js:1209`) clicks the site's own
  `#close-app-suggestion` when the container is visible, hides it as a fallback, then
  releases the lock; `hideAppPromo()` calls it (`bridge.js:1268`), and a `load`
  listener re-checks once the document is complete (`bridge.js:2034`).
- a second `MutationObserver` on `document.documentElement` with
  `{attributes: true, attributeFilter: ["class"]}` (`bridge.js:1839`): the site toggles
  the lock by class, which the childList observer never saw.

Measured on the device with the fix in place: an injected interstitial (the site's own
shape, `scroll-lock` + `overflow-y: hidden`) read `locked:scroll-lock:hidden`
(`shots/s2d-lock-before.png`), and 1.5 s later `{cls:"", ov:"scroll", box:"none"}`
(`shots/s2d-lock-after.png`) with three swipes reaching `y = 3242` of `max 3241`.
Invariants: a mid-page downward drag still scrolls the page (1200 → 782, log
`childCanScrollUp=true intercepted=false`, no spinner), from the top the same drag
raises the spinner and leaves `y = 0` (`shots/s2d-ptr.png`), a 750 px left swipe still
navigates `/` → `/m/debe` (`shots/s2d-swipe-nav.png`), and a rotation at `y = 1911`
comes back at `y = 1911`.

**The busy-main-thread hypothesis was tested and refuted**, not assumed away. With the
page healthy, `setTimeout(() => { const t = Date.now() + 15000; while (Date.now() < t) {} }, 0)`
was started over CDP without awaiting it, and three swipes during it took `scrollTop`
from 0 to 1435 in one run and to 2845 (its maximum) in another (`shots/s2d-busy-loop.png`)
— Chromium applies its touch-ack timeout here, so a busy main thread does not freeze
scrolling, and `bridge.js`'s single non-passive `touchmove` (`bridge.js:698`, needed for
`preventDefault` on horizontal navigation) does not make it wait. `PerformanceObserver
("longtask")` recorded **no** task ≥ 50 ms on the home page after a fresh `install -r`
(`{"n":"complete","lt":[]}`) nor across 12 consecutive title navigations
(`worst: 0 ms`), so there is no long task to yield either.

### The scan was not always enough, so the release has a short poll

One live launch with the fixed APK raised the real interstitial while the bridge was
installed and configured (`__EKSIENGEL_CONFIG__.hideAppPromo === true`), and the scan never
reached it: the container carried no `data-eksiengel-promo-checked` mark, so no pass had
examined it, and `html` kept `scroll-lock` while the page refused to move. Clicking
`#close-app-suggestion` released it at once and it stayed released, which confirms the
close path is right and the scan was simply not the mechanism that got there.

The site raises this box from its own timer; our observers only see the mutations that
happen to fire. `bridge.js` therefore also runs a bounded poll for the first 20 s
(500 ms, 40 attempts, only when `hideAppPromo` is on) that calls `dismissAppSuggestion()`.
It costs no request and stops on its own. After that change, a fresh install + launch on
the device ended with `html` class clear, the container `display: none`, `touchstart`
count 3 for three swipes and `scrollY` at the page end (3924 of 3924).

### Fixup s2e: the release only undoes a lock the app caused

**Who uses `scroll-lock`.** The site bundle (`https://ekstat.com/js/ek$i-combo-*.js`)
adds it in exactly one place, the function that shows the app interstitial:

```js
const c = e("#app-suggestion-container");
c.length !== 0 && (c.show(), e("html").addClass("scroll-lock"), ...)
e("#open-browser-suggest").click(... e("html").removeClass("scroll-lock"), c.hide())
e("#close-app-suggestion")  // same release
```

`https://ekstat.com/css/ek$i-*.css` carries the rule: `.scroll-lock{overflow-y:hidden}`
(one occurrence in the stylesheet). Its other overlay lock is a different mechanism,
`html.es-modal-open, body.es-modal-open { overflow: hidden }`, which the app never
touches. So today the app interstitial is the only `scroll-lock` user, but the class is
the site's to use, and a menu that locks before its panel is laid out would have been
robbed of the lock by the s2d rule.

**The narrowed rule** (`android/webview/src/main/assets/bridge.js:1203-1240`):
`promoDismissedAt` is set only inside `dismissAppSuggestion()` — when the app hid the
interstitial or found it hidden by the app's own selector pass, and the lock is actually
present. `releaseOrphanedScrollLock()`
then requires, in this order: the document is not `loading`; `promoDismissedAt` is set; at
least `SCROLL_LOCK_SETTLE_MS` (300 ms) has passed; less than
`SCROLL_LOCK_RELEASE_WINDOW_MS` (3000 ms) has passed; no visible fixed/sticky overlay with
`z-index >= 100` and half the viewport's height exists. On a release it clears
`promoDismissedAt`, so exactly one lock is undone per dismissal, and
`suggestionHandled` stops a later scan of the same document from arming a second one (the
hidden container's inline `display: none` otherwise kept matching the "already hidden"
branch). The load-time release and
any release from a bare `class` change are gone: the class observer only schedules a scan,
and the scan can only act through a dismissal. The bounded 500 ms poll remains, and is what
reaches an interstitial the site raised without a mutation the observer saw.

**Measured on the device**, narrowed build, fresh install + launch:
interstitial injected with the site's own shape → released within 2.5 s, three swipes took
`scrollY` 0 → 3587 (= max), `s2e-interstitial.png`; a bare `scroll-lock` with no overlay →
**kept** (`className scroll-lock`, `overflow-y: hidden`) through two scans, and with a menu
attached at that point a swipe left `scrollY` at 0 (`s2e-menu-open.png`), the site's own
close released it and a swipe moved 0 → 787 (`s2e-menu-closed.png`); the second site lock,
`html/body.es-modal-open`, was untouched by the app while open (swipe no move,
`s2e-menu-es-open.png`) and released by the page (0 → 809, `s2e-menu-es-closed.png`);
home page after all of it still reached its end, `scrollY 3587` of 3587 (`s2e-home-end.png`).

### Fixup s2c: the harness, and what it did and did not find

Both freezes happened in a **first process after an install or update**, with swipes
made while the home page was still arriving. That is a condition, not a coincidence, so
it was reproduced mechanically instead of by hand:
`tools/s2c-harness.sh <variant> <delay_ms> <iters> <tag>` (see `tools/README.md`).

Per iteration it brings the app into a fresh first process, launches, waits `delay_ms`,
then swipes the way the owner does (three fast flings, two slow drags) and decides:

1. `document.readyState == "complete"`, page more than 200 px taller than the viewport,
   and not already at its end — otherwise `short`, never a freeze;
2. three probe swipes leave both `scrollTop` and the URL unchanged;
3. two idle frames 1.2 s apart are byte-identical.

| variant | current tree | HEAD (no rotation change) |
| --- | --- | --- |
| `install` (fresh `adb install -r`), swipe at 300 ms | 40 iterations: **0 frozen** (37 moved, 3 already at the end) | 40 iterations: **0 frozen** |
| `install`, swipe at 1000 ms | 40 iterations: **0 frozen** (28 moved, 12 already at the end) | not run |

HEAD was built from `git archive HEAD` in a scratch directory with only
`WebView.setWebContentsDebuggingEnabled(true)` added for measurement, so the rotation
change is absent there; the freeze is therefore neither caused nor worsened by it — it
also never appeared without it.

Every `moved` iteration ended at the page's own end (`y == max`), so the harness was
exercising real scrolling, not a dead page.

### What the pull-to-refresh container can and cannot do

`SwipeRefreshLayout 1.1.0` (`android/gradle/libs.versions.toml:20`, used by
`android/core/ui/build.gradle.kts:21`) fails fast in `onInterceptTouchEvent` when
`!isEnabled() || mReturningToStart || canChildScrollUp() || mRefreshing ||
mNestedScrollInProgress`, and `canChildScrollUp()` with no callback set is
`mTarget.canScrollVertically(-1)` — the WebView's proxy for its scroll offset.
`VerticalSwipeRefreshLayout` (`android/core/ui/.../VerticalSwipeRefreshLayout.kt:44`)
sets no callback, so that proxy is the only gate.

That gate can explain *one* half of freeze 2: if it reads "cannot scroll up" while the
page is partway down, a downward drag is claimed and the spinner appears mid-page, which
is exactly what was seen. It cannot explain the other half — upward swipes doing
nothing — because an upward drag never sets `mIsBeingDragged`, and a new gesture starts
with a fresh `ACTION_DOWN`, so the container has to answer it afresh.

Measured on a healthy instance (instrumented `S2` log): a downward drag at page
`scrollY ≈ 2500` logged

```
intercept a=2 y=552 horizontal=false childCanScrollUp=true intercepted=false isRefreshing=false
... (every move of the gesture, y rising 461 → 1559)
```

so mid-page the proxy is correct, the container declines the gesture and the page
scrolls. The spinner in freeze 2 therefore means the proxy read **false while the page
was mid-document**, i.e. the WebView's own scroll state was already at zero while the
painted frame was not. That is a statement about the frozen WebView, not about the
layout: by the time the drag arrived, the page's scroll path had stopped updating.

### Why there is still no patch (superseded by "Fixup s2d: the cause, measured")

The harness cannot manufacture the frozen instance (0/80 current tree, 0/40 HEAD), and
the only two fixtures that ever froze now have a consistent but incomplete story: native
touch still reaches the container, the container reports the child cannot scroll up
(so the WebView's offset is zero), the painted frame is mid-page, and a restart fixes it.
Guessing at a fix for that would mean changing the pull-to-refresh gate — a
touch-arbitration path that is measured as correct in every non-frozen run and that the
task forbids altering — on the theory that the symptom is caused by the code it is only
observed through.

The harness, the capture script and its documented debug instrumentation are kept in
`tools/` so the next occurrence is measured rather than guessed at: `s2c-capture.mjs`
reports whether `window.scrollBy` moves the page (document fine, input path dead) and
whether CDP `Input.synthesizeScrollGesture` moves it (renderer fine, Android view path
dead), which is the measurement missing from both freeze captures.

### What is left in the tree for that measurement

Two debug-only hooks, both inert in a release build:

- `BrowserActivity.kt:220` — `if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)`,
  so the debug APK has a DevTools socket from process start; without it a frozen first
  process cannot be inspected at all.
- `VerticalSwipeRefreshLayout.kt:43` — `var debugLogging = false`, read by
  `onInterceptTouchEvent` (`:77`) to log `actionMasked`, `y`, the horizontal latch,
  `canChildScrollUp()`, the verdict and `isRefreshing`. Off unless a session turns it on;
  release builds never compile a call that sets it, and the branch costs one field read.

Neither changes behaviour, and both are what made the PTR measurement in the section
above possible. `tools/README.md` says how to switch the logging on for a run.
