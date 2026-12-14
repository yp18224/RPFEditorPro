# RPF Editor Pro

Credit by : Yudha Pratama

Aplikasi Android untuk mengedit file RPF GTA V (RPF7 Legacy NONE/OPEN)
langsung dari HP, tanpa PC.

## Fitur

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
- Konversi `.ytd` PC ke Android khusus mod tato: file tato PC
  berformat DXT tidak tampil dan bisa membuat game crash di Android,
  jadi saat replace aplikasi mengonversinya ke ASTC mengikuti
  keterangan file aslinya. Kendaraan dan pakaian tidak dikonversi,
  karena berjalan apa adanya dan resolusinya tetap tajam
- Indikator loading saat menyiapkan file, lengkap dengan progres
  jumlah file yang sedang diproses
- Perbaikan rebuild arsip nested kecil agar tetap terbaca game
- Perbaikan crash PageMap overflow pada file hasil konversi
- Perbaikan crash saat ganti karakter setelah memasang banyak tato PC
- Hapus folder di dalam RPF, termasuk isinya, dengan rebuild otomatis
- File `.meta` bisa dibuka, diedit, ditambah, dan di-replace; `.meta`
  biner PSO ditolak editor teks dengan pesan jelas, tetapi tetap bisa
  di-replace dari penyimpanan
- Saklar konversi `.ytd` PC ke Android bisa dipilih nyala/mati dan
  pilihannya tersimpan
- Pratinjau sebelum replace tunggal dan batch: perbandingan format
  file masuk dan tujuan, dengan kesimpulan harus dikonversi atau
  tidak perlu konversi, plus saklar konversi langsung di dialognya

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
- Entry terenkripsi AES/NG tetap tidak bisa di-replace atau diekstrak,
  dan arsip dengan TOC terenkripsi belum didukung.
- Resource `.ytd`, `.ymt`, `.ydd`, dan `.yft` didukung sampai batas
  1GB per file.
- Jika file APK terunduh terbaca sebagai RAR/ZIP, jangan diekstrak.
  Ganti akhiran namanya menjadi `.apk`, lalu buka untuk instal.

## Versi terakhir

v0.7.10 — konversi PC ke Android kini khusus mod tato; kendaraan dan
pakaian dipasang apa adanya agar tetap tajam. Pratinjau replace dan
saklar konversi membantu memilih file yang harus dikonversi.

Unduh APK: https://github.com/yp18224/RPFEditorPro/releases/tag/v0.7.10
