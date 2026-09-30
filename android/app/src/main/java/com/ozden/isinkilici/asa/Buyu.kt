package com.ozden.isinkilici.asa

import androidx.compose.ui.graphics.Color
import java.text.Normalizer
import kotlin.math.abs

/** Büyünün adı söylenip hazır olunca çıkması için beklenen hareket. */
enum class BuyuHareketi { SAVUR, DURT, CEK, YOK }

/** iOS Buyu.swift'in eşi: ad, renk, hareket ve tanıyıcının yazabileceği biçimler. */
enum class Buyu(val ad: String, val renk: Color, val hareket: BuyuHareketi, val yazimlar: List<String>) {
    LUMOS("Lumos", Color(1f, 0.97f, 0.85f), BuyuHareketi.SAVUR,
        listOf("lumos", "lumus", "lumose", "loomis", "lumo", "lummos", "lewmos", "lumas")),
    NOX("Nox", Color(0.45f, 0.4f, 0.7f), BuyuHareketi.YOK,
        listOf("nox", "knox", "knocks", "nocks", "noks", "nokes")),
    EXPELLIARMUS("Expelliarmus", Color(1f, 0.15f, 0.1f), BuyuHareketi.DURT,
        listOf("expelliarmus", "expeliarmus", "expelliarmos", "expelarmus", "expeliarmos",
            "ekspelliarmus", "ekspeliarmus", "spelliarmus", "expelliamus")),
    STUPEFY("Stupefy", Color(1f, 0.45f, 0.1f), BuyuHareketi.DURT,
        listOf("stupefy", "stupify", "stupefai", "stupefi", "stupafy", "stupafai", "stupidfy")),
    PROTEGO("Protego", Color(0.35f, 0.7f, 1f), BuyuHareketi.SAVUR,
        listOf("protego", "protago", "protecgo", "protegu", "proteigo", "protegoh", "pertego")),
    LEVIOSA("Wingardium Leviosa", Color(0.75f, 1f, 0.7f), BuyuHareketi.SAVUR,
        listOf("wingardiumleviosa", "leviosa", "leviousa", "leviossa", "leviosar", "levioza",
            "wingardium", "vingardium")),
    ACCIO("Accio", Color(1f, 0.85f, 0.3f), BuyuHareketi.CEK,
        listOf("accio", "akio", "akyo", "axio", "akkio", "achio", "akeo", "ackio", "acio", "aqio"));

    val kisaAd get() = if (this == LEVIOSA) "Leviosa" else ad

    val ipucu get() = when (hareket) {
        BuyuHareketi.SAVUR -> if (this == PROTEGO) "savur ya da asayı dik tut" else "asayı savur"
        BuyuHareketi.DURT -> "ileri dürt"
        BuyuHareketi.CEK -> "kendine doğru çek"
        BuyuHareketi.YOK -> ""
    }

    /** Asa.kt'deki etki süresi (s). */
    val etkiSuresi get() = when (this) {
        LUMOS, NOX -> 0.8
        EXPELLIARMUS, STUPEFY -> 1.0
        PROTEGO -> 2.5
        LEVIOSA -> 8.0
        ACCIO -> 1.8
    }

    companion object {
        /** Metnin son sözcüklerinde bir büyü adı arar (son söylenen kazanır). */
        fun eslestir(metin: String): Buyu? {
            val sozcukler = sadelestir(metin).split(" ").filter { it.isNotEmpty() }
            for (bitis in sozcukler.size downTo 1) {
                for (uzunluk in 1..3) {
                    if (bitis - uzunluk < 0) continue
                    enYakin(sozcukler.subList(bitis - uzunluk, bitis).joinToString(""))?.let { return it }
                }
            }
            return null
        }

        private fun enYakin(aday: String): Buyu? {
            if (aday.length < 3) return null
            var enIyi: Buyu? = null
            var enIyiMesafe = Int.MAX_VALUE
            for (b in entries) for (y in b.yazimlar) {
                val sinir = if (y.length <= 4) 0 else if (y.length <= 6) 1 else 2
                if (abs(y.length - aday.length) > sinir) continue
                val m = mesafe(aday, y)
                if (m <= sinir && m < enIyiMesafe) { enIyi = b; enIyiMesafe = m }
            }
            return enIyi
        }

        fun sadelestir(metin: String): String {
            val harita = mapOf('ç' to 'c', 'ş' to 's', 'ğ' to 'g', 'ı' to 'i', 'ö' to 'o', 'ü' to 'u', 'â' to 'a')
            val kucuk = metin.lowercase().map { harita[it] ?: it }.joinToString("")
            val sade = Normalizer.normalize(kucuk, Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "")
            return sade.map { if (it in 'a'..'z') it else ' ' }.joinToString("")
        }

        /** Levenshtein uzaklığı. */
        fun mesafe(a: String, b: String): Int {
            if (a.isEmpty() || b.isEmpty()) return maxOf(a.length, b.length)
            var onceki = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val satir = IntArray(b.length + 1).also { it[0] = i }
                for (j in 1..b.length) {
                    satir[j] = minOf(onceki[j] + 1, satir[j - 1] + 1, onceki[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                onceki = satir
            }
            return onceki[b.length]
        }
    }
}
