## ADDED Requirements

### Requirement: A rotation keeps the screen alive

Every Android screen SHALL declare
`android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"`,
so a rotation, a split-screen resize or a fold re-lays-out the screen instead of
recreating it. This binds the Android client only; the extension is a browser
tab and is not recreated by a window change.

The WebView at `https://eksisozluk.com/` SHALL keep its live document across the
change: same address (including `?p=<n>` on a title such as
`https://eksisozluk.com/baslik--<id>?p=3`), same filter or sort the user chose,
same back stack (`WebView.canGoBack` / `copyBackForwardList`) and the same
reading position, with no new document load. A native screen SHALL keep the
views it had, including text typed into an input field and the scroll position of
its lists.

#### Scenario: Reading a title

- **WHEN** the user is on `https://eksisozluk.com/<slug>--<id>?p=3`, scrolled into the page, and rotates the phone
- **THEN** the same title, page and sort stay on screen, the entry that was at the top is still at or near the top, and the page is not fetched again

#### Scenario: Going back after rotating

- **WHEN** the user rotates while reading and then presses back
- **THEN** back goes through the same history as before the rotation, not out of the app

#### Scenario: The other pages

- **WHEN** the user rotates on the home page, on `https://eksisozluk.com/entry/<id>`, on a profile, on a search result, or on `listeler`, `toplu işlemler`, `işlem durumu`, `ayarlar`, `yardım` or the release notes
- **THEN** that screen and its position stay as they were

#### Scenario: A window resize

- **WHEN** the window is resized in split-screen
- **THEN** the page is laid out at the new size and is neither reloaded nor moved back to its start

### Requirement: A recreation keeps the address and reading place

Where a configuration change still recreates the activity — a day/night theme
switch, a font-size change, a density change — the browser SHALL load the same
address again and put the page back at the reading offset it had. Process death
SHALL use the same saved state when the system restores the task. This binds the
Android client only.

The saved address is the WebView's `url` (so an in-page `pushState` address such
as `?p=3` is what is kept) and the offset is `window.pageYOffset` reported by the
page, because `View.getScrollY()` is 0 for a WebView. The WebView's back/forward
list SHALL be saved and restored with it, so going back after the recreation
returns to the page the user came from instead of leaving the app.

#### Scenario: Switching to dark mode

- **WHEN** the user switches the system theme to dark while reading a title
- **THEN** the app is dark, the same title and page are shown, and the entry being read is at the same place

#### Scenario: Changing the font size

- **WHEN** the system font size changes from 1.0 to 1.3 while a title page is open mid-page
- **THEN** the same title and page are shown and the entry being read is still near the top

#### Scenario: The saved page does not finish first

- **WHEN** the saved address redirects or an error page finishes before the intended page
- **THEN** the reading offset is not applied to that page; when the saved page itself finishes it is applied there, and it is never offered to a page the user navigates to later

#### Scenario: The saved WebView state cannot be read

- **WHEN** the saved state was written by another WebView version or is corrupt
- **THEN** the browser loads the saved address (then the intent's, then the base page) instead of showing a blank screen

#### Scenario: A very long address

- **WHEN** the current URL is longer than 8 KB
- **THEN** it is not saved and the base page is restored; the browser's saved state stays under 100 KB

#### Scenario: Going back after the recreation

- **WHEN** the user opens a profile from page 2 of a title, changes the theme, and presses back
- **THEN** the title returns at page 2 and the place it was left, not the home page

#### Scenario: The app is killed in the background

- **WHEN** the system kills the process and the user returns to the task from recents
- **THEN** the saved address and offset are restored the same way the theme case is

### Requirement: The saved state is bounded

Because `onSaveInstanceState` runs on every trip to the background, the browser's
contribution to the Activity Bundle SHALL stay under 100 KB regardless of how
long the session is. The address and reading offset SHALL always be written. The
WebView's serialized back/forward list SHALL be written only when it is under
64 KB; otherwise it SHALL be dropped and the saved page SHALL restart the history
at itself. This binds the Android client only.

A WebView keeps at most 50 back/forward entries; their serialized size is not
bounded by that count because addresses can be long.

#### Scenario: A long reading session

- **WHEN** the user has made 60 navigations and presses HOME
- **THEN** the browser's saved state is small (measured 3,896 B in the 115,880 B-history case), the app is not killed with `TransactionTooLargeException`, and reopening from recents shows the same address and reading position with history starting at that page
