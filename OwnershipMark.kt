package com.example.rpfeditor

/**
 * Tanda kepemilikan RPF Editor Pro.
 * Aplikasi ini dibuat oleh Yudha Pratama.
 * Credit by : Yudha Pratama
 */
internal object OwnershipMark {
    val owner: String = "Yudha Pratama"
    val appName: String = "RPF Editor Pro"
    val credit: String = "Credit by : Yudha Pratama"
    val statement: String =
        "RPF Editor Pro dibuat oleh Yudha Pratama. " +
            "Salinan atau modifikasi tanpa izin dan tanpa credit " +
            "Yudha Pratama bukan versi resmi."

    fun seal(): String = "$appName|$owner|$credit"
}
