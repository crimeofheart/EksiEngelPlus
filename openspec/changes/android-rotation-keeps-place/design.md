## Context

The browse surface is one `WebView` over the live site
(`android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt:345`,
which used to be `web.loadUrl(requested ?: base)`). It also carries the bridge that injects the
menu, so recreating it means re-downloading the document, re-running the
injection and starting a new `WebView` history.

Rotation is a configuration change. With nothing declared, the framework destroys
and recreates each activity; `BrowserActivity.onDestroy`
(`BrowserActivity.kt:179`) destroys the WebView explicitly, because leaving one
attached to a dead window leaks a renderer (the reason is documented above the
override). The new instance then calls `web.loadUrl(requested ?: base)`, which is
both the owner's "random entries" (the home page) and a network round trip.

The native screens (`ListsActivity`, `OperationsActivity`, `AuthorListActivity`,
`SettingsActivity`, `HelpActivity`, `ReleaseNotesActivity`, `GateActivity`) have a
narrower version of the same problem: a rotation recreates their views, so a list
scroll position and any half-typed input depend on the framework's saved view
state.

## Decisions

### Declare the configuration changes, do not recreate

Every shipped activity gets

```
android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"
```

(app manifest `:61` and `:64`; `feature/lists` `:17`, `:24`, `:35`;
`feature/settings` `:8`, `:13`, `:18`).

This is the shared mechanism: a screen opts in where it is declared, not with
per-screen code. Nothing is recreated for a rotation, a split-screen resize or a
fold, so the WebView keeps its document, its history and its scroll position, and
a native screen keeps its views exactly as they are. The layout itself adapts —
the WebView and every native screen are `match_parent` and relayout — and
`fitContentInsideSystemBars` (`core/ui/src/main/kotlin/org/duzgun/eksiengelplus/ui/Insets.kt:29`)
is an insets listener on `android.R.id.content`, so the landscape cutout and
navigation bars are re-applied by the same listener when the window changes.

`uiMode` and `fontScale` are deliberately **not** declared. Handling them without
recreating leaves the app's own chrome on the old theme or text size; the
framework has to rebuild those views, and pretending otherwise would trade a
correct-looking screen for a stale one.

### Restore the address and reading offset when recreation still happens

A theme switch, a font-size change, a density change and process death still
recreate `BrowserActivity`. There the WebView cannot be kept: its activity is
gone. So `onSaveInstanceState` (`BrowserActivity.kt:196`) stores `web.url` and the
last reading offset, and the first load in the new instance uses the saved
address (`BrowserSavedState.restore`, `BrowserSavedState.kt:103`). This is a reload of the same address, not of the home page; it
is the only reload left in the feature.

The back/forward list is saved with `WebView.saveState` and restored with
`restoreState` (written at `BrowserActivity.kt:199`, restored at `BrowserSavedState.kt:103`) before any load. Saving only
the address would put the user on the right page with no history behind it, which
was measured on the device: a theme switch on a profile opened from page 2 of a
title, followed by back, landed on the home page because the recreated WebView had
one entry.

The offset cannot come from the view. `WebView` scrolls its content in Chromium,
so `View.getScrollY()` returns 0 even after `window.scrollTo(0, 1200)` was
measured on the device. The page therefore reports `window.pageYOffset` from the
same debounced scroll handler that already saves it for back navigation
(`bridge.js:1953`, called from the debounced scroll handler, `pagehide` and
`load`), through the existing message
channel. `BridgeHost` maps the new `scroll` type onto a callback
(`BridgeHost.kt:110`, `:226`, `:262`), and `BrowserActivity` remembers the value
(`BrowserActivity.kt:259`) and puts the page back with JavaScript once the load
finishes (`BrowserActivity.kt:280`).

### Carried forward deliberately

- A theme/font recreation on `https://eksisozluk.com/` reloads the live gündem,
  so the entries can differ even though the address and the pixel offset are the
  same. A title page (`https://eksisozluk.com/<slug>--<id>?p=<n>`) is stable and
  comes back at the same entry (verified on the device). Keeping the WebView
  across those recreations would remove the reload but requires a retained
  fragment and an application-context WebView; that is more surface than the
  reported defect justifies, and the requirement for those changes is the same
  URL and reading position.
- A title that redirects to a canonical id (for example `itiraf--1080577` →
  `itiraf--47972`) drops a `?p=` query on a document load, because the site's own
  redirect does. That is site behaviour, unchanged by this fix; in-page paging
  and back navigation still work because they are `pushState` and keep the URL.

### The saved state has a ceiling

`onSaveInstanceState` is not a recreation-only callback: HOME, switching apps and
screen-off all run it, and the Bundle crosses Binder with a size limit shared by
the process. `WebView.saveState` serializes the whole back/forward list, which on
the owner's usage reached **115,880 bytes** after 60 searches in one session
(measured on the device, `s1c`), and a title of long addresses reached 81,592
bytes in the fixture. Copying that into the Activity Bundle unmeasured is a fatal
`TransactionTooLargeException` waiting for a long session.

`BrowserSavedState` (`android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserSavedState.kt`)
writes the address and offset first, measures the WebView state with
`Parcel.writeBundle(...).dataSize()`, and copies it in only below
`MAX_WEB_STATE_BYTES` (64 KB). Above it the WebView state is dropped and
`restoreState` is not attempted; the address + offset restore still runs, and the
new WebView's history starts at the current page. That is the stated degradation:
one back step instead of the app.

### Offset, fallback and size rules (s1d)

- The restored offset is applied only when the finished page is the saved one
  (`BrowserSavedState.offsetApplies`, `BrowserSavedState.kt:121`); fragment-only
  differences and a trailing slash are ignored. Redirect targets are deliberately
  not matched: a canonical-id redirect therefore opens at the top rather than at
  the wrong place, which is the safe choice without redirect bookkeeping.
- `restoreState` returning null — state from another WebView version or corrupt
  state — falls back to the saved address, then the intent's, then the base page
  (`BrowserSavedState.restore`, `BrowserSavedState.kt:103`). Without it the screen
  stayed blank after a WebView update.
- The delayed second offset application checks `webAlive`
  (`BrowserActivity.applyReadingOffset`, `:384`), so a recreate or finish inside
  the 500 ms window cannot push into a destroyed WebView.
- Addresses longer than `MAX_URL_CHARS` (8 KB) are not saved
  (`BrowserSavedState.kt:56`), and the total contribution (address + offset +
  history) is measured against `MAX_CONTRIBUTION_BYTES` (100 KB) before the
  history is copied in (`BrowserSavedState.kt:63`), so neither the per-state cap
  nor the total can be exceeded.

## Evidence

- `RotationKeepsPlaceTest`: rotates the device with `UiAutomation`, asserts the
  same activity and WebView, the same `?p=3` address, the same scroll offset, the
  same back-history length, and that the fixture was fetched exactly once. It
  fails before the manifest change (`rotation recreated the browser screen`) and
  passes after.
- `RecreationKeepsScrollTest`: scrolls the live home page to 1200, recreates the
  activity and asserts the offset comes back; fails with the restore block
  removed (`timed out waiting for the reading offset to come back`) and passes
  with it.
- `SavedStateSizeTest` also covers a >8 KB address (not saved), a forced total cap
  (history dropped, offset kept), a garbage WebView state (falls back to the saved
  URL) and the offset-applies rule.
- `SavedStateSizeTest`: builds 60 document loads (50 entries, the WebView's cap),
  measures 41,592 B of WebView state and 41,992 B of contribution; then a
  long-address history at 81,592 B, where the cap drops the state and the
  contribution is 8,296 B. Fails before the cap (`expected to be false`) and
  passes after.
- Runtime after 60 searches: `BrowserSavedState: webStateBytes=115880
  contributionBytes=3896`, no `TransactionTooLargeException`; `am kill` then
  recents restores q60 (`s1c-after-long-session.png`).
- `RecreationKeepsHistoryTest`: pushes `?p=3`, calls `ActivityScenario.recreate`,
  and asserts the back history and address survive; fails before the
  save/restore change and passes after.
- Runtime: `s1b-pd-before.png` / `s1b-pd-after.png` (process killed with
  `am kill`, reopened from recents: page 2/571 and same entry);
  `s1b-font.png` (font 1.3); `s1b-resize.png` (800 px width);
  `s1b-back-after-theme.png` (profile → theme → back lands on the title at the
  same place).
- Runtime: `s1-title-portrait.png` → `s1-title-landscape.png` →
  `s1-title-back-portrait.png` on `emulator-5580`, same title, same page, the
  same `luna` entry at the top; `s1-history.png` shows back going to the
  previous page of the title rather than leaving the app.
- `events` logcat around the two rotations contains no
  `wm_create_activity`/`wm_destroy_activity` for `org.duzgun.eksiengelplus`.
