## Context

The liker list is the favouriter list behind another endpoint, so the FAV pipeline is
reused end to end. A trial implementation on 2026-12-24 passed all suites, about 230
changed lines.

## Where it goes

- **Extension**: new `BanSource` in `enums.js` and `contentEnums.js` (16 was free);
  `queue.js` (complexity, description); `notificationHandler.js`; `background.js` shares
  the FAV branch and swaps only the scrape call; `scrapingHandler.js` next to
  `scrapeAuthorNamesFromFavs`; menu items in `script.js`; a `scripts/test-*.mjs` added to
  the list in `ext.mjs`.
- **Android**: `Enums.kt` + `EnumsTest`; `ScrapeClient` (`parseFavouriters` already fits);
  a copy of `FavActionTask` in `Tasks.kt`; `OpsModule.kt`; `OperationLabel.kt` +
  `strings.xml`; `bridge.js`; the ban source count in `ParityTest`.
- **Backend**: seed the ban source in both `api` and `client_data_collector`; add it to
  `relations_of` in `history/legacy.py`. Deploy before the clients, or run reports are
  rejected.
- **Release notes**: `changelog.js` and `ReleaseNotes.kt`.

## Open questions

- Markup of a named liker and of the novice link: capture both before writing the parser.
- Whether dislikes or old anonymous likes change shape when the list opens up.
