package com.example.rpfeditor

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * v1.0.34 perlindungan isi aplikasi (permintaan Yudha).
 * String penting disimpan terenkripsi AES-256-GCM, bukan teks
 * biasa, jadi membongkar APK tidak langsung memperlihatkannya.
 * Key utuhnya disimpan sendiri oleh pembuat dan tidak
 * dibagikan; di dalam aplikasi key hanya ada sebagai dua
 * potongan angka yang digabungkan saat aplikasi berjalan,
 * lalu nama-nama diacak lagi oleh R8 saat build rilis.
 * Jujur: aplikasi yang berjalan normal tidak bisa dibuat
 * mustahil dibongkar sama sekali, ini membuat membongkar dan
 * menyalinnya jauh lebih sulit, bukan tidak mungkin.
 */
internal object Shield {
    private val a = intArrayOf(
            111,189,69,62,125,82,202,177,
            142,219,147,108,7,163,118,59,
            219,172,8,231,79,3,87,171,
            50,56,92,117,126,174,219,69
        )
    private val b = intArrayOf(
            15,156,17,113,126,56,145,50,
            116,48,135,162,56,13,116,144,
            27,46,110,13,14,4,104,23,
            173,93,167,68,82,251,65,131
        )

    private fun key(): SecretKeySpec {
        val raw = ByteArray(a.size)
        for (i in a.indices) raw[i] = (a[i] xor b[i]).toByte()
        return SecretKeySpec(raw, "AES")
    }

    private fun open(blob: String): String {
        val all = Base64.decode(blob, Base64.DEFAULT)
        val nonce = all.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, nonce)
        )
        return String(
            cipher.doFinal(all.copyOfRange(12, all.size)),
            Charsets.UTF_8
        )
    }

    val statement: String by lazy { open("X5y0GqplMyaIiGsPhUeOcH2TPKgF2KluGHS+/IPyeHLCaELh9uwpPi9wotThv6Z+haxHOb3ZH04hfpeO3lvlcxJkQN+3DBgWJmFLvFXztfEWnPJb5BDJ0xpYJk0SvomdW+3s8h4MaUMqS/Ci3naTjNg4ygzbAYBmc+8rOvLCAWSaxnRNVVc2XEoI6LFXir0Zf+1Y6BcQosoW9Q==") }
    val seal: String by lazy { open("7tTpROqSplGeM/y0nbLq84wnDlkvIqo2WyOR4lHLwYM+lWGSPqCY8w1FCjxmAXhVMsPd4wwPXTCqqcV1gsV1KITKJZ36RrKVIfxbm1OI3BVsgA==") }
    val updateApi: String by lazy { open("q3j99XGu4HzGy9l8t4tK1T86VzQ9qQjhI0EPY4mPWCG4kUVTyDUoOsAnvuZpDEesLRehuR24QIG9zXNQ7sAxIoR2ZpU9Z40AU/cY//uTXLKhIMbLZOGNqIYx61wo") }
    val releases: String by lazy { open("sfzZzrFUlH6ulOdwkin16g3/0TQV6EvOx8rU419IPRfEdiO67a6aRRUsJOwVCHs9peHW1zqW2GUrpMzOQZKR9cXkQDHcKUTfqlRcaDxr7oGJVrs=") }
    val saweria: String by lazy { open("fLCoYWXlIJJtCKmYPky+DnqVDyzM6GSJihyNkxeK364EuBs/fZ2sSdMuQMBmNu/DNghN63vYV+42IAcKSNRgBQ==") }

    /**
     * Periksa tanda tangan APK ini. Versi resmi ditandatangani
     * key pembuat; salinan yang dibongkar lalu dipasang ulang
     * dengan key orang lain akan ketahuan tidak cocok.
     * Mengembalikan true bila cocok atau tidak bisa dipastikan
     * (supaya aplikasi resmi tidak pernah terhalang), false
     * hanya bila tanda tangannya jelas berbeda.
     */
    fun signatureOfficial(context: Context): Boolean {
        /* APK resmi GitHub Actions adalah build debug (assembleDebug) yang ditandatangani key debug sementara runner, bukan key pembuat, jadi hash tidak akan cocok dan popup bukan versi resmi selalu muncul. Build non-debug tetap diperiksa seperti semula. */ if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) return true; return try {
            val pm = context.packageManager
            val certs: List<ByteArray> =
                if (Build.VERSION.SDK_INT >= 28) {
                    val info = pm.getPackageInfo(
                        context.packageName,
                        PackageManager.GET_SIGNING_CERTIFICATES
                    )
                    val signing = info.signingInfo ?: return true
                    val signers =
                        if (signing.hasMultipleSigners())
                            signing.apkContentsSigners
                        else signing.signingCertificateHistory
                    signers?.map { it.toByteArray() } ?: return true
                } else {
                    @Suppress("DEPRECATION")
                    val info = pm.getPackageInfo(
                        context.packageName,
                        PackageManager.GET_SIGNATURES
                    )
                    @Suppress("DEPRECATION")
                    info.signatures?.map { it.toByteArray() }
                        ?: return true
                }
            if (certs.isEmpty()) return true
            val expected = intArrayOf(
                0xfd, 0x9d, 0x19, 0xb0, 0x36, 0xd9, 0xcd, 0x55,
                0xe1, 0xc1, 0x81, 0xb9, 0x83, 0x75, 0xd5, 0x55,
                0xbb, 0x11, 0xe0, 0x1c, 0x3a, 0x40, 0x6c, 0x69,
                0xab, 0xbf, 0x38, 0x3b, 0x57, 0x8e, 0x1e, 0x05
            )
            certs.any { cert ->
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(cert)
                digest.size == expected.size &&
                    digest.indices.all {
                        (digest[it].toInt() and 0xff) == expected[it]
                    }
            }
        } catch (_: Throwable) {
            true
        }
    }
}
