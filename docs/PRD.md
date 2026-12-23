# PRD — WearCam

**Remote kamera Oppo Find N3 Fold dari Galaxy Watch 7, dengan live preview**

| | |
|---|---|
| Status | Draft v0.1 |
| Tanggal | 22 Desember 2026 |
| Pemilik | Tuan |
| Nama proyek | WearCam, package ID `dev.wearcam.remote` (dipilih pemilik, 23 Desember 2026) |
| Target perangkat | Oppo Find N3 Fold + Samsung Galaxy Watch 7 |
| Distribusi | Open source di GitHub (MIT), APK via GitHub Releases |
| Bukan tujuan | Publikasi ke Google Play Store |

---

## 1. Ringkasan

WearCam adalah aplikasi Android + Wear OS yang mengubah Galaxy Watch 7 menjadi viewfinder dan remote control untuk **aplikasi kamera bawaan** Oppo Find N3 Fold. Pengguna menaruh HP (misalnya dilipat setengah sebagai tripod), melihat preview kamera secara real-time di jam, lalu memotret atau merekam video dari pergelangan tangan.

Samsung Camera Controller tidak bekerja di HP non-Samsung, dan aplikasi remote pihak ketiga umumnya memakai kamera pengganti sehingga kehilangan pemrosesan Hasselblad dan mode khusus Oppo. WearCam menyelesaikan keduanya: preview di-stream dari layar HP, dan shutter ditekan pada aplikasi kamera bawaan itu sendiri.

Proyek dibangun dari nol, untuk pemakaian pribadi, dan di-open-source-kan agar orang lain dengan kombinasi perangkat serupa dapat memakai dan berkontribusi.

## 2. Masalah

1. Galaxy Watch 7 tidak dapat mengendalikan kamera Oppo Find N3 Fold secara bawaan.
2. Aplikasi remote yang ada memakai Camera2 sendiri; kualitas dan mode kamera bawaan Oppo (Hasselblad, Portrait, Master, zoom lensa asli) tidak terpakai.
3. Foto grup dan selfie kamera belakang merepotkan: pengguna harus bolak-balik ke HP untuk memeriksa framing dan menekan shutter.
4. Aplikasi generik tidak memahami postur foldable (tertutup, flex/tent, terbuka), padahal postur itu justru membuat N3 Fold dapat berdiri sendiri tanpa tripod.

## 3. Tujuan

- Live preview kamera bawaan Oppo tampil di Galaxy Watch 7 dengan latency rendah.
- Shutter foto dan rekam video dapat dipicu dari jam, hasilnya tersimpan oleh aplikasi kamera bawaan dengan kualitas penuh.
- Kontrol dasar dari jam: timer, ganti mode (Foto/Video/Portrait), preset zoom lensa, tap-to-focus.
- Bekerja tanpa internet dan tanpa cloud; semua komunikasi lokal antara HP dan jam.
- Kode bersih dan modular, mudah dikembangkan bersama kontributor open source.

### Bukan tujuan (non-goals)

- Publikasi ke Play Store.
- Aplikasi kamera pengganti (CameraX/Camera2) — mungkin dievaluasi ulang setelah v1.0.
- Dukungan iPhone/Apple Watch.
- Edit foto, galeri, atau sinkronisasi cloud.
- Dukungan semua merek HP sejak awal; arsitektur disiapkan untuk profil kamera tambahan, tetapi MVP hanya Oppo/ColorOS.

## 4. Pengguna dan use case

Pengguna utama adalah pemilik N3 Fold + Galaxy Watch 7 (dimulai dari pemilik proyek sendiri).

Use case utama (asumsi default, perlu konfirmasi):

1. **Foto grup / selfie kamera belakang** — HP dilipat setengah atau ditaruh di permukaan, pengguna masuk frame, memeriksa framing di jam, memotret dengan timer.
2. **Video konten** — mulai/berhenti rekam dari jam, indikator REC dan durasi tampil di jam.
3. **Foto jarak jauh** — HP di tripod untuk memotret subjek yang tidak boleh didekati (anak, hewan, panggung).

## 5. Keputusan yang sudah terkunci

| Keputusan | Pilihan | Alasan |
|---|---|---|
| Distribusi | GitHub open source, MIT, tanpa Play Store | Pemakaian pribadi + kontribusi komunitas; menghindari batasan kebijakan Play untuk Accessibility |
| Basis kode | Dari nol, bukan fork | Kontrol penuh atas arsitektur dan arah fitur |
| Bahasa | Kotlin native | Inti proyek adalah API native Android; Flutter tetap membutuhkan Kotlin untuk bagian tersulit |
| Jalur kamera | Kamera bawaan Oppo | Kualitas Hasselblad dan mode khusus tetap terpakai |
| Preview | MediaProjection → H.264 (MediaCodec) → jam | Satu-satunya cara menampilkan preview kamera bawaan secara real-time |
| Kontrol shutter | AccessibilityService | Menekan tombol pada aplikasi kamera bawaan tanpa root |
| Transport | Wi-Fi TCP untuk preview, Bluetooth RFCOMM untuk kontrol dan fallback preview | Wi-Fi untuk fps tinggi, Bluetooth agar tetap bekerja tanpa jaringan |
| UI | Jetpack Compose (HP), Compose for Wear OS (jam) | Rekomendasi resmi Google, ringan di jam |
| Arsitektur | MVVM + UDF + StateFlow, Hilt, Coroutines/Flow | Standar modern Android, state dapat dilacak dan diuji |

## 6. Scope

### MVP (v0.1) — harus ada

- Pairing HP–jam dengan token, reconnect otomatis.
- Live preview di jam (Wi-Fi; fallback Bluetooth bila Wi-Fi tidak tersedia).
- Shutter foto dari jam.
- Mulai/berhenti rekam video dari jam, indikator REC + durasi.
- Timer 3 detik (dapat dimatikan).
- Onboarding izin: Accessibility, screen projection, Bluetooth, notifikasi foreground service.
- Kalibrasi manual posisi shutter untuk layout kamera pengguna.
- Indikator status di jam: koneksi, transport aktif, baterai HP.
- APK HP dan APK jam dirilis di GitHub Releases.

### v0.2 — setelah MVP stabil

- Ganti mode Foto/Video/Portrait dari jam.
- Preset zoom 0.6× / 1× / 3× dari jam.
- Tap-to-focus dari preview jam.
- Kalibrasi per postur lipatan (tertutup/flex/terbuka) dan per layar (cover/inner).
- Tile Wear OS untuk membuka remote dengan cepat.
- Dukungan Obtainium untuk update dari GitHub.

### v1.0 — rilis publik yang rapi

- README lengkap, panduan install (termasuk wireless debugging untuk jam), dokumentasi izin dan privasi.
- CI GitHub Actions: build, unit test, lint, rilis APK bertanda tangan.
- Profil kamera dapat ditambah untuk merek lain tanpa mengubah logika inti.
- Pengaturan kualitas preview (fps/bitrate) dan mode hemat baterai.

### Di luar scope

- Burst, RAW, kontrol manual (ISO/shutter speed) — itu wilayah aplikasi kamera sendiri.
- Streaming ke browser/HP lain.
- Watch face dan komplikasi selain Tile sederhana.

## 7. Kebutuhan fungsional

| ID | Kebutuhan | Kriteria penerimaan |
|---|---|---|
| FR-01 | Pairing | Jam hanya terhubung ke HP yang token-nya cocok; token dibuat di HP dan dikonfirmasi sekali |
| FR-02 | Live preview | Preview kamera bawaan tampil di jam; target ≥20 fps via Wi-Fi, ≥10 fps via Bluetooth |
| FR-03 | Shutter foto | Satu tap di jam menghasilkan foto tersimpan oleh kamera bawaan; jam memberi haptic dan status berhasil/gagal |
| FR-04 | Rekam video | Tap mulai/berhenti; jam menampilkan REC dan durasi berjalan |
| FR-05 | Timer | Pilihan mati/3/5/10 detik dengan hitung mundur di jam dan dapat dibatalkan |
| FR-06 | Ganti mode | Foto/Video/Portrait berpindah dari jam (v0.2) |
| FR-07 | Zoom preset | 0.6×/1×/3× berpindah dari jam (v0.2) |
| FR-08 | Tap-to-focus | Tap pada preview jam memindahkan titik fokus kamera (v0.2) |
| FR-09 | Kalibrasi | Wizard merekam posisi shutter/mode/zoom; tersimpan per postur dan layar |
| FR-10 | Reconnect | Putus koneksi terdeteksi <5 detik; reconnect otomatis tanpa restart aplikasi |
| FR-11 | Status | Jam menampilkan transport aktif, fps/latency (mode debug), baterai HP, dan status rekam |
| FR-12 | Keamanan sesi | Stream berhenti saat pengguna menekan stop di HP/jam atau aplikasi kamera ditutup |

## 8. Alur pengguna

### Persiapan pertama kali (HP)

1. Install APK HP, buka aplikasi.
2. Checklist onboarding: aktifkan Accessibility WearCam, izinkan Bluetooth dan notifikasi, kecualikan dari optimasi baterai ColorOS.
3. Aplikasi menampilkan token pairing.
4. Jalankan wizard kalibrasi sekali (dapat diulang kapan saja).

### Persiapan pertama kali (jam)

1. Install APK jam via wireless debugging atau dari aplikasi HP.
2. Buka aplikasi, masukkan/konfirmasi token pairing.
3. Jam menampilkan status terhubung.

### Sesi foto

1. Buka aplikasi kamera bawaan Oppo, atur mode dan posisi HP (misalnya flex/tent).
2. Di HP, mulai sesi WearCam; setujui dialog screen projection dengan pilihan **Entire screen**.
3. Buka WearCam di jam; preview muncul.
4. Atur framing dari jam, pilih timer bila perlu, tekan shutter.
5. Jam bergetar dan menampilkan konfirmasi; foto tersimpan di galeri oleh kamera bawaan.
6. Akhiri sesi dari jam atau HP; stream dan foreground service berhenti.

Catatan UX penting: bila pengguna memilih "A single app" pada dialog projection, ColorOS menyembunyikan preview kamera dan jam menampilkan layar hitam. Onboarding harus memperingatkan ini dengan jelas, dan aplikasi harus mendeteksi frame hitam berkepanjangan lalu menampilkan petunjuk perbaikan.

## 9. Arsitektur

### Stack

| Kebutuhan | Pilihan |
|---|---|
| UI HP | Jetpack Compose + Material 3 |
| UI jam | Compose for Wear OS; Horologist selektif (branch stabil), bila diperlukan |
| Arsitektur | MVVM + Unidirectional Data Flow, satu `UiState` immutable per layar |
| Dependency injection | Hilt |
| Async | Coroutines + Flow, structured concurrency per sesi |
| Preview | MediaProjection + MediaCodec H.264, Surface-ke-Surface |
| Transport | TCP socket (Wi-Fi), Bluetooth RFCOMM; dibungkus interface `Transport` |
| Protokol | JSON (kotlinx.serialization) untuk kontrol; header biner untuk frame video |
| Penyimpanan | DataStore untuk setting, token, dan kalibrasi |
| Build | Gradle Kotlin DSL + version catalog, R8 untuk release |
| Kualitas | ktlint, detekt, GitHub Actions |
| Testing | JUnit, Turbine, MockK; Robolectric bila diperlukan |

Tidak dipakai: Retrofit/Ktor (tidak ada HTTP API), Firebase/analytics (privasi), ExoPlayer/Media3 (latency), Room (belum ada data relasional), FFmpeg (encoder hardware cukup).

### Struktur modul

```
:app-phone        UI HP, onboarding, kalibrasi, foreground service
:app-wear         UI jam, viewfinder, Tile
:shared:protocol  pesan kontrol, framing stream, state bersama, versi protokol
:core:transport   abstraksi Wi-Fi/Bluetooth, pairing, reconnect, heartbeat
:core:media       encoder preview (HP), decoder preview (jam), adaptasi kualitas
:core:camera      Accessibility controller, profil kamera Oppo, kalibrasi
```

Prinsip modular mengikuti ownership yang jelas: tiap modul punya tanggung jawab tunggal dan kontrak eksplisit antar-modul. Domain layer hanya dibuat untuk logika yang benar-benar kompleks (state machine sesi), bukan untuk setiap aksi UI.

### Diagram aliran

```mermaid
flowchart LR
    subgraph Phone["Oppo N3 Fold"]
        CAM[Aplikasi kamera bawaan]
        PROJ[MediaProjection]
        ENC[MediaCodec H.264 encoder]
        CTRL[Accessibility controller]
        SESS[SessionManager]
        CAM -->|preview layar| PROJ --> ENC
        SESS --> CTRL -->|tap shutter/mode/zoom| CAM
    end
    subgraph Watch["Galaxy Watch 7"]
        DEC[MediaCodec decoder]
        VIEW[Viewfinder Compose]
        DEC --> VIEW
    end
    ENC -->|Wi-Fi TCP / fallback Bluetooth| DEC
    VIEW -->|perintah kontrol via Bluetooth| SESS
```

### Aturan performa (hot path)

1. Frame preview mengalir Surface → encoder → socket → decoder → Surface. Frame tidak pernah melewati Compose, Flow, atau ViewModel. Yang melewati StateFlow hanya status (fps, latency, koneksi).
2. Antrean frame selalu terbatas dan *latest-wins*: frame lama dibuang, tidak diantrekan, agar latency tidak membengkak.
3. Encoder memakai Baseline AVC tanpa B-frame dan hint low-latency; keyframe dikirim saat sesi mulai dan saat reconnect.
4. Socket memakai `TCP_NODELAY`; frame yang lebih tua dari ambang (target 250 ms) dibuang sebelum decode.
5. Kualitas adaptif: bitrate/fps turun saat drop atau latency naik, naik lagi saat stabil.
6. Tidak ada alokasi objek per frame di loop panas; buffer dipakai ulang.

### State machine sesi

State eksplisit di kedua perangkat, transisi ilegal ditolak di satu tempat:

```
Disconnected → Connecting → Connected → Streaming ⇄ Recording
                    ↘ Reconnecting ↗
Streaming → Stopping → Disconnected
```

`SessionManager` adalah single source of truth; UI hanya membaca state dan mengirim event.

## 10. Protokol

- **Versi protokol** dinegosiasikan saat handshake; ketidakcocokan versi menampilkan pesan untuk memperbarui aplikasi di kedua perangkat.
- **Pairing:** token acak dibuat di HP, disimpan di DataStore kedua perangkat; setiap koneksi wajib membuktikan token sebelum perintah diterima.
- **Kanal kontrol** (Bluetooth): pesan JSON kecil — `shutter`, `record_start`, `record_stop`, `set_timer`, `set_mode`, `set_zoom`, `focus_at`, `ping/pong`, dan status balasan `shot_ok`, `shot_failed`, `rec_state`, `battery`, `mode_changed`.
- **Kanal video** (Wi-Fi utama, Bluetooth fallback): frame H.264 dengan header biner berisi nomor urut, timestamp capture, flag keyframe, dan panjang payload. Timestamp dipakai jam untuk mengestimasi latency dan membuang frame basi.
- **Heartbeat** tiap 2 detik; tiga kali gagal berarti koneksi putus dan reconnect dimulai.
- **Discovery Wi-Fi:** jam menyimpan alamat HP terakhir; pengguna dapat memasukkan alamat manual sebagai cadangan. Tidak ada layanan cloud atau relay.

## 11. Target kualitas preview

Target awal untuk divalidasi pada spike teknis (bukan janji):

| Transport | Resolusi encode | FPS target | Bitrate | Latency ujung-ke-ujung |
|---|---|---|---|---|
| Wi-Fi | 480×480 (crop tengah) | 20–30 | 1,5–2,5 Mbps adaptif | < 300 ms |
| Bluetooth | 360×360 | 10–15 | 0,6–1,2 Mbps adaptif | < 600 ms |

Preview di-crop ke rasio layar jam yang bulat; area di luar crop tidak dikirim untuk menghemat bandwidth. Overlay UI jam (shutter, timer, status) digambar Compose di atas Surface decoder.

## 12. Kontrol kamera dan kalibrasi

- AccessibilityService dibatasi hanya pada package aplikasi kamera Oppo (`packageNames` pada konfigurasi), sehingga layanan tidak membaca aplikasi lain.
- Urutan strategi menekan tombol: (1) node Accessibility berdasarkan teks/content-description/view-id, (2) koordinat hasil kalibrasi, (3) koordinat fallback bawaan profil.
- Kalibrasi menyimpan koordinat ternormalisasi 0–1, terpisah per postur lipatan dan per layar (cover/inner), karena layout kamera berubah mengikuti postur.
- Tap-to-focus memetakan koordinat preview jam kembali ke koordinat layar HP dengan memperhitungkan crop dan rotasi.
- Profil kamera (`CameraProfile`) memuat package, kata kunci node, dan koordinat fallback; menambah merek lain cukup menambah profil.

## 13. Izin dan privasi

| Izin | Diperlukan untuk | Catatan |
|---|---|---|
| Accessibility | Menekan shutter/mode/zoom di kamera bawaan | Dibatasi ke package kamera Oppo saja |
| Screen projection | Mengambil preview layar untuk di-stream ke jam | Persetujuan sistem tiap sesi; pilih Entire screen |
| Bluetooth | Kanal kontrol dan fallback preview | Perangkat harus sudah berpasangan |
| Notifikasi + foreground service | Menjaga sesi streaming tetap hidup | Notifikasi persisten selama sesi, ada tombol stop |
| Kamera/mikrofon | Tidak diperlukan | Yang memotret adalah aplikasi kamera bawaan |

Prinsip privasi: tanpa akun, tanpa cloud, tanpa analytics/telemetry, tanpa pengiriman data ke internet. Stream hanya mengalir antara HP dan jam yang berpasangan dan terotentikasi token. README wajib menjelaskan izin sensitif ini secara terbuka.

## 14. Kebutuhan non-fungsional

- **Baterai:** sesi streaming 10 menit tidak boleh menguras baterai jam lebih dari ±10% (target validasi); preview berhenti otomatis saat jam masuk ambient mode lama atau sesi tidak aktif.
- **Panas:** encoder hardware dan fps adaptif; sesi memberi peringatan bila HP panas dan menurunkan kualitas.
- **Keandalan:** reconnect otomatis; shutter tidak boleh terpicu ganda akibat retry — setiap perintah punya ID dan hanya dieksekusi sekali.
- **Kompatibilitas:** Android/ColorOS pada N3 Fold dan Wear OS pada Galaxy Watch 7 sebagai target utama; minSdk ditentukan saat scaffold (usulan: HP API 31+, jam API 30+).
- **Aksesibilitas UI jam:** target sentuh besar, kontras tinggi, haptic untuk konfirmasi penting.
- **Bahasa:** UI Bahasa Indonesia dan Inggris sejak awal (string resources terpisah).

## 15. Open source dan distribusi

- Lisensi **MIT**.
- Repo GitHub berisi: source, README (fitur, screenshot, panduan install, penjelasan izin), CONTRIBUTING, SECURITY, dan lisensi.
- Rilis: tag `vX.Y.Z` memicu GitHub Actions membangun APK HP + APK jam bertanda tangan, di-attach ke GitHub Releases beserta checksum SHA-256.
- Signing key disimpan aman di luar repo (secrets CI); kehilangan key berarti pengguna lama harus uninstall sebelum update, jadi key wajib di-backup.
- Dukungan Obtainium agar pengguna dapat update langsung dari GitHub Releases.
- Panduan install jam mencakup wireless debugging dan pairing code, karena tidak ada Play Store.

## 16. Pengujian

- **Unit test:** state machine sesi, framing protokol, pemetaan koordinat kalibrasi/fokus, logika adaptasi kualitas, deduplikasi perintah.
- **Instrumented/manual:** matriks postur (tertutup/flex/terbuka) × layar (cover/inner) × transport (Wi-Fi/Bluetooth) × mode (Foto/Video/Portrait).
- **Mode debug** di aplikasi: overlay fps, latency estimasi, frame drop, bitrate, transport aktif; log transisi state.
- **Uji ketahanan:** putus Wi-Fi di tengah sesi, jam keluar jangkauan Bluetooth, kunci layar HP, ganti postur lipatan saat streaming, baterai rendah.
- **Kriteria rilis MVP:** 10 sesi foto berturut-turut tanpa restart aplikasi, shutter berhasil ≥95% pada layout terkalibrasi, reconnect <10 detik setelah koneksi kembali.

## 17. Milestone

| Milestone | Isi | Gerbang lanjut |
|---|---|---|
| M0 — Spike teknis | Preview H.264 HP→jam via Wi-Fi dan Bluetooth; shutter via Accessibility | Preview mulus dan shutter bekerja di perangkat asli; bila gagal, evaluasi ulang jalur |
| M1 — MVP v0.1 | Pairing, preview, shutter, video, timer, kalibrasi dasar, onboarding | Kriteria rilis MVP tercapai |
| M2 — v0.2 | Mode, zoom preset, tap-to-focus, kalibrasi per postur, Tile | Dipakai harian tanpa workaround |
| M3 — v1.0 | Dokumentasi, CI rilis, Obtainium, poles UX | Rilis publik di GitHub |

Estimasi kasar part-time: M0 sekitar 1 minggu, M1 total 3–6 minggu sejak mulai, bergantung pengalaman Kotlin.

## 18. Risiko

| Risiko | Dampak | Mitigasi |
|---|---|---|
| Update ColorOS mengubah layout/node kamera | Shutter/mode gagal | Kalibrasi ulang mudah, profil kamera terpisah, fallback koordinat |
| Pengguna memilih "single app" pada dialog projection | Preview hitam | Peringatan onboarding + deteksi frame hitam + petunjuk perbaikan |
| Node Accessibility tidak tersedia | Kontrol terbatas | Koordinat kalibrasi sebagai jalur utama cadangan |
| Wi-Fi tidak tersedia / AP isolation | Preview fps rendah | Fallback Bluetooth otomatis, alamat manual |
| Bandwidth Bluetooth terbatas | Preview patah-patah | Resolusi/bitrate adaptif, drop frame basi |
| Baterai jam boros dan HP panas | Sesi pendek | Fps adaptif, stop otomatis saat idle/ambient |
| Izin Accessibility ditolak pengguna | Aplikasi tidak berfungsi | Penjelasan transparan, pembatasan package, open source dapat diaudit |
| Signing key hilang | Update APK terputus | Backup key, dokumentasi proses rilis |

## 19. Pertanyaan terbuka

1. ~~Nama final proyek dan package ID.~~ Selesai: WearCam, `dev.wearcam.remote`.
2. Prioritas use case: foto grup/selfie, video, atau seimbang? (default PRD: foto utama, video sekunder)
3. Ukuran Galaxy Watch 7 yang dipakai (40 mm / 44 mm) untuk target resolusi preview.
4. Versi Android/ColorOS di N3 Fold dan versi Wear OS di Watch 7 saat ini.
5. Pengalaman Kotlin/Android saat ini, untuk menyesuaikan estimasi dan tingkat detail panduan.
6. Apakah kalibrasi per postur masuk MVP atau cukup satu kalibrasi dulu? (default PRD: satu dulu, per postur di v0.2)

## 20. Definition of Done — MVP

- [ ] Pairing token bekerja dan reconnect otomatis terbukti.
- [ ] Preview real-time tampil di jam via Wi-Fi dan fallback Bluetooth.
- [ ] Shutter foto dan rekam video dari jam menghasilkan file dari kamera bawaan.
- [ ] Timer bekerja dan dapat dibatalkan.
- [ ] Kalibrasi shutter dapat dijalankan ulang dan tersimpan.
- [ ] Onboarding izin lengkap, termasuk peringatan Entire screen dan optimasi baterai ColorOS.
- [ ] Unit test inti (state machine, protokol, koordinat) hijau di CI.
- [ ] APK HP + jam v0.1 terbit di GitHub Releases dengan checksum.
- [ ] README menjelaskan fitur, install, izin, dan privasi.
