#!/bin/sh
# Tes untuk scripts/release.sh: repo sementara dengan build palsu.
# Tidak menyentuh repo asli, tidak membaca kunci tanda tangan.
set -eu

SRC="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
REPO="$TMP/repo"
mkdir -p "$REPO/scripts" "$REPO/bin" "$TMP/.android-signing" "$TMP/origin.git"

# Build palsu: membuat APK kosong di tempat yang sama seperti aslinya.
cat > "$REPO/scripts/gw" <<'EOF'
#!/bin/sh
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
case "$1" in
  assembleRelease)
    mkdir -p "$ROOT/app-phone/build/outputs/apk/release" "$ROOT/app-wear/build/outputs/apk/release"
    : > "$ROOT/app-phone/build/outputs/apk/release/app-phone-release.apk"
    : > "$ROOT/app-wear/build/outputs/apk/release/app-wear-release.apk"
    ;;
  testDebugUnitTest|ktlintCheck|detekt|lintDebug) ;;
  *) echo "gw: perintah tak dikenal $1" >&2; exit 1 ;;
esac
EOF
chmod +x "$REPO/scripts/gw"

# apksigner dan gh palsu: dibuat di dalam repo agar ikut di-commit.
FP="F0:6F:77:F2:7C:65:CC:3E:E8:80:34:99:8C:66:D8:2B:09:F9:55:A0:FE:98:6F:A0:D0:45:24:F8:C6:41:8E:90"

# gw, apksigner, gh palsu ikut di-commit agar pohon tetap bersih saat rilis.

# Semua alat dan APK palsu dibuat di dalam repo dan ikut di-commit agar pohon
# tetap bersih saat rilis (release.sh menolak pohon kotor).
cd "$REPO"
git init -q -b main
printf 'VERSION=0.1.0\n' > version.properties
printf 'check:\n\t@true\n' > Makefile
printf 'Artifacts/\n' > .gitignore
cp "$SRC/scripts/release.sh" scripts/
printf '#!/bin/sh\necho "Signer #1 certificate SHA-256 digest: %s"\n' "$FP" > bin/apksigner
chmod +x bin/apksigner
printf '#!/bin/sh\nmkdir -p app-phone/build/outputs/apk/release app-wear/build/outputs/apk/release && : > app-phone/build/outputs/apk/release/app-phone-release.apk && : > app-wear/build/outputs/apk/release/app-wear-release.apk\n' > scripts/gw
chmod +x scripts/gw
printf '#!/bin/sh\necho "gh: $*" >> "$GH_LOG"\n' > bin/gh
chmod +x bin/gh

# keytool palsu: AAB apa pun dianggap bertanda dengan sidik jari yang
# diharapkan; bila berkas marker ada, AAB dianggap tidak bertanda / salah FP.
cat > bin/keytool <<'EOF'
#!/bin/sh
AAB=""
prev=""
for a in "$@"; do
  [ "$prev" = "-jarfile" ] && AAB="$a"
  prev="$a"
done
if [ -f "$KEYTOOL_UNSIGNED_MARKER" ]; then
  echo "unsigned jar file" >&2
  exit 1
fi
if [ -f "$KEYTOOL_WRONGFP_MARKER" ]; then
  echo "SHA-256: AA:BB:CC:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00"
  exit 0
fi
echo "SHA-256: F0:6F:77:F2:7C:65:CC:3E:E8:80:34:99:8C:66:D8:2B:09:F9:55:A0:FE:98:6F:A0:D0:45:24:F8:C6:41:8E:90"
EOF
chmod +x bin/keytool
printf '#!/bin/sh\nexit 0\n' > bin/jarsigner
chmod +x bin/jarsigner
mkdir -p "$TMP/.android-signing"
: > "$TMP/.android-signing/release.keystore"
mkdir -p app-phone/build/outputs/apk/release app-wear/build/outputs/apk/release app-phone/build/outputs/bundle/release app-wear/build/outputs/bundle/release
: > app-phone/build/outputs/apk/release/app-phone-release.apk
: > app-wear/build/outputs/apk/release/app-wear-release.apk
: > app-phone/build/outputs/bundle/release/app-phone-release.aab
: > app-wear/build/outputs/bundle/release/app-wear-release.aab
# gw palsu juga harus bisa bundleRelease.
printf '#!/bin/sh\nmkdir -p app-phone/build/outputs/apk/release app-wear/build/outputs/apk/release app-phone/build/outputs/bundle/release app-wear/build/outputs/bundle/release && : > app-phone/build/outputs/apk/release/app-phone-release.apk && : > app-wear/build/outputs/apk/release/app-wear-release.apk && : > app-phone/build/outputs/bundle/release/app-phone-release.aab && : > app-wear/build/outputs/bundle/release/app-wear-release.aab\n' > scripts/gw
chmod +x scripts/gw
git add -A
git -c user.email=t@t -c user.name=t commit -qm init
git init -q --bare "$TMP/origin.git"
git push -q "$TMP/origin.git" main
git remote add origin "$TMP/origin.git"

export HOME="$TMP"
export PATH="$REPO/bin:$PATH"
export APKSIGNER="$REPO/bin/apksigner"
# KEYTOOL/JARSIGNER palsu: release.sh memakai env ini bila diatur.
export KEYTOOL="$REPO/bin/keytool"
export JARSIGNER="$REPO/bin/jarsigner"
export GH_LOG="$TMP/gh.log"
: > "$GH_LOG"

PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); }
bad() { FAIL=$((FAIL+1)); echo "FAIL: $*" >&2; }
expect_fail() { "$@" >/dev/null 2>&1 && bad "harus gagal: $*" || ok; }
version_is() { [ "$(sed -n 's/^VERSION=//p' version.properties)" = "$1" ] && ok || bad "VERSION diharapkan $1, dapat $(tr '\n' ' ' < version.properties)"; }
commit_all() { git add -A; git -c user.email=t@t -c user.name=t commit -qm "$1" 2>/dev/null || git -c user.email=t@t -c user.name=t commit --allow-empty -qm "$1"; }

# --- version: bacaan dan versionCode ---
V="$(sh scripts/release.sh version)"
echo "$V" | grep -q "version:    0.1.0" && ok || bad "version output: $V"
echo "$V" | grep -q "versionCode: 100" && ok || bad "versionCode: $V"
printf 'VERSION=1.2.3\n' > version.properties
sh scripts/release.sh version | grep -q "versionCode: 10203" && ok || bad "versionCode 1.2.3"
printf 'VERSION=0.1.0\n' > version.properties

# --- version: format salah / berkas hilang ---
printf 'VERSION=abc\n' > version.properties
expect_fail sh scripts/release.sh version
mv version.properties version.properties.bak
expect_fail sh scripts/release.sh version
mv version.properties.bak version.properties

# --- release: tolak pohon kotor ---
echo x >> version.properties
expect_fail sh scripts/release.sh release
git checkout -q version.properties

# --- release: tolak kunci hilang ---
mv "$TMP/.android-signing/release.keystore" "$TMP/keystore.bak"
expect_fail sh scripts/release.sh release
mv "$TMP/keystore.bak" "$TMP/.android-signing/release.keystore"

# --- release: BUMP salah ---
expect_fail env BUMP=nope sh scripts/release.sh release
version_is 0.1.0

# --- release sukses: BUMP=patch, tag, artifacts, SHA256SUMS ---
expect_ok() { "$@" >/dev/null 2>&1 && ok || bad "harus sukses: $*"; }
expect_ok env BUMP=patch sh scripts/release.sh release
version_is 0.1.1
git rev-parse -q --verify refs/tags/v0.1.1 >/dev/null && ok || bad "tag v0.1.1 tidak ada"
[ -f Artifacts/release/v0.1.1/wearcam-phone-0.1.1.apk ] && ok || bad "APK phone tidak ada"
[ -f Artifacts/release/v0.1.1/wearcam-wear-0.1.1.apk ] && ok || bad "APK wear tidak ada"
(cd Artifacts/release/v0.1.1 && shasum -a 256 -c SHA256SUMS >/dev/null) && ok || bad "SHA256SUMS"
[ -z "$(git status --porcelain)" ] && ok || bad "pohon tidak bersih setelah release"

# --- release: tolak tag sudah ada ---
expect_fail sh scripts/release.sh release
version_is 0.1.1

# --- release: verifier gagal meski mencetak fingerprint yang cocok ---
cat > bin/apksigner <<EOF
#!/bin/sh
echo "Signer #1 certificate SHA-256 digest: $FP"
exit 1
EOF
chmod +x bin/apksigner
expect_fail env BUMP=minor sh scripts/release.sh release
version_is 0.1.1
git rev-parse -q --verify refs/tags/v0.2.0 >/dev/null 2>&1 && bad "tag v0.2.0 dibuat saat apksigner gagal" || ok
cat > bin/apksigner <<EOF
#!/bin/sh
echo "Signer #1 certificate SHA-256 digest: $FP"
EOF
chmod +x bin/apksigner

# --- release: gagal di make check mengembalikan version.properties, tanpa tag ---
printf 'VERSION=0.1.1\n' > version.properties
commit_all "release: v0.1.1"
printf 'check:\n\t@false\n' > Makefile
commit_all "check gagal"
# Commit dummy membuat tag v0.1.1 menunjuk commit lama; pindahkan agar
# commit bertag ada di main tapi belum di origin/main untuk tes publish.
git tag -f -a v0.1.1 -m v0.1.1 HEAD >/dev/null
expect_fail env BUMP=minor sh scripts/release.sh release
version_is 0.1.1
git rev-parse -q --verify refs/tags/v0.2.0 >/dev/null 2>&1 && bad "tag v0.2.0 dibuat saat check gagal" || ok
printf 'check:\n\t@true\n' > Makefile
commit_all "check jalan lagi"

# --- publish: tolak commit bertag belum di origin/main ---
expect_fail sh scripts/release.sh publish
git push -q origin main

# --- publish sukses: dorong tag, gh release create --draft ---
expect_ok sh scripts/release.sh publish
grep -q "release create v0.1.1 --draft" "$GH_LOG" && ok || bad "gh tanpa --draft: $(cat "$GH_LOG")"
git ls-remote --tags origin | grep -q v0.1.1 && ok || bad "tag v0.1.1 tidak didorong"

# --- bundle: tolak tanpa tag, pohon kotor, HEAD bukan commit bertag ---
# Tag menunjuk commit "check jalan lagi"; HEAD sama, jadi pindahkan tag dulu.
git tag -f v0.1.1 HEAD~1 >/dev/null
expect_fail sh scripts/release.sh bundle
git tag -f -a v0.1.1 -m v0.1.1 HEAD >/dev/null
git push -q -f origin v0.1.1
git push -q origin main
echo x >> version.properties
expect_fail sh scripts/release.sh bundle
git checkout -q version.properties
expect_ok sh scripts/release.sh bundle

# --- bundle sukses: AAB di Artifacts, masuk SHA256SUMS ---
expect_ok sh scripts/release.sh bundle
[ -f Artifacts/release/v0.1.1/wearcam-phone-0.1.1.aab ] && ok || bad "AAB phone tidak ada"
[ -f Artifacts/release/v0.1.1/wearcam-wear-0.1.1.aab ] && ok || bad "AAB wear tidak ada"
grep -q "wearcam-phone-0.1.1.aab" Artifacts/release/v0.1.1/SHA256SUMS && ok || bad "AAB tidak masuk SHA256SUMS"
(cd Artifacts/release/v0.1.1 && shasum -a 256 -c SHA256SUMS >/dev/null) && ok || bad "SHA256SUMS setelah bundle"

# --- publish dengan AAB di folder: tetap sukses, hanya APK yang diunggah ---
rm -f Artifacts/release/v0.1.1/gh.log "$GH_LOG"
expect_ok sh scripts/release.sh publish
PUBLISHED=$(cat "$GH_LOG")
echo "$PUBLISHED" | grep -q "wearcam-phone-0.1.1.apk" && ok || bad "APK tidak diunggah: $PUBLISHED"
echo "$PUBLISHED" | grep -q "\.aab" && bad "AAB ikut diunggah: $PUBLISHED" || ok
echo "$PUBLISHED" | grep -q "SHA256SUMS" && ok || bad "SHA256SUMS tidak diunggah"

# --- bundle: AAB tidak bertanda gagal ---
touch "$TMP/unsigned.marker"
export KEYTOOL_UNSIGNED_MARKER="$TMP/unsigned.marker"
rm -f Artifacts/release/v0.1.1/wearcam-phone-0.1.1.aab
expect_fail sh scripts/release.sh bundle
rm -f "$KEYTOOL_UNSIGNED_MARKER"

# --- bundle: sidik jari AAB salah gagal ---
touch "$TMP/wrongfp.marker"
export KEYTOOL_WRONGFP_MARKER="$TMP/wrongfp.marker"
expect_fail sh scripts/release.sh bundle
rm -f "$KEYTOOL_WRONGFP_MARKER"

# --- publish: checksum rusak ---
printf 'abc\n' > Artifacts/release/v0.1.1/SHA256SUMS
expect_fail sh scripts/release.sh publish

# --- publish: APK usang (checksum sudah tidak cocok dengan SHA256SUMS) ---
git rev-parse -q --verify refs/tags/v0.1.1 >/dev/null 2>&1 || git tag -f v0.1.1 HEAD >/dev/null
printf 'bumbu\n' >> Artifacts/release/v0.1.1/wearcam-phone-0.1.1.apk
expect_fail sh scripts/release.sh publish

# --- release: TERM di tengah make check mengembalikan version.properties ---
printf 'VERSION=0.1.1\n' > version.properties
commit_all "sebelum TERM"
printf 'check:\n\t@sleep 5\n' > Makefile
commit_all "check lambat"
env BUMP=patch sh scripts/release.sh release &
REL_PID=$!
sleep 1
kill -TERM $REL_PID 2>/dev/null || true
wait $REL_PID 2>/dev/null && bad "release harusnya mati karena TERM" || ok
version_is 0.1.1
git rev-parse -q --verify refs/tags/v0.1.2 >/dev/null 2>&1 && bad "tag v0.1.2 dibuat saat TERM" || ok
printf 'check:\n\t@true\n' > Makefile
commit_all "check cepat lagi"
commit_all "check cepat lagi"

echo "PASS=$PASS FAIL=$FAIL"
[ "$FAIL" -eq 0 ]
