# Hasil tahap 3 dan 4: timer, video, mode, zoom, kalibrasi shutter

2026-12-22. Desain: `docs/superpowers/specs/2026-12-22-wiring-stage3-4-design.md`.

**Uji terima di perangkat belum dijalankan.** Meizu terkunci dan jam tidak tersambung lewat adb saat tahap ini dikerjakan.

## Pemeriksaan tanpa perangkat

`testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug` lulus: 257 tes, 0 gagal.

## Uji terima (Meizu 20 Infinity + SM-L300)

| Syarat "Selesai bila" | Hasil |
|---|---|
| Timer 3 detik: hitung mundur lalu satu foto; batal tidak memotret | Belum diuji |
| 10 kali mulai–stop rekam dari jam menghasilkan 10 video; durasi jam selisih ≤1 detik | Belum diuji |
| Rekaman yang dimulai atau dihentikan di HP terlihat di jam ≤2 detik | Belum diuji |
| Ganti Foto/Video/Portrait 10 kali dari jam tanpa gagal; ganti di HP terlihat ≤2 detik | Belum diuji |
| Zoom 0,5/1/2 dari jam; Portrait hanya yang tersedia | Belum diuji |
| Bluetooth dan Wi-Fi jam mati saat merekam: HP tetap merekam; sesudah tersambung bisa dihentikan | Belum diuji |
| Rekaman 6 menit tanpa disentuh | Belum diuji |
| Kamera ditutup: jam menyebutnya ≤2 detik (`foldcam-37q`) | Belum diuji |
| Kalibrasi: shutter jam memotret lewat titik itu; dihapus, kembali otomatis | Belum diuji |
| 10 tap shutter, 10 foto | Belum diuji |
| Preview ≥20 fps (Wi-Fi) dan ≥10 fps (Bluetooth) selagi kamera dibaca | Belum diuji |
| Layar jam baru (`countdown`, `recording`, `camera-closed`, `other-mode`, `disconnected-recording`) tidak terpotong di layar bundar | Belum dilihat di jam |

Yang khusus perlu diperhatikan saat diuji:

- Apakah judul mode dan chip zoom Flyme menerima sentuhan dari layanan (yang diperiksa baru sentuhan adb).
- Apakah `riv_video_pause`/`riv_video_snap` tetap terlihat saat zoom diseret selagi merekam. Bila hilang, jam akan sebentar mengira tidak merekam.

## Zoom chips

Belum diselidiki: Meizu terkunci. Yang sudah diketahui: pada pembacaan pertama sesudah kamera dibuka hanya `bx_zoom_second` yang ada. Jam hanya menampilkan lensa yang benar-benar terbaca.
