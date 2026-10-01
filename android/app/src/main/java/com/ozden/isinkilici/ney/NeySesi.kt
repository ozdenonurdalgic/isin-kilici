package com.ozden.isinkilici.ney

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/** Makam dizisi: perdeler karar perdesinden koma (53 eşit bölüm) cinsinden. iOS Makam'ın eşi. */
class Makam(val ad: String, val karar: Float, val komalar: List<Int>, val perdeler: List<String>) {
    fun hz(sira: Int) = karar * 2f.pow(komalar[sira] / 53f)

    companion object {
        val HEPSI = listOf(
            Makam("Rast", 293.66f, listOf(0, 9, 17, 22, 31, 40, 48, 53),
                listOf("Rast", "Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Eviç", "Gerdâniye")),
            Makam("Uşşak", 329.63f, listOf(0, 8, 13, 22, 31, 35, 44, 53),
                listOf("Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Acem", "Gerdâniye", "Muhayyer")),
            Makam("Hicaz", 329.63f, listOf(0, 5, 17, 22, 31, 39, 44, 53),
                listOf("Dügâh", "Dik Kürdî", "Nîm Hicâz", "Nevâ", "Hüseynî", "Eviç", "Gerdâniye", "Muhayyer")),
        )
    }
}

/** Bendir usûlü: 8'lik adımlarda düm (kalın) ve tek (ince, adım → güç) vuruşlar. */
class Usul(val ad: String, val adimSayisi: Int, val dum: Set<Int>, val tek: Map<Int, Float>) {
    companion object {
        val HEPSI = listOf(
            Usul("Sofyan", 8, setOf(0), mapOf(4 to 1f, 5 to 0.5f, 6 to 0.9f)),
            Usul("Düyek", 8, setOf(0, 4), mapOf(1 to 0.9f, 3 to 0.8f, 6 to 0.9f)),
            Usul("Semâî", 6, setOf(0), mapOf(2 to 0.8f, 4 to 0.9f)),
        )
    }
}

/** Ney (nefesli, perdeler arası kayan, titreşimli) + bendir + yankı; dosyasız, anlık sentez. iOS NeySesi.swift'in eşi. */
class NeySesi {
    companion object { const val TEMPO = 66.0 }  // usûl temposu (dörtlük/dk); sekizlik adımlar bunun iki katı

    private val sr = 48000
    private val kare = 256

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    @Volatile var notaHz = 293.66f
    @Volatile var nefes = 0f
    @Volatile var usul: Usul? = null
    @Volatile private var dumSayaci = 0
    @Volatile private var tekSayaci = 0
    @Volatile private var dumGuc = 1f
    @Volatile private var tekGuc = 1f
    @Volatile private var calisiyor = false

    // Ses iş parçacığı yazar, ana iş parçacığı okur.
    @Volatile var nefesSimdi = 0f; private set
    @Volatile var titremeSimdi = 0f; private set
    @Volatile var usulDum = 0; private set
    @Volatile var usulTek = 0; private set

    // Yalnız ses iş parçacığının durumu
    private var f = 293.66f; private var sonHedef = 293.66f; private var genlik = 0f; private var tutma = 0f
    private var faz = 0f; private var vibFaz = 0f; private var uflemeZ = 0f
    private val nefesSuz = Suzgec(); private val tekSuz = Suzgec(); private val zilSuz = Suzgec()
    private var hava = 0f
    private var sonDum = 0; private var sonTek = 0
    private var dumZ = 0f; private var dumP = 0f; private var dumFaz = 0f; private var dumSuz = 0f; private var dumA = 1f
    private var tekZ = 0f; private var tekFaz = 0f; private var tekA = 1f; private var zilZ = 0f
    private var ornek = 0L; private var sonAdim = -1
    private val yanki = Yanki(sr.toFloat())
    private var tohum = 0x1B873593

    private var iz: AudioTrack? = null
    private var isParcacigi: Thread? = null

    fun baslat() {
        if (calisiyor) return
        val enAz = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sr)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(enAz, kare * 4 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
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

    fun durdur() {
        calisiyor = false
        isParcacigi?.join(200)
        iz?.run { stop(); release() }
        iz = null
    }

    /** Ekrandaki bendire vuruş: merkez = düm, kenar = tek. */
    fun dum(guc: Float) { dumGuc = guc; dumSayaci++ }
    fun tek(guc: Float) { tekGuc = guc; tekSayaci++ }

    private fun gurultu(): Float {
        tohum = tohum xor (tohum shl 13); tohum = tohum xor (tohum ushr 17); tohum = tohum xor (tohum shl 5)
        return (tohum.toUInt().toFloat() / UInt.MAX_VALUE.toFloat()) * 2f - 1f
    }

    private fun uret(cikis: FloatArray) {
        val hedef = notaHz; val nefesH = nefes; val u = usul
        dumSayaci.let { if (it != sonDum) { sonDum = it; dumZ = 1f; dumP = 1f; dumA = dumGuc; zilZ = max(zilZ, 0.5f * dumGuc) } }
        tekSayaci.let { if (it != sonTek) { sonTek = it; tekZ = 1f; tekA = tekGuc; zilZ = max(zilZ, 0.8f * tekGuc) } }
        // Perde değişince kısa bir üfleme "çuf"u.
        if (abs(hedef - sonHedef) > 1f) { sonHedef = hedef; uflemeZ = max(uflemeZ, 0.6f * genlik); tutma = 0f }

        val dt = 1f / sr
        val ikiPi = (2 * PI).toFloat()
        val kayma = 1f - exp(-dt / 0.09f)                 // perdeler arası kayış
        val atak = 1f - exp(-dt / 0.18f); val birakma = 1f - exp(-dt / 0.7f)
        val uflemeS = exp(-dt / 0.06f)
        val dumS = exp(-dt / 0.38f); val dumPS = exp(-dt / 0.05f); val tekS = exp(-dt / 0.07f); val zilS = exp(-dt / 0.16f)
        val ornekBasinaAdim = TEMPO / 60 * 2 / sr
        // Nefes gürültüsü: perdenin çevresinde rezonanslı bant (SVF), Q ≈ 9.
        val g = tan(PI.toFloat() * min(f, sr * 0.4f) / sr); val r2 = 1f / 9
        val gt = tan(PI.toFloat() * 900f / sr); val gz = tan(PI.toFloat() * 3200f / sr)
        val hk = 1f - exp(-ikiPi * 1800f / sr)

        for (i in cikis.indices) {
            f += (hedef - f) * kayma
            genlik += (nefesH - genlik) * (if (nefesH > genlik) atak else birakma)
            tutma = min(tutma + dt, 3f)
            uflemeZ *= uflemeS

            // Vibrato: nota tutuldukça yavaşça derinleşir (en çok ±14 sent).
            vibFaz += 5.2f * dt; vibFaz -= floor(vibFaz)
            val vibDerinlik = 0.008f * ((tutma - 0.5f) / 1.2f).coerceIn(0f, 1f) * (0.5f + 0.5f * genlik)
            val fAn = f * (1f + vibDerinlik * sin(ikiPi * vibFaz))
            faz += fAn * dt; faz -= floor(faz)

            // Ton: güçlü temel + az harmonik; nefes arttıkça parlaklaşır.
            val p = ikiPi * faz
            val parlak = 0.15f + 0.35f * genlik
            val ton = sin(p) + parlak * 0.5f * sin(2 * p) + parlak * 0.45f * sin(3 * p) + parlak * 0.15f * sin(4 * p)

            val gr = gurultu()
            val bant = nefesSuz.bant(gr, g, r2)
            hava += (gr - hava) * hk
            val nefesSesi = 1.6f * bant + 0.05f * hava

            var neySesi = (0.42f * ton + 0.55f * nefesSesi) * genlik * sqrt(genlik)
            neySesi += 0.25f * hava * uflemeZ

            // Usûl: sekizlik adımlarda düm/tek.
            if (u != null) {
                val adim = ((ornek * ornekBasinaAdim).toLong() % u.adimSayisi).toInt()
                if (adim != sonAdim) {
                    sonAdim = adim
                    if (adim in u.dum) { dumZ = 1f; dumP = 1f; dumA = 0.8f; zilZ = max(zilZ, 0.4f); usulDum++ }
                    u.tek[adim]?.let { k -> tekZ = 1f; tekA = 0.7f * k; zilZ = max(zilZ, 0.6f * k); usulTek++ }
                }
            } else sonAdim = -1

            // Bendir: düm = 95→58 Hz kayan zar sesi; tek = kenarda kısa, parlak şaplak; zil = arkadaki teller.
            var bendir = 0f
            if (dumZ > 0.0005f || tekZ > 0.0005f || zilZ > 0.0005f) {
                dumZ *= dumS; dumP *= dumPS; tekZ *= tekS; zilZ *= zilS
                dumFaz += (58f + 37f * dumP) * dt; dumFaz -= floor(dumFaz)
                dumSuz += (gr - dumSuz) * 0.02f
                bendir += (0.95f * sin(ikiPi * dumFaz) + 1.5f * dumSuz * dumP) * dumZ * dumA
                // tek: 900 Hz çevresinde bant gürültü + 340 Hz çınlama
                val tb = tekSuz.bant(gr, gt, 0.5f)
                tekFaz += 340f * dt; tekFaz -= floor(tekFaz)
                bendir += (1.1f * tb + 0.25f * sin(ikiPi * tekFaz)) * tekZ * tekA
                bendir += 0.14f * zilSuz.bant(gr, gz, 0.7f) * zilZ
            }

            ornek++
            val kuru = neySesi + 0.8f * bendir
            val islak = yanki.isle(kuru)
            cikis[i] = tanh((kuru * 0.75f + islak * 0.45f) * 0.9f) * 0.9f
        }
        nefesSimdi = genlik
        titremeSimdi = sin(ikiPi * vibFaz)
    }
}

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

/** Küçük Schroeder/Freeverb yankısı: 4 tarak + 2 tüm-geçiren, mono. Geniş, yumuşak bir oda (cami/tekke hissi). */
class Yanki(sr: Float) {
    private val geriBesleme = 0.86f
    private val sonum = 0.3f
    private val taraklar = listOf(1557, 1617, 1491, 1422).map { FloatArray((it * sr / 44100 * 1.4f).toInt()) }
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
