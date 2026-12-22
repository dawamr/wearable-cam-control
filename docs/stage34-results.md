# Hasil tahap 3 dan 4: timer, video, mode, zoom, kalibrasi shutter

2026-12-22. Desain: `docs/superpowers/specs/2026-12-22-wiring-stage3-4-design.md`.

## Pemeriksaan tanpa perangkat

`testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug` lulus sesudah perbaikan hasil review.

## Laporan pemilik

2026-12-22: pemilik menyatakan sudah menguji semua fungsi dengan tangan dan semuanya bekerja normal. Ini laporan pemilik, bukan pengamatan yang dicatat di sini: tanpa angka dan tanpa rincian per syarat. Di tabel, baris bertanda "tidak diamati" hanya bersandar pada laporan itu.

## Uji terima (Meizu 20 Infinity + SM-L300)

Jam dibaca sebagai teks (`uiautomator dump` di jam, tanpa tangkapan layar preview); satu pembacaan makan sekitar 3 detik, jadi waktu di bawah 3 detik tidak bisa diukur lebih halus.

| Syarat "Selesai bila" | Hasil |
|---|---|
| Timer 3 detik: hitung mundur lalu satu foto; batal tidak memotret | Lulus: 1 foto, berkas muncul 4,6 detik sesudah ketuk; batal 0 foto |
| 10 kali mulai–stop rekam dari jam menghasilkan 10 video; durasi jam selisih ≤1 detik | 10 video (6,1–7,5 detik), lulus. Selama 390 detik durasi di jam mengikuti waktu nyata tanpa bergeser; selisih mutlak tidak terukur sehalus 1 detik |
| Rekaman yang dimulai atau dihentikan di HP terlihat di jam ≤2 detik | Terlihat pada pembacaan pertama (≤2,7 detik termasuk waktu baca) |
| Ganti Foto/Video/Portrait 10 kali dari jam tanpa gagal; ganti di HP terlihat ≤2 detik | Dari jam 10/10. Ganti dari HP: tidak diamati di jam |
| Zoom 0,5/1/2 dari jam; Portrait hanya yang tersedia | 6/6 pada build sebelum perbaikan review. Sesudah perbaikan dan di Portrait: tidak diamati. Lihat "Zoom chips" |
| Bluetooth dan Wi-Fi jam mati saat merekam: HP tetap merekam; sesudah tersambung bisa dihentikan | Tidak diamati |
| Rekaman 6 menit tanpa disentuh | Lulus: jam menampilkan 60, 90, … 390 detik tepat waktu, video 391,9 detik, kamera tidak menutup sendiri (dua percobaan sebelumnya terhenti karena jam tersentuh dan dicas) |
| Kamera ditutup: jam menyebutnya ≤2 detik (`foldcam-37q`) | Lulus: pesan ada pada pembacaan pertama (2,8 detik termasuk waktu baca) |
| Kalibrasi: shutter jam memotret lewat titik itu; dihapus, kembali otomatis | Tidak diamati |
| 10 tap shutter, 10 foto | Lulus: 10/10 |
| Preview ≥20 fps (Wi-Fi) dan ≥10 fps (Bluetooth) selagi kamera dibaca | Wi-Fi 19–31 fps pada hampir semua pembacaan (14 sesaat sesudah aplikasi jam dibuka; 0 bila layar HP diam). Bluetooth: satu pembacaan 12 fps sesaat sesudah tersambung; tidak diukur lebih lama |
| Layar jam baru tidak terpotong di layar bundar | Lulus; pesan di atas preview digeser ke atas karena menutup chip zoom |

## Ditemukan di perangkat dan diperbaiki

- **Semua mode terbaca "Lain".** Akar mode Flyme (`camera_video_root` dan sejenisnya) adalah view "tidak penting", yang tidak dikirim ke layanan tanpa `flagIncludeNotImportantViews`. Foto dan rekam dari jam selalu ditolak. Tes lama lulus karena memakai dump penuh. Sesudah diperbaiki, mode terbaca benar.
- **Aplikasi HP crash (22:50).** Callback encoder video berjalan selagi `codec.stop()` dipanggil dari thread lain (kode tahap 1). Sesi putus dan harus dimulai ulang. Diperbaiki dengan `StopGate`; pemicu yang membuat video ditutup tidak tercatat di log.

## Perbaikan hasil review di perangkat

| Temuan | Yang terlihat di perangkat |
|---|---|
| C1: jam bisa mengira tidak merekam | Tirai notifikasi di atas kamera: jam menahan `REC 00:06` dengan "Buka kamera di HP", rekaman jalan terus. Zoom diseret 12 detik: REC tetap. Kasus tombol rekam tersembunyi belum terbukti terjadi |
| I1: ketuk ganda Stop memulai rekaman baru | Tiga kali ketuk ganda (jeda 0,3/0,6/0,9 detik): tidak ada rekaman baru. Tidak bisa dipastikan ketukan kedua jatuh di dalam jeda penjaga |
| I2: tekanan jalan sesudah dilaporkan gagal | Tidak terpicu; hanya tes |
| I3: aksesibilitas mati dan kalibrasi punya pesan sendiri | Hanya adegan data palsu; belum dengan layanan sungguh dimatikan |
| I4: ketukan bisa mengenai jendela di atas kamera | Ketukan normal (shutter, rekam, mode) tidak ditolak keliru. Penolakan saat tertutup belum diuji |

## Belum dijelaskan

Satu ketukan rekam dari jam tidak menghasilkan apa-apa: tidak ada berkas video dan 30 detik kemudian jam tidak menampilkan REC. Saat itu jam baru tersambung lewat Bluetooth dan baru ganti ke Video. Ketukan berikutnya, lewat Wi-Fi, merekam normal. Pesan gagalnya tidak sempat terbaca dan perintah tidak dicatat di log, jadi sebabnya belum diketahui (`foldcam-1fx`).

## Zoom chips

Sesudah kamera Flyme diam sekitar 1 menit, panel zoom menyusut menjadi chip terpilih saja (`1x`). Selama 15 detik pertama sesudah dibuka, sesudah ganti mode, dan sesudah kembali dari home, ketiganya ada. Jam hanya menampilkan lensa yang terbaca, jadi dalam keadaan menyusut chip tampil tetapi tidak bisa ditekan (`bd`: lihat issue zoom chips). Apa yang memunculkannya lagi belum pasti: satu ketukan di preview tidak langsung memunculkan, dan pengamatan sesudahnya tercampur dengan HP yang sedang dipakai.

2026-12-23: penyusutan tidak muncul lagi di Meizu (lihat `docs/ui-polish-results.md`).
