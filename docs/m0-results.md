# Hasil spike M0

Status: uji perangkat berjalan (22 Desember 2026).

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
| 2 | Shutter, 10 tap | 10/10 foto baru | gagal: 8/10 (tap berjarak 5-6 detik); tap 2 lewat koordinat cadangan, tap 3 lewat node, keduanya tanpa foto |
| 3 | Preview Bluetooth, 2 menit | ≥10 fps, <600 ms (median 5 foto) | belum diuji |

## Temuan

- HP crash saat jam memutus sambungan; sudah diperbaiki dan diuji ulang (proses bertahan).
- Selama deretan tap, fps di jam sempat 0 selama 2-6 detik. Penyebab belum diketahui; pada satu tap tunggal layar HP tetap ~30 fps dan jam tidak membeku.
