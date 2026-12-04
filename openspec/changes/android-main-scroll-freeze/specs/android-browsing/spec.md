## ADDED Requirements

### Requirement: The browse surface stays touch-scrollable in every state

The Android client SHALL leave the document in the `WebView` of
`BrowserActivity` (`android/app/src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt:210`)
touch-scrollable in every state the app can reach, on every address it can be
showing: the feed `https://eksisozluk.com/`, a title `/<slug>--<id>` at any page
`?p=<n>`, an entry `/entry/<id>`, a profile `/biri/<nick>` and a search result
`/basliklar/ara?SearchForm.Keywords=<words>`.

"Touch-scrollable" means a vertical drag moves `window.scrollY` in the page while
`document.documentElement.scrollHeight` exceeds `innerHeight`, and keeps moving
it until the end of the document is reached. This binds the Android client only:
the extension scrolls a normal browser tab, with no `SwipeRefreshLayout`, no
full-window WebView and no injected full-screen menu between the finger and the
document, so there is no equivalent surface to guard.

The states that SHALL leave the page scrollable, each named because it was
tried on `emulator-5580` and is a distinct path through the activity's life:

- a cold start, repeatedly;
- a start while offline, then going online and loading the page;
- tapping the launcher icon while the app is already running;
- returning from a long stay in the background;
- returning after the system killed the process (`am kill`), from recents;
- a pull-to-refresh from the top of the page;
- opening a title and pressing back;
- opening and dismissing Ekşi's own menus, the entry "…" menu, the dropdowns
  and the search field;
- a rotation, in both directions, with the page part-way down;
- the start-up update check and any dialog, banner or snackbar it shows;
- logged out, which is the only state reachable without the owner's session.

#### Scenario: The owner's report

- **WHEN** the app's main screen (`https://eksisozluk.com/`) is on screen and the user swipes up
- **THEN** the page scrolls, and continues to scroll until the end of the gündem list is visible

#### Scenario: Starting while offline

- **WHEN** the app is started with no connection, shows the browser's error page, and the connection returns and the page is loaded
- **THEN** the page scrolls to its end like any other load

#### Scenario: Returning to a running app

- **WHEN** the user leaves the app with the home button and returns to it from the launcher, or after the system killed the process
- **THEN** the page shown scrolls to its end

#### Scenario: After the page's own chrome

- **WHEN** the user opens and dismisses the entry "…" menu, a dropdown, or the search field, and then swipes
- **THEN** the page scrolls and still answers taps

#### Scenario: After a rotation

- **WHEN** the phone is rotated while the page is part-way down, in either direction
- **THEN** the page stays where it was and still scrolls to its end

#### Scenario: After a pull-to-refresh

- **WHEN** the user pulls down at the very top, the page reloads, and the user swipes up
- **THEN** the page scrolls to its end

### Requirement: A page at its own end is not a frozen page

Because the report and the diagnosis both turn on "cannot scroll further", the
Android client SHALL be judged frozen only when the document is taller than the
viewport and a vertical drag does not change `window.scrollY`. A page at
`scrollHeight - innerHeight` that stops moving is correct behaviour, not a
defect, and no fix may make it scroll past its end. This binds the Android
client only.

#### Scenario: Swiping at the end of the list

- **WHEN** the gündem list is scrolled to its last row and the user swipes up again
- **THEN** the page stays at the end, and a downward swipe still scrolls back up

#### Scenario: A page that looks short

- **WHEN** a title has fewer entries than one screenful
- **THEN** the page does not scroll at all, and this is not reported as a freeze

### Requirement: A page's scroll lock is released with the interstitial that owns it

The Android client's injected bridge MUST NOT leave `<html class="scroll-lock">`
(`overflow-y: hidden`, from Ekşi's stylesheet) in place when the app itself hid the
element that justified it. A lock the site raised for its own panel MUST be left alone,
including one whose panel is laid out a moment after the class is added; the app has no
evidence it caused such a lock. A lock that outlives its overlay turns the page into one
that paints, answers `window.scrollTo`, and refuses every touch gesture — the "main
screen is frozen" report — and it also makes `WebView.canScrollVertically(-1)` read false
mid-page, which is what lets the pull-to-refresh container claim a downward drag there.

Binds the Android client only (`android/webview/src/main/assets/bridge.js`); the extension
never hides `#app-suggestion-container`, so it never removes the site's own close path and
the site unlocks the page itself.

#### Scenario: The interstitial is dismissed
- **WHEN** the page contains `#app-suggestion-container` with `#app-suggestion-choices`
  and the app's bridge hides it
- **THEN** the container is not displayed and `document.documentElement.className` no
  longer contains `scroll-lock`
- **AND** a vertical swipe moves the page.

#### Scenario: The lock outlives its container
- **WHEN** the app's bridge has hid `#app-suggestion-container` (`display: none`), `<html>`
  still carries `scroll-lock`, and no fixed or sticky overlay at least half a viewport
  tall is visible
- **THEN** the bridge removes the class and any inline `overflow-y: hidden`

#### Scenario: A lock whose overlay appears a moment later

- **WHEN** the page adds `scroll-lock` and builds the covering element 300 ms afterwards
- **THEN** the app leaves the class alone, because the app dismissed nothing on that page

#### Scenario: A lock under an open site menu

- **WHEN** a site menu is open with `scroll-lock` on `<html>` and `overflow-y: hidden`
- **THEN** a swipe does not move the page behind it, and the class survives the app's scans

#### Scenario: A lock that a dialog still justifies
- **WHEN** a visible fixed dialog (for example `#lightboxOverlay`) covers the page under
  `scroll-lock`
- **THEN** the bridge leaves the lock alone.

#### Scenario: The lock is applied while the page is already open
- **WHEN** the site adds or removes `scroll-lock` on `<html>` after load
- **THEN** the bridge notices the class change without a child-list mutation and applies
  the same rules.
