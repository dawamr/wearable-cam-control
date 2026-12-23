# Cek perangkat: keamanan preview

2026-12-23. Meizu 20 Infinity (Android 14) dan SM-L300 (Android 16), build debug. Awalnya dengan nama FoldCam (`ba5e985` sampai `3ddb952`), lalu WearCam (`d8802b2`, `b95eb9e`, lalu perbaikan recent apps). Fps diukur dari waktu frame di permukaan preview jam (`dumpsys SurfaceFlinger --latency`).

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

## Layar recent apps (`foldcam-4r1`)

Dulu aturan "hanya kamera" melihat jendela aktif. Selama perpindahan ke recent apps jendela aktif masih kamera, jadi layar itu (dengan kartu aplikasi lain) ikut terkirim: 0,84–0,89 detik lewat tombol (3×), dan selama jari menahan saat digeser pelan (3 detik, 2×).

Sekarang aturan melihat jendela yang memegang fokus, diperiksa tiap 100 ms. Gerbang menutup langsung dan baru membuka sesudah kamera memegang fokus 500 ms. Aksesibilitas tidak mendapat akses baru (`flagRetrieveInteractiveWindows` sudah ada), jadi teks pengungkapan tidak berubah. Di Meizu:

| Yang diperiksa | Hasil |
|---|---|
| Tombol recent apps (3×) | Gerbang tertutup 0,16–0,34 detik sesudah perintah; jam menerima 0 frame selama di recent apps |
| Geser pelan lalu tahan (2×) | Tertutup 0,33–0,34 detik sesudah geseran mulai, tetap tertutup sampai kamera dibuka lagi |
| Laci notifikasi ditarik | Tertutup sesudah 0,37 detik, 0 frame; notifikasi yang hanya muncul di atas kamera tetap terkirim |
| Kamera dibuka lagi | Preview kembali 0,78–0,85 detik sesudah perintah, 26–27 fps |
| Zoom dari jam | Berubah seperti biasa |

Sisa: frame di awal gerakan, sekitar 0,3 detik sebelum fokus lepas dan terbaca, masih bisa terkirim. Isi frame itu tidak diperiksa.

## Belum teramati

- Skip pada izin baterai yang sungguhan, lalu baris "Run in background · Not allowed" dan Allow dari baris itu. Di pemasangan baru yang ditekan Allow, bukan Skip. Jalurnya diuji unit.
- Preview lewat Bluetooth, dan Oppo (termasuk perbaikan recent apps).
