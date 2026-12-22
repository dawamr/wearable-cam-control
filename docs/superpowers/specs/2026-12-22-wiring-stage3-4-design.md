# FoldCam Remote: tahap 3 dan 4 — timer, video, mode, zoom, kalibrasi shutter

Tanggal: 22 Desember 2026. Status: disetujui pemilik (22 Desember 2026).

Lanjutan `2026-12-22-wiring-v0.1-design.md` dan `2026-12-22-wiring-stage2-design.md`. Kedua tahap dikerjakan dalam satu putaran. Pemilik melaporkan uji terima tahap 2 dan uji Bluetooth tahap 1 sudah lulus (`docs/stage2-results.md` belum diperbarui sesuai laporan itu).

## Maksud

Dari jam, pengguna bisa memotret dengan timer, merekam video, berganti Foto/Video/Portrait, dan memilih zoom, tanpa menyentuh HP. Jam selalu menunjukkan keadaan kamera yang sebenarnya, juga bila diubah langsung di HP. Tujuan keseluruhan pemilik: remote yang stabil, tampilan bagus, UX modern.

## Keputusan pemilik

- Mode dan zoom ikut putaran ini (di PRD semula v0.2).
- Timer: mati atau 3 detik saja (bukan 3/5/10 seperti FR-05 dan desain UI).
- Sambungan putus saat merekam: HP terus merekam.
- Kalibrasi shutter: ketuk langsung di atas kamera.

## Bukan tujuan

Tile, tap-to-focus, kalibrasi per postur, kalibrasi tombol selain shutter, mode lain (time-lapse, panorama, dan seterusnya), jeda rekaman, jepret foto saat merekam, ganti kamera depan/belakang, membuka kamera dari jam, mengakhiri sesi dari jam, dukungan mode/zoom/indikator rekam di Oppo, enkripsi video.

## Yang membuat ini gagal

- Jam menampilkan "tidak merekam" padahal HP merekam, atau sebaliknya.
- Satu ketukan di jam menghentikan rekaman yang justru ingin dimulai, atau sebaliknya.
- FoldCam menekan sesuatu di aplikasi selain kamera.
- Preview jadi lebih lambat karena HP membaca layar kamera.

## Temuan di Meizu

Kamera Flyme 11.0.6 (`com.flyme.bxcamera`), diperiksa 22 Desember 2026 dengan `uiautomator`, bahasa HP en-US.

| Hal | Yang terlihat oleh Accessibility |
|---|---|
| Shutter, mulai dan stop rekam | `shutter_button` (deskripsi "Shutter"), satu tombol untuk semuanya |
| Mode sekarang | akar `camera_photo_root`, `camera_video_root`, `camera_portrait_root`, `camera_time_lapse_root` |
| Ganti mode | judul `bx_module_title` (teks PHOTO, VIDEO, PORTRAIT), bisa diklik. Yang terpilih ada di tengah. Judul yang jauh bisa tergeser keluar layar |
| Zoom | `bx_zoom_first`, `bx_zoom_second`, `bx_zoom_third`, teks `0.5`, `1`, `2`; yang terpilih berakhiran `x`. Portrait tidak punya 0,5. Seret chip memberi nilai antara, misalnya `1.6x` |
| Sedang merekam | muncul `riv_video_pause` dan `riv_video_snap`, deretan mode hilang, chip zoom tetap ada |
| Durasi rekaman | `recording_time`, `00:00:06`; `00:00:00` saat tidak merekam |
| Timer kamera | deretan ikon tanpa teks atau deskripsi (`bx_src_item`); tidak dipakai |

Pada pembacaan pertama sesudah kamera dibuka, hanya chip `bx_zoom_second` yang ada; chip lain muncul sesudah ganti mode. Sebabnya belum diketahui.

Belum diuji: apakah judul mode dan chip zoom menerima `ACTION_CLICK` atau harus disentuh (yang dipakai untuk pemeriksaan adalah sentuhan adb). Untuk Flyme semua tekanan dibuat sebagai sentuhan, seperti shutter.

## Pendekatan

Siapa yang memegang keadaan kamera:

| | Cara | Untung | Rugi |
|---|---|---|---|
| **A (dipakai)** | HP membaca layar kamera dan melaporkannya ke jam; jam hanya menampilkan | Tidak bisa selisih, juga bila HP disentuh | HP membaca layar berkala |
| B | Jam menyimpan mode dan status rekam sendiri, HP hanya menekan | Paling sederhana | Selisih begitu HP disentuh atau tekanan gagal |

Menemukan tombol mode dan zoom: lewat view id profil kamera (dipakai), bukan koordinat terkalibrasi, karena chip zoom berpindah dan deretan mode bergeser.

Kalibrasi shutter:

| | Cara | Untung | Rugi |
|---|---|---|---|
| **A (dipilih pemilik)** | Lapisan tipis di atas kamera, ketuk tombol shutter | Langsung, akurat | Perlu lapisan yang menerima sentuhan |
| B | Geser penanda di atas tangkapan layar kamera | Layar kalibrasi lama terpakai | Perlu sesi berjalan, lebih banyak langkah |
| C | Tunda sampai ada Find N3 | Kerja lebih sedikit | Syarat MVP tidak terpenuhi |

## Cara kerja

### Keadaan kamera

HP mengirim satu pesan keadaan kamera ke jam:

- kamera dikenal ada di depan atau tidak;
- mode: Foto, Video, Portrait, atau lain;
- mode yang bisa dipilih;
- daftar zoom yang sedang ada dan yang terpilih;
- durasi rekaman, atau kosong bila tidak merekam.

HP membaca layar tiap 500 ms selama ada jam tersambung, dan mengirim saat tersambung serta setiap kali berubah. Ini sekaligus membuat jam tahu bila kamera tertutup (`foldcam-37q`). Bila jendela aktif bukan kamera yang dikenal, hanya nama paketnya yang dilihat; isinya tidak dibaca. Flyme dikenali merekam bila `riv_video_pause` atau `riv_video_snap` terlihat di mode Video.

Bila kamera tidak di depan (tirai notifikasi, dialog, aplikasi lain), HP tidak tahu apakah masih merekam. Jam mempertahankan REC dan durasi terakhir (berhenti berjalan) bersama pesan "Buka kamera di HP"; mulai dan stop rekam ditolak, bukan dianggap sudah sesuai. Begitu kamera terbaca lagi, keadaan sebenarnya berlaku.

Pengurai layar menjadi keadaan kamera adalah fungsi murni yang dites dengan dump Meizu di `docs/superpowers/specs/flyme-dumps/` sebagai contoh.

### Perintah

Semua perintah punya ID, dijalankan sekali, dan tidak pernah dikirim ulang sesudah sambungan putus.

| Perintah | HP melakukan | Berhasil bila |
|---|---|---|
| Foto | menekan shutter, hanya bila mode bukan Video atau lain | tekanan sampai ke tombol (seperti sekarang) |
| Mulai rekam | bila belum merekam, tekan shutter; bila sudah, langsung berhasil | keadaan menunjukkan merekam |
| Stop rekam | bila merekam, tekan shutter; bila tidak, langsung berhasil | keadaan menunjukkan tidak merekam |
| Ganti mode | menekan judul mode tujuan | akar mode berganti ke tujuan |
| Pilih zoom | menekan chip dengan angka itu | chip itu terpilih |

- Mulai dan stop adalah dua perintah, bukan satu tombol bolak-balik, supaya jam yang tertinggal setengah detik tidak membalik maksud pengguna.
- HP menunggu hasil paling lama 2,5 detik; jam menunggu 4 detik.
- Bila judul mode tujuan tidak terlihat, HP menekan Foto atau Video yang terlihat dulu, paling banyak 3 tekanan.
- Mode tidak bisa diganti selagi merekam.
- Protokol naik ke versi 4; kedua aplikasi diperbarui bersama.

### Jam

Tampilan yang sudah ada dipakai; tombol timer, mode, dan zoom yang tadinya disembunyikan muncul.

- **Timer:** tombol berganti Mati ↔ 3 dtk. Jam yang menghitung mundur, lalu mengirim perintah. Berlaku juga untuk mulai rekam, tidak untuk stop. Ketuk untuk batal. Hitung mundur batal sendiri bila sambungan putus, kamera tertutup, atau mode berubah. Pilihan timer tidak disimpan antar pembukaan aplikasi.
- **Video:** di mode Video shutter merah; saat merekam jadi stop persegi, dengan pill REC dan durasi dari HP. Getar saat rekaman benar-benar mulai dan berhenti. Timer dan mode nonaktif; zoom tetap aktif (sesuai desain UI dan kamera).
- **Mode:** tombol mode atau geser kiri/kanan. Tombol langsung menampilkan tujuan dan shutter menunggu sampai HP mengonfirmasi; bila gagal, kembali ke mode sebenarnya dengan pesan singkat. Bila HP di mode lain, tombol bertuliskan "Lain", shutter nonaktif, dan ketuk tombol itu kembali ke Foto.
- **Zoom:** chip atau crown berputar di daftar dari HP. Label `0.5×`, `1×`, `2×`. Bila hanya ada satu, chip tampil tetapi tidak bisa ditekan.
- **Kamera tertutup:** pesan "Buka kamera di HP" di atas preview, shutter nonaktif.
- **Putus saat merekam:** layar "Terputus" menyebut "HP terus merekam". Sesudah tersambung lagi, REC dan durasi tampil dan bisa dihentikan.
- **Ketukan di preview:** bingkai fokus disembunyikan pada sumber data asli, karena tap-to-focus belum ada dan bingkai itu terlihat seperti berfungsi.

### HP

- FoldCam tidak pernah menghentikan rekaman sendiri: bukan saat jam putus, bukan saat sesi diakhiri. Stop hanya dari jam atau dari kamera.
- HP tidak menampilkan status "Merekam" sendiri: panel sesi hanya terlihat saat kamera tidak di depan, justru saat HP tidak bisa membacanya. Kamera sendiri sudah menampilkan REC.

### Kalibrasi shutter

- Panel sesi: **Kalibrasi shutter** membuka layar kecil berisi status (Otomatis atau Terkalibrasi), **Kalibrasi**, **Hapus kalibrasi**, dan penjelasan bahwa ini hanya perlu bila shutter dari jam tidak bekerja.
- **Kalibrasi** membuka kamera, lalu layanan Accessibility memasang lapisan tembus pandang: "Ketuk tombol shutter" dan **Batal**. Ketukan dicatat ternormalisasi terhadap jendela kamera dan tidak diteruskan, jadi tidak memotret. Lalu tampil penanda di titik itu dengan **Simpan** dan **Ulangi**.
- Lapisan hanya dipasang bila kamera yang dikenal ada di depan, dan dicabut bila kamera pergi. Selama terpasang, perintah dari jam ditolak.
- Urutan menekan shutter: koordinat terkalibrasi, lalu node, lalu koordinat cadangan profil. Kalibrasi disimpan bersama ukuran jendela kamera dan diabaikan bila ukurannya lain (misalnya layar dalam vs luar).
- Layar kalibrasi lama dengan penanda di kotak kosong dihapus.

### Susunan kode

- `:core:camera`: profil menyebut view id dan label untuk mode, zoom, dan rekaman; pembacaan layar menjadi keadaan kamera; menekan mode, zoom, shutter; lapisan kalibrasi.
- `:shared:protocol`: pesan keadaan dan perintah baru.
- HP: server kontrol menjalankan perintah dan menyiarkan keadaan; kalibrasi disimpan dengan DataStore.
- Jam: reducer mengikuti keadaan dari HP; hitung mundur di sumber data asli; layar hampir tidak berubah.

Profil Oppo tetap hanya shutter: mode selalu dilaporkan Foto tanpa daftar mode dan zoom, sehingga tombol mode dan zoom tersembunyi dan shutter bekerja seperti sekarang. Di Oppo, mode Video yang dipilih lewat HP membuat shutter jam memulai dan menghentikan rekaman tanpa REC di jam. Syarat "gagal" di atas soal status rekam berlaku untuk Meizu saja sampai Find N3 bisa diperiksa.

## Selesai bila

Di Meizu dan SM-L300. Find N3 menyusul saat ada.

- Timer 3 detik: hitung mundur di jam lalu satu foto; batal tidak menghasilkan foto.
- 10 kali mulai–stop rekam dari jam menghasilkan 10 video; REC dan durasi di jam selisih paling banyak 1 detik dari HP.
- Rekaman yang dimulai atau dihentikan di HP terlihat di jam dalam 2 detik.
- Ganti Foto/Video/Portrait 10 kali dari jam tanpa gagal; ganti di HP terlihat di jam dalam 2 detik.
- Zoom 0,5/1/2 dari jam; di Portrait hanya yang tersedia.
- Matikan Bluetooth dan Wi-Fi jam saat merekam: HP tetap merekam; sesudah tersambung, jam menampilkan REC dan bisa menghentikan.
- Rekaman 6 menit tanpa disentuh diuji dan hasilnya dicatat. Bila kamera menutup sendiri, itu dicatat sebagai batasan; pencegahnya bukan bagian putaran ini.
- Kamera ditutup: jam menyebutnya dalam 2 detik.
- Kalibrasi: sesudah dikalibrasi, shutter jam memotret lewat titik itu; dihapus, kembali otomatis.
- 10 tap shutter, 10 foto.
- Preview tetap ≥20 fps (Wi-Fi) dan ≥10 fps (Bluetooth).
- Pengurai keadaan kamera, perintah yang diulang, mulai/stop yang sudah sesuai, dan transisi layar jam punya unit test.

## Risiko

- Chip zoom kadang tidak ditampilkan kamera; jam hanya menampilkan yang ada. Task pertama mencari tahu kapan chip muncul.
- Judul mode hanya dicocokkan dalam bahasa Inggris dan Indonesia, dan hanya Inggris yang terverifikasi. Mode sekarang dikenali dari view id, jadi tidak bergantung bahasa.
- Kamera Flyme menutup sendiri sekitar 5 menit sesudah sentuhan terakhir; perilakunya saat merekam belum diketahui.
- Pembaruan kamera Flyme bisa mengganti view id.

## Keputusan saya (silakan koreksi)

- Koordinat terkalibrasi didahulukan di atas node (PRD menaruh node dulu): yang dikalibrasi pengguna adalah kasus saat node salah.
- FoldCam tidak menghentikan rekaman saat sesi diakhiri.
- Zoom tetap aktif saat merekam.
- Pesan "Buka kamera di HP" ikut dibuat (menutup `foldcam-37q`).
- Bingkai fokus palsu disembunyikan sampai tap-to-focus ada.
- HP membaca layar tiap 500 ms, bukan mengandalkan event Accessibility: event dibatasi ke paket kamera, jadi kamera yang ditinggalkan tidak terlihat.

## Diserahkan ke pembuat

Format pesan, pembagian kelas dan thread, teks UI Indonesia dan Inggris, dan bentuk lapisan kalibrasi.
