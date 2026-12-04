## ADDED Requirements

These requirements bind the repo's release tooling, not either client's runtime. The APK/AAB
they publish belong to the **Android** client; the extension is not distributed through the
apps share. No requirement below changes or names any Ekşi Sözlük selector, URL or JSON shape,
because the tool never talks to the site.

### Requirement: Publish only the verified, signed dist artifacts

`tools/publish-apks.sh` SHALL take `frontend/publish/dist/eksiengelplus-<version>.apk` and
`.aab` for the version recorded in `android/version.json`, and SHALL refuse to copy anything
unless all of the following hold:

- every entry in `frontend/publish/dist/SHA256SUMS` verifies with `sha256sum --check`;
- the APK's signing certificate and the AAB's signing certificate both equal the pinned
  `UPLOAD_CERT` in `tools/build-release.sh`;
- neither archive contains a keystore, `.env`, `local.properties` or a PEM private key block.

It SHALL NOT rebuild, re-sign or otherwise modify the artifacts, and SHALL NOT require a git
tag or a clean tree.

#### Scenario: Tampered artifact is refused
- **WHEN** one byte is appended to `eksiengelplus-<version>.apk` so it no longer matches `SHA256SUMS`
- **THEN** the tool exits non-zero naming `SHA256SUMS`
- **AND** nothing is copied and no older file is removed

#### Scenario: Artifact from another key is refused
- **WHEN** the APK is signed with a certificate other than `UPLOAD_CERT`
- **THEN** the tool exits non-zero and the message names the upload key
- **AND** nothing is copied

#### Scenario: Dist version disagrees with the recorded version
- **WHEN** `android/version.json` says `0.6.7` and `dist/` holds only `0.6.6` artifacts
- **THEN** the tool exits non-zero naming the recorded version

#### Scenario: Archive carrying a keystore is refused
- **WHEN** the AAB contains an entry named `keystore.jks`
- **THEN** the tool exits non-zero naming that entry
- **AND** nothing is copied

### Requirement: Deterministic names and verified copies

The tool SHALL write exactly three files to the destination:
`EksiEngelPlus-<version>.apk`, the stable `EksiEngelPlus.apk` (the same bytes), and
`EksiEngelPlus-<version>.aab`. After each copy it SHALL re-read the destination file and
compare its SHA-256 with the source, removing the copy and failing on a mismatch. It SHALL NOT
copy the browser zips.

#### Scenario: Three files, byte for byte
- **WHEN** the tool publishes `0.6.6`
- **THEN** the destination contains `EksiEngelPlus-0.6.6.apk`, `EksiEngelPlus.apk` and
  `EksiEngelPlus-0.6.6.aab`
- **AND** each of their SHA-256 digests equals the corresponding entry in `SHA256SUMS`
  (`EksiEngelPlus.apk` equals the APK entry)

#### Scenario: Browser zips stay out of the share
- **WHEN** the tool publishes any version
- **THEN** no `*-chrome.zip` or `*-firefox.zip` appears in the destination

### Requirement: Prune only this app's older versioned files

The tool SHALL remove only files whose names match
`^(EksiEngelPlus|eksiengelplus)-[0-9]+\.[0-9]+\.[0-9]+\.(apk|aab)$` for a version other than
the one being published, plus a legacy stable `eksiengelplus.apk` whose bytes differ from the
stable copy being written. It SHALL leave every other file in the destination untouched,
including similarly named ones such as `EksiEngelPlus-mod.apk` and other apps' APKs.

#### Scenario: Older versions in both namings go
- **WHEN** the destination holds `EksiEngelPlus-0.6.5.apk`, `EksiEngelPlus-0.6.5.aab`,
  `eksiengelplus-0.6.3.apk` and `eksiengelplus.apk`
- **AND** the tool publishes `0.6.6`
- **THEN** all four are removed
- **AND** exactly `EksiEngelPlus-0.6.6.apk`, `EksiEngelPlus.apk` and
  `EksiEngelPlus-0.6.6.aab` remain for this app

#### Scenario: Decoys and other apps survive
- **WHEN** the destination also holds `OpenOTT-tv-1.7.1.apk`, `SportGuideTV-0.5.4.apk`,
  `EksiEngelPlus-mod.apk` and `EksiEngelPlus-notes.txt`
- **THEN** each is byte-for-byte unchanged after the publish

#### Scenario: Dry run changes nothing
- **WHEN** the tool runs with `--dry-run`
- **THEN** it prints the files it would copy and remove
- **AND** every file in the destination is byte-for-byte unchanged
