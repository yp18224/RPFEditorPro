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

## Cara pakai

1. Tekan **Buka RPF** dan pilih file RPF.
2. Masuk ke folder tujuan, termasuk nested RPF bila perlu.
3. Untuk satu file, ketuk file-nya atau buka menu aksinya.
4. Untuk banyak file, tekan **Replace / tambah banyak file**, pilih
   file-file pengganti sekaligus, periksa ringkasan konfirmasi, lalu
   tekan **TERAPKAN**.
5. Ketuk file `.xml`/`.meta` untuk mengeditnya langsung.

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

v0.6.5 — pilihan bahasa Indonesia/English (ID/EN) yang tersimpan dan
langsung mengganti seluruh teks tampilan tanpa restart.

Unduh APK: https://github.com/yp18224/RPFEditorPro/releases/tag/v0.6.5
