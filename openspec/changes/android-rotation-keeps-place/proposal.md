## Why

Reading a title in portrait and turning the phone to landscape resets the app to
the home page: the title, the page within it, the filter and the entry being read
are all gone, and the back stack with them. The owner reported it as "shows
random entries".

`BrowserActivity` declares no `android:configChanges`, so a rotation recreates
the activity. `onDestroy` destroys its WebView on purpose
(`android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt:192`),
and `onCreate` builds a new one and loads the launch URL again — on a VIEW intent
the original deep link, otherwise `https://eksisozluk.com/` — which is a fresh
network request and a fresh history. The same is true of every other screen: its
own scroll position and typed text are at the mercy of what the framework happens
to save.

Two screens are involved in the fix: the WebView screens, where only the live
document and its history hold the reading place, and the native screens, whose
state lives in their views.

## What Changes

- Every activity declares `orientation|screenSize|screenLayout|smallestScreenSize`
  in `android:configChanges`, so a rotation or a window resize never recreates a
  screen. The WebView is not recreated, so there is no reload, no lost history and
  no lost element.
- For the configuration changes that still recreate an activity (day/night theme,
  font size, density, process death), `BrowserActivity` saves the current address
  and reading offset in its instance state and restores both after the page loads.
- `bridge.js` reports the page's `window.pageYOffset` to the host in the same
  debounced handler that already remembers it for back navigation. The WebView
  scrolls its content internally, so `View.getScrollY()` is always 0 and cannot be
  used for this.

## Impact

- Affected specs: `android-browsing`
- Affected code: `android/app/src/main/AndroidManifest.xml`,
  `android/feature/lists/src/main/AndroidManifest.xml`,
  `android/feature/settings/src/main/AndroidManifest.xml`,
  `android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt`,
  `android/webview/src/main/kotlin/org/duzgun/eksiengelplus/webview/BridgeHost.kt`,
  `android/webview/src/main/assets/bridge.js`
- **`frontend/app/` runtime code is not touched.** The extension has no
  equivalent bug: a browser tab is not recreated when the window is resized or
  rotated, so the parity rule has nothing to mirror. The change is Android-only.
- New regression tests: `RotationKeepsPlaceTest` (browser rotation keeps the same
  WebView, address, scroll offset and back history, with the fixture fetched
  exactly once) and `WiringTest.everyScreenSurvivesARotationWithoutRecreating`
  (the merged manifest declares the shared mechanism for every shipped screen).

## Non-goals

- Remembering the reading place across a full uninstall, or storing it outside
  the task's saved state. Process death is covered only as far as the system's
  saved state reaches.
- Keeping a WebView alive across the recreations that a theme or font-size change
  triggers; those load the same address again and put the reader back at the same
  offset (measured in the verification, see `design.md`).
- Changing anything about how Ekşi pages themselves paginate, filter or render.
- The extension and the backend: no behaviour there changes.
