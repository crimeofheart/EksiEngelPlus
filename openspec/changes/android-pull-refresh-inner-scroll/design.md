## Context

`activity_browser.xml:99-102` places the `WebView` as the direct child of
`VerticalSwipeRefreshLayout` (`id/webRefresh`). The prior
`android-refresh-and-swipe-navigation` change made that container refuse
horizontal drags (`VerticalSwipeRefreshLayout.kt:68` before this change) but it
still inherited stock `SwipeRefreshLayout.canChildScrollUp()`, which consults
only the child WebView's document scroll. Nested scrollable content inside the
page (a long message body, a popup, a reply text area) is invisible to it.

`BridgeHost.kt:120` loads the injected asset and `BridgeHost.kt:175-184`
registers it at document-start on the allowed Ekşi origins, with
`pendingFallbackScript` (`BridgeHost.kt:189`) for older WebViews. That existing
mechanism is reused; no new bridge message type or listener is added.

## Decisions

### One generic probe, queried only at touch start

`pull_guard.js` installs `window.__eksiEngelPullGuard.canPullAt(x, y)`. It uses
`document.elementFromPoint(x, y)`, then walks the element and its ancestors
(including `ShadowRoot.host`) plus `document.scrollingElement`. An element
blocks refresh when all hold:

- it has overflowed content (`scrollHeight > clientHeight`),
- it can still move toward its visual top (`scrollTop > 0` normally; for
  `flex-direction: column-reverse`, `scrollTop > -(scrollHeight - clientHeight)`
  because `scrollTop` is 0 at the bottom and negative when scrolled up),
- it is the document/root scroller, or its computed `overflow-y` is one of
  `auto`, `scroll`, `overlay` (touch can scroll it).

No selector, class or URL is special-cased. The native side passes view
fractions and multiplies by `window.innerWidth` / `window.innerHeight` in
`BrowserActivity.kt:236-256`; the page returns only a boolean (or null when
the guard is absent). The probe adds no event listeners, timers, observers, DOM
writes or network calls.

### Real message layout checked in public site assets

Loaded public homepage in the app WebView on `eksi_phone35` and read its
stylesheet/script URLs through devtools protocol; fetched `ekstat.com` assets.
The message thread rules (CSS) are:

- `.msg-v2.msg-thread-page`: `position:fixed; left:0; right:0; top:0;
  height:100vh; height:100dvh; display:flex; flex-direction:column;
  overflow:hidden`
- `.msg-v2.msg-thread-page .msg-thread-view`: `display:flex;
  flex-direction:column; height:100%; min-height:0; overflow:hidden`
- `.msg-v2.msg-thread-page .msg-thread-body, ... #msg-thread-body`:
  `flex:1 1 auto; min-height:0; overflow-x:hidden; overflow-y:auto;
  -webkit-overflow-scrolling:touch; overscroll-behavior-y:contain`
- `.msg-v2.msg-thread-page .msg-thread-footer`: `position:relative;
  flex:0 0 auto; ... z-index:2`
- `html.msg-thread-shell-active` / `body.msg-thread-shell-active`:
  `overflow:hidden; overscroll-behavior:none` (`body` with `!important`)
- `body:has(.msg-v2)`: `overflow-x:hidden`
- No message CSS uses `flex-direction: column-reverse`
  (`#support-pool .sp-bubble.out` uses `row-reverse` only); no public JS bundle
  contains a `msg-thread` touch/scroll handler or `preventDefault` for it.

The guard walks from the hit node to `.msg-thread-body` (computed `overflow-y:
auto`, scrolled or not), and the shell's `overflow:hidden` ancestors are
excluded; at the body's top `scrollTop` is 0 so refresh is allowed. Covered.
A fake-DOM case in `pull_guard_test.mjs` mirrors this exact fixed/flex-column/
auto-body structure.

### Deferral rather than a native guess

`PullDecision` (pure Kotlin, `core/ui/.../PullDecision.kt`) has states ALLOW,
BLOCK and PENDING, plus horizontal and multi-touch latches. On `ACTION_DOWN`:

- no `pullGuard` → ALLOW (Listeler, İşlem durumu unchanged);
- guard present → PENDING and an async query with a request id.

`VerticalSwipeRefreshLayout.onInterceptTouchEvent` always forwards
`ACTION_DOWN` to `super` so stock drag state resets, but forwards `ACTION_MOVE`
only when `decision.mayIntercept()` is true. While PENDING or BLOCKED the move
stays with the WebView, so the inner scroll area receives the gesture and no
`ACTION_CANCEL` is sent to it. Once the page answers ALLOW, the next move can be
intercepted as before. An empty/null answer fails open to ALLOW so a page
without the injected script keeps the old behaviour; the request id ignores
answers from an earlier touch, and UP/CANCEL invalidates the pending request.
Second finger latches refusal for the gesture.

Each touch also arms a native `Handler.postDelayed` deadline of
`ANSWER_TIMEOUT_MS = 500L`. If no answer has arrived when it fires for the
current request id, `PullDecision.onTimeout()` turns PENDING into ALLOW, so a
hung renderer cannot leave pull-to-refresh dead. A page answer arriving after
that is ignored because `onAnswer` only acts while PENDING; the deadline is
cancelled on answer and on UP/CANCEL or a new DOWN.

### Edge cases

- **Nested scrollers:** every ancestor is checked, so if the inner area is at
  its top but an outer scrollable area is scrolled, the outer one wins and
  blocks refresh (matching touch scroll chaining).
- **Script-scrolled `overflow:hidden` box:** `scrollTop > 0` is excluded because
  Chromium does not give that box touch scrolling; counting it would make a
  downward drag a dead gesture. It falls back to document/refresh behaviour.
- **Cross-origin iframe:** its document is unreadable from the top frame; the
  `iframe` element itself is not treated as a scroller, so the parent state
  decides and the WebView's stock child check still applies. A scrolled
  document inside such an iframe is a known limitation of this generic probe.
- **Navigation mid-drag:** the answer applies to the touch that asked; the next
  touch asks the new document afresh. If the page script is absent (e.g. an
  error page), the guard returns null and refresh is allowed.

Existing defects deliberately carried forward: the horizontal tie-break still
goes to refresh and horizontal drags are refused for the rest of that gesture
(`PullDecision.onMove`); the `overflow:hidden` and cross-origin iframe limits
above; stock `SwipeRefreshLayout` still owns the final vertical-drag and
distance thresholds once a touch is allowed.

## Risks

- Querying `evaluateJavascript` once per touch adds one tiny main-thread bridge
  round trip at `ACTION_DOWN`; it is bounded to touch start, not continuous.
- If the WebView is destroyed while a query is in flight, the callback either
  never fires (the PENDING state is dropped on the next touch/UP) or completes
  with null; it does not crash.
- The site could change its message markup, but the probe is selector-free, so
  it does not depend on that markup.
