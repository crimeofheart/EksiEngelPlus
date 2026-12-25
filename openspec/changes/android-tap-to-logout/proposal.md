## Why

The app shows "giriş yapıldı: <nick>" at the top left, but signing out means finding
"terk" in the site's own menu.

## What Changes

- Tapping the signed-out session bar does what the site's own "giriş" link does.
- Tapping the signed-in session bar asks for confirmation, then loads Ekşi's sign-out
  link (`/terk`) in the WebView.
- The session monitor treats `/terk` as a page that can change the session (it only
  knew `/cikis`, which is not the site's link).

`frontend/app/` runtime code is **not** touched: the extension shows no login status,
and the site's own "terk" link is in the same browser.

## Capabilities

### New Capabilities

### Modified Capabilities
- `android-browsing`: signing in and out from the session bar.

## Non-goals

- Account switching, or clearing WebView cookies and storage.

## Impact

`BrowserActivity.kt`, `activity_browser.xml`, `strings.xml`, `SessionMonitor.kt`.
