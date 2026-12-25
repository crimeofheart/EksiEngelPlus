## Why

Pulling down on a long private message reloads the page instead of scrolling the
message back up. A message body is its own scrollable area inside the document:
the page itself is at the top, so `SwipeRefreshLayout`'s stock
`canChildScrollUp()` asks `WebView.canScrollVertically(-1)` about the document
only, is told "no", and claims the drag for refresh. The message list can never
be scrolled back up with a downward drag once it is scrolled down.

The owner reported this on the Android app. The private-message screen itself is
not fetched without login (`/mesajlar` answers 403), so the message layout was
checked against the site's public static files referenced from the public
homepage loaded in the app's WebView on `eksi_phone35` (devtools protocol):
`ekstat.com/css/ek$i-0ab2a9ce9ca4757d.css` and the four public JS bundles. The
thread layout rules are CSS-only: `.msg-v2.msg-thread-page` is `position:fixed`
with `height:100dvh`, `display:flex; flex-direction:column; overflow:hidden`;
`.msg-v2.msg-thread-page .msg-thread-body` / `#msg-thread-body` is a flex child
with `overflow-y:auto; overscroll-behavior-y:contain`; `html`/`body` with
`msg-thread-shell-active` are `overflow:hidden`. No public bundle installs a
touch/scroll handler for that screen, and the message CSS has no
`column-reverse`; the guard covers this structure. The fix still does not
depend on a message-screen selector or class name.

## What Changes

- A generic page-side scroll probe (`android/webview/src/main/assets/pull_guard.js`)
  that walks from the element under the finger through its ancestors (including
  shadow hosts) and the document scroller. Any touch-scrollable element there
  that can still move toward its visual top keeps the drag — including
  `flex-direction: column-reverse` scrollers whose `scrollTop` is 0 at the
  bottom and negative when scrolled up; at the visual top it allows refresh.
  Otherwise the drag may refresh.
- `PullDecision` + `PullGuard` in `core:ui`: the native refresh container asks
  the page once per touch at `ACTION_DOWN` and withholds `ACTION_MOVE` events
  from `SwipeRefreshLayout` while the answer is pending or when the page says
  the drag belongs to inner content. Only a new touch resets the decision; a
  late answer from an older touch is ignored. If the page does not answer
  within a short native deadline (500 ms, current touch only), the touch fails
  open to ALLOW so a hung renderer never leaves pull-to-refresh dead. No page
  guard or a null answer fails open to the previous pull-to-refresh behaviour.
- `BrowserActivity` wires the probe through the existing document-start bridge
  injection and `web.evaluateJavascript`; the probe returns a bare boolean and
  does not expose any data or capability to the page.
- Release note for the Android app and a line in the in-app help placed after
  the menu list and its `Ayarlarda ... bu maddeler` note, so the note still
  refers to the list; no version bump.

## Non-goals

- No change to session-bar tap/sign-in-out, operations, update gate, or any
  other browser behaviour.
- No network requests, polling, timers, DOM observers, or new touch listeners.
  The probe runs only when a touch starts and reads computed scroll state.
- No message-screen-specific selector, URL rule, or class name.
- No change to the extension: it has no pull-to-refresh gesture and its
  `frontend/app/` runtime code is untouched. Only the shared release-note data
  `frontend/app/assets/js/changelog.js` gains the required undated `0.6.8` app
  note with `extension: []`.

## Impact

- Affected specs: `android-browsing`
- Affected code: `android/webview/src/main/assets/pull_guard.js`,
  `android/webview/src/main/kotlin/org/duzgun/eksiengelplus/webview/BridgeHost.kt`,
  `android/core/ui/.../PullDecision.kt`,
  `android/core/ui/.../VerticalSwipeRefreshLayout.kt`,
  `android/app/.../BrowserActivity.kt`,
  `android/feature/settings/.../ReleaseNotes.kt`, help strings,
  `frontend/app/assets/js/changelog.js` (release-note data only).
- No new dependency; Node is used only by the JVM unit test harness to run
  fake-DOM checks, not by the app.
