## 1. Write the tool

- [x] 1.1 `tools/publish-apks.sh`: argument/default destination parsing, `--dry-run`, version from `android/version.json`
- [x] 1.2 Verify `SHA256SUMS`, the pinned `UPLOAD_CERT` (parsed from `tools/build-release.sh:31`), APK/AAB signatures and both archives' contents before copying
- [x] 1.3 Copy to `EksiEngelPlus-<version>.apk`, `EksiEngelPlus.apk`, `EksiEngelPlus-<version>.aab`; re-read each copy and compare SHA-256
- [x] 1.4 Prune only strict older versioned names, both Pascal and legacy lowercase, plus a differing legacy stable file; never touch another app's files
- [x] 1.5 Verify with `cd frontend/app && npm run check` (`npm run package` is deliberately skipped: it empties `frontend/publish/dist/`, including the signed artifacts the tool consumes)

## 2. Prove it on the share

- [x] 2.1 `tools/publish-apks.sh --dry-run`: correct plan, nothing changed
- [x] 2.2 Publish `0.6.6`; confirm the three files' SHA-256 equal `SHA256SUMS` and the only removed file is the proven `eksiengelplus-0.6.3.apk`
- [x] 2.3 Fix the case-insensitive-share bug found live (the stable copy was pruned through the legacy spelling), re-run, and confirm `EksiEngelPlus.apk` survives
- [x] 2.4 Verify with `cd frontend/app && npm run check`

## 3. Regression test

- [x] 3.1 `tools/tests/test-publish-apks.sh`: scratch repo + destination with other apps' decoys, a similar-but-different name, older versions in both namings, legacy stable and notes file
- [x] 3.2 Assert exactly three files for this app, decoys byte-identical, copies byte-identical, dry run inert, tampered artifact refused, wrong certificate refused, keystore-carrying archive refused, dist/version mismatch refused, and an identical-bytes legacy stable kept
- [x] 3.3 Record it failing before the tool existed and passing after
- [x] 3.4 Verify with `cd frontend/app && npm run check`

## 4. Document and validate

- [x] 4.1 `CLAUDE.md` release flow: `tools/publish-apks.sh` after `build-release.sh --upload-apk`, plus default destination, prune scope, zips excluded and the test command
- [x] 4.2 `AGENTS.md` and `frontend/publish/README.md`: add the step and remove the stale "CI attaches four assets / prune job" text
- [x] 4.3 `openspec validate local-share-publish --strict`
- [x] 4.4 Gates: `bash tools/tests/test-publish-apks.sh`, `cd frontend/app && npm run check`, `git diff --check`
