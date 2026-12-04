## 1. Reproduce and locate

- [x] 1.1 Reproduce on `emulator-5580`: open a multi-page title, page to 4, scroll to the middle, rotate; record that a new activity loads the home/deep-link page, the WebView is destroyed and the history is lost (`s1-before-*.png`)
- [x] 1.2 Identify the cause: no `configChanges` in the manifests, `BrowserActivity.onDestroy` destroys the WebView, `onCreate` loads `requested ?: base` again
- [x] 1.3 Phase gate: `cd frontend/app && npm run check && npm run package`

## 2. Keep the screens alive

- [x] 2.1 Declare `orientation|screenSize|screenLayout|smallestScreenSize` on `BrowserActivity` and `GateActivity`
- [x] 2.2 Declare the same set on `ListsActivity`, `OperationsActivity`, `AuthorListActivity`, `SettingsActivity`, `HelpActivity`, `ReleaseNotesActivity`
- [x] 2.3 Verify on `emulator-5580` that the title keeps title, page, sort, entry position and back history, portrait → landscape → portrait, with no activity create/destroy in the `events` log and no reload (`s1-title-*.png`, `s1-history.png`)
- [x] 2.4 Verify with `cd frontend/app && npm run check && npm run package`

## 3. Keep the place across the recreations that remain

- [x] 3.1 Report `window.pageYOffset` from `bridge.js` to the host through the existing message channel, debounced with the scroll-memory write
- [x] 3.2 Handle the `scroll` type in `BridgeHost` and remember the offset in `BrowserActivity`
- [x] 3.3 Save `web.url` and the offset in `onSaveInstanceState`; load the saved address and restore the offset after load in a new instance
- [x] 3.4 Verify theme switch on a title page keeps title, page and entry (`s1-theme-before.png`, `s1-theme.png`); state that a dynamic gündem may differ after the same-address reload
- [x] 3.5 Verify with `cd frontend/app && npm run check && npm run package`

## 4. Regression tests

- [x] 4.1 `RotationKeepsPlaceTest`: rotate the real `BrowserActivity`, assert same activity/WebView/address/offset/back history and exactly one fixture fetch; show it failing before the manifest change and passing after
- [x] 4.2 `WiringTest.everyScreenSurvivesARotationWithoutRecreating`: assert every shipped screen declares the shared set in the merged manifest; show it failing before and passing after
- [x] 4.3 Run `:app:connectedGithubDebugAndroidTest` and `:webview:connectedDebugAndroidTest` on `emulator-5580`
- [x] 4.4 Phase gate: `cd frontend/app && npm run check && npm run package`

## 5. Gates and close-out

- [x] 5.1 `cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew build lint --stacktrace`
- [x] 5.2 `cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:assembleGithubDebug`
- [x] 5.3 `cd frontend/app && npm run check && npm run package`
- [x] 5.4 Verify process death from recents (`s1b-pd-before.png`, `s1b-pd-after.png`: same title, page 2/571, same entry at the top)
- [x] 5.5 `openspec validate android-rotation-keeps-place --strict`

## 6. Fixup s1b

- [x] 6.1 Put `onSaveInstanceState` back under its own KDoc, after `onDestroy`, so each comment precedes its function
- [x] 6.2 Keep the WebView back/forward list across a recreation with `WebView.saveState`/`restoreState`, not only the current address
- [x] 6.3 `RecreationKeepsHistoryTest`: recreate the real browser screen and assert the back history and `?p=3` address survive; fails before the save/restore change, passes after
- [x] 6.4 Verify theme → back keeps the title where it was left (`s1b-back-after-theme.png`)
- [x] 6.5 Verify font-size 1.3 keeps the title, page and entry (`s1b-font.png`), and a width resize keeps them too (`s1b-resize.png`)
- [x] 6.6 Phase gate: `cd frontend/app && npm run check && npm run package`

## 7. Fixup s1c — bounded saved state

- [x] 7.1 Measure `WebView.saveState` on a 50-entry history: 41,592 B for the automated fixture; 115,880 B after the 60-search runtime session
- [x] 7.2 Cap the WebView state at 64 KB (`BrowserSavedState.MAX_WEB_STATE_BYTES`), keep URL + offset always, fall back to them when over the cap
- [x] 7.3 `SavedStateSizeTest`: a 60-load history stays under `MAX_CONTRIBUTION_BYTES`, a long-address history crosses the cap and falls back while URL/offset survive; fails before the cap (`expected to be false`), passes after
- [x] 7.4 Runtime long session (60 searches) → HOME: `webStateBytes=115880 contributionBytes=3896`, no `TransactionTooLarge`, no crash; `am kill` + recents restores q60 (`s1c-after-long-session.png`)
- [x] 7.5 Gates green: unit tests + assemble + lint, connected app suite, `openspec validate --strict`
- [x] 7.6 Phase gate: `cd frontend/app && npm run check && npm run package`

## 8. Fixup s1d — restore correctness

- [x] 8.1 `RecreationKeepsScrollTest`: scroll the live page to 1200, recreate, assert the offset returns; fails with the restore block removed, passes with it
- [x] 8.2 `restoreState` null/empty falls back to the saved URL, then requested, then base; tested with a garbage WebView state
- [x] 8.3 The offset applies only to the saved page (`offsetApplies`); a redirect/error page finishing first does not consume it
- [x] 8.4 The delayed offset application is guarded by `webAlive`
- [x] 8.5 Total contribution enforced (`MAX_CONTRIBUTION_BYTES`) and the URL bounded at 8 KB, falling back to base; `SavedStateSizeTest` extended
- [x] 8.6 Design references updated to current lines; every phase ends with the extension gate
- [x] 8.7 Quick runtime re-check: rotation on a title mid-page and a theme switch keep the place (`s1d-rotate.png`, `s1d-theme.png`)
- [x] 8.8 Phase gate: `cd frontend/app && npm run check && npm run package`
