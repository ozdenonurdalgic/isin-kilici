package com.ozden.isinkilici.ortak

import kotlin.math.pow

/** Nefesten/güçten ses yüksekliği: sıfırdan başlar, 30 dB'lik üstel eğri (kulakta düzgün kabarır). iOS ustelSes'in eşi. */
fun ustelSes(x: Float) = (10f.pow(1.5f * x) - 1) / (10f.pow(1.5f) - 1)

/** TPT durum değişkenli süzgeç (Zavalishin); g = tan(π·fc/sr), r2 = 1/Q. */
class Suzgec {
    private var s1 = 0f
    private var s2 = 0f

    fun bant(x: Float, g: Float, r2: Float): Float {
        val yuksek = (x - (r2 + g) * s1 - s2) / (1 + r2 * g + g * g)
        val bant = g * yuksek + s1
        s1 = g * yuksek + bant
        val alcak = g * bant + s2
        s2 = g * bant + alcak
        return bant
    }
}

/**
 * Küçük Schroeder/Freeverb yankısı: 4 tarak + 2 tüm-geçiren, mono.
 * Varsayılan: geniş, yumuşak bir oda (cami/tekke). Org için uzun, katedral gibi (uzunluk 2, geri besleme 0,92).
 */
class Yanki(sr: Float, uzunluk: Float = 1.4f, private val geriBesleme: Float = 0.86f) {
    private val sonum = 0.3f
    private val taraklar = listOf(1557, 1617, 1491, 1422).map { FloatArray((it * sr / 44100 * uzunluk).toInt()) }
    private val tarakSira = IntArray(4)
    private val tarakSuz = FloatArray(4)
    private val tumler = listOf(556, 441).map { FloatArray((it * sr / 44100).toInt()) }
    private val tumSira = IntArray(2)

    fun isle(x: Float): Float {
        var cikis = 0f
        for (k in 0 until 4) {
            val i = tarakSira[k]
            val y = taraklar[k][i]
            tarakSuz[k] = y * (1 - sonum) + tarakSuz[k] * sonum
            taraklar[k][i] = x * 0.25f + tarakSuz[k] * geriBesleme
            tarakSira[k] = (i + 1) % taraklar[k].size
            cikis += y
        }
        for (k in 0 until 2) {
            val i = tumSira[k]
            val b = tumler[k][i]
            val y = -cikis + b
            tumler[k][i] = cikis + b * 0.5f
            tumSira[k] = (i + 1) % tumler[k].size
            cikis = y
        }
        return cikis
    }
}
