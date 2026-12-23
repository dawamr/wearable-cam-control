#!/bin/sh
# Logika versi dan rilis untuk Makefile. Kata sandi kunci tidak pernah dibaca di sini:
# hanya Gradle yang membaca ~/.android-signing/release.properties.
set -eu

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
VERSION_FILE="$ROOT/version.properties"
APKSIGNER="${APKSIGNER:-$HOME/Library/Android/sdk/build-tools/36.0.0/apksigner}"
command -v "$APKSIGNER" >/dev/null || APKSIGNER="$(command -v apksigner || true)"
[ -n "$APKSIGNER" ] || die "apksigner tidak ditemukan (Android SDK build-tools)"
# jarsigner dan keytool dari JDK yang sama dengan scripts/gw (Android Studio JBR),
# bisa ditimpa lewat JARSIGNER/KEYTOOL untuk pengujian.
JARSIGNER="${JARSIGNER:-${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}/bin/jarsigner}"
KEYTOOL="${KEYTOOL:-${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}/bin/keytool}"
command -v "$JARSIGNER" >/dev/null 2>&1 || JARSIGNER="$(command -v jarsigner || true)"
command -v "$KEYTOOL" >/dev/null 2>&1 || KEYTOOL="$(command -v keytool || true)"
[ -n "$JARSIGNER" ] && [ -n "$KEYTOOL" ] || die "jarsigner/keytool tidak ditemukan (JDK)"
# Sidik jari sertifikat rilis; harus sama dengan yang di README.md.
EXPECTED_FINGERPRINT="F0:6F:77:F2:7C:65:CC:3E:E8:80:34:99:8C:66:D8:2B:09:F9:55:A0:FE:98:6F:A0:D0:45:24:F8:C6:41:8E:90"
KEYSTORE_DIR="${HOME}/.android-signing"

die() { echo "error: $*" >&2; exit 1; }

# Baca VERSION dari version.properties. Format salah atau berkas hilang = gagal.
read_version() {
    [ -f "$VERSION_FILE" ] || die "version.properties tidak ada di akar repo"
    VERSION=$(sed -n 's/^VERSION=\([0-9][0-9]*\.[0-9][0-9]*\.[0-9][0-9]*\)$/\1/p' "$VERSION_FILE" | head -n 1)
    [ -n "$VERSION" ] || die "version.properties: VERSION harus berbentuk MAYOR.MINOR.PATCH (mis. 0.1.0)"
}

# Naikkan versi sesuai BUMP=patch|minor|major.
bump_version() {
    read_version
    MAJOR=$(echo "$VERSION" | cut -d. -f1)
    MINOR=$(echo "$VERSION" | cut -d. -f2)
    PATCH=$(echo "$VERSION" | cut -d. -f3)
    case "$BUMP" in
        patch) PATCH=$((PATCH + 1)) ;;
        minor) MINOR=$((MINOR + 1)); PATCH=0 ;;
        major) MAJOR=$((MAJOR + 1)); MINOR=0; PATCH=0 ;;
        *) die "BUMP harus patch|minor|major" ;;
    esac
    [ "$MINOR" -le 99 ] && [ "$PATCH" -le 99 ] || die "minor dan patch hanya 0-99; naikkan mayor"
    NEW_VERSION="$MAJOR.$MINOR.$PATCH"
}

# versionCode = mayor*10000 + minor*100 + patch.
version_code() {
    echo $(( $(echo "$1" | cut -d. -f1) * 10000 + $(echo "$1" | cut -d. -f2) * 100 + $(echo "$1" | cut -d. -f3) ))
}
# versionCode untuk Play: HP kelipatan 10, jam +1 (0.1.0 -> 1000 dan 1001).
play_version_code() { echo $(( $(version_code "$1") * 10 + $2 )); }

cmd_version() {
    read_version
    echo "version:    $VERSION"
    echo "versionCode: $(version_code "$VERSION")"
    echo "versionCode Play: HP $(play_version_code "$VERSION" 0), jam $(play_version_code "$VERSION" 1)"
    LAST_TAG=$(git -C "$ROOT" describe --tags --abbrev=0 2>/dev/null || echo "(belum ada tag)")
    echo "tag terakhir: $LAST_TAG"
}

# Kembalikan version.properties ke isinya sebelum rilis.
restore_version() {
    if [ -n "${VERSION_BACKUP:-}" ]; then
        printf '%s\n' "$VERSION_BACKUP" > "$VERSION_FILE"
    fi
}

# Bila rilis disela (Ctrl-C/TERM) atau gagal di tengah jalan, kembalikan
# version.properties dan bersihkan berkas sementara. RESTORE_NEEDED = 0
# setelah tag berhasil dibuat agar rilis sukses tidak ikut dikembalikan.
RESTORE_NEEDED=0
cleanup() {
    if [ "$RESTORE_NEEDED" = 1 ]; then
        restore_version
    fi
    rm -f "$ROOT/.apksigner.out"
}
# POSIX: trap INT/TERM hanya menjalankan handler lalu skrip lanjut. Wajib exit.
trap cleanup EXIT
trap 'cleanup; exit 130' INT
trap 'cleanup; exit 143' TERM

cmd_release() {
    read_version
    # (1) penolakan: pohon bersih, tag belum ada, kunci tanda tangan ada.
    [ -z "$(git -C "$ROOT" status --porcelain)" ] || die "pohon git belum bersih; commit atau simpan dulu perubahanmu"
    [ -f "$KEYSTORE_DIR/release.keystore" ] || die "kunci tanda tangan tidak ada di $KEYSTORE_DIR/release.keystore"
    BUMP="${BUMP:-}"
    if [ -n "$BUMP" ]; then
        bump_version
        VERSION_BACKUP=$(cat "$VERSION_FILE")
    else
        NEW_VERSION="$VERSION"
    fi
    git -C "$ROOT" rev-parse -q --verify "refs/tags/v$NEW_VERSION" >/dev/null \
        && die "tag v$NEW_VERSION sudah ada"

    # (2) naikkan versi, (3) make check, (4) build rilis bertanda.
    if [ -n "$BUMP" ]; then
        printf 'VERSION=%s\n' "$NEW_VERSION" > "$VERSION_FILE"
        RESTORE_NEEDED=1
    fi
    if ! (cd "$ROOT" && make check); then
        restore_version
        RESTORE_NEEDED=0
        die "make check gagal; version.properties dikembalikan"
    fi
    # (5) pastikan kedua APK bertanda dan sidik jarinya sama dengan README.md.
    PHONE_APK="$ROOT/app-phone/build/outputs/apk/release/app-phone-release.apk"
    WEAR_APK="$ROOT/app-wear/build/outputs/apk/release/app-wear-release.apk"
    # Hapus APK lama dari build sebelumnya agar APK yang tidak dibangun ulang
    # tidak lolos dari periksa checksum.
    rm -f "$PHONE_APK" "$WEAR_APK"
    if ! (cd "$ROOT" && ./scripts/gw assembleRelease); then
        restore_version
        RESTORE_NEEDED=0
        die "build rilis gagal; version.properties dikembalikan"
    fi
    for apk in "$PHONE_APK" "$WEAR_APK"; do
        [ -f "$apk" ] || { restore_version; RESTORE_NEEDED=0; die "APK rilis tidak ditemukan: $apk"; }
        if ! (cd "$ROOT" && "$APKSIGNER" verify --print-certs "$apk" >"$ROOT/.apksigner.out" 2>/dev/null); then
            restore_version
            RESTORE_NEEDED=0
            die "apksigner verify gagal untuk $apk"
        fi
        FP=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$ROOT/.apksigner.out" | head -n 1 | tr -d ':' | tr 'a-f' 'A-F' | sed 's/\(..\)/\1:/g; s/:$//')
        [ "$FP" = "$EXPECTED_FINGERPRINT" ] || { restore_version; RESTORE_NEEDED=0; die "sidik jari $apk tidak cocok: $FP"; }
    done

    # (6) salin ke Artifacts/release/v<versi>/ dan tulis SHA256SUMS.
    OUT="$ROOT/Artifacts/release/v$NEW_VERSION"
    mkdir -p "$OUT"
    cp -f "$PHONE_APK" "$OUT/wearcam-phone-$NEW_VERSION.apk"
    cp -f "$WEAR_APK" "$OUT/wearcam-wear-$NEW_VERSION.apk"
    (cd "$OUT" && shasum -a 256 wearcam-phone-*.apk wearcam-wear-*.apk > SHA256SUMS)

    # (7) commit kenaikan versi (bila ada) dan tag beranotasi.
    if [ -n "$BUMP" ]; then
        git -C "$ROOT" add "$VERSION_FILE"
        git -C "$ROOT" commit -m "release: v$NEW_VERSION"
    fi
    git -C "$ROOT" tag -a "v$NEW_VERSION" -m "v$NEW_VERSION"
    RESTORE_NEEDED=0
    echo "rilis v$NEW_VERSION siap di $OUT"
    echo "terbitkan dengan: make publish"
}

cmd_publish() {
    read_version
    TAG="v$VERSION"
    APK_DIR="$ROOT/Artifacts/release/$TAG"
    # Penolakan: tag dan APK ada, checksum cocok, commit bertag sudah di origin/main.
    git -C "$ROOT" rev-parse -q --verify "refs/tags/$TAG" >/dev/null || die "tag $TAG belum ada"
    [ -d "$APK_DIR" ] || die "APK untuk $TAG belum ada di $APK_DIR (jalankan make release dulu)"
    (cd "$APK_DIR" && shasum -a 256 -c SHA256SUMS >/dev/null) || die "checksum di $APK_DIR tidak cocok"
    TAG_COMMIT=$(git -C "$ROOT" rev-parse "$TAG^{commit}")
    git -C "$ROOT" fetch origin main --quiet
    git -C "$ROOT" merge-base --is-ancestor "$TAG_COMMIT" origin/main \
        || die "commit $TAG_COMMIT belum ada di origin/main; dorong main dulu"
    # Dorong tag dan buat draf rilis GitHub. Tidak pernah menerbitkan.
    # AAB di folder yang sama tidak diunggah ke GitHub.
    git -C "$ROOT" push origin "$TAG"
    (cd "$APK_DIR" && gh release create "$TAG" --draft --title "$TAG" \
        --generate-notes wearcam-phone-*.apk wearcam-wear-*.apk SHA256SUMS)
    echo "draf rilis $TAG dibuat di GitHub"
}

# AAB bertanda untuk Play Store (unggah tetap manual). Hanya untuk versi yang
# sudah bertag, dari commit bertag itu, pohon bersih. AAB tidak diunggah GitHub.
cmd_bundle() {
    read_version
    TAG="v$VERSION"
    # Penolakan: tag ada, pohon bersih, HEAD adalah commit bertag itu.
    git -C "$ROOT" rev-parse -q --verify "refs/tags/$TAG" >/dev/null || die "tag $TAG belum ada; jalankan make release dulu"
    [ -z "$(git -C "$ROOT" status --porcelain)" ] || die "pohon git belum bersih; commit atau simpan dulu perubahanmu"
    [ "$(git -C "$ROOT" rev-parse HEAD)" = "$(git -C "$ROOT" rev-parse "$TAG^{commit}")" ] \
        || die "HEAD bukan commit $TAG; checkout $TAG dulu"
    # Bangun AAB dari commit bertag (pohon bersih, jadi sama dengan tag).
    if ! (cd "$ROOT" && ./scripts/gw bundleRelease); then
        die "build AAB gagal"
    fi
    PHONE_AAB="$ROOT/app-phone/build/outputs/bundle/release/app-phone-release.aab"
    WEAR_AAB="$ROOT/app-wear/build/outputs/bundle/release/app-wear-release.aab"
    # Tanda tangan AAB diverifikasi lewat sidik jari sertifikat (apksigner
    # tidak memverifikasi AAB); bundle yang tidak bertanda gagal di sini.
    for aab in "$PHONE_AAB" "$WEAR_AAB"; do
        [ -f "$aab" ] || die "AAB tidak ditemukan: $aab"
        CERT="$("$KEYTOOL" -printcert -jarfile "$aab" 2>/dev/null | grep -iE 'sha.?256: ' | head -n 1 \
            | sed 's/.*SHA-256: *//; s/.*SHA256: *//; s/ .*//' | tr -d ':' | tr 'a-f' 'A-F' | sed 's/\(..\)/\1:/g; s/:$//')"
        [ "$CERT" = "$EXPECTED_FINGERPRINT" ] || die "sidik jari $aab tidak cocok atau tidak bertanda: $CERT"
    done
    OUT="$ROOT/Artifacts/release/v$VERSION"
    mkdir -p "$OUT"
    cp -f "$PHONE_AAB" "$OUT/wearcam-phone-$VERSION.aab"
    cp -f "$WEAR_AAB" "$OUT/wearcam-wear-$VERSION.aab"
    # SHA256SUMS mencakup AAB juga; make publish tetap hanya mengunggah APK.
    (cd "$OUT" && shasum -a 256 wearcam-phone-*.apk wearcam-wear-*.apk wearcam-phone-*.aab wearcam-wear-*.aab > SHA256SUMS)
    echo "AAB v$VERSION siap di $OUT"
    echo "unggah ke Play secara manual"
}

case "${1:-}" in
    version) cmd_version ;;
    release) cmd_release ;;
    publish) cmd_publish ;;
    bundle) cmd_bundle ;;
    *) die "pakai: $0 version|release|publish|bundle" ;;
esac
