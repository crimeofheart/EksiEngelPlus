## Why

The owner reports that the app's main screen is "sometimes kind of frozen" —
the gündem page is on screen, but swiping up does not move it past what is
already visible. It is intermittent, so it has to be a state the app can reach
and leave, not a layout that is always wrong.

It was seen twice on `emulator-5580`. The first time, on the first launch after
a fresh install, the page was fully rendered but six fast swipes, one slow swipe
and a PAGE_DOWN all left `scrollY` at 0, while the PAGE_DOWN moved the native
focus ring to the app's own `listeler` item (key events reached the activity, not
the page). The second time, on the launch that followed an `adb install -r`, nine
swipes stopped moving the page partway into the gündem and ten more produced
pixel-identical screenshots; a downward drag at that moment still raised the
pull-to-refresh spinner, so the touch reached the layout and the WebView was
reporting that it could not scroll up; `am force-stop` and a relaunch scrolled
the same app normally. Both freezes died with the process.

Neither has been reproduced since, across roughly a hundred attempts covering
every scenario the report named — including eleven more fresh-process launches
after `install -r`.

This change records the diagnosis rather than a patch. Every candidate that
could block a vertical drag was ruled out with evidence collected from the
device — DOM, computed styles, event listeners, view layout, insets, the
pull-to-refresh interception path and the injected scripts. What remains is the
failure mode this product has already documented once: a WebView whose input
path stops delivering touches to the document while the page itself is healthy
(`openspec/changes/archive/2026-08-16-android-title-hold-menu/tasks.md:48`,
`android/webview/src/main/assets/bridge.js:1504`). That is a platform fault with
no code-side trigger found here, and the previous attempt to patch around it was
measured as ineffective and reverted. Patching again on a guess is how a working
scroll ends up broken.

## What Changes

- `bridge.js` dismisses Ekşi's `#app-suggestion-container` interstitial and
  releases the `html.scroll-lock` it orphaned, but only a lock the app itself
  caused (see the s2d/s2e fixups below). This is the runtime fix.
- A new requirement, binding the Android client, states that the browse surface
  must stay touch-scrollable in every state the app can reach, and lists the
  states the owner named as scenarios. A page at its own end is explicitly not
  a freeze, which is the distinction the report needs.
- A recorded reproduction protocol: how to instrument a debug build over
  `adb`/DevTools and what to capture when the freeze is next seen, so the next
  report can be narrowed to a mechanism instead of re-running the whole matrix.
- `OWNER TESTS` in the hand-off asks the owner for the two facts the emulator
  cannot supply: whether a process restart clears it (which separates a wedged
  renderer/input path from a page-level state), and the Android System WebView
  version on the phone at the time.

## Impact

- Affected specs: `android-browsing` (added requirement and scenarios)
- Affected code: `android/webview/src/main/assets/bridge.js` (the interstitial
  dismissal and the narrowed scroll-lock release). Files read and ruled out,
  with the evidence in `design.md`: `android/app/src/main/res/layout/activity_browser.xml`,
  `android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt`,
  `android/core/ui/src/main/kotlin/org/duzgun/eksiengelplus/ui/VerticalSwipeRefreshLayout.kt`,
  `android/core/ui/src/main/kotlin/org/duzgun/eksiengelplus/ui/Insets.kt`,
  `android/webview/src/main/assets/bridge.js`.
- **`frontend/app/` runtime code is not touched.** The extension has no
  equivalent surface: it injects into a normal browser tab, where the page's
  scrolling is the browser's, there is no `SwipeRefreshLayout` between the
  gesture and the document and no full-window WebView whose input path can
  wedge. The injected script it shares (`bridge.js`) is Android-only; the
  extension's own CSS/JS never writes `overflow` on `body`/`html` either, so the
  scroll-blocking mechanism under investigation does not exist there. Parity is
  therefore not applicable, not skipped.
- New regression tests: `BridgeScrollLockTest` (five cases) pins the release: the
  interstitial dismissed, a lock left behind by the app's own hiding, a lock whose
  overlay arrives 300 ms late (kept), a lock under an open site menu (kept) and a
  lock under a visible dialog (kept). The last two fail against the s2d build.

## Fixup s2c: the pattern was turned into a harness

Both freezes happened in a first process after an install or update, with swipes made
while the home page was still loading, so the fixup drove that condition mechanically
instead of by hand: `tools/s2c-harness.sh` loops fresh installs, launches, owner-like
swipes at a fixed delay and decides "frozen" from three independent conditions
(`readyState` complete, three swipes changing neither `scrollTop` nor the URL, two idle
frames identical), while `tools/s2c-capture.mjs` records the frozen page's own state over
CDP. Rates: **0 frozen in 40** fresh `adb install -r` iterations with swipes at 300 ms and
**0 frozen in 40** at 1000 ms on this tree, and **0 frozen in 40** on a HEAD build made
without the rotation change — so the freeze is neither caused nor worsened by that
change, and the harness cannot manufacture it.

The measurement the freezes do support is narrow but useful: the pull-to-refresh gate is
`WebView.canScrollVertically(-1)` (stock `SwipeRefreshLayout`, no callback set), it reads
correctly mid-page in every healthy run (logged: `childCanScrollUp=true,
intercepted=false` for a whole mid-page downward drag), and in the frozen instance a
downward drag was claimed although the page was partway down — meaning the WebView's own
scroll offset had already stopped tracking the painted page. That is a fault inside the
WebView's scroll/input path, not in the layout that observes it, and no patch is offered
on that evidence alone. The harness and capture script are kept in `tools/` so the next
occurrence is measured instead of guessed at.

## Fixup s2d: the cause, found and fixed

The freeze is Ekşi's own "use our app" interstitial. While it is up the site puts
`class="scroll-lock"` on `<html>`, and its stylesheet carries `.scroll-lock
{overflow-y: hidden}`. The page then paints normally, native views answer, and
`window.scrollTo` still moves the document — but no touch gesture scrolls it, which is
exactly "you cannot scroll down further than the visible screen". The app's promo hider
hid the container without the site's own close path, so the class could outlive the
overlay: a scroll lock with nothing on screen holding it, and (because `overflow-y` is
hidden) the WebView reporting "cannot scroll up" so a downward drag raised the
pull-to-refresh spinner halfway down the page.

`bridge.js` now knows the interstitial's real ids, dismisses it through its own close
button, releases a lock whose overlay is gone (and only such a lock), and watches the
`class` attribute it never watched before. The busy-main-thread explanation was tested
and refuted: a 15 s busy loop in the page does not stop touch scrolling
(`s2d-busy-loop.png`, `scrollTop` 0 → 2845 during the loop), and no long task ≥ 50 ms
was recorded on the home page after a fresh install or across 12 title pages.

`frontend/app/` is untouched: the extension has no promo hider and no touch listener of
its own on Ekşi pages, so it never hid that container and never left its lock behind —
it sees the site's own close button and the site's own unlock.

## Fixup s2e: the release is limited to a lock the app orphaned

`s2d` released `scroll-lock` whenever no visible overlay was found at that instant, on
every load and on every class change. The site owns that class, and it is free to add it
before the panel it locks is visible, so that rule could have stripped a lock the site
needed. The release now fires only after the app dismissed the interstitial, waits 300 ms
for the site to lay out, refuses while a visible overlay exists, and undoes at most one
lock per dismissal. `BridgeScrollLockTest` gained the two cases that pin this down (a lock
whose overlay arrives 300 ms later, and a lock under an open menu), and both fail against
the s2d build. The site's `scroll-lock` users were enumerated: only the app interstitial
binds it (`ek$i-combo-*.js`, single `addClass("scroll-lock")`), its other overlay lock is
`es-modal-open`, which the app never touches.

## Non-goals

- Changing pull-to-refresh, the horizontal swipe, the hold menu, the scroll
  memory or the rotation behaviour. All of them were verified still working and
  are out of scope.
- A speculative workaround for the WebView input fault (re-focusing the WebView,
  toggling `onPause`/`onResume` of the input path, suppressing the callout). All
  three were tried against this exact symptom in the archived change and
  measured as ineffective.
- Hiding or working around an Ekşi overlay that was never observed. Nothing on
  the live page covered the viewport in any logged-out run.
- Anything needing a logged-in Ekşi session: the app was logged out for every
  run, so a session-only banner or interstitial could not be exercised. That
  gap is listed for the owner instead of guessed at.
- The extension and the backend: no behaviour there changes.
