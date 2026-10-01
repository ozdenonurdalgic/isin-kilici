package com.ozden.isinkilici.bas

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Riddim/dubstep "wobble" bas + isteğe bağlı davul döngüsü; dosyasız, anlık sentez. iOS BasSesi.swift'in eşi.
 * Ses: alt bas (nota/2, sinüs) + iki saw ve kare → sürüş (tanh) → rezonanslı süzgeç (TPT SVF) → hırıltı.
 */
class BasSesi {
    companion object {
        const val TEMPO = 150.0  // BPM; dubstep yarım tempo: kick 1'de, snare 3'te
        val NOTALAR = listOf("C" to 65.41f, "D#" to 77.78f, "F" to 87.31f, "G" to 98.0f, "A#" to 116.54f)

        /** LFO hızı (Hz). Davul açıkken tempoya oturur: 1/4, 1/8, 1/8 triole, 1/16. */
        fun lfoHizi(hiz: Float, davul: Boolean): Float {
            if (!davul) return 1.5f + 10f * hiz
            val vurus = (TEMPO / 60).toFloat()
            return when {
                hiz < 0.25f -> vurus
                hiz < 0.5f -> vurus * 2
                hiz < 0.75f -> vurus * 3
                else -> vurus * 4
            }
        }
    }

    private val sr = 48000
    private val kare = 256

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    @Volatile var notaHz = 65.41f
    @Volatile var parlaklik = 0.5f
    @Volatile var hiz = 0f
    @Volatile var davulAcik = false
    @Volatile private var dropSayaci = 0
    @Volatile private var calisiyor = false

    // Ses iş parçacığı yazar, ana iş parçacığı okur (titreşim ve görüntü için).
    @Volatile var lfoSimdi = 0f; private set
    @Volatile var sesSimdi = 0f; private set
    @Volatile var kesimSimdi = 200f; private set
    @Volatile var frekansSimdi = 65.41f; private set
    @Volatile var kickSayaci = 0; private set
    @Volatile var snareSayaci = 0; private set

    // Yalnız ses iş parçacığının durumu
    private var f = 65.41f; private var genlik = 0f
    private var fz1 = 0f; private var fz2 = 0f; private var fzKare = 0f; private var fzAlt = 0f; private var lfoFaz = 0f
    private var s1 = 0f; private var s2 = 0f; private var g = 0.01f; private var r2 = 0.3f
    private var sonDrop = 0; private var dropZ = 0f; private var dropFaz = 0f
    private var ornek = 0L; private var sonAdim = -1
    private var kickZ = 0f; private var kickP = 0f; private var kickFaz = 0f
    private var snareZ = 0f; private var snareFaz = 0f; private var hatZ = 0f
    private var snareSuz = 0f; private var hatSuz = 0f
    private var tohum = 0x7F4A7C15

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

    fun drop() { dropSayaci++ }

    private fun gurultu(): Float {
        tohum = tohum xor (tohum shl 13); tohum = tohum xor (tohum ushr 17); tohum = tohum xor (tohum shl 5)
        return (tohum.toUInt().toFloat() / UInt.MAX_VALUE.toFloat()) * 2f - 1f
    }

    /** Saw'ın köşesindeki aliasing'i yumuşatır (polyBLEP). */
    private fun blep(t: Float, dt: Float): Float {
        if (t < dt) { val x = t / dt; return x + x - x * x - 1 }
        if (t > 1 - dt) { val x = (t - 1) / dt; return x * x + x + x + 1 }
        return 0f
    }

    private fun uret(cikis: FloatArray) {
        val hedefF = notaHz; val parlak = parlaklik; val h = hiz; val davul = davulAcik
        dropSayaci.let { if (it != sonDrop) { sonDrop = it; dropZ = 1f } }
        val hedefGenlik = min(1f, h * 1.8f)
        val dt = 1f / sr
        val ikiPi = (2 * PI).toFloat()
        val glide = 1f - exp(-dt / 0.05f)
        val atak = 1f - exp(-dt / 0.02f); val birakma = 1f - exp(-dt / 0.35f)
        val lfoHz = lfoHizi(h, davul)
        val derinlik = 0.35f + 0.65f * h
        val dropS = exp(-dt / 0.45f); val kickS = exp(-dt / 0.28f); val kickPS = exp(-dt / 0.035f)
        val snareS = exp(-dt / 0.14f); val hatS = exp(-dt / 0.03f)
        val ornekBasinaVurus = TEMPO / 60 / sr
        var lfo = 0f

        for (i in cikis.indices) {
            f += (hedefF - f) * glide
            genlik += (hedefGenlik - genlik) * (if (hedefGenlik > genlik) atak else birakma)

            // LFO: davulda vuruş saatinden (tempoya oturur), değilse serbest.
            if (davul) {
                val bolum = lfoHz / (TEMPO / 60)
                lfoFaz = ((ornek * ornekBasinaVurus * bolum) % 1.0).toFloat()
            } else {
                lfoFaz += lfoHz * dt; lfoFaz -= floor(lfoFaz)
            }
            // Riddim'in "vav"ı: her devirde hızla açılıp sönen testere + yumuşak sinüs.
            val dus = 1f - lfoFaz
            lfo = 0.6f * dus * dus + 0.4f * (0.5f + 0.5f * cos(ikiPi * lfoFaz))

            // Süzgeç katsayıları 16 örnekte bir.
            if (i and 15 == 0) {
                val oktav = parlak * 4.5f + derinlik * lfo * 3.5f + dropZ * 1.5f
                val kesim = min(80f * 2f.pow(oktav), sr * 0.42f)
                kesimSimdi = kesim
                g = tan(PI.toFloat() * kesim / sr)
                r2 = 1f / (2.2f + 2.5f * h)  // 2R = 1/Q; hızlı savuruşta rezonans artar
            }

            // Osilatörler
            val ad1 = f * dt; val ad2 = f * 1.007f * dt
            fz1 += ad1; fz1 -= floor(fz1)
            fz2 += ad2; fz2 -= floor(fz2)
            fzKare += f * 0.5f * dt; fzKare -= floor(fzKare)
            fzAlt += f * 0.5f * dt; fzAlt -= floor(fzAlt)
            val saw1 = 2 * fz1 - 1 - blep(fz1, ad1)
            val saw2 = 2 * fz2 - 1 - blep(fz2, ad2)
            val kareDalga = if (fzKare < 0.5f) 1f else -1f
            val alt = sin(ikiPi * fzAlt)

            val surus = tanh(2.4f * (0.5f * (saw1 + saw2) + 0.25f * kareDalga))
            val yuksek = (surus - (r2 + g) * s1 - s2) / (1 + r2 * g + g * g)
            val bant = g * yuksek + s1; s1 = g * yuksek + bant
            val alcak = g * bant + s2; s2 = g * bant + alcak
            val hirilti = tanh(1.8f * (alcak + 0.55f * bant))
            var toplam = (0.55f * hirilti + 0.5f * alt) * genlik

            // Drop: 160→35 Hz düşen sinüs gümlemesi + kısa gürültü patlaması.
            if (dropZ > 0.001f) {
                dropZ *= dropS
                dropFaz += (35f + 125f * dropZ * dropZ * dropZ) * dt; dropFaz -= floor(dropFaz)
                toplam += 0.9f * sin(ikiPi * dropFaz) * dropZ + 0.5f * gurultu() * dropZ * dropZ * dropZ * dropZ
            }

            // Davul: 16 adımlık ölçü; kick 0 ve 10, snare 8, hi-hat sekizlikler.
            if (davul) {
                val adim = ((ornek * ornekBasinaVurus * 4).toLong() % 16).toInt()
                if (adim != sonAdim) {
                    sonAdim = adim
                    if (adim == 0 || adim == 10) { kickZ = 1f; kickP = 1f; kickSayaci++ }
                    if (adim == 8) { snareZ = 1f; snareSayaci++ }
                    if (adim % 2 == 0) hatZ = if (adim == 6 || adim == 14) 0.7f else 0.4f
                }
            }
            if (kickZ > 0.001f || snareZ > 0.001f || hatZ > 0.001f) {
                kickZ *= kickS; kickP *= kickPS; snareZ *= snareS; hatZ *= hatS
                kickFaz += (45f + 120f * kickP) * dt; kickFaz -= floor(kickFaz)
                val gr = gurultu()
                snareSuz += (gr - snareSuz) * 0.35f
                snareFaz += 190f * dt; snareFaz -= floor(snareFaz)
                hatSuz += (gr - hatSuz) * 0.5f
                toplam += 0.9f * sin(ikiPi * kickFaz) * kickZ
                toplam += (0.45f * snareSuz + 0.3f * sin(ikiPi * snareFaz)) * snareZ
                toplam += 0.35f * (gr - hatSuz) * hatZ
            }

            ornek++
            cikis[i] = tanh(toplam * 0.9f) * 0.9f
        }
        lfoSimdi = lfo * derinlik
        sesSimdi = genlik
        frekansSimdi = f
    }
}
