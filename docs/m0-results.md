# Hasil spike M0

Status: selesai (22 Desember 2026). Keputusan pemilik: fungsi sudah jalan, lanjut ke desain UI. Latency tidak diukur.

## Perangkat

| | HP | Jam |
|---|---|---|
| Model | CPH2499 | SM-L300 (Galaxy Watch7 40 mm) |
| Android / API | 17 / 37 (ColorOS 17.0.0) | 16 / 36 |
| Layar | 1116×2484 (cover) | 432×432 |

- Package kamera Oppo: `com.oplus.camera`.
- Jam menyambung dan stream lewat `wlan0` setelah `requestNetwork(TRANSPORT_WIFI)`.
- Posisi HP saat diuji: tertutup (cover screen). Posisi flex belum diuji.

## Uji

| # | Uji | Syarat lolos | Hasil |
|---|---|---|---|
| 1 | Preview Wi-Fi, 2 menit | ≥20 fps, <300 ms (median 5 foto) | fps lolos: rata-rata 29,4, terendah 25 (120 sampel, kontrol Bluetooth tersambung). Latency belum diukur |
| 2 | Shutter, 10 tap | 10/10 foto baru | lolos pada ulangan dengan HP diam: 10/10 (dua deretan 5 tap). Percobaan pertama 8/10, kemungkinan saat HP dipegang |
| 3 | Preview Bluetooth, 2 menit | ≥10 fps, <600 ms (median 5 foto) | fps lolos: rata-rata 14,6 (110 sampel), 7 detik di bawah 10 fps, terendah 2, tanpa tap shutter. Latency belum diukur |

## Temuan

- HP crash saat jam memutus sambungan; sudah diperbaiki dan diuji ulang (proses bertahan).
- **Preview membeku setelah tap di jam** (6 sampai lebih dari 25 detik):
  - Layar HP tetap 30 frame/detik; antrean kirim TCP HP tertahan 126-128 KB; antrean terima jam kosong.
  - Retransmisi TCP naik sampai 6 dengan jeda berlipat: paket ke jam hilang, TCP mundur eksponensial.
  - A/B, 5 foto masing-masing: lewat tombol volume HP (tanpa trafik Bluetooth) 1 dari 47 detik di bawah 10 fps; lewat tombol jam 33 dari 47 detik.
  - Dugaan: koeksistensi Bluetooth dan Wi-Fi di 2,4 GHz (kedua perangkat di 2412 MHz). Belum diuji di 5 GHz.
- Preview Bluetooth: beberapa detik seret di awal (antrean kirim HP tertahan), sesudahnya stabil di sekitar 15 fps. Wi-Fi tidak dimatikan saat uji.
- Layar HP mati sekitar 2 menit setelah kamera dibuka tanpa disentuh (batas layar 30 detik; tombol power tidak bisa disingkirkan sebagai sebab). Preview langsung berhenti, lalu sistem menghentikan screen projection. Aplikasi perlu menjaga layar menyala selama sesi.

## Meizu 20 Infinity (Android 14, Flyme 11.2.1.0A)

- Jaringan lain, kamera bawaan `com.flyme.bxcamera`, jam yang sama.
- Flyme membekukan proses FoldCam (`cgroup.freeze` = 1) saat kamera di depan, padahal foreground service berjalan: tidak ada frame terkirim, tap shutter tidak dijalankan.
- Jam crash saat mengulang sambungan (`AvcDecoder.release` di thread yang sudah di-interrupt); sudah diperbaiki.

- Setelah FoldCam diizinkan berjalan di latar (setelan baterai), proses tidak dibekukan lagi. Preview Wi-Fi 89 detik: rata-rata 15,9 fps terkirim, terendah 13, tanpa pembekuan setelah tap. Layar HP sendiri hanya menghasilkan sekitar 14-15 frame/detik di sebagian besar waktu, jadi syarat ≥20 fps tidak tercapai dalam uji ini.
- Shutter lewat node `com.flyme.bxcamera:id/shutter_button`: 5 tap berjarak 6 detik, hanya 3 foto (tap ke-1, 3, 5) walau jam menampilkan "Terpotret" untuk klik yang berhasil. Sebabnya belum diselidiki. Foto disimpan di `DCIM/`.
- Ulangan di tempat terang dengan jeda sekitar 11 detik: klik tercatat 10, foto 5, berselang-seling (klik ganjil/genap bergantian). Jeda lebih panjang tidak membantu, jadi waktu pemrosesan foto bukan penjelasan yang cukup. Belum dibandingkan dengan tap sentuh biasa di tombol yang sama. Preview selama uji: rata-rata 15,9 fps di jam, 2 dari 113 detik di bawah 10 fps.
- **Sebab dan perbaikan shutter Flyme:** tombol hanya merespons `ACTION_CLICK` setiap kedua kalinya (tap sentuh 6/6, klik aksesibilitas 3/6). Aplikasi kini menyentuh tengah node tombol untuk `com.flyme.bxcamera`. Hasil dari jam: 10/10 foto, jeda 8 detik.
- Meizu, preview Wi-Fi di tempat terang (termasuk kamera di depan 2 menit): rata-rata 24,9 fps di jam, terendah 20, tidak ada detik di bawah 10; 5/5 foto dari jam. Syarat ≥20 fps lolos.
- Meizu, preview Bluetooth 2 menit: rata-rata 14,9 fps, terendah 12; 5 tap shutter lewat Bluetooth menghasilkan 5/5 foto tanpa pembekuan. Syarat ≥10 fps lolos. Latency belum diukur.
