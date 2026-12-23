# WearCam

Jam (Galaxy Watch 7) menjadi viewfinder dan remote untuk aplikasi kamera bawaan HP. Kamera tetap milik aplikasi bawaan, jadi hasil foto dan modenya tidak berubah.

Status: dalam pengembangan, belum ada APK rilis. Sasaran v0.1: Oppo Find N3 dan Meizu 20 Infinity.

Yang sudah jalan di kode: preview langsung, shutter foto, pairing dengan kode 6 digit (satu jam, sampai dua HP), sambung ulang otomatis, dan pindah antara Wi-Fi dan Bluetooth. Timer, video, mode, zoom, dan kalibrasi belum ada.

## Cara memasangkan

1. Pasangkan jam dan HP lewat Bluetooth seperti biasa.
2. Di HP, selesaikan izin sampai layar pairing tampil.
3. Buka WearCam di jam; kode 6 digit lalu muncul di kedua layar. Bila sama, tekan **Cocok** di jam dan **Pasangkan** di HP.
4. Di HP, tekan **Mulai sesi** dan pilih **Seluruh layar**.

Untuk HP kedua, ulangi di HP itu. **Lupakan jam** di panel sesi melepas pasangan.

## Izin sensitif

| Izin | Dipakai untuk |
|---|---|
| Rekam layar (diminta tiap sesi) | Mengirim potongan persegi di tengah layar HP ke jam, hanya selagi aplikasi kamera di depan, termasuk notifikasi yang muncul di atasnya. Berhenti di recent apps, layar beranda, dan saat laci notifikasi ditarik. Tidak direkam ke berkas. |
| Aksesibilitas | Membaca tombol aplikasi kamera (shutter, mode, zoom, waktu rekam), menekannya atas perintah jam, memeriksa aplikasi mana yang di depan, dan menahan layar tetap menyala selama sesi. Isi aplikasi lain tidak dibaca. |
| Bluetooth | Pairing, kontrol, dan preview cadangan. |
| Notifikasi | Menampilkan sesi yang sedang berjalan. |
| Berjalan di latar (abaikan optimasi baterai) | Menjaga sesi hidup di belakang aplikasi kamera. Boleh dilewati, dan diizinkan nanti dari layar utama. |
| Internet | Hanya sambungan lokal HP dan jam lewat Wi-Fi (TCP 47800 dan 47801, hanya selama sesi). Tidak ada server, akun, atau analitik. |
| Layanan latar (`FOREGROUND_SERVICE`, `..._MEDIA_PROJECTION`) | Menjalankan sesi dengan notifikasi yang selalu terlihat. |
| Status dan permintaan jaringan (hanya jam) | Meminta jam memakai Wi-Fi, bukan jaringan lewat HP. |

Aplikasi ini tidak memakai izin kamera atau mikrofon.

## Keamanan

- Saat pairing, HP membuat kunci acak 256 bit dan mengirimnya sekali ke jam lewat Bluetooth. Sesudahnya kunci tidak pernah dikirim lagi.
- Tiap sambungan kedua sisi saling membuktikan memegang kunci, dan tiap pesan kontrol ditandai, sehingga orang lain di jaringan yang sama tidak bisa menekan shutter.
- Port di HP hanya melayani sambungan yang datang lewat Wi-Fi (bukan seluler atau VPN). Yang belum membuktikan kunci diputus sesudah 5 detik, dan hanya 4 yang boleh menunggu sekaligus per port.
- Kunci pasangan tersimpan di data privat aplikasi dan tidak ikut cadangan cloud maupun pemindahan ke HP baru.
- Gambar preview dienkripsi (AES-256-GCM) dengan kunci baru tiap sambungan; gambar yang diubah, diulang, atau disisipkan memutus sambungan. Orang di jaringan yang sama masih bisa melihat bahwa ada sambungan, seberapa banyak datanya, dan isi pesan kontrol (mode, zoom, shutter), tetapi tidak bisa mengubahnya.

## Memasang APK di luar Play Store

WearCam juga dibagikan sebagai APK di luar Play Store.

WearCam memakai rekam layar dan Aksesibilitas, gabungan yang juga dipakai malware, jadi Android bisa curiga. Itu wajar. Pasang hanya APK yang kamu percaya sumbernya, atau bangun sendiri dari kode ini.

- `adb install` adalah cara yang paling sedikit hambatannya.
- Bila diunduh lewat browser atau aplikasi pesan, Play Protect bisa [memblokir pemasangan](https://developers.google.com/android/play-protect/warning-dev-guidance) aplikasi yang memakai Aksesibilitas.
- Bila sakelar Aksesibilitas tidak bisa dinyalakan, Android menerapkan [setelan terbatas](https://support.google.com/android/answer/12623953). Google menyarankan membukanya hanya bila kamu percaya pembuat aplikasinya.

## Memeriksa keaslian APK rilis

APK rilis resmi ditandatangani dengan sertifikat bersidik jari SHA-256:

```
F0:6F:77:F2:7C:65:CC:3E:E8:80:34:99:8C:66:D8:2B:09:F9:55:A0:FE:98:6F:A0:D0:45:24:F8:C6:41:8E:90
```

Periksa dengan `apksigner verify --print-certs nama.apk` (ada di Android SDK build-tools). Bila sidik jarinya berbeda, APK itu bukan dari pembuat proyek ini. APK rilis tidak bisa dipasang menimpa build debug: copot dulu, lalu pasangkan ulang.

## Membangun
```bash
make help             # daftar perintah (bawaan)
make version          # versi dan versionCode sekarang, tag terakhir
make debug            # kedua APK debug ke Artifacts/debug/
make check            # tes, ktlint, detekt, lint
make release BUMP=patch|minor|major  # build rilis bertanda lokal
make publish          # push tag dan buat draf rilis GitHub
make bundle           # AAB bertanda untuk Play Store (unggah manual)
make clean-artifacts  # hapus Artifacts/debug/
```
Semua APK hasil build ada di `Artifacts/` (diabaikan git): `debug/` untuk build debug (diberi akhiran `-dirty` bila pohon belum bersih) dan `release/v<versi>/` untuk rilis beserta `SHA256SUMS`.
Versi hidup di `version.properties` di akar repo (`VERSION=0.1.0`, satu-satunya sumber). `versionName` = VERSION; `versionCode` = (mayor×10000 + minor×100 + patch)×10, ditambah 1 untuk modul jam (0.1.0 → 1000 dan 1001) agar Play menerima keduanya. `make release` menolak pohon git yang belum bersih, tag yang sudah ada, atau kunci yang hilang; gagal di langkah mana pun mengembalikan `version.properties` tanpa commit dan tanpa tag. `make publish` menolak bila tag atau APK belum ada, checksum tidak cocok, atau commit bertag belum ada di `origin/main`, lalu mendorong tag dan membuat **draf** rilis GitHub berisi APK dan `SHA256SUMS` (tidak pernah menerbitkan). `make bundle` membangun AAB bertanda untuk versi yang sudah bertag (HEAD harus commit bertag itu), memverifikasi tanda tangannya dengan `keytool` dari JDK yang sama dengan `scripts/gw` (apksigner tidak memverifikasi AAB), lalu menyalinnya ke folder rilis yang sama; unggah ke Play tetap manual, dan `make publish` tidak pernah mengunggah AAB ke GitHub.

```bash
./scripts/gw assembleDebug
```

`assembleRelease` menandatangani APK bila ada `~/.android-signing/release.properties` (atau berkas yang ditunjuk `RELEASE_SIGNING_PROPERTIES`) berisi `storeFile`, `storePassword`, `keyAlias`, dan `keyPassword`. Tanpa berkas itu APK rilis tidak bertanda. Kunci dan kata sandi tidak pernah masuk repo; Makefile dan skrip rilis pun tidak pernah membacanya.

- Kebutuhan produk: [docs/PRD.md](docs/PRD.md)
- Desain dan rencana: [docs/superpowers](docs/superpowers)

## Third-party

Ikon di aplikasi berasal dari [Material Symbols](https://github.com/google/material-design-icons) (Google, lisensi Apache 2.0).

Lisensi MIT.
