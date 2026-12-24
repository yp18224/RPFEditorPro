# RPF Editor Pro v1.0.34 — aturan R8 (obfuscation).
# Nama class/method aplikasi diacak dan kode tak terpakai
# dibuang, supaya APK yang dibongkar sulit dibaca/disalin.
# Yang dipertahankan hanya yang disebut dari AndroidManifest
# dan library AndroidX/Kotlin yang memakai reflection.

# Activity utama disebut di AndroidManifest.xml
-keep class com.example.rpfeditor.MainActivity { *; }

# Komponen AndroidX dari manifest (FileProvider, startup,
# profile installer) — jangan diacak, mereka dipanggil sistem
-keep class androidx.** { *; }
-dontwarn androidx.**

# Kotlin runtime
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**
-keep class org.jetbrains.annotations.** { *; }
-dontwarn org.jetbrains.annotations.**

# Resource R classes
-keep class **.R$* { *; }

# Buang info debug: nama file sumber dan nomor baris
-renamesourcefileattribute SourceFile
-keepattributes !SourceFile,!LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod

# Pengacakan lebih rapat
-allowaccessmodification
-repackageclasses ''
-overloadaggressively
