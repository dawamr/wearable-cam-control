# Desain: Setup proyek dan spike M0

Tanggal: 22 Desember 2026. Status: menunggu persetujuan.
Rujukan: `docs/PRD.md`, `docs/artefact.html`, `CLAUDE.md`. Bila dokumen ini berbeda dari PRD untuk urusan M0, dokumen ini yang berlaku.

Bertanda **(usulan)** berarti dipilih oleh penulis desain dan belum dibahas; boleh dikoreksi.

## Niat

FoldCam Remote membuat Galaxy Watch 7 menjadi viewfinder dan remote untuk kamera bawaan Oppo Find N3 Fold. Sebelum membangun MVP, dua hal yang paling berisiko harus terbukti di perangkat asli: preview layar HP bisa tampil di jam dengan cukup mulus, dan shutter kamera bawaan bisa ditekan lewat Accessibility. Setup ini menyediakan fondasi proyek secukupnya untuk menjawab keduanya.

## Tujuan

1. Proyek Gradle yang bisa di-build, di-test, dan dipasang ke HP dan jam dari terminal.
2. Jawaban terukur untuk M0: preview lewat Wi-Fi, shutter, preview lewat Bluetooth.
3. Hasil uji tertulis di `docs/m0-results.md` sebagai dasar keputusan lanjut ke M1.

## Bukan tujuan

Pairing token yang sebenarnya, reconnect, heartbeat, state machine sesi, kalibrasi, onboarding, timer, rekam video, UI sesuai `artefact.html`, Hilt, DataStore, CI, rilis APK, modul `:core:*`.

## Anti-tujuan

Kegagalan walau secara teknis "jalan":

- Angka fps/latency yang diambil dari jalur yang berbeda dengan rencana produk, misalnya tanpa crop, atau frame yang lewat Compose.
- Kode uji yang diam-diam menjadi fondasi M1.

## Lingkungan

- Mac: Android Studio 2025.1 (JBR 21) terpasang. JDK sistem adalah 25. Android SDK belum ada, walau `ANDROID_HOME` menunjuk ke `~/Library/Android/sdk`.
- Jam: Galaxy Watch7 40 mm (SM-L300), Android 16 (API 36), layar 432×432, hanya `armeabi-v7a`. Sudah tersambung lewat adb dan sudah dipasangkan dengan Find N3 Fold.
- HP: Oppo Find N3 Fold. Belum tersambung; versi Android/ColorOS belum diketahui.
- Repo git lokal dan workspace Beads (prefix `foldcam`) sudah ada, dibuat `bd init`; belum ada remote. `docs/` belum di-commit.

## Pendekatan

| Cara | Isi | Harganya |
|---|---|---|
| **A. Kerangka tipis, isi spike kasar** (dipilih) | Proyek 3 modul dan framing dengan tes dipertahankan; kode uji di aplikasi dibuat seadanya lalu ditulis ulang | Sebagian kode dibuang |
| B. Spike lepas dulu | Dua aplikasi buangan, kerangka dibuat sesudahnya | Build, izin, dan signing disiapkan dua kali |
| C. Irisan permanen | Arsitektur asli dan tes sejak awal | Paling lambat memberi jawaban, paling banyak terbuang bila M0 gagal |

A dipilih karena fondasi yang pasti terpakai dibuat sekali, sedangkan bagian yang belum terbukti tetap murah diganti.

## Kerangka (dipertahankan)

- Modul `:app-phone`, `:app-wear`, `:shared:protocol`.
- Gradle Kotlin DSL, version catalog, Gradle wrapper. Dijalankan dengan JDK 21 milik Android Studio **(usulan)**.
- Android SDK dipasang lewat command line tools ke `~/Library/Android/sdk` **(usulan)**.
- Versi AGP, Kotlin, Compose, dan compileSdk: versi stabil terbaru saat plan dibuat.
- minSdk HP 31, jam 30 (usulan PRD). Jika HP ternyata di bawah API 31, turunkan.
- applicationId `dev.foldcam.remote` untuk kedua aplikasi, sementara sampai nama final ditetapkan **(usulan)**.
- `:shared:protocol` adalah modul Kotlin JVM murni **(usulan)**: header frame video (nomor urut, timestamp capture, flag keyframe, panjang payload), versi protokol, dan pesan `hello`, `shutter` (ber-ID), `shot_ok`, `shot_failed`, `ping`/`pong`. Encode/decode diuji unit, termasuk data terpotong dan panjang payload yang tidak masuk akal.
- ktlint dan detekt, tidak diterapkan ke paket `spike` **(usulan)**.
- `.gitignore` (tambahkan ke yang dibuat `bd init`), `LICENSE` MIT atas nama "FoldCam Remote contributors", README singkat. Commit lokal per langkah, tanpa remote dan tanpa push **(usulan)**.
- `CLAUDE.md` diperbarui dengan perintah build, test, dan install.

## Spike (dibuang setelah M0)

Semua kodenya berada di paket `spike` di kedua aplikasi: satu layar per aplikasi, tanpa Hilt, ViewModel seperlunya.

**HP**
- Foreground service tipe `mediaProjection`; pengguna memilih "Entire screen".
- MediaProjection → satu tahap OpenGL untuk crop persegi → MediaCodec H.264 (Baseline, tanpa B-frame, low latency). Posisi crop berupa konstanta yang bisa digeser **(usulan)**.
- AccessibilityService untuk kamera bawaan Oppo. Nama package dibaca dari HP saat uji. Tekan shutter lewat node; bila tidak ketemu, lewat koordinat yang diisi manual.
- Sebelum setiap klik atau tap koordinat, periksa bahwa jendela aktif milik kamera Oppo; bila bukan, balas `shot_failed`. `packageNames` hanya menyaring event, tidak membatasi apa yang bisa dibaca atau ditekan layanan, jadi klaim privasi di PRD §12 jangan diulang di README.
- Menampilkan alamat IP untuk dimasukkan di jam.

**Jam**
- MediaCodec decoder → `SurfaceView`, satu tombol shutter di atasnya, teks fps.
- Untuk Wi-Fi, minta jaringan secara eksplisit dengan `requestNetwork` (`TRANSPORT_WIFI`) lalu buat socket di jaringan itu; catat jaringan mana yang benar-benar dipakai.
- Alamat HP diketik atau dikirim lewat extra `adb shell am start` **(usulan)**.

**Aturan bersama**
- Resolusi: Wi-Fi 432×432 (menyesuaikan layar jam, menggantikan 480×480 di PRD) dan Bluetooth 360×360 **(usulan)**. Bitrate awal 2 Mbps dan 0,8 Mbps.
- Latest-wins diterapkan **sebelum encoder**: saat pengirim tertahan, frame mentah dilewati. P-frame bergantung pada frame sebelumnya, jadi bila frame yang sudah di-encode terpaksa dibuang, buang semua sampai IDR berikutnya dan minta sync frame. IDR berkala tiap 2 detik sebagai pengaman **(usulan)**.
- Frame tidak dibuang berdasarkan umur selama spike, karena ambang 250 ms di PRD bertabrakan dengan target latency Bluetooth **(usulan)**.
- Perintah shutter dan balasannya lewat Bluetooth RFCOMM, seperti produk. Sambungan itu tetap aktif selama uji preview Wi-Fi, supaya angkanya mencerminkan dua radio yang bekerja bersamaan **(usulan)**.
- Koneksi ditolak tanpa token tetap dari konfigurasi build lokal **(usulan)**. Ini hanya mencegah orang lain menyambung; stream dan token tidak dienkripsi, jadi uji hanya di jaringan sendiri. Pairing M1 tidak boleh mewarisi asumsi ini.

## Urutan uji dan syarat lolos

Diuji di posisi flex, lalu dicek singkat di posisi tertutup **(usulan)**.

| # | Uji | Lolos bila **(usulan)** |
|---|---|---|
| 1 | Preview Wi-Fi | ≥20 fps rata-rata dan latency <300 ms selama 2 menit |
| 2 | Shutter | 10 dari 10 tap menghasilkan foto di galeri |
| 3 | Preview Bluetooth (RFCOMM) | ≥10 fps rata-rata dan latency <600 ms selama 2 menit |

Latency diukur ujung ke ujung tanpa sinkronisasi jam: kamera HP diarahkan ke stopwatch milidetik di layar Mac, lalu layar Mac dan jam difoto bersamaan; selisih angkanya adalah latency. Ambil 5 sampel, pakai median **(usulan)**.

## Bila gagal

- Uji 1 atau 2 gagal: berhenti, laporkan penyebabnya, dan evaluasi ulang jalurnya sebelum M1 (sesuai PRD).
- Hanya uji 3 gagal: laporkan angkanya. Pemilik memutuskan apakah fallback Bluetooth tetap masuk MVP. Kandidat pengganti yang bisa dicoba: Wearable Data Layer `ChannelClient`.

## Yang butuh tangan pemilik

Menyambungkan HP ke adb, mengaktifkan Accessibility, menyetujui dialog screen projection dan izin Bluetooth, dan memotret untuk pengukuran latency.

## Diserahkan ke pembangun

Struktur internal paket `spike`, cara framing socket di luar header frame, detail tahap OpenGL, dan susunan task Gradle.
