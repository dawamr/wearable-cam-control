# Hasil tahap 1: preview, shutter, izin

2026-12-22, Meizu 20 Infinity (potret) dan Galaxy Watch7 (SM-L300), satu jaringan Wi-Fi.

| Syarat "Selesai bila" | Hasil |
|---|---|
| Instal bersih → foto pertama tanpa adb selain instal | Lulus: lima izin dijalankan dari layar onboarding, foto pertama terambil dari jam |
| 10/10 foto lewat Wi-Fi | Lulus: 10 ketukan, 10 berkas di galeri |
| 10/10 foto lewat Bluetooth | Belum diuji |
| ≥20 fps Wi-Fi selama 2 menit | Lulus: 26–31 fps (teks status di jam, 12 sampel) |
| ≥10 fps Bluetooth selama 2 menit | Belum diuji |
| Jam tanpa Wi-Fi jatuh ke Bluetooth | Belum diuji |
| Sesi 5 menit tanpa disentuh, layar tetap menyala | Lulus: layar menyala >9 menit (batas layar HP 2 menit) |
| Latency dicatat | Belum diukur |

## Temuan

- Kamera Flyme menutup sendiri sekitar 5 menit sesudah sentuhan terakhir dan HP kembali ke home. Jam lalu menampilkan 0 fps (layar diam). Shutter tidak mengetuk apa pun di luar kamera, dan preview pulih saat kamera dibuka lagi.
- Foto Flyme tersimpan di `DCIM/`, bukan `DCIM/Camera/`.
- Find N3 belum diuji pada tahap ini.
