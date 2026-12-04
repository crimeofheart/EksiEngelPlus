#!/usr/bin/env bash
# Publish the release APK and Play bundle to a folder (the apps share the owner
# installs from), keeping only the current version. Mirrors the sibling tools in
# OpenOTT and SportGuide TV.
#
# Usage:
#   tools/publish-apks.sh [<dest-dir>] [--dry-run]
#
# <dest-dir> defaults to /mnt/zmbshare/Download2/APKs (or $EKSIENGELPLUS_APK_DIR).
# Run it after tools/build-release.sh has written frontend/publish/dist/; it
# never builds anything.
#
# Writes exactly:
#   EksiEngelPlus-<version>.apk   the sideload build (installs its own updates)
#   EksiEngelPlus.apk             the same file under the share's stable name
#   EksiEngelPlus-<version>.aab   the bundle for the Play Console upload
# and deletes only older EksiEngelPlus versioned files, in this spelling and in
# the older lowercase eksiengelplus-<version> spelling. Nothing else in the
# folder is read, written or removed; the folder also holds other apps.
#
# Browser zips stay out: they are store uploads only, exactly as in the sibling
# publish tools.
#
# Before copying anything it verifies SHA256SUMS, the APK and AAB certificate
# against the upload certificate pinned in tools/build-release.sh, and refuses an
# archive carrying a keystore, .env, local.properties or a private key. Every
# copy is verified by SHA-256 again.
#
# --dry-run prints the plan and touches nothing.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
dist="$root/frontend/publish/dist"
version_file="$root/android/version.json"
name=EksiEngelPlus
default_dest=/mnt/zmbshare/Download2/APKs
java_home="${EKSIENGEL_JAVA_HOME:-/usr/lib/jvm/java-17-openjdk}"

die() { echo "publish-apks: $*" >&2; exit 1; }
note() { printf '%s\n' "$*"; }

usage() {
    echo "usage: $0 [<dest-dir>] [--dry-run]" >&2
    exit 2
}

read_version() {
    local version
    version="$(sed -n \
        's/^[[:space:]]*"version"[[:space:]]*:[[:space:]]*"\([0-9][0-9.]*\)".*/\1/p' \
        "$version_file" | head -n 1)"
    [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] \
        || die "no usable version in ${version_file#"$root"/}"
    printf '%s\n' "$version"
}

verify_checksums() {
    local sums="$dist/SHA256SUMS" file
    for file in "eksiengelplus-$version.apk" "eksiengelplus-$version.aab"; do
        [[ -f "$dist/$file" ]] \
            || die "missing $file in ${dist#"$root"/} (run tools/build-release.sh first)"
        grep -qE "^[0-9a-f]{64}  ${file//./\\.}$" "$sums" 2>/dev/null \
            || die "SHA256SUMS has no entry for $file"
    done
    ( cd "$dist" && sha256sum --check --quiet SHA256SUMS ) \
        || die "SHA256SUMS does not match the artifacts in ${dist#"$root"/}"
}

# The certificate build-release.sh pins, parsed rather than duplicated so the
# two tools cannot disagree.
read_upload_cert() {
    local cert
    cert="$(sed -n 's/^UPLOAD_CERT=\([0-9a-f]\{64\}\)$/\1/p' \
        "$root/tools/build-release.sh" | head -n 1)"
    [[ -n "$cert" ]] || die "no UPLOAD_CERT pin in tools/build-release.sh"
    printf '%s\n' "$cert"
}

find_apksigner() {
    local sdk build_tools
    sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [[ -z "$sdk" && -f "$root/android/local.properties" ]]; then
        sdk="$(sed -n 's/^sdk\.dir=//p' "$root/android/local.properties")"
    fi
    sdk="${sdk:-$HOME/Android/Sdk}"
    build_tools="$(ls -d "$sdk"/build-tools/*/ 2>/dev/null | sort -V | tail -1)"
    [[ -n "$build_tools" && -x "${build_tools}apksigner" ]] \
        || die "apksigner not found under $sdk/build-tools"
    printf '%s\n' "${build_tools}apksigner"
}

verify_signatures() {
    local apksigner upload_cert apk_cert aab_cert
    apksigner="$(find_apksigner)"
    upload_cert="$(read_upload_cert)"
    [[ -x "$java_home/bin/jarsigner" && -x "$java_home/bin/keytool" ]] \
        || die "JDK 17 not found at $java_home (set EKSIENGEL_JAVA_HOME)"

    apk_cert="$("$apksigner" verify --print-certs "$apk" \
        | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')"
    [[ "$apk_cert" == "$upload_cert" ]] \
        || die "the APK is signed with ${apk_cert:-nothing}, not the upload key"

    "$java_home/bin/jarsigner" -verify "$aab" >/dev/null 2>&1 \
        || die "the AAB's signature does not verify"
    aab_cert="$("$java_home/bin/keytool" -printcert -jarfile "$aab" \
        | sed -n 's/^[[:space:]]*SHA256: //p' | sed -n 1p \
        | tr -d ':' | tr 'A-F' 'a-f')"
    [[ "$aab_cert" == "$upload_cert" ]] \
        || die "the AAB is signed with ${aab_cert:-nothing}, not the upload key"
}

# An archive may not carry a credential. Entries are inspected by name and the
# extracted text by content, so a doctored APK or bundle is refused before it
# reaches the share.
scan_archive() {
    local file="$1" temporary found
    temporary="$(mktemp -d "${TMPDIR:-/tmp}/eksiengelplus-apk.XXXXXX")"
    if ! unzip -qq "$file" -d "$temporary" 2>/dev/null; then
        rm -rf "$temporary"
        die "cannot inspect $(basename "$file"): not a readable archive"
    fi
    found="$(find "$temporary" -type f \( \
        -name '*.jks' -o -name '*.keystore' -o -name '*.p12' -o -name '*.pfx' \
        -o -name '.env' -o -name '.env.*' -o -name 'client_secret*.json' \
        -o -name 'local.properties' -o -name 'gradle.properties' \) -print -quit)"
    if [[ -n "$found" ]]; then
        rm -rf "$temporary"
        die "refusing $(basename "$file"): it contains ${found#"$temporary"/}"
    fi
    found="$(grep -rlaE -- '-----BEGIN [A-Z ]*PRIVATE KEY-----' "$temporary" 2>/dev/null | head -n 1 || true)"
    if [[ -n "$found" ]]; then
        rm -rf "$temporary"
        die "refusing $(basename "$file"): it contains a private-key block in ${found#"$temporary"/}"
    fi
    rm -rf "$temporary"
}

verify_copy() {
    local want got
    want="$(sha256sum "$1" | cut -d' ' -f1)"
    got="$(sha256sum "$2" | cut -d' ' -f1)"
    [[ "$want" == "$got" ]]
}

copy_file() {
    local source="$1" target="$2"
    [[ -f "$source" ]] || die "missing $source"
    cp -f -- "$source" "$dest/$target"
    if ! verify_copy "$source" "$dest/$target"; then
        rm -f -- "$dest/$target"
        die "CHECKSUM MISMATCH $target"
    fi
    note "copied  $target"
}

# The old stable name, eksiengelplus.apk. On this case-insensitive share that
# lookup also resolves to EksiEngelPlus.apk, so a removal through the old
# spelling would delete the stable copy just written. Record it before any copy,
# and only when it is certainly a separate file: no Pascal entry at all, or a
# Pascal entry with different bytes.
stable_legacy=()
collect_stable_legacy() {
    local extension lower upper
    for extension in apk aab; do
        lower="$dest/eksiengelplus.$extension"
        upper="$dest/$name.$extension"
        [[ -f "$lower" ]] || continue
        if [[ -e "$upper" ]] && verify_copy "$lower" "$upper"; then
            continue
        fi
        stable_legacy+=("$lower")
    done
}

# Old copies of this app only: versioned names in both spellings, plus the old
# stable name recorded before the copies. EksiEngelPlus.apk has no version and
# never matches; a similar name such as EksiEngelPlus-mod.apk never matches.
old_files() {
    local file base file_version
    shopt -s nullglob
    for file in "$dest/$name"-*.apk "$dest/$name"-*.aab \
                "$dest/eksiengelplus"-*.apk "$dest/eksiengelplus"-*.aab; do
        base="${file##*/}"
        if [[ "$base" =~ ^$name-([0-9]+\.[0-9]+\.[0-9]+)\.(apk|aab)$ ]]; then
            file_version="${BASH_REMATCH[1]}"
        elif [[ "$base" =~ ^eksiengelplus-([0-9]+\.[0-9]+\.[0-9]+)\.(apk|aab)$ ]]; then
            file_version="${BASH_REMATCH[1]}"
        else
            continue
        fi
        [[ "$file_version" == "$version" ]] && continue
        printf '%s\n' "$file"
    done
    if (( ${#stable_legacy[@]} )); then
        # The old stable spelling and the new one can be the same file on the
        # case-insensitive share. Compare bytes after the copy: equal means the
        # copy landed on top of the old name, so removing it would delete the
        # stable APK just written.
        for file in "${stable_legacy[@]}"; do
            [[ -f "$file" ]] || continue
            if [[ -f "$dest/$name.apk" ]] && verify_copy "$file" "$dest/$name.apk"; then
                continue
            fi
            printf '%s\n' "$file"
        done
    fi
    shopt -u nullglob
}

prune_old() {
    local file
    while IFS= read -r file; do
        [[ -n "$file" ]] || continue
        rm -f -- "$file"
        note "removed ${file##*/}"
    done < <(old_files)
}

report() {
    local file
    note ""
    printf '%-34s %10s  %s\n' "file" "bytes" "sha256"
    for file in "$@"; do
        printf '%-34s %10s  %s\n' "$file" "$(stat -c %s "$dest/$file")" \
            "$(sha256sum "$dest/$file" | cut -d' ' -f1)"
    done
}

print_plan() {
    local file
    note "dry run: nothing is copied or deleted"
    note "would copy   ${apk#"$root"/} -> $dest/$name-$version.apk"
    note "would copy   ${apk#"$root"/} -> $dest/$name.apk"
    note "would copy   ${aab#"$root"/} -> $dest/$name-$version.aab"
    while IFS= read -r file; do
        [[ -n "$file" ]] || continue
        note "would remove ${file##*/}"
    done < <(old_files)
}

main() {
    local dest_set=false dry_run=false published=()
    dest="${EKSIENGELPLUS_APK_DIR:-$default_dest}"
    for argument in "$@"; do
        case "$argument" in
            --dry-run) dry_run=true ;;
            -h|--help) usage ;;
            -*) die "unknown option: $argument" ;;
            *)
                $dest_set && usage
                dest="$argument"
                dest_set=true
                ;;
        esac
    done
    [[ -d "$dest" ]] || die "no such directory: $dest"

    version="$(read_version)"
    apk="$dist/eksiengelplus-$version.apk"
    aab="$dist/eksiengelplus-$version.aab"
    verify_checksums
    collect_stable_legacy

    if $dry_run; then
        print_plan
        return 0
    fi

    [[ -w "$dest" ]] || die "$dest is not writable"
    verify_signatures
    scan_archive "$apk"
    scan_archive "$aab"

    copy_file "$apk" "$name-$version.apk"
    copy_file "$apk" "$name.apk"
    copy_file "$aab" "$name-$version.aab"
    published=("$name-$version.apk" "$name.apk" "$name-$version.aab")

    prune_old
    report "${published[@]}"
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
    main "$@"
fi
