#!/usr/bin/env bash
# Regression tests for tools/publish-apks.sh.
#
# Every directory is a throwaway temp tree and apksigner, keytool and jarsigner
# are stubs, so the suite needs no keystore, no Android SDK and no real share.
# The real tools are exercised once by the release run itself.
#
# Run from the repository root:
#   bash tools/tests/test-publish-apks.sh
set -euo pipefail

repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
pin="$(sed -n 's/^UPLOAD_CERT=//p' "$repo/tools/build-release.sh" | head -n 1)"
[[ "$pin" =~ ^[0-9a-f]{64}$ ]] \
    || { echo "test-publish-apks: no UPLOAD_CERT in tools/build-release.sh" >&2; exit 1; }
other="$(printf 'a%.0s' {1..64})"
version=0.6.6

tmp="$(mktemp -d "${TMPDIR:-/tmp}/eksiengelplus-publish.XXXXXX")"
trap 'rm -rf "$tmp"' EXIT
failures=0
tests=0

pass() { printf 'ok   - %s\n' "$1"; }
fail() { printf 'FAIL - %s\n' "$1" >&2; failures=$((failures + 1)); }
check() { tests=$((tests + 1)); }

new_archive() {
    local path="$1" entry="$2"
    python3 - "$path" "$entry" <<'PY'
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1], 'w') as archive:
    archive.writestr(sys.argv[2], 'manifest')
    archive.writestr('classes.dex', 'not really a dex')
PY
}

setup() {
    work="$tmp/work"
    rm -rf "$work"
    mkdir -p "$work/repo/tools" "$work/share" "$work/sdk/build-tools/99.0.0" \
             "$work/jdk/bin" "$work/repo/android" \
             "$work/repo/frontend/publish/dist"

    [[ -f "$repo/tools/publish-apks.sh" ]] \
        || { echo "test-publish-apks: tools/publish-apks.sh is missing" >&2; exit 1; }
    cp "$repo/tools/publish-apks.sh" "$work/repo/tools/publish-apks.sh"
    chmod 755 "$work/repo/tools/publish-apks.sh"
    cp "$repo/tools/build-release.sh" "$work/repo/tools/build-release.sh"
    printf '{\n  "version": "%s"\n}\n' "$version" \
        > "$work/repo/android/version.json"

    dist="$work/repo/frontend/publish/dist"
    new_archive "$dist/eksiengelplus-$version.apk" 'AndroidManifest.xml'
    new_archive "$dist/eksiengelplus-$version.aab" 'BundleConfig.pb'
    (cd "$dist" && sha256sum "eksiengelplus-$version.apk" \
        "eksiengelplus-$version.aab" > SHA256SUMS)

    cat > "$work/sdk/build-tools/99.0.0/apksigner" <<EOF
#!/usr/bin/env bash
printf 'Signer #1 certificate SHA-256 digest: %s\n' "\${STUB_CERT_APK:-$pin}"
EOF
    cat > "$work/jdk/bin/keytool" <<EOF
#!/usr/bin/env bash
printf 'Certificate fingerprints:\n\t SHA256: %s\n' "\${STUB_CERT_AAB:-$pin}"
EOF
    printf '#!/usr/bin/env bash\nexit 0\n' > "$work/jdk/bin/jarsigner"
    chmod 755 "$work/sdk/build-tools/99.0.0/apksigner" "$work/jdk/bin/keytool" \
        "$work/jdk/bin/jarsigner"

    # The share also holds other apps, a similar but different name, older
    # EksiEngelPlus versions in both spellings, and a legacy stable name.
    for name in 'OpenOTT-tv-1.7.1.apk' 'SportGuideTV-0.5.4.apk' \
                'EksiEngelPlus-mod.apk' 'EksiEngelPlus-notes.txt' \
                'EksiEngelPlus-0.6.5.apk' 'EksiEngelPlus-0.6.5.aab' \
                'eksiengelplus-0.6.3.apk' 'eksiengelplus-0.6.3.aab' \
                'eksiengelplus.apk'; do
        printf 'decoy %s\n' "$name" > "$work/share/$name"
        printf 'decoy %s\n' "$name" > "$tmp/$name"
    done
}

run_publish() {
    ( cd "$work/repo" && env \
        ANDROID_HOME="$work/sdk" \
        EKSIENGEL_JAVA_HOME="$work/jdk" \
        ./tools/publish-apks.sh "$work/share" "$@" )
}

app_files() {
    ( cd "$work/share" && ls -1 \
        | grep -E '^(EksiEngelPlus(-[0-9]+\.[0-9]+\.[0-9]+)?\.(apk|aab)|eksiengelplus(-[0-9]+\.[0-9]+\.[0-9]+)?\.(apk|aab))$' \
        | sort || true )
}

names() {
    ( cd "$work/share" && ls -1 | sort )
}

# ------------------------------------------------------------------ cases

test_publish_copies_three_files_and_prunes_only_this_app() {
    check
    setup
    local out rc=0
    out="$(run_publish 2>&1)" || rc=$?
    if [[ $rc -ne 0 ]]; then
        fail "publish exits 0 (got $rc: $out)"
        return
    fi
    pass "publish exits 0"

    local remaining
    remaining="$(app_files)"
    if [[ "$remaining" == $'EksiEngelPlus-0.6.6.aab\nEksiEngelPlus-0.6.6.apk\nEksiEngelPlus.apk' ]]; then
        pass "exactly the three EksiEngelPlus files remain"
    else
        fail "exactly the three EksiEngelPlus files remain (got: ${remaining//$'\n'/, })"
    fi

    local name
    for name in 'EksiEngelPlus-0.6.5.apk' 'EksiEngelPlus-0.6.5.aab' \
                'eksiengelplus-0.6.3.apk' 'eksiengelplus-0.6.3.aab' 'eksiengelplus.apk'; do
        [[ ! -e "$work/share/$name" ]] && pass "removed $name" || fail "removed $name"
    done

    for name in 'OpenOTT-tv-1.7.1.apk' 'SportGuideTV-0.5.4.apk' \
                'EksiEngelPlus-mod.apk' 'EksiEngelPlus-notes.txt'; do
        if cmp -s "$tmp/$name" "$work/share/$name"; then
            pass "kept decoy $name unchanged"
        else
            fail "kept decoy $name unchanged"
        fi
    done

    cmp -s "$dist/eksiengelplus-$version.apk" "$work/share/EksiEngelPlus-$version.apk" \
        && pass 'versioned APK is the dist APK byte for byte' \
        || fail 'versioned APK is the dist APK byte for byte'
    cmp -s "$dist/eksiengelplus-$version.apk" "$work/share/EksiEngelPlus.apk" \
        && pass 'stable APK is the dist APK byte for byte' \
        || fail 'stable APK is the dist APK byte for byte'
    cmp -s "$dist/eksiengelplus-$version.aab" "$work/share/EksiEngelPlus-$version.aab" \
        && pass 'versioned AAB is the dist AAB byte for byte' \
        || fail 'versioned AAB is the dist AAB byte for byte'
    [[ "$out" == *sha256* ]] && pass 'report prints a sha256 column' \
        || fail 'report prints a sha256 column'
}

test_dry_run_changes_nothing() {
    check
    setup
    local before after out
    before="$(cd "$work/share" && sha256sum * | sort)"
    out="$(run_publish --dry-run 2>&1)" || {
        fail "dry run exits 0 ($out)"
        return
    }
    pass 'dry run exits 0'
    after="$(cd "$work/share" && sha256sum * | sort)"
    [[ "$before" == "$after" ]] && pass 'dry run leaves every file byte for byte' \
        || fail 'dry run leaves every file byte for byte'
    [[ "$out" == *'would copy'*'EksiEngelPlus-0.6.6.apk'* ]] \
        && pass 'dry run prints the APK it would copy' \
        || fail 'dry run prints the APK it would copy'
    [[ "$out" == *'would remove EksiEngelPlus-0.6.5.apk'* ]] \
        && pass 'dry run prints the old file it would remove' \
        || fail 'dry run prints the old file it would remove'
}

test_a_tampered_artifact_is_refused() {
    check
    setup
    printf 'tampered\n' >> "$dist/eksiengelplus-$version.apk"
    local out rc=0
    out="$(run_publish 2>&1)" || rc=$?
    [[ $rc -ne 0 ]] && pass 'tampered APK is refused' || fail 'tampered APK is refused'
    [[ "$out" == *SHA256SUMS* || "$out" == *checksum* ]] \
        && pass 'the refusal names the checksum' || fail 'the refusal names the checksum'
    [[ ! -e "$work/share/EksiEngelPlus-$version.apk" ]] \
        && pass 'no APK was copied' || fail 'no APK was copied'
    [[ -e "$work/share/EksiEngelPlus-0.6.5.apk" ]] \
        && pass 'old version was not pruned' || fail 'old version was not pruned'
}

test_a_wrong_signature_is_refused() {
    check
    setup
    local out rc=0
    export STUB_CERT_APK="$other"
    out="$(run_publish 2>&1)" || rc=$?
    unset STUB_CERT_APK
    [[ $rc -ne 0 ]] && pass 'wrong APK certificate is refused' \
        || fail 'wrong APK certificate is refused'
    [[ "$out" == *'not the upload key'* ]] && pass 'the refusal names the upload key' \
        || fail 'the refusal names the upload key'
    [[ ! -e "$work/share/EksiEngelPlus-$version.apk" ]] \
        && pass 'nothing was copied' || fail 'nothing was copied'
}

test_a_secret_inside_the_archive_is_refused() {
    check
    setup
    python3 - "$dist/eksiengelplus-$version.apk" <<'PY'
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1], 'w') as archive:
    archive.writestr('AndroidManifest.xml', 'manifest')
    archive.writestr('assets/keystore.jks', 'store')
PY
    (cd "$dist" && sha256sum "eksiengelplus-$version.apk" \
        "eksiengelplus-$version.aab" > SHA256SUMS)
    local out rc=0
    out="$(run_publish 2>&1)" || rc=$?
    [[ $rc -ne 0 ]] && pass 'archive carrying a keystore is refused' \
        || fail 'archive carrying a keystore is refused'
    [[ "$out" == *refusing*keystore.jks* ]] \
        && pass 'the refusal names the entry' || fail 'the refusal names the entry'
    [[ ! -e "$work/share/EksiEngelPlus-$version.apk" ]] \
        && pass 'nothing was copied' || fail 'nothing was copied'
}

test_a_legacy_stable_with_the_same_bytes_is_kept() {
    check
    setup
    # On the case-insensitive share this spelling is the stable APK itself, so
    # removing it after the copy would delete what was just published.
    cp "$dist/eksiengelplus-$version.apk" "$work/share/eksiengelplus.apk"
    local out rc=0
    out="$(run_publish 2>&1)" || rc=$?
    [[ $rc -eq 0 ]] && pass 'publish with an identical legacy stable exits 0' \
        || fail "publish with an identical legacy stable exits 0 ($rc: $out)"
    cmp -s "$dist/eksiengelplus-$version.apk" "$work/share/EksiEngelPlus.apk" \
        && pass 'the stable APK survives the prune' \
        || fail 'the stable APK survives the prune'
    [[ "$out" != *'removed eksiengelplus.apk'* ]] \
        && pass 'it is not reported as removed' \
        || fail 'it is not reported as removed'
}

test_a_dist_version_mismatch_is_refused() {
    check
    setup
    printf '{\n  "version": "0.6.7"\n}\n' > "$work/repo/android/version.json"
    local out rc=0
    out="$(run_publish 2>&1)" || rc=$?
    [[ $rc -ne 0 ]] && pass 'dist for another version is refused' \
        || fail 'dist for another version is refused'
    [[ "$out" == *0.6.7* ]] && pass 'the refusal names the recorded version' \
        || fail 'the refusal names the recorded version'
    [[ ! -e "$work/share/EksiEngelPlus-0.6.6.apk" ]] \
        && pass 'nothing was copied' || fail 'nothing was copied'
}

test_publish_copies_three_files_and_prunes_only_this_app
test_dry_run_changes_nothing
test_a_tampered_artifact_is_refused
test_a_wrong_signature_is_refused
test_a_secret_inside_the_archive_is_refused
test_a_legacy_stable_with_the_same_bytes_is_kept
test_a_dist_version_mismatch_is_refused

printf '\n%d checks, %d failed\n' "$tests" "$failures"
[[ $failures -eq 0 ]]
