# RPF Editor Pro GTA V Android

Credit by : Yudha Pratama

Aplikasi Android untuk mengedit file RPF GTA V (RPF7 Legacy NONE/OPEN)
langsung dari HP, tanpa PC.

**Unduh APK v0.9.9:**
https://github.com/yp18224/RPFEditorPro/releases/download/v0.9.9/RPFEditorPro-v0.9.9.apk

▶️ **YouTube: [RPF Editor Pro](https://www.youtube.com/@RPFEditorPro)**
— tutorial pemasangan mod GTA V Android:


- [Editor 3D Kendaraan & Ped Langsung dari dlc.rpf!](https://youtu.be/tvzXwD3R8S0)
-  [Cara Pasang Mod Kendaraan Add-On GTA V Android](https://youtu.be/Y5TMByhGC-c)
- [Cara Pasang Mod Kepala Franklin GTA V Android](https://youtu.be/e0oAbSbjGKw)
- [Cara Pasang Mod Sound Kendaraan GTA V Android](https://youtu.be/89aDlCygoOQ)
- [Cara Ganti Livery Kendaraan GTA V Android](https://youtu.be/BEW7VSs2Lec)

☕ **Saweria: [Yudhapratama18224](https://saweria.co/Yudhapratama18224)**
— dukung pengembangan RPF Editor Pro  

Harap perhatikan tidak semua mod GTA V PC bisa berjalan pada GTA V port Android. Fitur penyempurnaan konversi untuk beberapa mod masih terus berjalan perbaikannya. Mohon dukungan kopi penyemangat link Saweria di atas terimakasih🫡

## Fitur


- File .ytd dan .ydd yang model atau formatnya belum dikenal aplikasi kini dipasang apa adanya dan tidak lagi dilewati, walaupun konversi ON, dan di hasil import ditandai “Model belum dikenal dipasang apa adanya”; file yang sudah dikenal tetap dikonversi seperti biasa. Contoh mod pakaian Ghost terbukti aman dipasang tanpa konversi; dengan konversi ON, bidang putih di sisi pinggang hoodie-nya masih bisa muncul, jadi coba tanpa konversi dulu. Editor 3D masih tahap pengembangan, jadi beberapa file mod mungkin belum tampil sempurna (v0.9.9).
- Tampilan baru modern gelap teal (v0.8.8): ikon navigasi lebih jelas, logo di header, dan status bar teal.
- Konversi ped jadi dlc.rpf (v0.8.0): menu di tab dlc.rpf / Add-on untuk membuat dlc.rpf ped siap pakai dari file .ydd + .ytd (+ .yft opsional) atau satu folder ped utuh, lengkap dengan content.xml, setup2.xml, dan peds.meta.
- Editor 3D ped tombol Baju dan Warna (v0.8.0): ganti baju per komponen (atas, bawah, sepatu, topi, kacamata, aksesoris) dan ganti warna tekstur baju langsung di pratinjau 3D.
- Editor 3D semua isi .ytd (v0.8.0): tekstur yang tidak terpetakan ke model tetap ditampilkan sebagai pratinjau, lengkap dengan tombol Warna/Livery.
- Ban dan velg kendaraan mengikuti diameter roda asli dari data model (v0.8.0), tidak lagi selalu sama untuk semua kendaraan.
- Editor 3D (v0.8.0): buka dlc.rpf lalu ketuk file .yft (kendaraan/motor) atau .ydd (ped) — model tampil utuh bersama teksturnya; ketuk bagian tekstur mana pun untuk menggantinya, pratinjau 3D langsung diperbarui sebelum disimpan.
- Varian warna ekstra: file tekstur tambahan (mis. *_01.ytd) ikut terbawa saat replace kendaraan, tidak lagi hilang.
- Konversi .ytd dan .ydd OFF: replace apa adanya tanpa konversi untuk PC mod yang sudah pas, lebih cepat dan tidak ada file yang terlewati.
- Perbaikan file yang dilewati: file yang sebelumnya tidak ikut saat replace kini ikut terbawa, termasuk deteksi p_head.
- Deteksi prop helm PC asli: prop helm PC native (pola seperti Shark) dikenali dan dipasang apa adanya, tanpa diubah menjadi .ydd. Kaca pada helm tertentu mungkin masih tampak hitam atau berkedip, perbaikannya masih terus berjalan
- Background foto dan warna aksen tampilan aplikasi bisa diganti, dan pop up apa yang baru tampil setelah update
   - Buka file RPF besar di atas 400MB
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
- Pilihan bahasa Indonesia/English (ID/EN) yang tersimpan dan langsung
  mengganti seluruh teks tampilan tanpa restart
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
- Layar awal bersih fokus ke isi file; Auto rebuild dan pilihan
  konversi ON/OFF ada di Menu pilihan
- Tema gelap dan tema terang, tombol pengubah tema di pojok kanan
  atas, pilihan tersimpan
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
- Logo di sebelah kiri tulisan RPF Editor Pro sama persis foto
  profil YouTube
- Di Menu pilihan bagian kunci AES ada keterangan abaikan jika
  tidak memiliki kunci, aplikasi tetap berjalan, dan tombol
  Lepaskan kunci AES kalau kunci sudah terimpor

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

v0.9.9 — File .ytd dan .ydd yang model atau formatnya belum dikenal aplikasi kini dipasang apa adanya dan tidak lagi dilewati, walaupun konversi ON, dan di hasil import ditandai “Model belum dikenal dipasang apa adanya”; file yang sudah dikenal tetap dikonversi seperti biasa. Contoh mod pakaian Ghost terbukti aman dipasang tanpa konversi; dengan konversi ON, bidang putih di sisi pinggang hoodie-nya masih bisa muncul, jadi coba tanpa konversi dulu. Editor 3D masih tahap pengembangan, jadi beberapa file mod mungkin belum tampil sempurna. Sebelumnya v0.9.3 — Editor 3D livery jelas, ped tidak abu-abu, memori aman, dan livery Skyline tampil. Sebelumnya v0.8.8 — Tampilan baru modern gelap teal, ikon navigasi lebih jelas, logo di header, dan status bar teal. Sebelumnya v0.8.0 — Editor 3D kendaraan, motor, dan ped dari dlc.rpf: buka dlc.rpf lalu ketuk file .yft (kendaraan/motor) atau .ydd (ped), model tampil utuh bersama teksturnya. Ketuk bagian tekstur mana pun untuk menggantinya, pratinjau 3D langsung diperbarui, jadi hasil edit terlihat sebelum disimpan. Contoh: dlc.rpf → zentorno.yft atau Dyfurai.ydd.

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

Unduh APK: https://github.com/yp18224/RPFEditorPro/releases/download/v0.9.9/RPFEditorPro-v0.9.9.apk



