# Hasil polesan UI/UX jam dan HP

2026-12-23. Desain: `docs/superpowers/specs/2026-12-22-ui-polish-design.md`. Rencana: `docs/superpowers/plans/2026-12-22-ui-polish.md`.

## Pemeriksaan tanpa perangkat

`testDebugUnitTest :shared:protocol:test assembleDebug ktlintCheck detekt lintDebug` lulus, 304 tes tanpa gagal. Peringatan lint baru: `StateRing` menaruh `modifier` bukan sebagai parameter opsional pertama (urutan mengikuti rencana), dan `timer_label_on` disarankan menjadi plural.

## Uji di perangkat: belum dilakukan

Meizu terkunci dan jam tidak tersambung saat pekerjaan selesai, dan mesin ini tidak punya emulator. Tidak ada satu layar pun yang sudah dilihat di perangkat, dan tidak ada syarat di bawah yang sudah diamati.

| Yang harus diperiksa | Hasil |
|---|---|
| Semua scene jam di SM-L300, Indonesia dan Inggris, dipotong bulat | Belum diuji |
| Semua scene HP di Meizu, Indonesia dan Inggris, sekali lagi dengan font terbesar | Belum diuji |
| Foto, timer 3 detik dan batal, rekam dan stop satu ketukan, dua panah mode, geser, zoom | Belum diuji |
| Zoom sesudah kamera diam 2 menit: berganti, atau jam mengatakan tidak tersedia | Belum diuji |
| Kamera ditutup dan aksesibilitas dimatikan: pesan dalam 2 detik tanpa tombol; membuka lagi memunculkannya | Belum diuji |
| Bluetooth dimatikan dan dinyalakan saat pairing; layar jam tetap menyala selama kode tampil | Belum diuji |
| Lupakan jam saat sesi berjalan: ditanya dulu, sesi berakhir, rekaman di HP jalan terus | Belum diuji |
| "Buka kamera" dari panel HP selagi sesi berjalan | Belum diuji |
| Preview ≥20 fps Wi-Fi dan ≥10 fps Bluetooth, diam dan merekam | Belum diuji |
| Apa yang membuka panel zoom Meizu yang menyusut (Task 1) | Belum diuji; `revealByChip = false` |

Sampai panel zoom diperiksa, lensa yang tersembunyi dijawab "Zoom tidak tersedia sekarang" tanpa mencoba membuka panelnya.

## Perubahan yang perlu diperhatikan saat menguji

- Fase Merekam dan Menyambung ulang di panel HP hanya ada di data palsu; sesi sungguhan belum melaporkannya.
- Pesan "Periksa rekaman di HP" hilang bila pengguna menekan "Hubungkan lagi" dan sambungan itu gagal, atau bila pergelangan diturunkan; "Foto belum tentu terambil" sudah begitu sejak dulu (`foldcam-rm4`).

## Hasil review kode

Diperbaiki sesudah review (belum dilihat di perangkat; tidak ada tes JVM yang bisa menunjukkannya):

| Temuan | Perbaikan | Yang harus dicek di perangkat |
|---|---|---|
| `REC 00:42` terpotong di jam | Lebar pill mengikuti isi | Pill rekaman, juga di layar "Buka kamera di HP" |
| "Phone 15%" terpotong | Teks boleh lebih lebar dari 48 dp | Baterai HP 20% atau kurang, dua bahasa |
| Kabar Bluetooth tidak pernah sampai (`RECEIVER_NOT_EXPORTED`), di layar pairing dan selama sesi | `RECEIVER_EXPORTED`, ditambah cadangan dari jawaban dialog | Matikan dan nyalakan Bluetooth saat pairing dan saat sesi |
| Zoom tersembunyi: pesan tidak memberi jalan keluar | "Zoom tidak tersedia. Ketuk zoom di HP" (sebelumnya "Zoom tidak tersedia sekarang") | Apakah mengetuk zoom di HP memang memunculkan panelnya (probe Task 1) |

Penerima Bluetooth selama sesi sudah salah sejak sebelum polesan, jadi `restartBluetooth()` belum pernah berjalan di perangkat.

## APK pembanding

APK sebelum polesan (`a2a64b0`) disimpan di `.superpowers/sdd/2026-12-22-ui-polish/baseline/` (tidak ikut git) untuk tangkapan layar "sebelum".
