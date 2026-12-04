## Context

The release flow already builds everything locally. `tools/build-release.sh:31` pins the
upload certificate, `:83` and `:88` refuse an APK/AAB signed by any other key, and `:94-96`
write `eksiengelplus-<version>.{aab,apk}` plus `SHA256SUMS` into `frontend/publish/dist/`.
`CLAUDE.md:177-202` documents that flow and nothing after it puts those files on the apps
share.

Both sibling repos solve exactly this with a narrow script:

- `sportguidetv/tools/publish-apks.sh:6-13` documents `SportGuideTV-<version>.apk`, the
  stable `SportGuideTV.apk`, `SportGuideTV-<version>.aab`, and that only older
  `SportGuideTV-<x.y.z>.*` are deleted. `:171-172` compares source and copy by SHA-256,
  `:209-211` prunes only the strict versioned name, and `:279` parses `--dry-run`.
- `openott/tools/publish-apks.sh:15-17` does the same for `openott-{tv,debug,phone}-<version>.apk`
  with `:52-53` copy verification and `:67-69` strict prune matching.

This change follows their shape, not their build steps: unlike SportGuideTV, whose script
builds first (`:258-260`), this one consumes the dist artifacts, because EksiEngelPlus already
has `build-release.sh` and re-running it would mean a second build of the same version.

## Decisions

**Names.** `EksiEngelPlus-<version>.apk`, stable `EksiEngelPlus.apk`,
`EksiEngelPlus-<version>.aab`, matching the sibling `SportGuideTV-<version>.apk` convention
with this app's display name. The tool also removes the legacy lowercase
`eksiengelplus-<version>.apk` produced by hand earlier (the 0.6.3 file found on the share),
because it is the same package and certificate; nothing else is eligible.

**No browser zips.** Neither sibling copies extension artifacts to the share, and both store
uploads are manual from `frontend/publish/dist/`. Zips stay out.

**Prune scope.** Only names matching `^(EksiEngelPlus|eksiengelplus)-[0-9]+\.[0-9]+\.[0-9]+\.(apk|aab)$`,
plus the legacy stable `eksiengelplus.apk` when it is not byte-identical to the stable copy
being written. `EksiEngelPlus-mod.apk` and `EksiEngelPlus-notes.txt` are deliberately not
matched; the test seeds both and asserts they survive.

**Case-insensitive share.** The CIFS mount treats `EksiEngelPlus.apk` and `eksiengelplus.apk`
as one file, but reports a different synthetic inode for each spelling, so an inode check
cannot tell them apart. The first version of the tool deleted the stable copy it had just
written. The fix is to decide the legacy stable file's fate *before* copying and to compare
bytes again after it: record `eksiengelplus.apk` only when its bytes differ from the stable
APK written, and skip it if the post-copy file is identical (which is what the same file looks
like through the other spelling). A genuinely older stable APK is still removed.

**Verification before and after.** `sha256sum --check --quiet SHA256SUMS` runs in `dist/`
before anything is copied, so a tampered artifact is refused with the file named. Each copy is
then re-read and compared with its source hash; a mismatch removes the partial copy and fails.
Signatures are checked on the source: `apksigner verify --print-certs` for the APK and
`keytool -printcert -jarfile` for the AAB, both against the single `UPLOAD_CERT` value parsed
out of `build-release.sh:31` rather than a second copy of the pin.

**Secret scan.** The APK/AAB are zipped; a keystore or a private key accidentally bundled into
one would be published to every machine on the LAN. Both archives are unpacked to a temp dir
and refused if an entry name is a keystore/`.env`/`local.properties` or any text entry carries
a PEM private-key block. Same intent as `sportguidetv/tools/publish-apks.sh:17-20`.

**Default destination.** `/mnt/zmbshare/Download2/APKs`, overridable by the first argument or
`$EKSIENGELPLUS_APK_DIR`. `CLAUDE.md:194-201` documents it.

## Risks

- The share is a network mount: a copy can fail mid-write. Each copy is verified after `cp`
  and deleted on mismatch, so the previous version's file is never left replaced by a
  half-written one under the same name.
- A future rename of the app would orphan the old names on the share. That is a manual
  cleanup; the tool refuses to guess.
- The test uses stub `apksigner`/`keytool` binaries and synthetic zips, so it proves the
  tool's logic, not the real signing chain. `build-release.sh` already proves the real chain
  when it builds, and the live 0.6.6 publish produced byte-identical copies.
