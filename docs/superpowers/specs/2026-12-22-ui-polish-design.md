# FoldCam Remote: polesan UI/UX jam dan HP

Tanggal: 22 Desember 2026. Arah dipilih pemilik lewat halaman "FoldCam UI/UX: pilih arah desain" (22 Desember 2026). Issue: `foldcam-e0f`.

## Maksud

Semua fungsi v0.1 sudah jalan. Pemilik ingin tampilan yang bagus dan UX modern di atas remote yang stabil. Putaran ini mengubah susunan, ikon, pesan, dan beberapa bug di layar yang sama. Warna, font sistem, dan ukuran tombol dari `docs/artefact.html` tetap.

## Keputusan pemilik

| Soal | Pilihan |
|---|---|
| Susunan jam | Kontrol di tepi: zoom di jam 9, timer di jam 3, mode di atas dengan panah |
| Stop rekaman | Satu ketukan, seperti sekarang |
| Status atas jam | Ikon saja; angka hanya bila bermasalah (baterai HP 20% atau kurang) |
| Panel HP | Satu status, satu tombol |
| Tambahan | Tombol "Buka kamera" di HP; perbaikan bug di layar yang sama |
| Grid sepertiga di jam | Tidak dipilih, jadi dihapus |

## Pendekatan yang dipertimbangkan

- **Jam:** kontrol di tepi (dipilih) mengosongkan tengah gambar, tetapi posisi tombol berubah. Merapikan susunan lama lebih murah, tetapi chip zoom tetap di tengah gambar. Hanya shutter paling lega, tetapi zoom dan mode butuh ketukan tambahan.
- **HP:** satu status dengan satu tombol (dipilih) langsung terbaca, tetapi layarnya ditulis ulang. Merapikan panel lebih murah, tetapi tetap terasa seperti daftar tombol.
- **Stop:** tahan 1 detik (saran saya) dan ketuk dua kali tidak dipilih. Jeda 500 ms terhadap ketuk ganda yang sudah ada tetap dipakai.

## Tujuan

- Tengah gambar di jam bebas dari kontrol.
- Setiap keadaan yang menghalangi pemotretan tampil sebagai satu pesan, tanpa tombol mati.
- HP tidak menampilkan angka kosong atau status yang tidak diperiksa.

## Bukan tujuan

Tile, tap-to-focus, tema terang, font baru, mode ambient, kalibrasi per postur, arah putaran crown, pengukuran latency, membuka kamera dari jam, dan bug yang tidak disebut di sini (termasuk `foldcam-b51`, `foldcam-w0d`, `foldcam-1fx`).

## Yang membuat ini gagal

- Tombol atau teks terpotong di layar bulat, atau target sentuh di bawah 48 dp.
- Layar pesan berkedip karena satu bacaan kamera yang gagal.
- Preview turun di bawah angka tahap 3-4 (≥20 fps Wi-Fi, ≥10 fps Bluetooth) karena animasi.

## Layar jam

Ukuran di bawah untuk SM-L300 (216 dp). Elemen dipasang relatif ke tepi, jadi ikut di jam yang lebih besar.

### Viewfinder

- **Atas:** ikon transport 16 dp dengan pusat 12 dp dari tepi: Wi-Fi hijau (`Live`), Bluetooth kuning (`Amber`). Tanpa fps. Bila baterai HP 1 sampai 20%, ikon diganti teks kuning "HP 15%". Baterai 0 berarti belum dilaporkan dan tidak ditampilkan.
- **Mode:** pill dengan pusat 33 dp dari tepi, berisi panah kiri, nama mode, panah kanan. Separuh kiri memilih mode sebelumnya, separuh kanan berikutnya, masing-masing target 48 dp. Geser tetap berfungsi.
- **Kiri (jam 9):** zoom, 48 dp, menampilkan lensa terpilih. Crown tetap memutar zoom.
- **Kanan (jam 3):** timer, 48 dp, ikon jam. Mati: ikon bergaris miring. Nyala: ikon dan "3 dtk" kuning.
- **Tombol samping:** 6 dp dari tepi, 18 dp di bawah garis tengah.
- **Bawah:** shutter 72 dp, 8 dp dari tepi. Foto oranye, Video merah, merekam jadi stop persegi.
- Kontrol yang tidak dimiliki kamera (Oppo) tidak tampil, seperti sekarang.

### Cincin tepi

Satu cincin 5 dp di tepi layar menyampaikan keadaan:

| Keadaan | Cincin |
|---|---|
| Merekam | merah penuh |
| Hitung mundur | oranye, menyusut mulus dari penuh ke kosong |
| Menghubungkan, mencoba lagi | oranye, busur 24% berputar |
| Lainnya | tidak ada |

Cincin yang berputar hanya tampil saat preview tidak berjalan.

### Keadaan

- **Merekam:** pill `REC 00:42` menggantikan mode. Timer disembunyikan. Zoom tetap bisa.
- **Hitung mundur:** hanya gambar redup 35%, angka 76 sp, cincin, dan "Ketuk untuk batal".
- **Foto terambil:** kilat dan getar seperti sekarang, ditambah centang hijau 44 dp, 1,5 detik.
- **Kamera tertutup atau aksesibilitas mati:** gambar redup 72%, ikon kamera tercoret, dan satu pesan 17 sp. Shutter, zoom, timer, dan mode tidak tampil. Bila rekaman terakhir belum dibantah HP, pill REC dan cincin merah tetap tampil.
- **Kegagalan lain:** pesan pill sebentar, di antara pill mode dan tombol samping.
- **Terputus:** gambar redup 72%, sebab, cincin berputar selama mencoba, tombol "Hubungkan lagi". "HP terus merekam" ditulis merah.
- **Menghubungkan:** cincin berputar dan teks; spinner ungu bawaan dihapus.
- **Belum dipasangkan dan pairing:** isinya tetap.

Layar pesan baru hanya muncul bila dua bacaan kamera berturut-turut tertutup, sekitar 1 detik (`foldcam-4x7`). Aksesibilitas mati dilaporkan pada bacaan pertama. Syarat lama "≤2 detik" tetap berlaku.

## Zoom Meizu yang menyusut (`foldcam-vt6`)

HP mengingat daftar lensa lengkap terakhir untuk tiap mode. Saat hanya satu chip terbaca, HP tetap melaporkan daftar itu, jadi jam tetap bisa memilih lensa.

Saat lensa yang diminta tidak terlihat, HP membuka panel zoom dulu lalu menekannya, dalam batas 2,5 detik yang sudah ada. Cara membuka panel belum diketahui. Tugas pertama mengujinya di Meizu: mengetuk satu-satunya chip yang tersisa. Bila tidak berhasil, langkah membuka panel tidak dibuat.

Bila lensa tetap tidak bisa dicapai, jam menulis "Zoom tidak tersedia sekarang", dan HP melupakan daftar mode itu sampai chip lengkap terbaca lagi.

## Layar HP

### Panel sesi

- Judul "FoldCam". Di tengah, lingkaran 224 dp dengan cincin status:

| Fase | Teks | Baris kecil | Cincin |
|---|---|---|---|
| Mati | Sesi mati | Jam terpasang | abu-abu |
| Menunggu jam | Menunggu jam | Buka FoldCam di jam | oranye berputar |
| Berjalan | Tampil di jam | Wi-Fi · 28 fps | hijau penuh |
| Merekam | Merekam video | Wi-Fi · 28 fps | merah penuh |
| Menyambung ulang | Menyambung ulang | nama jam | oranye berputar |

Fase Merekam dan Menyambung ulang hari ini hanya ada di data palsu: sesi sungguhan belum melaporkannya, dan putaran ini tidak mengubahnya.

- Baris setelan: "Kalibrasi shutter" (Otomatis atau Terkalibrasi) dan "Jam" (nama jam).
- Tombol menempel di bawah layar. Sesi mati: "Mulai sesi" (oranye). Selain itu: "Buka kamera" (oranye) dan "Akhiri sesi" (garis).
- "Buka kamera" membuka aplikasi kamera bawaan. FoldCam sendiri tetap tidak memakai kamera. Bila tidak ada aplikasi kamera, HP mengatakannya.
- Dihapus: kotak Transport, Preview, Latency, Postur, dan kartu "Kamera bawaan siap" yang selalu bercentang.

### Lupakan jam

Baris "Jam" membuka lembar konfirmasi: "Lupakan Galaxy Watch7?", penjelasan bahwa jam harus dipasangkan ulang, tombol "Lupakan jam" dan "Batal". Bila sesi berjalan, lembar juga mengatakan sesi akan diakhiri, dan memang diakhiri (`foldcam-grk`). Rekaman di HP tidak dihentikan.

### Izin

Satu izin per layar: bilah 5 ruas, "Langkah 2 dari 5", ikon, nama, alasan, tombol di bawah. Tombol: "Lanjut" untuk rekam layar (hanya penjelasan), "Buka Setelan" untuk aksesibilitas, "Izinkan" untuk lainnya. Kalimat "tidak mengirim apa pun ke internet" ada di langkah pertama.

### Pairing dan kalibrasi

Isi tetap; tombol utama pindah ke bawah layar.

## Bug yang ikut diperbaiki

| Issue | Perilaku sesudahnya |
|---|---|
| `foldcam-qaf` | Layar jam tetap menyala selama kode tampil, paling lama 2 menit |
| `foldcam-vmi` | Bluetooth mati saat pairing: kode hilang, layar mengatakannya, tombol "Nyalakan Bluetooth". Sesudah menyala, pairing terbuka lagi dengan 120 detik baru |
| `foldcam-o4h` | Keadaan kamera dikirim ulang sesudah tiap perintah, jadi REC tidak tertinggal di jam |
| `foldcam-f0w` | "Hubungkan lagi" saat jam sedang mencoba sendiri dikerjakan sesudah percobaan itu, bila percobaan itu gagal |
| `foldcam-45n` | Putus saat perintah rekam belum dijawab: jam menulis "Periksa rekaman di HP" |
| `foldcam-4x7` | Satu bacaan gagal tidak membatalkan hitung mundur dan tidak menampilkan "Buka kamera di HP" |
| `foldcam-grk` | Lihat "Lupakan jam" |

`foldcam-4x7` tidak ada di halaman pilihan. Saya memasukkannya karena tanpa itu layar pesan yang baru akan berkedip.

## Batasan

- Semua teks dalam Indonesia dan Inggris.
- Oranye untuk aksi dan proses, merah hanya untuk rekaman.
- Ikon dari Material Symbols (Apache 2.0) sebagai vector drawable, dicatat di README. Tiap ikon yang bisa ditekan punya label untuk pembaca layar.
- Protokol tetap versi 4: hanya ada satu alasan gagal baru.
- HP tetap menjadi sumber keadaan kamera, dan FoldCam tidak pernah menghentikan rekaman sendiri.

## Selesai bila

- Semua tes, ktlint, detekt, dan lint lulus.
- Semua keadaan bisa dibuka lewat `--es scene`, dan tidak ada yang terpotong di SM-L300 dan Meizu.
- Di Meizu: foto, rekam dan stop satu ketukan, ganti mode, zoom, dan timer bekerja dari susunan baru.
- Zoom dicoba sesudah kamera diam 2 menit: berganti, atau jam mengatakan tidak tersedia.
- Preview tetap ≥20 fps lewat Wi-Fi dan ≥10 fps lewat Bluetooth, juga saat merekam.
- Pemilik menilai tampilannya di perangkat.
