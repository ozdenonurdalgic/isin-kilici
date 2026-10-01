package com.ozden.isinkilici.ortak

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Nefesli/kabaran enstrümanların (ney, org) gücü nereden gelir. iOS NefesKaynagi'nın eşi. */
enum class NefesKaynagi(val ad: String, val ipucu: String) {
    UFLE("Üfle", "alttaki mikrofona üfle"),
    BAS("Bas", "bas ve yukarı kaydır: güçlenir, aşağı: azalır"),
    SALLA("Salla", "hafifçe salla"),
}

/**
 * Seçili kaynaktan 0–1 nefes üretir; mikrofonu açıp kapar, seviye çubuğu için ham ölçümü yayınlar. iOS Nefes'in eşi.
 * Sahibi her jiroskop örneğinde `guncelle` çağırır; yumuşatma örnek sıklığından bağımsızdır.
 */
class Nefes(private val baglam: Context, private val anahtar: String) {
    private val tercihler = baglam.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var kaynak by mutableStateOf(
        runCatching { NefesKaynagi.valueOf(tercihler.getString(anahtar, "UFLE")!!) }.getOrDefault(NefesKaynagi.UFLE))
        private set
    /** Seviye çubuğu: 0–1 nefes hedefi ve ham değer (dB ya da kaydırma). */
    var seviye by mutableFloatStateOf(0f); private set
    var olcum by mutableStateOf(""); private set
    var mikrofonHatasi by mutableStateOf<String?>(null); private set
    /** Basma modunda parmağın dokunduğu yerden yukarı kaydığı mesafe (dp, aşağı eksi); parmak kalkınca null. */
    @Volatile var kaydirma: Float? = null
    /** Kaynak değişince sahibi sesi yeniden kurar. */
    var degisti: (() -> Unit)? = null
    /** Mikrofon izni yoksa etkinlik ister; verilince modu yeniden başlatır. */
    var izinIste: (() -> Unit)? = null

    // Ayar sabitleri (iOS ile aynı birimler).
    private val sallaEsigi = 0.12f       // rad/s; altı "durgun"
    private val sallaAraligi = 1.3f      // rad/s; eşik + bu = tam nefes
    private val ufleEsigi = -52f         // dB; mikrofonda bunun altı "üflemiyor"
    private val ufleAraligi = 30f        // dB; eşik + bu = tam nefes
    private val kaydirmaAraligi = 220f   // dp; dokunulan yerden bu kadar yukarı = tam nefes

    private val mikrofon = MikrofonSeviyesi()
    private var mikrofonAcik = false
    var deger = 0f; private set
    private var sonZaman = 0L
    private var sonYayin = 0L

    fun sec(k: NefesKaynagi) {
        if (k == kaynak) return
        kaynak = k
        tercihler.edit().putString(anahtar, k.name).apply()
        degisti?.invoke()
    }

    fun baslat() {
        mikrofonHatasi = null
        deger = 0f
        sonZaman = 0L
        mikrofonAcik = false
        if (kaynak != NefesKaynagi.UFLE) return
        if (ContextCompat.checkSelfPermission(baglam, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            mikrofonHatasi = "Mikrofon izni yok — izin ver ya da Bas/Salla seç"
            izinIste?.invoke()
            return
        }
        mikrofonAcik = mikrofon.baslat()
        if (!mikrofonAcik) mikrofonHatasi = "Mikrofon açılamadı"
    }

    fun durdur() {
        mikrofon.durdur()
        mikrofonAcik = false
        deger = 0f
    }

    /** `donmeHizi`: telefonun dönme hızı (rad/s). Yumuşatılmış nefesi döndürür. */
    fun guncelle(donmeHizi: Float): Float {
        val simdi = SystemClock.uptimeMillis()
        val dt = if (sonZaman == 0L) 0.01f else ((simdi - sonZaman) / 1000f).coerceIn(0.001f, 0.1f)
        sonZaman = simdi
        var yazi = ""
        val hedef: Float
        val yumusatma100: Float  // 100 Hz'deki adım payı (iOS ile aynı)
        when (kaynak) {
            NefesKaynagi.UFLE -> {
                val db = mikrofon.db
                hedef = if (mikrofonAcik) ((db - ufleEsigi) / ufleAraligi).coerceIn(0f, 1f) else 0f
                yumusatma100 = 0.25f
                if (mikrofonAcik) yazi = "%.0f dB".format(db)
            }
            NefesKaynagi.BAS -> {
                val k = kaydirma
                hedef = if (k != null) (k / kaydirmaAraligi).coerceIn(0f, 1f) else 0f
                if (k != null) yazi = "↑ %.0f dp".format(max(k, 0f))
                yumusatma100 = 0.2f
            }
            NefesKaynagi.SALLA -> {
                hedef = ((donmeHizi - sallaEsigi) / sallaAraligi).coerceIn(0f, 1f)
                yumusatma100 = 0.08f  // ani kıpırtılar nefesi kesmesin
            }
        }
        val pay = 1f - (1f - yumusatma100).pow(dt * 100f)
        deger += (hedef - deger) * pay
        if (simdi - sonYayin > 50) { sonYayin = simdi; seviye = hedef; olcum = yazi }
        return deger
    }
}

/**
 * Mikrofonun 200 Hz altındaki seviyesi (dBFS). Üfleme orada güçlü rüzgâr uğultusu yapar; telefon hoparlörü
 * o kadar pes ses veremediği için çalan enstrümanın kendi sesi buraya pek girmez. VOICE_RECOGNITION kaynağı
 * otomatik kazanç ve gürültü bastırmayı kapatır (üfleme silinmesin). iOS MikrofonSeviyesi'nin eşi.
 */
class MikrofonSeviyesi {
    @Volatile var db = -100f; private set
    @Volatile private var calisiyor = false
    private var kayit: AudioRecord? = null
    private var isParcacigi: Thread? = null

    @SuppressLint("MissingPermission")  // izin Nefes.baslat'ta denetlenir
    fun baslat(): Boolean {
        if (calisiyor) return true
        val sr = 44100
        val enAz = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val k = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sr, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(enAz, 4096))
        }.getOrNull() ?: return false
        if (k.state != AudioRecord.STATE_INITIALIZED) { k.release(); return false }
        kayit = k
        calisiyor = true
        k.startRecording()
        val kat = 1f - exp(-2f * PI.toFloat() * 200f / sr)
        isParcacigi = Thread {
            val tampon = ShortArray(512)
            var a1 = 0f; var a2 = 0f
            while (calisiyor) {
                val n = k.read(tampon, 0, tampon.size)
                if (n <= 0) continue
                var toplam = 0f
                for (i in 0 until n) {
                    a1 += (tampon[i] / 32768f - a1) * kat
                    a2 += (a1 - a2) * kat
                    toplam += a2 * a2
                }
                db = 10f * log10(max(toplam / n, 1e-10f))
            }
        }.apply { start() }
        return true
    }

    fun durdur() {
        calisiyor = false
        isParcacigi?.join(200)
        kayit?.run { runCatching { stop() }; release() }
        kayit = null
        db = -100f
    }
}

/**
 * Eğimden sıra seçer (perde, akor): açı yumuşatılır, sınırda pay bırakılır, yeni sıra bir süre sabit kalınca
 * geçilir. El titremesi seçimi oynatmasın diye. iOS EgimSecici'nin eşi.
 */
class EgimSecici(private val sayi: Int, private val beklemeMs: Long = 120) {
    private val aciAlt = -15f            // derece; telefonun üst kenarı bu açıdayken ilk sıra
    private val aciUst = 80f             // derece; son sıra
    private val yumusatma100 = 0.08f     // 100 Hz'deki adım payı (τ ≈ 0,12 s)
    private val tutma = 0.35f            // sınırda pay (sıra genişliği oranı)
    var sira = 0; private set
    private var aci = Float.NaN
    private var aday = 0
    private var adayZamani = 0L
    private var sonZaman = 0L

    /** `yukariYercekimiY`: Android yerçekiminin y'si (m/s², üst kenar yukarı baktıkça +9,81). Sıra değiştiyse yenisi. */
    fun guncelle(yukariYercekimiY: Float): Int? {
        val simdi = SystemClock.uptimeMillis()
        val dt = if (sonZaman == 0L) 0.01f else ((simdi - sonZaman) / 1000f).coerceIn(0.001f, 0.1f)
        sonZaman = simdi
        val ham = Math.toDegrees(asin((yukariYercekimiY / 9.81f).coerceIn(-1f, 1f).toDouble())).toFloat()
        val pay = 1f - (1f - yumusatma100).pow(dt * 100f)
        aci = if (aci.isNaN()) ham else aci + (ham - aci) * pay
        val konum = (aci - aciAlt) / (aciUst - aciAlt) * sayi
        var yeni = sira
        if (konum < sira - tutma || konum > sira + 1 + tutma) yeni = konum.toInt().coerceIn(0, sayi - 1)
        when {
            yeni == sira -> aday = sira
            yeni != aday -> { aday = yeni; adayZamani = simdi }
            simdi - adayZamani > beklemeMs -> { sira = yeni; return yeni }
        }
        return null
    }
}
