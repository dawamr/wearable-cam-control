# FoldCam Remote: tahap 2 — pairing, sambung ulang, pindah jalur

Tanggal: 22 Desember 2026. Status: disetujui pemilik (22 Desember 2026).

Lanjutan `2026-12-22-wiring-v0.1-design.md` (tahap 1 sudah jalan lewat Wi-Fi; uji Bluetooth-nya belum, lihat `foldcam-qvp`).

## Maksud

Jam dipasangkan ke HP sekali, lalu menyambung sendiri sesudahnya. Saat sambungan putus atau jaringan berubah, jam pulih tanpa disentuh. Token tetap dari `local.properties` hilang, sehingga APK boleh dirilis. Pemilik memakai satu Galaxy Watch7 dengan dua HP (Oppo Find N3 dan Meizu 20 Infinity), jadi jam mengingat keduanya.

## Bukan tujuan

Timer, video, mode, zoom, kalibrasi, Tile, pesan "kamera tertutup" (`foldcam-37q`), enkripsi video, mode ambient di jam, lebih dari satu jam per HP, memulai sesi dari jam.

## Yang membuat ini gagal

- Orang lain di jaringan yang sama bisa menekan shutter. (Menyadap preview di Wi-Fi masih mungkin: video tidak dienkripsi, sesuai pilihan B. README menyebutkannya.)
- Jam berputar "menyambung" tanpa pernah mengatakan sebabnya, atau menguras baterai saat tidak dilihat.
- Sambung ulang membuat foto kedua.

## Pendekatan

| | Cara | Untung | Rugi |
|---|---|---|---|
| A | Kunci acak dibagikan saat pairing, lalu ditunjukkan tiap menyambung | Paling sederhana | Kunci lewat polos di Wi-Fi |
| **B (dipilih pemilik)** | Kunci dibagikan sekali; tiap sambungan hanya membuktikan memilikinya (tantangan dan jawaban) | Kunci tidak pernah dikirim ulang; tambahan kecil | Video di Wi-Fi tidak dienkripsi |
| C | TLS | Semua tertutup | Paling lama, beban jam dan latency naik |

## Pairing

1. HP: sesudah onboarding, bila belum ada jam terpasang, tampil layar pairing yang sudah ada, terbuka 120 detik. Tiap permintaan dari jam mendapat kode 6 digit sendiri, yang baru tampil di HP sesudah jam meminta; Pasangkan hanya menyetujui permintaan dengan kode yang tampil. Selama layar itu terbuka HP menerima permintaan pairing lewat Bluetooth saja. Tidak perlu sesi atau rekam layar.
2. Jam: membuka FoldCam mencari di antara HP yang sudah berpasangan Bluetooth. HP yang sedang di layar pairing menawarkan kode; jam menampilkannya.
3. Kedua sisi mencocokkan kode: **Pasangkan** di HP dan **Cocok** di jam. Baru sesudah keduanya, kunci 256-bit acak dari HP disimpan di kedua perangkat (DataStore).
4. Jam menyimpan satu kunci per HP. HP menyimpan satu jam; memasangkan jam baru menggantikan yang lama.
5. Menambah HP kedua: buka layar pairing di HP itu, lalu buka FoldCam di jam. Tawaran pairing didahulukan daripada sesi HP lain yang sedang jalan.
6. Melepas: tombol **Lupakan jam** di panel sesi HP. Jam yang kemudian ditolak HP itu menghapus kuncinya dan tidak lagi mencobanya.

## Autentikasi

- Tiap sambungan (video dan kontrol, TCP dan Bluetooth): kedua sisi saling membuktikan memegang kunci dengan HMAC-SHA256 atas angka acak baru dari sisi lawan dan nama kanal. Saling, supaya HP palsu di Wi-Fi tidak bisa mengirim gambar ke jam.
- Jawaban salah atau jam tidak dikenal: sambungan ditutup sebelum perintah apa pun; jam diberi tahu "belum dipasangkan".
- Tiap pesan kontrol sesudah jabat tangan membawa tanda (MAC dari kunci sesi dan nomor urut), supaya perintah tidak bisa disisipkan atau diputar ulang di tengah sambungan.
- Protokol naik ke versi 3. Versi berbeda menampilkan "perbarui aplikasi".
- `foldcam.spikeToken` dan `LINK_TOKEN` dihapus.

## Putus dan sambung ulang

- Kedua sisi saling mengirim detak tiap 1,5 detik di kanal kontrol; 3 kali tidak terdengar (4,5 detik) berarti putus. Ini menggantikan batas diam 25 detik tahap 1. (PRD menyebut 2 detik, tetapi FR-10 meminta deteksi di bawah 5 detik.)
- Jam yang selalu menyambung. Begitu putus, ia mencoba lagi sendiri dengan jeda 1, 2, 4, lalu tiap 5 detik. Layar "Terputus" yang ada menampilkan bahwa ia sedang mencoba, dengan tombol **Hubungkan lagi** untuk mencoba seketika.
- Bila HP mengakhiri sesi dengan sengaja, ia berpamitan dulu; jam menampilkan "Sesi diakhiri di HP" dan tetap mencoba tiap 5 detik.
- Jam hanya mencoba selama aplikasinya terlihat. Saat ditinggalkan, sambungan ditutup (HP berhenti meng-encode); saat dibuka lagi, menyambung lagi. Layar jam ditahan menyala hanya selama preview tampil; di layar lain mengikuti setelan jam.
- Sesudah 2 menit gagal terus, jam berhenti mencoba dan menunggu tombol.
- Jepretan yang sedang ditunggu saat putus tidak pernah dikirim ulang ("Foto belum tentu terambil").

## Memilih HP dan jalur

- Jam mencoba HP terakhir lebih dulu, lalu HP terpasang lainnya; yang sesinya jalan dipakai.
- Wi-Fi hilang: terdeteksi oleh detak, lalu sambung ulang biasa jatuh ke Bluetooth.
- Wi-Fi kembali: selama preview lewat Bluetooth, jam mencoba alamat Wi-Fi HP tiap 30 detik. Bila berhasil, preview Wi-Fi dibuka dulu, baru Bluetooth ditutup. HP mengirim alamat terbarunya di pesan status.
- Selama di Wi-Fi tidak ada lalu lintas Bluetooth (mengganggu preview di Find N3).

## Perubahan tampilan

Layar pairing HP dan jam dipakai sungguhan; tombol **Lupakan jam** baru di panel sesi; layar "Terputus" menyebut percobaan otomatis; panel sesi menampilkan nama jam.

## Selesai bila

Di Meizu; dua HP bila Find N3 ada.

- Instal bersih, pairing, lalu foto, tanpa adb selain instal.
- Jam terpasang ke dua HP dan menyambung ke yang sesinya jalan tanpa disentuh.
- Matikan Wi-Fi jam: preview kembali lewat Bluetooth dalam 20 detik tanpa disentuh. Nyalakan lagi: kembali ke Wi-Fi dalam 45 detik.
- Matikan lalu nyalakan Bluetooth HP saat preview Bluetooth: pulih dalam 10 detik sesudah menyala.
- Putus terdeteksi di bawah 5 detik (dari log).
- 10 sesi mulai–akhiri berturut-turut tanpa me-restart aplikasi.
- Kunci salah, jam tak dikenal, jawaban yang diputar ulang, dan perintah tanpa tanda yang sah ditolak (unit test).
- Tidak ada token tetap tersisa di APK.

## Keputusan saya (silakan koreksi)

- Detak 1,5 detik; jeda coba ulang 1, 2, 4, 5 detik; berhenti sesudah 2 menit.
- Satu jam per HP.
- Perintah ditandai per pesan (tambahan atas B, supaya shutter benar-benar terlindung).
- Mode ambient tidak dibuat di tahap ini.
- Sambungan ditutup saat aplikasi jam ditinggalkan.
- Uji Bluetooth tahap 1 (`foldcam-qvp`) dijalankan sebelum kode tahap 2 ditulis.

## Diserahkan ke pembuat

Format pesan, pembagian kelas, dan cara menyimpan di DataStore.
