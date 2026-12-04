# Main-screen scroll-freeze harness (s2c)

Automated reproduction and frozen-state capture for the owner report "sometimes the
main screen is frozen, you cannot scroll down further than the visible screen".

Nothing here runs in the app. These are adb/CDP scripts for a debug build of the
`github` flavor (the debug build enables `WebView.setWebContentsDebuggingEnabled(true)`
behind `BuildConfig.DEBUG`, which CDP needs).

## `s2c-harness.sh <variant> <delay_ms> <iters> <tag>`

One iteration = bring the app into a fresh first process, launch it, swipe the way the
owner does, then decide whether the page is frozen.

| variant | what happens before each launch |
| --- | --- |
| `install` | `adb install -r <apk>` (the condition both live freezes were seen in) |
| `forcestop` | `am force-stop` only |
| `clear` | `pm clear` plus a generated identity seed so the release-notes screen does not cover the swipes |

The swipe burst is three fast flings and two slow drags, started `delay_ms` after
`am start` (300 ms = swiping while the home page is still loading).

Freeze verdict, all three required:

1. `document.readyState == "complete"`, page taller than the viewport by > 200 px, and
   not already at its end;
2. three probe swipes leave `scrollTop` unchanged and the URL unchanged;
3. two idle frames 1.2 s apart are byte-identical.

A page that is merely at its own end is `short`, never a freeze.

Results go to `/tmp/opencode/s2c/results-<tag>.tsv`. On a freeze the script saves
`s2c-frozen-<tag>.png`, `-cdp.json`, `-logcat.txt` (`-s SwipeRefreshGate:*`), `-dumpsys.txt` and
`-top.txt`, then exits 2.

Instrumentation it relies on (enable temporarily, both lines are debug-only):
`WebView.setWebContentsDebuggingEnabled(true)` in `BrowserActivity.onCreate` and a
`Log.d("SwipeRefreshGate", ...)` line in `VerticalSwipeRefreshLayout.onInterceptTouchEvent` printing
`actionMasked`, `y`, the horizontal latch, `canChildScrollUp()`, the returned value and
`isRefreshing`.

## `s2c-capture.mjs <label>`

Frozen-state capture over CDP, run by the harness automatically. Reports URL,
`readyState`, `scrollTop`/`scrollHeight`/`innerHeight`, `visualViewport`, computed
`overflow`/`position`/`touch-action`/`height` of `html` and `body`, the
`elementsFromPoint` stack at the swipe start point, inner scrollables, banner/consent
elements, `document.activeElement`, whether a Cloudflare challenge is shown, whether the
bridge is installed — then whether `window.scrollBy(0, 600)` moves the page and whether
CDP `Input.synthesizeScrollGesture` moves it. `programmaticMoved` true with
`synthMoved` false means the document is fine and the input path is not; both false with
`max > 200` means the document itself is unscrollable.

## Running it

```bash
cd android && JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:assembleGithubDebug
/tmp/opencode/s2c/harness.sh install 300 40 my-tag        # 40 fresh installs, swipe at 300 ms
APK=/path/to/other.apk /tmp/opencode/s2c/harness.sh install 300 40 head-tag
```

Pin the device: the script always uses `emulator-5580`.
