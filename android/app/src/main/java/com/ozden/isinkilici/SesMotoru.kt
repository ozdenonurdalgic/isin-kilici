package com.ozden.isinkilici

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/** Kılıç seslerini dosyasız, anlık sentezler: uğultu, savurma hışırtısı, çarpışma. iOS SesMotoru'nun eşi. */
class SesMotoru {
    private val sr = 48000
    private val kare = 256

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    @Volatile private var acik = false
    @Volatile private var hizHedef = 0f
    @Volatile private var carpismaSayaci = 0
    @Volatile private var isabetSayaci = 0
    @Volatile private var calisiyor = false

    // Yalnız ses iş parçacığının durumu
    private var oncekiAcik = false
    private var uzunluk = 0f
    private var hiz = 0f
    private var carpisma = 0f
    private var sonCarpisma = 0
    private var isabetZarf = 0f
    private var sonIsabet = 0
    private var faz4 = 0f
    private var isabetSuzgec = 0f
    private var faz1 = 0f; private var faz2 = 0f; private var faz3 = 0f; private var lfoFaz = 0f
    private var suzgec1 = 0f; private var suzgec2 = 0f; private var carpismaSuzgec = 0f
    private var tohum = 0x9E3779B9.toInt()

    private var iz: AudioTrack? = null
    private var isParcacigi: Thread? = null

    fun baslat() {
        if (calisiyor) return
        val enAz = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val t = runCatching { izKur(enAz, dusukGecikme = true) }.getOrElse { izKur(enAz, dusukGecikme = false) }
        iz = t
        calisiyor = true
        t.play()
        isParcacigi = Thread {
            val tampon = FloatArray(kare)
            while (calisiyor) {
                uret(tampon)
                t.write(tampon, 0, kare, AudioTrack.WRITE_BLOCKING)
            }
        }.apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun izKur(enAz: Int, dusukGecikme: Boolean): AudioTrack {
        val b = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sr)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(enAz, kare * 4 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (dusukGecikme) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        return b.build()
    }

    fun durdur() {
        calisiyor = false
        isParcacigi?.join(200)
        iz?.run { stop(); release() }
        iz = null
    }

    fun ac(deger: Boolean) { acik = deger }
    fun hizAyarla(deger: Float) { hizHedef = deger }
    fun carp() { carpismaSayaci++ }
    fun isabet() { isabetSayaci++ }

    private fun gurultu(): Float {
        tohum = tohum xor (tohum shl 13); tohum = tohum xor (tohum ushr 17); tohum = tohum xor (tohum shl 5)
        return (tohum.toUInt().toFloat() / UInt.MAX_VALUE.toFloat()) * 2f - 1f
    }

    private fun uret(cikis: FloatArray) {
        val acikSimdi = acik
        if (acikSimdi && !oncekiAcik) carpisma = max(carpisma, 0.45f)  // ateşleme patlaması
        oncekiAcik = acikSimdi
        val cs = carpismaSayaci
        if (cs != sonCarpisma) { sonCarpisma = cs; carpisma = 1f }
        val iss = isabetSayaci
        if (iss != sonIsabet) { sonIsabet = iss; isabetZarf = 1f }

        val hedefUzunluk = if (acikSimdi) 1f else 0f
        val hizH = hizHedef
        val dt = 1f / sr
        val uzunlukAdim = dt / (if (acikSimdi) 0.35f else 0.5f)
        val hizKatsayi = 1f - exp(-dt / 0.04f)
        val carpismaSonum = exp(-dt / 0.12f)
        val isabetSonum = exp(-dt / 0.25f)
        val ikiPi = (2 * PI).toFloat()
        // Hışırtı bandı savurma hızıyla yukarı kayar.
        val kesim = 250f + 2600f * hizH
        val k1 = 1f - exp(-ikiPi * kesim / sr)
        val k2 = 1f - exp(-ikiPi * kesim * 0.3f / sr)
        val kc = 1f - exp(-ikiPi * 5000f / sr)
        val ki = 1f - exp(-ikiPi * 700f / sr)

        for (i in cikis.indices) {
            if (uzunluk < hedefUzunluk) uzunluk = min(hedefUzunluk, uzunluk + uzunlukAdim)
            else if (uzunluk > hedefUzunluk) uzunluk = max(hedefUzunluk, uzunluk - uzunlukAdim)
            hiz += (hizH - hiz) * hizKatsayi
            carpisma *= carpismaSonum
            isabetZarf *= isabetSonum
            if (uzunluk <= 0f && carpisma < 0.001f && isabetZarf < 0.001f) { cikis[i] = 0f; continue }

            val f0 = 90f * (0.55f + 0.45f * uzunluk) * (1f + 0.22f * hiz)
            faz1 += f0 * dt; faz1 -= floor(faz1)
            faz2 += f0 * 1.008f * dt; faz2 -= floor(faz2)
            faz3 += f0 * 2.01f * dt; faz3 -= floor(faz3)
            lfoFaz += 0.6f * dt; lfoFaz -= floor(lfoFaz)

            val m1 = sin(ikiPi * faz1) + 0.5f * sin(2 * ikiPi * faz1) + 0.3f * sin(3 * ikiPi * faz1)
            val m2 = sin(ikiPi * faz2) + 0.4f * sin(2 * ikiPi * faz2)
            val vizilti = tanh(3f * sin(ikiPi * faz3))
            val titreme = 0.9f + 0.1f * sin(ikiPi * lfoFaz)
            val ugultu = (0.5f * m1 + 0.35f * m2 + 0.2f * vizilti) * titreme * uzunluk *
                (0.35f + 0.65f * hiz) * (1f + 1.5f * carpisma)

            val g = gurultu()
            suzgec1 += (g - suzgec1) * k1
            suzgec2 += (g - suzgec2) * k2
            val hisirti = (suzgec1 - suzgec2) * hiz * hiz * 1.8f * uzunluk

            carpismaSuzgec += (g - carpismaSuzgec) * kc
            val citirti = if (abs(g) > 0.97f) g else 0f
            val carpma = (carpismaSuzgec * 1.2f + citirti) * carpisma

            // İsabet: boğuk, alçak bir gümleme + kısık cızırtı.
            faz4 += 55f * (1f + 0.5f * isabetZarf) * dt; faz4 -= floor(faz4)
            isabetSuzgec += (g - isabetSuzgec) * ki
            val darbe = (0.9f * sin(ikiPi * faz4) + 1.5f * isabetSuzgec) * isabetZarf

            cikis[i] = tanh((ugultu + hisirti + carpma + darbe) * 0.8f) * 0.9f
        }
    }
}
