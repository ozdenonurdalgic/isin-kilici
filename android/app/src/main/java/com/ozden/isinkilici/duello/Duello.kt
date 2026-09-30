package com.ozden.isinkilici.duello

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val PING: Byte = 0x02
private const val PONG: Byte = 0x03
private const val CARPISMA: Byte = 0x10
private const val POZ: Byte = 0x20
private const val SAYIM: Byte = 0x21
private const val HAZIR: Byte = 0x22
private const val ISABET: Byte = 0x23
private const val BITTI: Byte = 0x24
private const val NISAN: Byte = 0x25
private const val KALIBRE: Byte = 0x26

sealed interface Evre {
    data object Bekliyor : Evre
    data class Sayim(val kalan: Int) : Evre
    data object Oyun : Evre
    data class Bitti(val kazandim: Boolean) : Evre
    /** Bu telefon kamerayla rakibin kılıcını izliyor. */
    data object NisanIzliyor : Evre
    /** Rakip bu kılıcı kamerasında izliyor; kilitli = rakip kalibre etti, POZ akıyor. */
    data class NisanKilic(val kilitli: Boolean) : Evre
}

/**
 * Karşı telefonla bağlantı, geri sayım + kalibrasyon, poz gönderimi. iOS Duello.swift'in eşi (PROTOKOL.md).
 * Hakem iPhone'dur: Android yalnız bıçak yönünü yollar, çarpışma/isabet/bitiş kararlarını alır.
 */
class Duello(baglam: Context) {
    companion object { const val TAM_CAN = 5 }

    var aktif by mutableStateOf(false); private set
    var bagli by mutableStateOf(false); private set
    var gecikme by mutableStateOf<Int?>(null); private set
    var hata by mutableStateOf<String?>(null); private set
    var evre by mutableStateOf<Evre>(Evre.Bekliyor); private set
    var benimCan by mutableIntStateOf(TAM_CAN); private set
    var rakipCan by mutableIntStateOf(TAM_CAN); private set
    var teshis by mutableStateOf(""); private set

    var carpismaGeldi: (() -> Unit)? = null
    var isabetGeldi: ((bana: Boolean) -> Unit)? = null
    var kilicAc: (() -> Unit)? = null
    /** Seçili renk sırası (KilicRengi.ordinal); POZ ile iPhone'a gider, nişanda bıçak bu renkte çizilir. */
    var renkSirasi = 0
    /** Rakibin renk sırası (POZ'dan). */
    var rakipRenk by mutableIntStateOf(0); private set
    /** Her POZ'da rakibin arena çerçevesindeki bıçak yönü [x, y, z] (kamera görünümü çizer). */
    var pozGeldi: ((DoubleArray) -> Unit)? = null
    /** Geri sayım sıfırı: kamera görünümü rakibin elini o an sabitler. */
    var kalibreOldu: (() -> Unit)? = null

    private val ag = AgIstemci(baglam)
    private val ana = Handler(Looper.getMainLooper())
    private var sira = 0
    private var sonAlinan = 0L
    private val gorulenSiralar = ArrayDeque<Byte>()
    private val tikGorevi = object : Runnable {
        override fun run() { tik(); ana.postDelayed(this, 1000) }
    }

    private var kalibreAci: Double? = null
    private val sonYerel = doubleArrayOf(0.0, 1.0, 0.0)
    private var sonPoz = 0L
    private var sonTeshis = 0L

    init {
        ag.alindi = { al(it) }
        ag.hataOldu = { hata = it }
    }

    val oyunda get() = evre == Evre.Oyun

    val durumMetni: String
        get() = hata ?: when {
            !bagli -> "iPhone aranıyor… (aynı Wi-Fi)"
            gecikme != null -> "Bağlandı · gecikme ≈ $gecikme ms"
            else -> "Bağlandı"
        }

    fun degistir() = if (aktif) durdur() else baslat()

    fun baslat() {
        if (aktif) return
        aktif = true
        hata = null
        ag.baslat()
        ana.post(tikGorevi)
    }

    fun durdur() {
        if (!aktif) return
        aktif = false
        ana.removeCallbacks(tikGorevi)
        ag.durdur()
        bagli = false
        gecikme = null
        oyunuBirak()
    }

    /** "Başla" / "Rövanş": hakeme haber verir; geri sayımı hakem başlatır. */
    fun basla() {
        if (bagli) gonderGuvenli(HAZIR)
    }

    /** Nişan: bu telefonun kamerasında rakibin kılıcı. Rakip kılıcını açar, Kilitle'de kalibre olur. */
    fun nisanBaslat() {
        if (!bagli || !bosta) return
        ana.removeCallbacks(sayimGorevi)
        evre = Evre.NisanIzliyor
        gonderGuvenli(NISAN, byteArrayOf(1))
    }

    fun nisanBitir() {
        if (evre != Evre.NisanIzliyor) return
        gonderGuvenli(NISAN, byteArrayOf(0))
        oyunuBirak()
    }

    /** Rakibi kilitlediğimiz an rakip yatay açısını sıfırlar. */
    fun kilitle() {
        if (evre == Evre.NisanIzliyor) gonderGuvenli(KALIBRE)
    }

    /** Sonuç ekranından çık. */
    fun sonucuKapat() {
        if (evre is Evre.Bitti) evre = Evre.Bekliyor
    }

    private val bosta get() = evre == Evre.Bekliyor || evre is Evre.Bitti

    /** Düello dışında yerel ivme çarpışması öbür telefona aynalanır. */
    fun carpismaBildir() {
        if (bagli && !oyunda) gonder(CARPISMA)
    }

    /** Kılıçtan her hareket örneği: [x, y, z] telefonun üst kenarının (bıçağın) kendi dünyasındaki yönü. */
    fun hareket(x: Double, y: Double, z: Double, hiz: Float) {
        sonYerel[0] = x; sonYerel[1] = y; sonYerel[2] = z
        val aci = kalibreAci ?: return
        if (!oyunda && (evre as? Evre.NisanKilic)?.kilitli != true) return
        val c = cos(aci); val s = sin(aci)
        val ax = c * x - s * y; val ay = s * x + c * y
        val simdi = SystemClock.uptimeMillis()
        if (simdi - sonPoz >= 15) {  // ≈60 Hz
            sonPoz = simdi
            val veri = kisa(ax) + kisa(ay) + kisa(z) +
                byteArrayOf((hiz * 255).roundToInt().coerceIn(0, 255).toByte(), renkSirasi.toByte())
            gonder(POZ, veri)
        }
        if (simdi - sonTeshis > 100) {
            sonTeshis = simdi
            teshis = "yön %.2f %.2f %.2f".format(ax, ay, z)
        }
    }

    private fun sayimBaslat() {
        kilicAc?.invoke()
        benimCan = TAM_CAN
        rakipCan = TAM_CAN
        kalibreAci = null
        evre = Evre.Sayim(3)
        ana.removeCallbacks(sayimGorevi)
        ana.postDelayed(sayimGorevi, 1000)
    }

    private val sayimGorevi = object : Runnable {
        override fun run() {
            val e = evre as? Evre.Sayim ?: return
            if (e.kalan > 1) { evre = Evre.Sayim(e.kalan - 1); ana.postDelayed(this, 1000); return }
            kalibreEt()
            evre = Evre.Oyun
            kalibreOldu?.invoke()
        }
    }

    /** Kılıç şu an rakibe doğrultulmuş kabul edilir; Android rakibe −Y yönünde bakar. */
    private fun kalibreEt() {
        kalibreAci = -PI / 2 - atan2(sonYerel[1], sonYerel[0])
    }

    private fun oyunuBirak() {
        ana.removeCallbacks(sayimGorevi)
        evre = Evre.Bekliyor
        teshis = ""
    }

    private fun ms() = SystemClock.uptimeMillis().toInt()

    private fun tik() {
        if (bagli && SystemClock.uptimeMillis() - sonAlinan > 3000) {
            bagli = false
            gecikme = null
            oyunuBirak()
            ag.yenidenKesfet()
        }
        // iPhone ancak ilk paketimizle bizi tanır; bağlantıyı PING başlatır.
        if (ag.hedefVar) gonder(PING, bayt(ms()))
    }

    private fun gonder(tur: Byte, veri: ByteArray = ByteArray(0)) {
        sira = (sira + 1) and 0xFF
        ag.gonder(byteArrayOf(tur, sira.toByte()) + veri)
    }

    /** Önemli olaylar UDP kaybına karşı aynı sırayla üç kez gider; alan taraf tekrarı atar. */
    private fun gonderGuvenli(tur: Byte, veri: ByteArray = ByteArray(0)) {
        sira = (sira + 1) and 0xFF
        val paket = byteArrayOf(tur, sira.toByte()) + veri
        repeat(3) { i -> ana.postDelayed({ ag.gonder(paket) }, 30L * i) }
    }

    private fun al(b: ByteArray) {
        if (b.size < 2) return
        sonAlinan = SystemClock.uptimeMillis()
        if (!bagli) { bagli = true; hata = null }
        val veri = b.copyOfRange(2, b.size)
        when (b[0]) {
            PING -> gonder(PONG, veri)
            PONG -> if (veri.size == 4) gecikme = (ms() - sayi(veri)) / 2
            CARPISMA -> if (yeni(b[1])) carpismaGeldi?.invoke()
            POZ -> if (veri.size >= 7) {
                val v = doubleArrayOf(int16(veri, 0) / 32767.0, int16(veri, 2) / 32767.0, int16(veri, 4) / 32767.0)
                if (veri.size >= 8) rakipRenk = veri[7].toInt()
                pozGeldi?.invoke(v)
            }
            SAYIM -> if (yeni(b[1]) && bosta) sayimBaslat()
            ISABET -> if (yeni(b[1]) && veri.size == 3) {
                val bana = veri[0].toInt() == 1
                rakipCan = veri[1].toInt()
                benimCan = veri[2].toInt()
                isabetGeldi?.invoke(bana)
            }
            BITTI -> if (yeni(b[1]) && veri.isNotEmpty()) evre = Evre.Bitti(kazandim = veri[0].toInt() == 1)
            NISAN -> if (yeni(b[1]) && veri.isNotEmpty()) {
                if (veri[0].toInt() == 1 && bosta) {
                    ana.removeCallbacks(sayimGorevi)
                    kilicAc?.invoke()
                    kalibreAci = null
                    evre = Evre.NisanKilic(kilitli = false)
                } else if (veri[0].toInt() == 0 && evre is Evre.NisanKilic) {
                    oyunuBirak()
                }
            }
            KALIBRE -> if (yeni(b[1]) && evre is Evre.NisanKilic) {
                kalibreEt()
                evre = Evre.NisanKilic(kilitli = true)
            }
        }
    }

    private fun yeni(s: Byte): Boolean {
        if (s in gorulenSiralar) return false
        gorulenSiralar.addLast(s)
        if (gorulenSiralar.size > 16) gorulenSiralar.removeFirst()
        return true
    }

    private fun int16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)).toShort().toInt()

    private fun kisa(v: Double): ByteArray {
        val k = (v.coerceIn(-1.0, 1.0) * 32767).roundToInt()
        return byteArrayOf(k.toByte(), (k shr 8).toByte())
    }

    private fun bayt(s: Int) = ByteArray(4) { (s ushr (8 * it)).toByte() }
    private fun sayi(b: ByteArray) = (0..3).fold(0) { t, i -> t or ((b[i].toInt() and 0xFF) shl (8 * i)) }
}
