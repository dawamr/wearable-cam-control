# Hasil spike M0

Status: kode sudah ada, uji perangkat belum dijalankan.

## Perangkat

| | HP | Jam |
|---|---|---|
| Model | CPH2499 | SM-L300 (Galaxy Watch7 40 mm) |
| Android / API | 17 / 37 (ColorOS 17.0.0) | 16 / 36 |
| Layar | 1116×2484 (cover) | 432×432 |

- Package kamera Oppo: `com.oplus.camera`.
- Jam menyambung lewat `wlan0` setelah `requestNetwork(TRANSPORT_WIFI)` (diamati saat koneksi ditolak, belum saat stream).

## Uji

| # | Uji | Syarat lolos | Hasil |
|---|---|---|---|
| 1 | Preview Wi-Fi, 2 menit | ≥20 fps, <300 ms (median 5 foto) | belum diuji |
| 2 | Shutter, 10 tap | 10/10 foto baru | belum diuji |
| 3 | Preview Bluetooth, 2 menit | ≥10 fps, <600 ms (median 5 foto) | belum diuji |
