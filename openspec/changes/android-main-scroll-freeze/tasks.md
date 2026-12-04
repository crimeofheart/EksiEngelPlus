## 1. Reproduce

- [x] 1.1 Build and install `:app:assembleGithubDebug` on `emulator-5580`, launch, and try the main screen: six fast swipes, one slow swipe, PAGE_DOWN
- [x] 1.2 Enable WebView remote debugging on the debug build and write a CDP harness (`adb forward` + `Runtime.evaluate`) that prints `scrollY`, `scrollHeight`, `innerHeight`, the computed `overflow`/`position`/`touch-action` of `html`/`body`/`#content`, `elementsFromPoint`, and the body-level fixed/sticky elements
- [x] 1.3 Replay every scenario the report named: three cold starts, exact first-run order (release notes at `lastNotesVersion` 0.6.4 + notification permission dialog + fast swipes), `adb install -r` over a running app, launcher tap while running, long background, `am kill` then recents, pull-to-refresh, title then BACK, entry "…" menu open/dismiss, Ekşi search open/BACK, rotation both ways, offline start then online, logged out
- [x] 1.4 Run a 30-step fuzz (swipes both ways, taps, long-press, BACK, rotation, home/relaunch) with a probe after every step, parking 400 px above the end so a swipe must move the page
- [x] 1.5 Record both freezes — the first launch after a fresh install (no debugging available then) and the launch after `adb install -r`, where ten swipes left pixel-identical frames while a downward drag still raised the pull-to-refresh spinner and `am force-stop` plus a relaunch cleared it — and that neither recurred afterwards
- [x] 1.6 Repeat `adb install -r` → launch → swipe eight times, and launch → HOME during load → relaunch three times: every run scrolled from 0 to the end
- [x] 1.7 Take `adb logcat -d` and `dumpsys dropbox --print` around the runs: no ANR, no renderer crash, no package entry; the only failing request logged is `HTTP 400 for https://eksisozluk.com/m/debe (mainFrame=false)`

## 2. Rule the candidates in or out

- [x] 2.1 Document/WebView height and style: measure the live page, confirm `scrollTo` works while touch scrolling does not (blocked input path, not a blocked document)
- [x] 2.2 Native overlay: read `activity_browser.xml`, confirm `loadingCover` cannot consume touches and nothing else is above the WebView
- [x] 2.3 Pull-to-refresh: read `VerticalSwipeRefreshLayout.onInterceptTouchEvent` and the stock gating, then measure a downward drag at `scrollY` 1000
- [x] 2.4 Gesture handlers: `DOMDebugger.getEventListeners` on the live document, plus the `installSwipe` axis latch
- [x] 2.5 Injected CSS/JS: read the ad style, `hideAppPromo`, `hideBadges`, `collapseEmptyAdContainers`, `scan`, the observer and `restoreScroll`; confirm nothing writes `overflow` on `body`/`html` and no restore can pin the page
- [x] 2.6 Insets and stale layout: confirm `innerHeight` matches the WebView's reported height, with the remainder the navigation bar
- [x] 2.7 Update gate, snackbar, release notes and permission dialog: read `applyUpdateGate`/`coverLoad`/`showReleaseNotesOnce` and replay them in order
- [x] 2.8 Native screens: read every layout with a `ScrollView`/`RecyclerView` to rule out a nested-scroll trap on the "listeler", "ayarlar", "yardım", "işlem durumu" and release-notes screens
- [x] 2.9 Compare against the product's own freeze precedent (`archive/2026-08-16-android-title-hold-menu/tasks.md:48`, `bridge.js:1504`) and conclude that either the WebView input path stopped delivering touches or the document never grew past the viewport; neither is decidable without a measurement taken while frozen
- [x] 2.10 Read `EksiWebView.kt` end to end: the only place the app itself moves the scroll position is `fetchPartialInPage` (`:110`, `window.scrollTo(0, 0)` after replacing `#content` for `/son-entryleri`, `/favori-entryleri`, `/en-cok-favorilenen-entryleri`), and it fetches nothing on ordinary page loads
- [x] 2.11 Verify with `cd frontend/app && npm run check && npm run package`

## 3. Write the change down

- [x] 3.1 `proposal.md`: state that `frontend/app/` runtime code is untouched and why the extension has no equivalent surface, with Non-goals
- [x] 3.2 `design.md`: cite the code as `file:line`, table the scenario results, rule out each candidate with the measurement, and record the reproduction protocol for the next occurrence
- [x] 3.3 `specs/android-browsing/spec.md`: add the two requirements (scrollable in every state, and a page at its end is not a freeze) with the owner's scenarios, binding the Android client
- [x] 3.4 `openspec validate android-main-scroll-freeze --strict`
- [x] 3.5 Verify with `cd frontend/app && npm run check && npm run package`

## 4. Gates and close-out

- [x] 4.1 Remove the temporary `WebView.setWebContentsDebuggingEnabled(true)` line from `BrowserActivity.kt`, so the delivered diff has no Android runtime change
- [x] 4.2 `cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew build lint --stacktrace`
- [x] 4.3 `cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew test`
- [x] 4.4 `cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:assembleGithubDebug`
- [x] 4.5 `ANDROID_SERIAL=emulator-5580 JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:connectedGithubDebugAndroidTest`, including the previous change's `RotationKeepsPlaceTest` and `RecreationKeepsHistoryTest`
- [x] 4.6 Re-run the main-screen swipe check on the APK built without the debug line, and shut `emulator-5580` down

## 5. Fixup s2c: automated repro harness

- [x] 5.1 Build a debug APK with `WebView.setWebContentsDebuggingEnabled(true)` behind `BuildConfig.DEBUG` and `S2` logging in `VerticalSwipeRefreshLayout.onInterceptTouchEvent` (uncommitted, removed again in 5.6)
- [x] 5.2 Write `tools/s2c-harness.sh` (variants `install`/`forcestop`/`clear`, swipe delays 300/1000/2000/5000 ms, freeze verdict from `readyState` + three probe swipes + two identical idle frames, evidence dump on freeze) and `tools/s2c-capture.mjs` (CDP metrics, `scrollBy`, `Input.synthesizeScrollGesture`), documented in `tools/README.md`
- [x] 5.3 Current tree, `install` variant, swipes at 1000 ms: 40 iterations, 0 frozen (28 moved, 12 already at the page end)
- [x] 5.4 Current tree, `install` variant, swipes at 300 ms: 40 iterations, 0 frozen (37 moved, 3 already at the page end)
- [x] 5.5 HEAD build from `git archive HEAD` in `/tmp/opencode/s2c/head` (never the shared tree), `install` variant, swipes at 300 ms: 40 iterations, 0 frozen — the rotation change is not involved
- [x] 5.6 Read stock `SwipeRefreshLayout` 1.1.0 bytecode: `canChildScrollUp()` is `mTarget.canScrollVertically(-1)`, and a stuck drag state cannot swallow an upward swipe; log the healthy mid-page drag (`childCanScrollUp=true`, `intercepted=false`) as the contrast to the frozen instance
- [x] 5.7 Amend `design.md` and `proposal.md` with the rates, the measurements and the reason there is still no patch; keep the harness under `tools/`
- [x] 5.8 Gates: `:app:testGithubDebugUnitTest :webview:testDebugUnitTest :app:assembleGithubDebug lint`, `:app:connectedGithubDebugAndroidTest`, `openspec validate android-main-scroll-freeze --strict`
- [x] 5.9 Instrumentation stays, but debug-only: `WebView.setWebContentsDebuggingEnabled(true)` and `VerticalSwipeRefreshLayout.debugLogging = true` are behind `BuildConfig.DEBUG`, which s2d/s2e need for CDP; release builds compile neither (see design, "What is left in the tree")

## 6. Fixup s2d: the scroll lock behind the freeze

- [x] 6.1 Inventory every `touchstart`/`touchmove`/`touchend`/`wheel`/`scroll` listener on
  the home page and a title page over CDP `DOMDebugger.getEventListeners`, with passive
  flags and owners (`bridge.js` line vs site script), and the effective `touch-action`.
- [x] 6.2 Reproduce the freeze as a state instead of a race: fresh install, launch, no
  interaction — `html.scroll-lock`, `overflow-y: hidden`, swipes move nothing
  (`shots/s2d-busy-frozen.png`); identify `#app-suggestion-container` and the site's
  `.scroll-lock` rule via `CSS.getMatchedStylesForNode`.
- [x] 6.3 Test the busy-main-thread hypothesis: 15 s busy loop over CDP, swipes during it
  (`shots/s2d-busy-loop.png`, `scrollTop` 0 → 2845) — refuted with the numbers; no
  passive-listener or `touch-action` change made.
- [x] 6.4 Measure real long tasks (`PerformanceObserver('longtask')`) after a fresh
  `install -r` (none) and across 12 title navigations (worst 0 ms).
- [x] 6.5 Fix `bridge.js`: real interstitial ids in `APP_PROMO_SELECTORS`, dismiss through
  the site's own close button, release an orphaned lock only when no overlay is visible,
  guard on `readyState`, re-check on `load`, and observe the `class` attribute.
- [x] 6.6 Tests `BridgeScrollLockTest` (three cases): fail before
  (`expected an empty string` twice with the release disabled), pass after (3/3).
- [x] 6.7 Device proof of the fixed APK: injected interstitial released in 1.5 s, swipes
  reach the page end; pull-to-refresh still top-only; horizontal swipe navigation still
  navigates; rotation still keeps the place.
- [x] 6.8 `s2c-capture.mjs` probes the main thread first (`alive`/`hung` +
  `mainThreadWaitMs`) and records `html` class and the interstitial's display, so a hung
  page is no longer mistaken for a short one.
- [x] 6.9 Gates: `:app:testGithubDebugUnitTest :webview:testDebugUnitTest
  :app:assembleGithubDebug lint`, `:app:connectedGithubDebugAndroidTest`,
  `:webview:connectedDebugAndroidTest`, `openspec validate --strict`, and the extension
  gate after confirming `frontend/app/` is untouched.
- [x] 6.10 The interstitial appeared unprompted on a live launch with the fix installed
  and the scan never reached it (no `data-eksiengel-promo-checked` mark, class still on).
  The site's own close button did release it. Added a bounded 500 ms poll for the first
  20 s that calls `dismissAppSuggestion()`, so the release no longer depends on a mutation
  being observed. Re-checked on the device after a fresh install: class clear, container
  hidden, swipe reached the page end (`scrollY` 3924 = max), `touchstart` count 3.

## 7. Fixup s2e: release only the lock the app caused

- [x] 7.1 Enumerate the site's `scroll-lock` users from the shipped bundle and stylesheet:
  one `addClass("scroll-lock")` beside `#app-suggestion-container` in
  `ek$i-combo-*.js`, `.scroll-lock{overflow-y:hidden}` in `ek$i-*.css`; the other overlay
  lock is `html.es-modal-open, body.es-modal-open`, untouched by the app.
- [x] 7.2 Narrow the release: `promoDismissedAt` set only by `dismissAppSuggestion()`,
  300 ms settle, 3 s window, visible-overlay refusal, one release per dismissal; drop the
  load-time release and any release triggered by a bare class change.
- [x] 7.3 `BridgeScrollLockTest`: add `aScrollLockWhoseOverlayAppearsAStepLateIsKept` and
  `aScrollLockUnderAnOpenSiteMenuIsKept` (plus the `.scroll-lock` rule in the fixtures);
  six cases, all green, including `aLaterSiteLockIsNotReleasedByTheSpentDismissal`. Fail-before measured against the s2d `bridge.js`: the late-overlay
  case fails (`expected to contain: scroll-lock`, was empty).
- [x] 7.4 Device: interstitial released and page scrolled to 3587; bare lock kept with a
  menu open and a swipe not moving it; `es-modal-open` untouched while open and released by
  the page; home reaches its end.
- [x] 7.5 Gates: `:webview:testDebugUnitTest :app:testGithubDebugUnitTest
  :app:assembleGithubDebug lint`, `:webview:connectedDebugAndroidTest` (48) and
  `:app:connectedGithubDebugAndroidTest` (10), `openspec validate --strict`.
