# Versi, folder Artifacts, dan Makefile rilis

## Tujuan

Satu tempat untuk semua APK hasil build, dan satu pintu untuk versi serta rilis, sehingga rilis bisa diulang tanpa mengingat langkah.

## Bukan tujuan

CI, Play Store (AAB), catatan rilis tulisan tangan, menerbitkan rilis GitHub (hanya draf).

## Pendekatan

- **Makefile tipis + skrip shell di `scripts/` (dipilih).** Sesuai permintaan, tanpa dependensi baru, jalan di GNU Make 3.81 bawaan macOS.
- Tugas Gradle khusus: satu bahasa dengan build, tetapi git dan `gh` dari Gradle rumit dan sulit diuji.
- Plugin rilis Gradle: menambah dependensi untuk kebutuhan yang kecil.

## Versi

- `version.properties` di akar repo: `VERSION=0.1.0`. Satu-satunya sumber versi.
- `versionName` = `VERSION`; `versionCode` = mayor×10000 + minor×100 + patch (0.1.0 → 100). Minor dan patch 0–99.
- `app-phone` dan `app-wear` sama-sama membacanya. Berkas hilang atau format salah menggagalkan build dengan pesan jelas.

## Artifacts

Diabaikan git. Nama folder persis `Artifacts/`.

```
Artifacts/
  debug/    wearcam-phone-0.1.0-<sha7>-debug.apk, wearcam-wear-…
  release/v0.1.0/  wearcam-phone-0.1.0.apk, wearcam-wear-0.1.0.apk, SHA256SUMS
```

Build debug dari pohon yang belum bersih diberi akhiran `-dirty`.

## Perintah

| Perintah | Isi |
|---|---|
| `make help` | daftar perintah (default) |
| `make version` | versi dan versionCode sekarang, tag terakhir |
| `make debug` | build kedua APK debug ke `Artifacts/debug/` |
| `make check` | tes, ktlint, detekt, lint (perintah penuh yang sudah dipakai) |
| `make release [BUMP=patch\|minor\|major]` | lokal saja, lihat di bawah |
| `make publish` | push tag, buat **draf** rilis GitHub berisi APK dan `SHA256SUMS` |
| `make clean-artifacts` | hapus `Artifacts/debug/` saja |

`make release`: (1) tolak bila pohon git belum bersih, tag versi itu sudah ada, atau kunci tanda tangan tidak ada; (2) naikkan versi bila `BUMP` diisi; (3) `make check`; (4) build rilis bertanda; (5) pastikan dengan `apksigner` bahwa kedua APK bertanda dan sidik jarinya sama dengan yang di `README.md`; (6) salin ke `Artifacts/release/v<versi>/` dan tulis `SHA256SUMS`; (7) commit kenaikan versi (bila ada) dan buat tag beranotasi `v<versi>`. Gagal di langkah mana pun: `version.properties` dikembalikan, tanpa commit dan tanpa tag.

`make publish`: tolak bila tag atau APK versi sekarang belum ada, checksum tidak cocok, atau commit bertag belum ada di `origin/main` (publish tidak memindahkan `main`). Lalu `git push origin v<versi>` dan `gh release create v<versi> --draft`. Tidak pernah menerbitkan.

Kata sandi kunci tidak pernah dibaca atau dicetak oleh Makefile maupun skrip; hanya Gradle yang membacanya.

## Bukti

Tes skrip di repo sementara dengan build palsu (hitungan versi, setiap penolakan, pemulihan setelah gagal), lalu `make debug` sungguhan dan `make release` sungguhan di klon sementara (tanpa tag di repo asli). `make publish` tidak dijalankan sungguhan.

## Diserahkan ke pelaksana

Pembagian skrip, bunyi pesan, pembaruan `README.md`, `CLAUDE.md`, `.gitignore`.

## Tambahan (disetujui 2026-12-23): AAB untuk Play Store

Bagian "Bukan tujuan" di atas tidak lagi mencakup AAB. Unggah ke Play tetap manual.

- `make bundle`: AAB bertanda untuk HP dan jam, `Artifacts/release/v<versi>/wearcam-{phone,wear}-<versi>.aab`, dan masuk `SHA256SUMS`. Hanya untuk versi yang sudah bertag (`make release` dulu), dari commit bertag itu, pohon bersih. Tanda tangan AAB diverifikasi terhadap sidik jari di `README.md` sebelum disalin.
- versionCode = (mayor×10000 + minor×100 + patch)×10, ditambah 0 untuk HP dan 1 untuk jam (0.1.0 → 1000 dan 1001), karena Play menolak angka yang sama dalam satu aplikasi. Berlaku untuk APK juga.
- `make publish` tetap hanya mengunggah APK dan `SHA256SUMS` yang cocok dengan berkas yang diunggah; AAB tidak diunggah ke GitHub.
