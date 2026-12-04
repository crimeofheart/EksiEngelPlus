## Why

The release artifacts only reach the website's `/download/` page and the stores. The owner
sideloads builds from the apps share on the NAS (`/mnt/zmbshare/Download2/APKs`), where the
OpenOTT and SportGuideTV repos already publish theirs, and asked why EksiEngelPlus was not
there: "Why it is not on apps folder? Add it there and delete older versions, just like how
we do on openott and sportguidetv repos."

That share is shared with other apps, holds ~167 entries, and is case-insensitive. Copying by
hand is how a file belonging to another app gets deleted and how a half-copied APK gets
installed.

## What Changes

- New `tools/publish-apks.sh [<dest-dir>] [--dry-run]`. It takes the already-built
  `frontend/publish/dist/eksiengelplus-<version>.{apk,aab}`, never rebuilds, and:
  - refuses unless `SHA256SUMS` verifies for the recorded `android/version.json` version;
  - refuses unless the APK and AAB carry the pinned upload certificate
    (`UPLOAD_CERT` in `tools/build-release.sh`);
  - refuses an archive that carries a keystore, `.env`, `local.properties` or a private key;
  - writes `EksiEngelPlus-<version>.apk`, the stable `EksiEngelPlus.apk` and
    `EksiEngelPlus-<version>.aab`, re-reading every copy and comparing SHA-256 with the source;
  - prunes only this app's older versioned files, including the legacy lowercase
    `eksiengelplus-<version>.apk` naming.
- Browser zips are not copied: they are store uploads only, matching both sibling repos.
- `tools/tests/test-publish-apks.sh` covers the tool in a scratch directory seeded with other
  apps' decoys and older EksiEngelPlus files.
- `CLAUDE.md`, `AGENTS.md` and `frontend/publish/README.md` get the new step in the release
  flow. `AGENTS.md` and the README also lose their stale claim that CI attaches the four
  release files; it does not.

**`frontend/app/` runtime code is not touched.** This is release tooling plus documentation;
nothing the extension or the app runs changes.

## Impact

- Affected specs: `local-share-publish` (new capability)
- Affected code: `tools/publish-apks.sh`, `tools/tests/test-publish-apks.sh`,
  `CLAUDE.md`, `AGENTS.md`, `frontend/publish/README.md`
- No version bump, no app or extension code, no Android build.

## Non-goals

- Rebuilding or re-signing anything: the tool consumes `frontend/publish/dist/` as built by
  `tools/build-release.sh`.
- Touching another app's files on the share, or deleting anything not provably EksiEngelPlus.
- Publishing the browser zips to the share; they go to the Chrome Web Store and AMO.
- Changing what `build-release.sh --upload-apk` does for the website.
- Making the share mount, or requiring it: a missing/unwritable destination fails loudly.
