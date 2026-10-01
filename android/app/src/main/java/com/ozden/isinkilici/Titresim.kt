package com.ozden.isinkilici

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Titreşim: hıza göre güçlenen uğultu, açılış/kapanış rampası, çarpışma darbesi.
 * Android çalan titreşimin gücünü değiştiremez; güç değişince tekrarlı dalga yeniden başlatılır.
 */
class Titresim(baglam: Context) {
    private val titrestirici: Vibrator =
        if (Build.VERSION.SDK_INT >= 31)
            (baglam.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (baglam.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)

    private val genlikVar = titrestirici.hasAmplitudeControl()
    private var ugultuCaliyor = false
    private var sonGenlik = -1
    private var sonGonderim = 0L

    private fun genlik(siddet: Float) = (siddet * 255).roundToInt().coerceIn(1, 255)
    private fun ugultuGenligi(hiz: Float) = genlik(0.12f + 0.88f * hiz)

    fun ugultuCal(ac: Boolean) {
        ugultuCaliyor = ac
        sonGenlik = -1
        if (!ac) titrestirici.cancel()
    }

    /** Savurma hızı (0–1) değiştikçe uğultu titreşimini günceller; en sık 40 ms'de bir. */
    fun guncelle(hiz: Float) {
        if (!ugultuCaliyor || !genlikVar) return
        val g = ugultuGenligi(hiz)
        val simdi = SystemClock.uptimeMillis()
        if (abs(g - sonGenlik) < 20 || simdi - sonGonderim < 40) return
        sonGenlik = g; sonGonderim = simdi
        titrestirici.vibrate(VibrationEffect.createWaveform(longArrayOf(1000), intArrayOf(g), 0))
    }

    fun atesle() {
        val adimlar = 7
        val sureler = LongArray(adimlar) { 50L } + 1000L
        val genlikler = IntArray(adimlar) { genlik(0.2f + 0.8f * (it + 1) / adimlar) } + ugultuGenligi(0f)
        cal(sureler, genlikler, tekrar = if (genlikVar) adimlar else -1)
    }

    fun sondur() {
        val adimlar = 9
        cal(LongArray(adimlar) { 50L }, IntArray(adimlar) { genlik(0.8f * (adimlar - it) / adimlar) }, tekrar = -1)
    }

    fun carp() {
        // Darbeden sonra uğultu kaldığı yerden sürsün.
        val devam = ugultuCaliyor && genlikVar
        cal(longArrayOf(90, 1000), intArrayOf(255, if (devam) ugultuGenligi(0f) else 0), tekrar = if (devam) 1 else -1)
        sonGenlik = -1
    }

    /** Darbe yiyen: ağır, uzun. */
    fun isabet() {
        val devam = ugultuCaliyor && genlikVar
        cal(longArrayOf(450, 1000), intArrayOf(255, if (devam) ugultuGenligi(0f) else 0), tekrar = if (devam) 1 else -1)
        sonGenlik = -1
    }

    /** Darbe vuran: kısa bir onay tıkı. */
    fun hafif() {
        val devam = ugultuCaliyor && genlikVar
        cal(longArrayOf(25, 1000), intArrayOf(150, if (devam) ugultuGenligi(0f) else 0), tekrar = if (devam) 1 else -1)
        sonGenlik = -1
    }

    private var dalgaPeriyot = -1L
    private var dalgaTepe = -1

    /**
     * Bas modu: wobble'la aynı hızda atan titreşim. Çalan dalganın gücü değiştirilemediği için bir LFO devri
     * (sönen 4 basamak) tekrarlı çalınır; periyot ya da güç belirgin değişince yeniden kurulur.
     */
    fun dalga(periyotMs: Long, tepe: Float) {
        if (!titrestirici.hasVibrator()) return
        val g = genlik(tepe)
        if (tepe < 0.05f) {
            if (dalgaTepe != 0) { titrestirici.cancel(); dalgaTepe = 0 }
            return
        }
        val simdi = SystemClock.uptimeMillis()
        val degisti = abs(periyotMs - dalgaPeriyot) > dalgaPeriyot / 10 || abs(g - dalgaTepe) > 30
        if (!degisti || simdi - sonGonderim < 120) return
        dalgaPeriyot = periyotMs; dalgaTepe = g; sonGonderim = simdi
        val parca = (periyotMs / 4).coerceAtLeast(10)
        if (genlikVar) {
            titrestirici.vibrate(VibrationEffect.createWaveform(
                longArrayOf(parca, parca, parca, parca),
                intArrayOf(g, (g * 0.55f).roundToInt().coerceAtLeast(1), (g * 0.25f).roundToInt().coerceAtLeast(1), 0), 0))
        } else {
            titrestirici.vibrate(VibrationEffect.createWaveform(longArrayOf(0, parca * 2, parca * 2), 1))
        }
    }

    /** Davul vuruşu: kısa tık (düm için daha uzun); ardından dalga/sürekli titreşim yeniden kurulsun. */
    fun vurus(siddet: Float, sure: Long = 30) {
        cal(longArrayOf(sure), intArrayOf(genlik(siddet)), tekrar = -1)
        dalgaYenile()
    }

    /** Araya giren tek seferlik titreşimden sonra çağrılır: dalga bir sonraki güncellemede yeniden başlar. */
    fun dalgaYenile() {
        dalgaPeriyot = -1; dalgaTepe = -1; surekliGenlik = -1
        sonGonderim = SystemClock.uptimeMillis()
    }

    private var surekliGenlik = -1

    /** Ney/org: nefesle birlikte akan sürekli titreşim (güç değişince yeniden başlatılır; güç ayarı yoksa nabız). */
    fun surekli(siddet: Float) {
        if (!titrestirici.hasVibrator()) return
        val g = if (siddet < 0.03f) 0 else genlik(siddet)
        val simdi = SystemClock.uptimeMillis()
        if (abs(g - surekliGenlik) < 12 || simdi - sonGonderim < 60) return
        surekliGenlik = g; sonGonderim = simdi
        when {
            g == 0 -> titrestirici.cancel()
            genlikVar -> titrestirici.vibrate(VibrationEffect.createWaveform(longArrayOf(1000), intArrayOf(g), 0))
            // Güç ayarı olmayan motor: güç arttıkça sıklaşan nabız.
            else -> titrestirici.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 25, (140 - g / 2).toLong()), 1))
        }
    }

    /** Asa, Protego:yumuşak açılan, sönen kalkan titreşimi. */
    fun kalkan() {
        val adimlar = 8
        cal(LongArray(adimlar) { 100L }, IntArray(adimlar) { genlik(0.9f * (adimlar - it) / adimlar) }, tekrar = -1)
    }

    private fun cal(sureler: LongArray, genlikler: IntArray, tekrar: Int) {
        if (!titrestirici.hasVibrator()) return
        if (genlikVar) {
            titrestirici.vibrate(VibrationEffect.createWaveform(sureler, genlikler, tekrar))
        } else {
            // Güç ayarı olmayan motor: sıfır olmayan adımların toplamı kadar tek darbe.
            val sure = sureler.indices.filter { genlikler[it] > 0 && it != tekrar }.sumOf { sureler[it] }
            if (sure > 0) titrestirici.vibrate(VibrationEffect.createOneShot(sure, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
