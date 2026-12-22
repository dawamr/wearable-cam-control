# Hasil tahap 2: pairing, sambung ulang, pindah jalur

2026-12-22, Meizu 20 Infinity (Android 14) dan Galaxy Watch7 SM-L300 (Android 16). Find N3 tidak tersedia.

**Uji terima belum selesai.** Pemilik menunda sisanya.

| Syarat "Selesai bila" | Hasil |
|---|---|
| Instal bersih → pairing → foto, tanpa adb selain instal | Sebagian: pairing dan foto lulus, tetapi dipasang dengan `install -r` di atas build tahap 1, bukan instal bersih |
| Jam terpasang ke dua HP, menyambung ke yang sesinya jalan | Belum: perlu Find N3 |
| Wi-Fi jam mati → Bluetooth ≤20 detik; nyala → Wi-Fi ≤45 detik | Belum terbukti |
| Bluetooth HP mati-nyala → pulih ≤10 detik | Belum diuji |
| Putus terdeteksi <5 detik (dari log) | Belum diuji di perangkat |
| 10 sesi mulai–akhiri tanpa me-restart aplikasi | Belum diuji |
| Kunci salah, jam tak dikenal, jawaban diputar ulang, perintah tanpa tanda ditolak (unit test) | Lulus |
| Tidak ada token tetap di APK | Lulus |

Unit test: 193 lulus, 0 gagal; build, ktlint, detekt, dan lint Android bersih.

## Yang lulus di perangkat

Semua dengan build sebelum perbaikan review (`893041d`):

- Pairing dari awal sampai selesai; jam lalu mencoba menyambung dengan jeda 1, 2, 4, 5 detik selama belum ada sesi.
- Mulai sesi (21:26:57): preview jam lewat Wi-Fi.
- Shutter dari jam: foto terambil (dikonfirmasi pemilik).

## Yang belum diuji di build sekarang

Lima perbaikan hasil review (sampai `f9c9ff7`) sudah terpasang di kedua perangkat dan aplikasinya terbuka tanpa crash, tetapi belum ada pairing atau sesi sesudahnya. Pemilik dua kali menjawab bahwa semuanya berjalan, tetapi log kedua perangkat tidak memuat pairing maupun sesi sejak pemasangan 21:31, jadi tidak dihitung lulus.

Urutan uji ulang:

1. HP: **Lupakan jam**. Kode tampil sebagai titik-titik.
2. Jam: tutup lalu buka FoldCam. Kode 6 digit yang sama muncul di kedua layar; tekan **Pasangkan** dan **Cocok**.
3. Saat jam sudah menemukan HP tetapi belum dipasangkan, kunci lalu buka HP: layar kembali mencari.
4. Mulai sesi, lalu matikan Wi-Fi jam 30 detik dan nyalakan lagi.
5. Matikan lalu nyalakan Bluetooth HP saat preview lewat Bluetooth.
6. 10 kali mulai–akhiri sesi.
7. Instal bersih (hapus dulu), pairing, foto.

## Perbaikan sesudah review

- Tiap permintaan pairing mendapat kodenya sendiri; sebelumnya perangkat ber-bonding lain bisa mengambil alih permintaan dengan kode yang sama.
- Pairing yang dibatalkan atau gagal kembali ke HP yang sudah dipasangkan.
- Tombol Pasangkan tidak lagi mati sesudah aplikasi HP ditinggalkan.
- Uji Wi-Fi tidak lagi menyembunyikan putus sambungan.
- Kunci pairing yang rusak tidak lagi membuat jam crash.

Temuan minor yang tersisa dicatat di Beads: `foldcam-f0w`, `qaf`, `19m`, `grk`, `vmi`, `m13`, `948`, `apd`.
