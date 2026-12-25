## 1. Guard and decision

- [x] 1.1 Add `PullDecision` (ALLOW/BLOCK/PENDING, horizontal and multi-touch latches, per-touch reset, stale-answer ignore, null fail-open) and unit tests
- [x] 1.2 Add `pull_guard.js` generic ancestor walk (shadow hosts, nested scrollers, root scroller, hidden overflow exclusion, cross-origin iframe fallback) and fake-DOM Node checks run from a JVM test
- [x] 1.3 Add `PullGuard` and page-answer deferral to `VerticalSwipeRefreshLayout`; forward `ACTION_DOWN` to `super`, withhold moves while pending/blocked, invalidate on UP/CANCEL
- [x] 1.4 Inject `pull_guard.js` with the existing document-start script in `BridgeHost`

## 2. Browser wiring and notes

- [x] 2.1 Wire `BrowserActivity.webRefresh.pullGuard` to `web.evaluateJavascript` querying `__eksiEngelPullGuard.canPullAt` with view fractions; null when unavailable
- [x] 2.2 Add wiring source test covering assignment, script injection and query call
- [x] 2.3 Add undated `0.6.8` app note to `frontend/app/assets/js/changelog.js` (`extension: []`) and mirror in `ReleaseNotes.kt`; add help line
- [x] 2.4 Verify extension still builds: `cd frontend/app && npm run check && npm run package`

## 3. Runtime verification

- [x] 3.1 On `emulator-5560` (`eksi_phone35`), one scripted pass: real swipe on injected inner scroll area moves its scroll and does not reload; new swipe at top refreshes; normal page at top refreshes; stop emulator afterwards

## 4. Final gates

- [x] 4.1 Run all gates once at the end: Android `build lint --stacktrace`, `:app:assembleGithubDebug`, touched-module unit tests, `openspec validate android-pull-refresh-inner-scroll --strict`
- [x] 4.2 Run extension `npm run check && npm run package` (after changelog regeneration) and record results in the mandatory notes file

## 5. Fixup: real layout, reversed scroller, hung page, help placement

- [x] 5.1 Inspect public homepage assets in the app WebView on `eksi_phone35`: message thread layout CSS rules reported in `design.md`; guard covers it; add fake-DOM case with the exact fixed/flex-column/auto-body structure
- [x] 5.2 Treat `flex-direction: column-reverse` scrollers by visual top: negative `scrollTop` values block until `-(scrollHeight - clientHeight)`; fake-DOM cases for scrolled up, visual top, and bottom
- [x] 5.3 Fail open after a 500 ms native per-touch deadline in `VerticalSwipeRefreshLayout`; `PullDecision.onTimeout()` + deterministic tests for timeout, late answer after timeout, and resolved touch unaffected; wiring assertion
- [x] 5.4 Move the help scrolling sentence after `Ayarlarda ... bu maddeler` so menu list and note stay together; wiring assertion
- [x] 5.5 Re-run targeted tests red then green; extension check/package; gates once; one scripted runtime pass; stop emulator
