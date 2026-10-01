package com.ozden.isinkilici.org

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.ozden.isinkilici.ortak.Suzgec
import com.ozden.isinkilici.ortak.Yanki
import com.ozden.isinkilici.ortak.ustelSes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.tanh

/** Org akoru: pedalda pes kök (16' + 8'), elde dört ses (8' + 4' + 2'). MIDI nota numaraları. iOS OrgAkoru'nun eşi. */
class OrgAkoru(val ad: String, val bas: Int, val sesler: IntArray) {
    companion object {
        /** La minör; komşu akorlar ortak sesleri tutacak biçimde dizildi (yumuşak geçiş). */
        val HEPSI = listOf(
            OrgAkoru("Am", 45, intArrayOf(57, 60, 64, 69)),
            OrgAkoru("F", 41, intArrayOf(53, 57, 60, 65)),
            OrgAkoru("C", 48, intArrayOf(55, 60, 64, 67)),
            OrgAkoru("G", 43, intArrayOf(55, 59, 62, 67)),
            OrgAkoru("Em", 40, intArrayOf(55, 59, 64, 67)),
            OrgAkoru("Dm", 50, intArrayOf(53, 57, 62, 65)),
        )

        fun hz(midi: Int) = 440f * 2f.pow((midi - 69) / 12f)
    }
}

/** Kilise orgu (Interstellar havası): borulu org akorları + arpej + saat tikleri + uzun katedral yankısı. iOS OrgSesi.swift'in eşi. */
class OrgSesi {
    companion object {
        const val ARPEJ_TEMPO = 96.0     // dörtlük/dk; arpej sekizlik çalar
        const val TIK_ARALIGI = 1.25     // s; filmde Miller gezegeninde her tik Dünya'da bir gün
        private const val TABLO = 2048
    }

    private val sr = 48000
    private val kare = 256

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    @Volatile var guc = 0f
    @Volatile var akorSirasi = 0
    @Volatile var arpejAcik = false
    @Volatile var saatAcik = false
    @Volatile private var calisiyor = false

    // Ses iş parçacığı yazar, ana iş parçacığı okur.
    @Volatile var gucSimdi = 0f; private set
    @Volatile var tikSayaci = 0; private set
    @Volatile var arpejSayaci = 0; private set

    // Dalga tabloları: principal (diyapazon) borusu ve flüt borusu.
    private val principal = tablo(floatArrayOf(1f, 0.5f, 0.32f, 0.22f, 0.14f, 0.1f, 0.07f, 0.05f))
    private val flut = tablo(floatArrayOf(1f, 0.08f, 0.22f, 0f, 0.06f))

    // Yalnız ses iş parçacığının durumu. İki banka × 14 boru (banka b, boru j → b·14 + j).
    private val bankaF = FloatArray(28)
    private val bankaA = FloatArray(28)
    private val bankaFaz = FloatArray(28)
    private var aktif = 0; private var karisim = 1f; private var sonAkor = -1
    private var genlik = 0f
    private var ciflemeZ = 0f; private val cifleme = Suzgec()
    private var arpF = 0f; private var arpZ = 0f; private var arpAtak = 0f; private var arpFaz = 0f; private var arpFaz2 = 0f
    private var tikZ = 0f; private var tikFaz1 = 0f; private var tikFaz2 = 0f
    private var ornek = 0L; private var sonArpAdim = -1L; private var sonTik = -1L
    private val yanki = Yanki(sr.toFloat(), uzunluk = 2f, geriBesleme = 0.92f)
    private var tohum = 0x3C6EF372

    private var iz: AudioTrack? = null
    private var isParcacigi: Thread? = null

    private fun tablo(harmonikler: FloatArray): FloatArray {
        val t = FloatArray(TABLO) { i ->
            val p = 2f * PI.toFloat() * i / TABLO
            var s = 0f
            harmonikler.forEachIndexed { k, a -> s += a * sin((k + 1) * p) }
            s
        }
        val tepe = t.maxOf { abs(it) }
        return FloatArray(TABLO) { t[it] / tepe }
    }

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

    private fun gurultu(): Float {
        tohum = tohum xor (tohum shl 13); tohum = tohum xor (tohum ushr 17); tohum = tohum xor (tohum shl 5)
        return (tohum.toUInt().toFloat() / UInt.MAX_VALUE.toFloat()) * 2f - 1f
    }

    /** Akorun boruları: 0–1 pedal (16', 8'), sonra her ses için 8', 4', 2'. */
    private fun bankaKur(b: Int, akor: OrgAkoru) {
        val o = b * 14
        val kok = OrgAkoru.hz(akor.bas)
        bankaF[o] = kok; bankaA[o] = 0.55f
        bankaF[o + 1] = kok * 2; bankaA[o + 1] = 0.3f
        akor.sesler.forEachIndexed { i, m ->
            val f = OrgAkoru.hz(m)
            bankaF[o + 2 + i * 3] = f; bankaA[o + 2 + i * 3] = 0.3f
            bankaF[o + 3 + i * 3] = f * 2; bankaA[o + 3 + i * 3] = 0.12f
            bankaF[o + 4 + i * 3] = f * 4; bankaA[o + 4 + i * 3] = 0.05f
        }
    }

    private fun oku(t: FloatArray, faz: Float): Float {
        val x = faz * TABLO
        val i = x.toInt(); val k = x - i
        return t[i and (TABLO - 1)] * (1 - k) + t[(i + 1) and (TABLO - 1)] * k
    }

    private fun uret(cikis: FloatArray) {
        val hedefGuc = ustelSes(guc); val sira = akorSirasi; val arpejVar = arpejAcik; val saatVar = saatAcik
        val akor = OrgAkoru.HEPSI[sira]
        if (sira != sonAkor) {
            // Yeni akor öbür bankaya kurulur, 0,6 s'de oraya geçilir; borular konuşurken kısa bir hava "çuf"u.
            if (sonAkor < 0) { bankaKur(aktif, akor); karisim = 1f } else {
                aktif = 1 - aktif
                bankaKur(aktif, akor)
                karisim = 0f
                ciflemeZ = 1f
            }
            sonAkor = sira
        }
        val dt = 1f / sr
        val ikiPi = (2 * PI).toFloat()
        val atak = 1f - exp(-dt / 0.4f); val birakma = 1f - exp(-dt / 1.5f)  // kabarma kutusu: yavaş açılır, daha yavaş kapanır
        val gecis = dt / 0.6f
        val ciflemeS = exp(-dt / 0.06f); val arpS = exp(-dt / 0.35f); val tikS = exp(-dt / 0.015f)
        val gc = tan(PI.toFloat() * 1500f / sr)
        val ornekBasinaArp = ARPEJ_TEMPO / 60 * 2 / sr
        val tikBasinaOrnek = TIK_ARALIGI * sr
        val desen = intArrayOf(0, 1, 2, 3, 2, 1)

        for (i in cikis.indices) {
            genlik += (hedefGuc - genlik) * (if (hedefGuc > genlik) atak else birakma)
            karisim = min(karisim + gecis, 1f)
            ciflemeZ *= ciflemeS

            // Akor boruları: iki banka arasında eşit güçlü geçiş.
            var ped = 0f
            val kA = sin(0.5f * PI.toFloat() * karisim); val kE = cos(0.5f * PI.toFloat() * karisim)
            for (b in 0 until 2) {
                val k = if (b == aktif) kA else kE
                if (k <= 0.001f) continue
                var toplam = 0f
                for (j in b * 14 until b * 14 + 14) {
                    var f = bankaFaz[j] + bankaF[j] * dt
                    f -= floor(f)
                    bankaFaz[j] = f
                    toplam += bankaA[j] * oku(principal, f)
                }
                ped += toplam * k
            }
            val gr = gurultu()
            var kuru = 0.32f * ped * genlik + 0.12f * cifleme.bant(gr, gc, 0.6f) * ciflemeZ * genlik

            // Arpej: sekizliklerle akorun sesleri bir oktav yukarıda (0-1-2-3-2-1), flüt borusu.
            if (arpejVar) {
                val adim = (ornek * ornekBasinaArp).toLong()
                if (adim != sonArpAdim) {
                    sonArpAdim = adim
                    arpF = OrgAkoru.hz(akor.sesler[desen[(adim % desen.size).toInt()]] + 12)
                    arpZ = 1f; arpAtak = 0f
                    arpejSayaci++
                }
            }
            if (arpZ > 0.001f) {
                arpZ *= arpS
                arpAtak = min(arpAtak + dt / 0.004f, 1f)
                arpFaz += arpF * dt; arpFaz -= floor(arpFaz)
                arpFaz2 += arpF * 2 * dt; arpFaz2 -= floor(arpFaz2)
                val ses = oku(flut, arpFaz) + 0.3f * oku(flut, arpFaz2)
                kuru += 0.3f * ses * arpZ * arpAtak * genlik.pow(0.7f)
            }

            // Saat: 1,25 s'de bir tahta tık; kabarmadan bağımsız.
            if (saatVar) {
                val tik = (ornek / tikBasinaOrnek).toLong()
                if (tik != sonTik) { sonTik = tik; tikZ = 1f; tikSayaci++ }
            }
            if (tikZ > 0.001f) {
                tikZ *= tikS
                tikFaz1 += 2400f * dt; tikFaz1 -= floor(tikFaz1)
                tikFaz2 += 3700f * dt; tikFaz2 -= floor(tikFaz2)
                kuru += 0.3f * (sin(ikiPi * tikFaz1) + 0.5f * sin(ikiPi * tikFaz2) + 0.6f * gr) * tikZ
            }

            ornek++
            val islak = yanki.isle(kuru)
            cikis[i] = tanh((kuru * 0.6f + islak * 0.7f) * 0.9f) * 0.9f
        }
        gucSimdi = genlik
    }
}
