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
    // v1.0.34: pernyataan dan segel disimpan terenkripsi
    // (Shield), tidak lagi teks biasa di dalam APK.
    val statement: String get() = Shield.statement

    fun seal(): String = Shield.seal
}
