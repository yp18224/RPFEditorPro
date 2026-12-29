# RPF Editor Pro GTA V Android

Credit by : Yudha Pratama

RPF Editor Pro - aplikasi Android untuk membuka dan mengedit file RPF GTA V langsung dari HP, tanpa PC. Konversi ped jadi dlc.rpf, Editor 3D kendaraan/ped, edit .ytd, .ydd, .xml, .meta, dan mod kendaraan add-on.

Format RPF yang didukung: RPF7 Legacy NONE/OPEN.

**Unduh APK v1.0.74:**
https://github.com/yp18224/RPFEditorPro/releases/download/v1.0.74/RPFEditorPro-v1.0.74.apk

▶️ **YouTube: [RPF Editor Pro](https://www.youtube.com/@RPFEditorPro)**

☕ **Saweria: [Yudhapratama18224](https://saweria.co/Yudhapratama18224)**
— dukung pengembangan RPF Editor Pro

💸 **PayPal: [yp182244](https://www.paypal.me/yp182244)**
— dukung pengembangan RPF Editor Pro

## Fitur

- **Baru di v1.0.74:** uninstall .oiv lebih aman (file yang diganti dikembalikan dari backup/file asli termasuk shader, file yang masih dibutuhkan game ditahan dan dilaporkan, folder yang dipakai mod lain tidak dikosongkan, arsip dikembalikan utuh dari backup bila aman, hasil rebuild diperiksa, backup pertama tidak ditimpa install ulang), file hasil ekstrak yang ukurannya jauh lebih kecil dari aslinya ditolak, file x64/movies tidak lagi dilewati.
- **Baru di v1.0.70:** perbaikan Pasang Mod .oiv: arsip bersarang disalin dulu dari file asli game bila salinan mods belum punya, dan target .oiv yang tidak ada di port Android dilewati serta dilaporkan sementara target lain tetap dipasang, misalnya mod visual dan awan.
- **Baru di v1.0.68:** Uninstall .oiv (daftar Mod Terpasang, dari file .oiv/uninstall.oiv, Rencana Uninstall, file yang diganti dikembalikan dari backup/file asli, dlclist dicabut, folder kosong dibersihkan), peringatan minimap/peta PC, Cek Mod sebelum pasang, backup sebelum rebuild RPF biasa, mod lama dlcpacks bisa di-uninstall, cari file ketuk langsung buka, bahasa .oiv penuh.
- **Baru di v1.0.65:** perbaikan Pasang Mod .oiv (file dlcpacks masuk ke dalam dlc.rpf, hitungan ruang benar dan proses per arsip, riwayat install gagal tercatat), animasi status proses .oiv, label Bahasa utuh.
- **Baru di v1.0.62:** menu Pasang Mod .oiv aman ke folder mods (file asli tidak diubah), Rencana Pasang dan Install Selesai, folder x64 otomatis jadi android, dlclist.xml otomatis, backup otomatis ON/OFF + Menu Backup, tombol Panduan, Riwayat File Terakhir menu sendiri, Hapus riwayat install .oiv.
- **Baru di v1.0.47:** Editor 3D membuka file .ydr lengkap dengan tekstur tertanam dan .ytd pasangannya, Edit bebas tekstur .ydr, Konversi DLC dan Buat Ped mendukung prop .ydr, Filter format di daftar file, ketuk file untuk preview 3D/tekstur, Info file, tanda DIGANTI, dan tombol Semua RPF.
- **Baru di v1.0.36:** batas impor folder 10000 file dan keterangan versi baru dengan tombol update
- **Baru di v1.0.30:** `dlclist.xml` dan file XML biasa lain yang masih membawa tanda enkripsi lama dikenali dari isinya dan langsung dibuka sebagai teks biasa, tidak lagi salah dibaca terenkripsi; XML yang memang terenkripsi tetap didekripsi
- **Baru di v1.0.29:** edit file `.ymt` (komponen, variasi, prop mask, audio hash), menu **Buat Ped** (import ZIP ped, tambah bagian, simpan ZIP), dan peningkatan Editor 3D kendaraan/ped; buka file RPF besar di atas 400MB
- Replace, tambah, hapus, dan ekstrak file `.ydd`, `.ytd`, `.ymt`, `.yft`,
  termasuk di dalam nested RPF
- Replace/tambah banyak file sekaligus dengan pencocokan nama otomatis
  dan satu kali rebuild
- Add/replace resource besar `.ytd`, `.ymt`, `.ydd`, dan `.yft` di atas
  16MB, termasuk 20MB lebih, dengan batas 1GB per file
- Edit file `.xml`/`.meta` langsung di dalam RPF, dengan perapian dan
  pemeriksaan XML sebelum disimpan
- Rebuild arsip berisi payload terenkripsi AES/NG: payload yang tidak
  diubah dipertahankan apa adanya, file biasa seperti XML tetap bisa
  disimpan
- Arsip dengan tipe enkripsi entry selain 0/1 tetap bisa dibuka; entry
  terenkripsinya dipertahankan apa adanya saat rebuild
- Auto rebuild: perubahan langsung tersimpan ke file aslinya
- Pencarian file, breadcrumb folder, dan keterangan teks pada semua tombol
- Enam bahasa: Bahasa Indonesia, English, Español, Português,
  Русский, dan العربية, dipilih lewat ikon globe di pojok kanan
  atas, tersimpan dan langsung mengganti teks tampilan tanpa
  restart. Teks Arab tampil dari kanan ke kiri, susunan layar
  tidak dibalik
- Editor isi `.ytd`: lihat daftar tekstur beserta pratinjaunya, ekstrak
  DDS/PNG, replace tekstur dari DDS atau PNG/JPG, dan tambah tekstur
  baru, termasuk tekstur ASTC versi Android (ekstrak/replace dari DDS
  ASTC)
- Ubah nama folder dan file di dalam RPF, misalnya folder `x64` menjadi
  `android`
- Buat folder baru di dalam RPF, termasuk folder kosong dan di dalam
  nested RPF
- Tambah folder langsung dari penyimpanan: seluruh file dan subfolder
  di dalamnya masuk ke RPF dengan struktur yang sama, tersimpan sekali
  rebuild
- Penulisan hasil rebuild ke file asli diverifikasi byte demi byte;
  tulisan yang terpotong dilaporkan gagal dan hasil rebuild dipertahankan
  di cache, bukan dianggap berhasil
- Alignment posisi file streaming seperti video loading `bik_1`
  dipertahankan seperti aslinya saat rebuild
- Konversi PC ke Android untuk mod yang tidak terpasang benar, tidak
  tampil, atau crash di Android: tekstur DXT `.ytd` dikonversi ke
  ASTC dan model `.ydd` PC disesuaikan keterangan datanya mengikuti
  pola Android dan file asli yang digantikan. Teruji untuk mod
  pakaian dan rambut, tampil sesuai tanpa crash saat ganti pemain
- Indikator loading saat menyiapkan file, lengkap dengan progres
  jumlah file yang sedang diproses
- Perbaikan rebuild arsip nested kecil agar tetap terbaca game
- Perbaikan crash PageMap overflow pada file hasil konversi
- Perbaikan crash saat ganti karakter setelah memasang banyak tato PC
- Hapus folder di dalam RPF, termasuk isinya, dengan rebuild otomatis
- File `.meta` bisa dibuka, diedit, ditambah, dan di-replace; `.xml`
  dan `.meta` biner PSO yang tidak terenkripsi tampil sebagai teks
  terbaca dan nilainya bisa diedit langsung, strukturnya tetap sama
- Entry terenkripsi bisa di-replace; yang datanya terbuka bisa dibuka
  dan diedit, dan yang terenkripsi AES bisa dibuka dengan kunci AES
  dari instalasi sendiri yang diimpor lewat Menu pilihan
- Urutan folder dan file disusun menurut abjad sesudah ubah nama,
  jadi folder hasil ubah nama, misalnya `x64` menjadi `android`,
  ditemukan game dan mod kendaraan tidak crash
- Panduan ON/OFF konversi `.ytd` dan `.ydd`: Import file mod tanpa
  aktifkan konversi. Jika mod gagal memuat/crash/terpotong gunakan
  file backup rpf yang belum di mod kemudian import mod dan
  aktifkan konversi ytd dan yddnya. Pilihan konversi `.ydd` dan
  `.ytd` terpisah, keduanya OFF saat aplikasi dibuka; Auto rebuild
  langsung ON. Baca kesimpulan pratinjau sebelum replace
- Layar awal berisi menu besar RPF Editor, Konversi DLC, Radio
  Konverter, dan Editor 3D, ditambah kartu lebar Konversi FiveM
  dan Riwayat file terakhir; setiap menu hanya menampilkan isi
  menu itu. Auto rebuild dan pilihan konversi ON/OFF ada di Menu
  pilihan
- Header dua baris agar judul dan keterangan tidak terpotong,
  ikon bahasa globe dan ikon tema di pojok kanan atas
- Tema Carbon Emas untuk mode malam dan Terang Krem untuk mode
  terang, lengkap dengan ikon menu 3D; semua fitur mengikuti
  tema yang dipilih dan pilihan tema tersimpan
- Cache file sementara dibersihkan otomatis agar penyimpanan tidak
  membengkak; ukuran cache dan tombol Bersihkan cache di Menu
  pilihan
- Pratinjau sebelum replace tunggal dan batch: perbandingan format
  file masuk dan tujuan, dengan kesimpulan harus dikonversi atau
  tidak perlu konversi, plus pilihan konversi ON/OFF langsung di dialognya
- Mod ped utuh terdeteksi otomatis dan dipasang apa adanya, jadi
  tidak crash lagi walaupun konversi .ydd ON. Konversi .ytd tetap
  berjalan seperti biasa, dan pakaian serta rambut tetap
  dikonversi. Deteksinya diperluas di v0.7.58: skin ped utuh
  dengan model yang lebih sederhana sekarang juga otomatis
  terdeteksi dan file .ydd-nya dipasang apa adanya, tidak lagi
  dilewati atau ditolak konversi
- Editor XML bisa cubit dua jari untuk zoom in dan zoom out teksnya,
  ukuran teks pilihan tersimpan, dan mulai di mode lihat bebas:
  geser satu jari untuk bergerak tanpa garis kursor muncul, ketuk
  tombol Edit / salin teks untuk edit dan menyalin, lalu tombol
  Lihat bebas untuk kembali menggeser tampilan
- Logo kubus cyan-ungu di sebelah kiri tulisan RPF Editor Pro
- Di Menu pilihan bagian kunci AES ada keterangan abaikan jika
  tidak memiliki kunci, aplikasi tetap berjalan, dan tombol
  Lepaskan kunci AES kalau kunci sudah terimpor
- Background aplikasi bisa dipilih dari foto galeri, dan warna
  aksen bisa diubah bebas di Menu pilihan
- Pop up apa yang baru muncul sekali saat pertama membuka versi
  baru, berisi perubahan versi itu, peringatan backup, panduan
  ON/OFF konversi, dan link Saweria; tekan nomor versi untuk
  membukanya lagi
- Editor 3D: menu khusus terpisah dari RPF Editor untuk melihat
  model kendaraan, motor, dan ped dalam 3D dari .rpf apa pun,
  file .ydd/.ytd lepas, atau folder, lengkap dengan livery dan
  tekstur .ytd-nya. Model bisa diputar dan di-zoom cubit, part
  tampil per bagian dengan label Bagian Texture, dan dari
  tampilan 3D bisa ekstrak, replace, serta edit isi tekstur
  .ytd. Edit dari Editor 3D tersimpan menimpa file aslinya,
  jadi buat backup dulu. Editor 3D masih tahap pengembangan,
  jadi beberapa file mod mungkin belum bisa tampil sempurna;
  tekstur vehshare yang tidak ada di dlc tampil polos dan
  outfit bawaan dari .ymt belum dibaca
- Editor 3D memuat semua isi .ytd, tombol Warna dan Livery,
  ban dan velg pengganti mengikuti tekstur .ytd
- Untuk ped di Editor 3D ada tombol Baju untuk mengganti model
  baju dan tombol Warna untuk mengganti warna bajunya
- Menu Konversi di antara RPF Editor dan Editor 3D: file ped
  .ydd, .ytd, .ymt, dan .yft dijadikan dlc.rpf untuk folder
  dlcpacks, lengkap dengan baris dlclist.xml-nya
- Prop helm PC native seperti Shark terdeteksi otomatis dan
  dipasang apa adanya tanpa konversi .ydd; tekstur .ytd tetap
  mengikuti pilihan konversinya. Mod helm karakter MP seperti
  Nexx disesuaikan otomatis mengikuti slot topi karakter utama
  saat konversi .ytd dan .ydd ON. Lapisan kaca helm tertentu
  mungkin masih tampil hitam dan berkedip

- Pemasangan mod lebih aman: bila konversi ON dan ada file
  .ytd/.ydd yang modelnya belum dikenal atau gagal dikonversi,
  muncul satu dialog untuk memilih Lewati (aman, file asli
  tetap utuh, aman seperti v0.7.87) atau Tetap pasang apa
  adanya. Bila kedua konversi OFF tidak ada dialog dan file
  dipasang apa adanya. Yang sudah dikenal tetap dikonversi
  seperti biasa
- Perbaikan rebuild file RPF besar yang datanya dipakai
  bersama, misalnya update.rpf di atas 4 GiB, agar hasil
  rebuild tidak membengkak melewati batas
- Aplikasi lebih hemat RAM, termasuk saat membuka tekstur
  .ytd dari Editor 3D. Kembali dari daftar tekstur .ytd yang
  dibuka dari model 3D kembali ke tampilan model itu dan
  hasil edit langsung terlihat
- Editor 3D: campuran outfit ped, cek mod, Favorit, dan Foto
  preview
- Edit bebas tekstur vertikal: 8 jenis kuas, lapisan gambar
  dan tulisan yang bisa digeser, dicubit, dan dihapus, 16
  font bawaan plus font TTF/OTF sendiri, menu Warna dengan
  palet dan RGB, Lapisan disembunyikan secara bawaan, semua
  tekstur bisa diedit termasuk 4096 lewat tampilan perantara
  yang lebih ringan, dan gambar yang ditambahkan tetap HD
- File mod .zip/.rar bisa dimasukkan ke RPF yang sedang
  terbuka, ada Daftar mod dan Hapus mod kembali asli,
  pencarian tekstur menurut bagian dan warna, serta perbesar
  tekstur kecil
- Ekstrak banyak file sekaligus, Cari di semua RPF, dan
  Riwayat file terakhir sampai 12 file
- Radio Konverter: ganti lagu radio dengan file MP3
  disesuaikan per codec, cadangan lagu asli di folder
  radio_backup, dan Impor kunci AWC dari instalasi sendiri
  saja untuk lagu yang terkunci (kunci jangan dibagikan,
  tanpa kunci aplikasi tetap berjalan). Pratinjau lagu
  terkunci dan pemutaran penuh lagu hasil ganti yang
  terkunci belum terbukti di semua perangkat
- Konversi FiveM: file .zip mod FiveM menjadi add-on DLC
  untuk dlcpacks, lengkap dengan baris dlclist.xml yang bisa
  disalin. Hasil konversi belum terbukti bisa di-spawn di
  dalam game, .zip yang isinya hanya sound tidak bisa menjadi
  kendaraan, dan script fxmanifest tidak berjalan di Android

## Cara pakai

1. Tekan **Buka RPF** dan pilih file RPF.
2. Masuk ke folder tujuan, termasuk nested RPF bila perlu.
3. Untuk satu file, ketuk file-nya atau buka menu aksinya.
4. Untuk banyak file, tekan **Replace / tambah banyak file**, pilih
   file-file pengganti sekaligus, periksa ringkasan konfirmasi, lalu
   tekan **TERAPKAN**.
5. Ketuk file `.xml`/`.meta` untuk mengeditnya langsung.
6. Ketuk file `.ytd` untuk membuka isi teksturnya, lalu ekstrak,
   replace, atau tambah tekstur dan tekan **Simpan**.
7. Tekan **Buat folder baru** untuk membuat folder kosong, atau
   **Tambah folder dari penyimpanan** untuk memasukkan satu folder
   beserta seluruh isinya ke dalam RPF.

## Penting

- Selalu buat cadangan file RPF asli sebelum mengedit. Auto rebuild
  menimpa file aslinya.
- Entry terenkripsi NG dan arsip dengan TOC terenkripsi belum
  didukung. Entry terenkripsi AES sungguhan memerlukan kunci AES dari
  instalasi sendiri, diimpor lewat Menu pilihan.
- Resource `.ytd`, `.ymt`, `.ydd`, dan `.yft` didukung sampai batas
  1GB per file.
- Jika file APK terunduh terbaca sebagai RAR/ZIP, jangan diekstrak.
  Ganti akhiran namanya menjadi `.apk`, lalu buka untuk instal.

## Versi terakhir

Harap perhatikan tidak semua mod GTA V PC bisa berjalan pada GTA V port Android. Fitur penyempurnaan konversi untuk beberapa mod masih terus berjalan perbaikannya. Mohon dukungan kopi penyemangat link Saweria di atas terimakasih🫡

v1.0.70 — perbaikan Pasang Mod .oiv: arsip bersarang disalin dari file asli bila salinan mods belum punya, target yang tidak ada di port dilewati dan dilaporkan, target lain tetap dipasang. Sebelumnya v1.0.68 — Uninstall .oiv, peringatan minimap/peta, Cek Mod, backup sebelum rebuild, mod lama dlcpacks, cari file ketuk langsung buka. Sebelumnya v1.0.65 — perbaikan Pasang Mod .oiv dan animasi status proses. Sebelumnya v1.0.62 — menu Pasang Mod .oiv aman ke folder mods, dlclist otomatis, backup otomatis, tombol Panduan, Riwayat menu sendiri. Sebelumnya v1.0.48 — perbaikan pemeriksa update: versi aplikasi yang terpasang dibaca langsung, tidak lagi terbaca v1.0.44. Sebelumnya v1.0.47 — Editor 3D membuka .ydr, Edit bebas tekstur .ydr, Konversi DLC dan Buat Ped prop .ydr, Filter format, preview langsung, Info file, tanda DIGANTI, dan tombol Semua RPF. Sebelumnya, v1.0.30 — yang baru sejak v0.9.9: layar awal menu besar
RPF Editor, Konversi DLC, Radio Konverter, dan Editor 3D
ditambah kartu lebar Konversi FiveM dan Riwayat file
terakhir; tema Carbon Emas dan Terang Krem dengan ikon
menu 3D; header dua baris dan enam bahasa lewat ikon
globe; dialog Lewati (aman) atau Tetap pasang apa adanya
bila konversi ON bertemu file .ytd/.ydd yang belum dikenal
atau gagal dikonversi, aman seperti v0.7.87; perbaikan
rebuild RPF besar berdata bersama dan aplikasi lebih hemat
RAM; Editor 3D membuka .rpf apa pun, file .ydd/.ytd lepas,
atau folder dengan Bagian Texture per bagian, cek mod,
Favorit, dan Foto preview; Edit bebas tekstur vertikal
dengan kuas, lapisan gambar dan tulisan, font sendiri, dan
palet Warna RGB; mod .zip/.rar masuk ke RPF yang terbuka,
Daftar mod, Hapus mod kembali asli, ekstrak banyak, dan
Cari di semua RPF; Radio Konverter MP3 per codec dengan
radio_backup dan Impor kunci AWC dari instalasi sendiri;
Konversi FiveM .zip menjadi add-on DLC dengan baris
dlclist.xml yang bisa disalin.
Jujur saja: hasil Konversi FiveM belum terbukti bisa
di-spawn di dalam game, pratinjau dan pemutaran penuh lagu
radio terkunci hasil ganti belum terbukti di semua
perangkat, contoh mod pakaian Ghost aman tanpa konversi
tetapi bidang putih di sisi pinggang hoodie-nya masih bisa
muncul dengan konversi ON, dan Editor 3D masih tahap
pengembangan.

🧍 Panduan skin ped utuh:
➡️ Skin ped utuh tidak perlu konversi .ydd. Aplikasi otomatis mendeteksinya dan memasang file .ydd apa adanya, walaupun pilihan konversi .ydd sedang ON.
➡️ File .ytd-nya tetap mengikuti pilihan konversi .ytd.
➡️ Replace 4 file-nya sekaligus (.ydd, .ytd, .ymt, .yft) dari backup RPF yang belum di-mod.

🧍 Full ped skin guide:
➡️ A full ped skin does not need .ydd conversion. The app detects it automatically and installs the .ydd file as-is, even when the .ydd conversion option is ON.
➡️ Its .ytd file still follows the .ytd conversion option.
➡️ Replace all 4 files together (.ydd, .ytd, .ymt, .yft) starting from an unmodded RPF backup.

📌 Panduan ON/OFF konversi .ytd dan .ydd:
➡️ Import file mod tanpa aktifkan konversi.
➡️ Jika mod gagal memuat/crash/terpotong gunakan file backup rpf yang belum di mod kemudian import mod dan aktifkan konversi ytd dan yddnya.

Unduh APK: https://github.com/yp18224/RPFEditorPro/releases/download/v1.0.70/RPFEditorPro-v1.0.70.apk





## Riwayat versi

- **v1.0.70** — arsip bersarang .oiv disalin dari file asli bila salinan mods belum punya; target yang tidak ada di port dilewati dan dilaporkan, target lain tetap dipasang.
- **v1.0.68** — Uninstall .oiv, peringatan minimap/peta PC, Cek Mod, backup sebelum rebuild, mod lama dlcpacks, cari file ketuk langsung buka, bahasa .oiv penuh.
- **v1.0.65** — perbaikan Pasang Mod .oiv (dlcpacks, ruang, riwayat gagal), animasi status proses, label Bahasa utuh.
- **v1.0.62** — Pasang Mod .oiv aman ke folder mods, dlclist otomatis, backup otomatis + Menu Backup, tombol Panduan, Riwayat menu sendiri.
- **v1.0.48** — pemeriksa update membaca versi terpasang langsung.
- **v1.0.47** — Editor 3D .ydr, Edit bebas tekstur .ydr, Konversi DLC dan Buat Ped prop .ydr, Filter format, preview langsung, Info file, tanda DIGANTI, tombol Semua RPF.
- **v1.0.36** — pencarian semua file RPF, foto galeri, Buat Ped dlc.rpf, favorit, riwayat yang lebih jelas, dan pembacaan arsip RPF bersarang.


