# Panduan build RPF Editor Pro di Android Studio

Source 0.5.2 belum dapat dibangun menjadi APK di lingkungan pengembangan saat ini karena Android SDK dan Gradle tidak tersedia.

## 1. Siapkan komputer

- Instal Android Studio versi stabil.
- Gunakan JDK 17 atau lebih baru (Android Gradle Plugin 8.7.3 memerlukan JDK 17+).
- Buka **Tools > SDK Manager**.
- Pada **SDK Platforms**, instal Android API 35.
- Pada **SDK Tools**, instal Android SDK Build-Tools, Android SDK Platform-Tools, dan Android SDK Command-line Tools.

## 2. Buka proyek

1. Ekstrak `RPFEditorPro-Android-0.5.2-source.zip`.
2. Android Studio pilih **Open** lalu pilih folder proyek `RPFEditorPro` (folder yang berisi `settings.gradle.kts`).
3. Pilih JDK 17 pada **Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**.
4. Tekan **Sync Project with Gradle Files** dan tunggu selesai.

## 3. Buat APK debug

Pilih **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

Jika build berhasil, Android Studio menampilkan notifikasi **APK(s) generated successfully**. File debug biasanya berada di:

`app/build/outputs/apk/debug/app-debug.apk`

Jangan mengganti nama ZIP source menjadi APK. APK hanya valid jika dihasilkan oleh proses build Android.

## 4. Uji di perangkat Android

1. Instal `app-debug.apk` pada perangkat uji.
2. Pilih arsip RPF7 kecil yang legal dan tidak terenkripsi (`NONE` atau `OPEN`).
3. Uji daftar folder/file dan ekstrak satu file.
4. Bandingkan SHA-256 file hasil ekstraksi dengan file yang sama dari pembaca RPF independen.
5. Uji replace, add, dan delete pada salinan arsip; jangan gunakan arsip game asli sebagai target penulisan.
6. Buka hasil rebuild dengan alat RPF independen dan bandingkan hash file hasil ekstraksi.
7. Setelah uji kecil lulus, uji arsip besar. Ukuran >1 GB tidak otomatis berarti semua offset dapat ditulis: batas offset RPF7 tetap sekitar 4 GiB.

## 5. Jika Sync atau Build gagal

Di Android Studio buka **View > Tool Windows > Build**, salin error pertama secara lengkap (termasuk nama file dan nomor baris), lalu kirimkan untuk diperbaiki. Jangan hanya mengirim tulisan `BUILD FAILED`.

## Batas kompatibilitas

Versi ini hanya menargetkan RPF7 Legacy dengan TOC `NONE`/`OPEN` dan entry binary biasa. AES/NG, RSC7 resource, RPF8, GTA V Enhanced/Gen9, serta offset di luar batas format belum didukung. Belum ada klaim lolos uji perangkat atau validasi dalam game.
