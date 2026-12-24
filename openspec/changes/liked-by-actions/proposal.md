# PARKED (2026-12-24): do not implement until likers of other people's entries are visible

## Why

The wanted feature is block / mute / follow for the people who liked **someone else's**
entry, like the existing "favlayanları engelle". Ekşi does not expose that list today.
A version limited to the user's own entries was built, then discarded unreleased: there
is no reason to block the people who like your own entries.

## Unlock check

While signed in, on a liked entry written by **someone else**, run in the browser console:

    await (await fetch('/entry/begenenler?entryId=<id>',
      {headers: {'x-requested-with': 'XMLHttpRequest'}})).text()

If the result contains `<a href="/biri/`, the list is public and this change is worth doing.

## Findings (live site, 2026-12-24)

- Every entry `<li>` carries `data-likecount`, `data-isliked`, `data-isdisliked`.
- `GET /entry/begenenler?entryId=<id>` (XHR header) returns an HTML `<ul>` fragment.
- Other people's entries: the `<ul>` is empty (tried 3 to 3329 likes).
- Own entries: likes from before the feature are anonymous,
  `<li class="separated">+3 eski şükela</li>`. No entry with named likers was available,
  so the named markup is **unseen**.
- The site script opens the liker popup only for entries whose `data-flags` contains
  `myentry`. It has a `.show-caylak-like-link` handler (not seen live) that replaces the
  link with the fragment at its `href`.
- Favouriters, for comparison: `GET /entry/favorileyenler?entryId=<id>` returns
  `<ul><li><a href="/biri/x" target="_blank">@x</a></li></ul>`.
- Voting: `POST /entry/vote` and `/entry/removevote` with `{id, rate: 1|-1, owner}`
  (comments: `/yorum/vote`, `/yorum/removevote`).

## What Changes (once unlocked)

A "beğenenler" audience with block / mute / follow in the extension and the Android app,
plus the backend seed for its ban source. `frontend/app/` runtime code will be touched;
while parked, nothing is.

## Capabilities

### New Capabilities
- `liker-actions`: acting on the people who liked an entry.

### Modified Capabilities

## Non-goals

- Acting on the likers of your own entries only.
- Dislikers, comment votes, bulk liking or unliking.

## Impact

None while parked. See design.md for the files involved.
