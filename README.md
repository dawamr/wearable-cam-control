# FoldCam Remote

Jam (Galaxy Watch 7) menjadi viewfinder dan remote untuk aplikasi kamera bawaan HP. Kamera tetap milik aplikasi bawaan, jadi hasil foto dan modenya tidak berubah.

Status: dalam pengembangan, belum ada APK rilis. Sasaran v0.1: Oppo Find N3 dan Meizu 20 Infinity.

Yang sudah jalan di kode: preview langsung, shutter foto, pairing dengan kode 6 digit (satu jam, sampai dua HP), sambung ulang otomatis, dan pindah antara Wi-Fi dan Bluetooth. Timer, video, mode, zoom, dan kalibrasi belum ada.

## Cara memasangkan

1. Pasangkan jam dan HP lewat Bluetooth seperti biasa.
2. Di HP, selesaikan izin sampai layar pairing tampil.
3. Buka FoldCam di jam; kode 6 digit lalu muncul di kedua layar. Bila sama, tekan **Cocok** di jam dan **Pasangkan** di HP.
4. Di HP, tekan **Mulai sesi** dan pilih **Seluruh layar**.

Untuk HP kedua, ulangi di HP itu. **Lupakan jam** di panel sesi melepas pasangan.

## Izin sensitif

| Izin | Dipakai untuk |
|---|---|
| Rekam layar (diminta tiap sesi) | Mengirim tampilan layar HP ke jam. Jam menampilkan potongan persegi di tengah layar selama sesi, termasuk notifikasi yang muncul di situ. |
| Aksesibilitas | Menekan shutter di aplikasi kamera. Dibatasi ke paket aplikasi kamera, dan jendela aktif diperiksa sebelum menekan. |
| Bluetooth | Pairing, kontrol, dan preview cadangan. |
| Notifikasi | Menampilkan sesi yang sedang berjalan. |
| Berjalan di latar (abaikan optimasi baterai) | Menjaga sesi hidup di belakang aplikasi kamera. |
| Internet | Hanya sambungan lokal HP dan jam lewat Wi-Fi. Tidak ada server, akun, atau analitik. |

Aplikasi ini tidak memakai izin kamera atau mikrofon.

## Keamanan

- Saat pairing, HP membuat kunci acak 256 bit dan mengirimnya sekali ke jam lewat Bluetooth. Sesudahnya kunci tidak pernah dikirim lagi.
- Tiap sambungan kedua sisi saling membuktikan memegang kunci, dan tiap pesan kontrol ditandai, sehingga orang lain di jaringan yang sama tidak bisa menekan shutter.
- **Preview lewat Wi-Fi tidak dienkripsi.** Orang yang bisa menyadap jaringan Wi-Fi yang sama bisa melihat gambar layar HP selama sesi. Di jaringan yang tidak dipercaya, matikan Wi-Fi jam supaya preview lewat Bluetooth.

## Membangun

```bash
./scripts/gw assembleDebug
```

- Kebutuhan produk: [docs/PRD.md](docs/PRD.md)
- Desain dan rencana: [docs/superpowers](docs/superpowers)

## Third-party

Ikon di aplikasi berasal dari [Material Symbols](https://github.com/google/material-design-icons) (Google, lisensi Apache 2.0).

Lisensi MIT.
