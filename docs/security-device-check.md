# Cek perangkat: keamanan preview

2026-12-23. Meizu 20 Infinity (Android 14) dan SM-L300 (Android 16), build debug. Awalnya dengan nama FoldCam (`ba5e985` sampai `3ddb952`), lalu WearCam (`d8802b2`, `b95eb9e`). Fps diukur dari waktu frame di permukaan preview jam (`dumpsys SurfaceFlinger --latency`).

## Yang teramati

| Yang diperiksa | Hasil |
|---|---|
| Preview terenkripsi lewat Wi-Fi | Jalan. 25,4–28,4 fps diam, 25,5–25,7 fps merekam (sebelum enkripsi 22–24 dan 25) |
| Kamera tidak di depan | Jam menerima 0 frame dan menampilkan "Open the camera on the phone" |
| Kamera ditinggalkan lewat Home (4×) | Preview berhenti 182–284 ms sesudahnya, kembali 295–523 ms sesudah kamera dibuka |
| Foto dan video dari jam (build FoldCam) | Tersimpan di HP |
| Teks pemberitahuan sesi | "Only the camera app is sent to your watch" |
| Panel HP selagi kamera tidak di depan | "Preview paused", "Open the camera app to resume", cincin abu-abu (WearCam) |
| Gambar terakhir di jam sesudah kamera ditinggalkan | Sebelum `b95eb9e`: tetap terlihat di balik lapisan redup. Sesudahnya: tertutup penuh |
| Pemasangan baru WearCam | Flyme meminta konfirmasi di HP untuk pemasangan lewat adb; pairing dan sesi jalan |
| Ikon di launcher HP (Smart Launcher) dan jam | Tampil |
| Teks pengungkapan Aksesibilitas (scene) | Terbaca utuh |
| Tombol Skip di langkah latar (scene) | Ada dan memindahkan layar |

## Laporan pemilik

Waktu aksesibilitas WearCam dimatikan, jam menampilkan "Turn on WearCam accessibility on the phone". Ini jawaban pemilik; perekam tidak menangkap saat itu.

## Celah yang masih ada: layar recent apps

Aturan "hanya kamera" melihat jendela aktif. Selama perpindahan ke recent apps, jendela aktif masih kamera, jadi layar recent apps (dengan kartu aplikasi lain) ikut terkirim ke jam:

- Tombol recent apps: preview masih terkirim 0,84–0,89 detik sesudah ditekan (3×).
- Geser pelan dari bawah: preview terkirim selama jari menahan (3 detik, 2×), berhenti sekitar 0,2 detik sesudah dilepas.

Belum diperbaiki (`foldcam-4r1`).

## Belum teramati

- Skip pada izin baterai yang sungguhan, lalu baris "Run in background · Not allowed" dan Allow dari baris itu. Di pemasangan baru yang ditekan Allow, bukan Skip. Jalurnya diuji unit.
- Preview lewat Bluetooth, dan Oppo.
