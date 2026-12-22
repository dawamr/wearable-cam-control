# Hasil polesan UI/UX jam dan HP

2026-12-23. Desain: `docs/superpowers/specs/2026-12-22-ui-polish-design.md`. Rencana: `docs/superpowers/plans/2026-12-22-ui-polish.md`.

## Pemeriksaan tanpa perangkat

`testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug` lulus, 307 tes tanpa gagal. Peringatan lint baru: `StateRing` menaruh `modifier` bukan sebagai parameter opsional pertama (urutan mengikuti rencana), dan `timer_label_on` disarankan menjadi plural.

## Uji di perangkat (2026-12-23)

Meizu 20 Infinity (Android 14) dan SM-L300 (Android 16). Layar diperiksa dengan data palsu; perilaku diperiksa dengan kamera Flyme sungguhan, lewat jumlah berkas di DCIM, teks layar jam, dan waktu tampil frame di jam. Kamera tidak pernah ditangkap sebagai gambar.

| Yang diperiksa | Hasil |
|---|---|
| Semua scene jam, Indonesia, Inggris, dan font 1,3, dipotong bulat | Lulus, tidak ada yang terpotong, termasuk `REC 00:42` dan "Phone 15%" |
| Semua scene HP, Indonesia, Inggris, dan font terbesar (Flyme membatasi di 1,18) | Lulus. Label "debug" menimpa ujung garis langkah onboarding, hanya di build debug |
| Foto; timer 3 detik lalu batal; timer sampai selesai | Lulus: satu foto, tidak ada foto, satu foto |
| Rekam dan stop satu ketukan | Lulus: `REC` berjalan, satu video tersimpan |
| Dua panah mode, geser kiri dan kanan | Lulus (Foto ↔ Video) |
| Zoom, juga sesudah 2 menit tidak disentuh | Lulus: 1× → 2× → 0,5× → 1× |
| Kamera ditutup | Lulus: "Open the camera on the phone" tanpa kontrol pada pembacaan pertama (3,0 detik termasuk waktu baca) |
| Kamera Flyme menutup sendiri sekitar 2,5 menit sesudah sentuhan terakhir | Jam mengatakannya dengan benar |
| Bluetooth mati lalu nyala di layar pairing | Lulus: layar mengikuti tanpa disentuh |
| Layar jam tetap menyala selama kode tampil | Lulus (melewati batas 15 detik) |
| Bluetooth mati lalu nyala saat sesi, lalu aplikasi jam dimulai ulang | Lulus: jam tersambung lagi lewat Bluetooth lalu pindah ke Wi-Fi |
| "Hubungkan lagi" selagi jam mencoba sendiri | Membuka pencarian pairing; tidak terbukti ketukan jatuh tepat di tengah percobaan |
| Lupakan jam, tanpa dan dengan sesi | Lulus: bertanya dulu, Batal mempertahankan, sesi berakhir. Jam menulis "Lost the link", bukan "Session ended" (`foldcam-zam`) |
| "Buka kamera" dari panel HP selagi sesi | Lulus sesudah diperbaiki (di bawah) |
| Preview | Wi-Fi 22–24 fps diam, 25 fps merekam |
| Panel zoom Meizu yang menyusut (Task 1) | Tidak muncul lagi (diam 2 menit, 90 detik sesudah ganti lensa, 100 detik sesudah ketukan fokus), jadi ketukan untuk membukanya belum bisa dicoba; `revealByChip = false` |
| Aksesibilitas dimatikan saat sesi | Belum teramati: jam sedang berhenti mencoba saat dimatikan |
| Preview Bluetooth ≥10 fps | Belum diuji: memaksa Bluetooth berarti mematikan Wi-Fi, yang memutus adb |
| Rekaman jalan terus saat jam dilupakan | Tidak bisa diamati: kamera Flyme menghentikan rekaman sendiri begitu tertutup aplikasi lain, termasuk panel FoldCam |

Jam berhenti mencoba menyambung sekitar 2 menit sesudah dibuka bila sesi belum dimulai; sesudah itu perlu "Hubungkan lagi".

### Ditemukan di perangkat dan diperbaiki

Intent kamera bawaan memunculkan pemilih "Open with" di Meizu yang juga memasang LMC8.4, dan kamera itu tidak bisa dikendalikan dari jam. "Buka kamera" sekarang mencoba paket kamera yang dikenal FoldCam lebih dulu (`CameraApp.kt`). Saat pertama kali, Flyme meminta izin FoldCam membuka kamera.

## Perubahan yang perlu diperhatikan saat menguji

- Fase Merekam dan Menyambung ulang di panel HP hanya ada di data palsu; sesi sungguhan belum melaporkannya.
- Pesan "Periksa rekaman di HP" hilang bila pengguna menekan "Hubungkan lagi" dan sambungan itu gagal, atau bila pergelangan diturunkan; "Foto belum tentu terambil" sudah begitu sejak dulu (`foldcam-rm4`).

## Hasil review kode

Diperbaiki sesudah review (tidak ada tes JVM yang bisa menunjukkannya; hasil di perangkat ada di tabel di atas):

| Temuan | Perbaikan | Yang harus dicek di perangkat |
|---|---|---|
| `REC 00:42` terpotong di jam | Lebar pill mengikuti isi | Pill rekaman, juga di layar "Buka kamera di HP" |
| "Phone 15%" terpotong | Teks boleh lebih lebar dari 48 dp | Baterai HP 20% atau kurang, dua bahasa |
| Kabar Bluetooth tidak pernah sampai (`RECEIVER_NOT_EXPORTED`), di layar pairing dan selama sesi | `RECEIVER_EXPORTED`, ditambah cadangan dari jawaban dialog | Matikan dan nyalakan Bluetooth saat pairing dan saat sesi |
| Zoom tersembunyi: pesan tidak memberi jalan keluar | "Zoom tidak tersedia. Ketuk zoom di HP" (sebelumnya "Zoom tidak tersedia sekarang") | Apakah mengetuk zoom di HP memang memunculkan panelnya (probe Task 1) |

Penerima Bluetooth selama sesi sudah salah sejak sebelum polesan, jadi `restartBluetooth()` belum pernah berjalan di perangkat.

## APK pembanding

APK sebelum polesan (`a2a64b0`) disimpan di `.superpowers/sdd/2026-12-22-ui-polish/baseline/` (tidak ikut git) untuk tangkapan layar "sebelum".
