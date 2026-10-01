package com.ozden.isinkilici.ney

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ozden.isinkilici.Titresim
import kotlin.math.asin
import kotlin.math.sqrt

/**
 * Ney modu: telefonu yavaşça sallamak nefes verir, eğim perdeyi seçer (makam dizisinde),
 * ekrandaki bendire dokunmak düm/tek çalar; isteğe bağlı usûl döngüsü. iOS Ney.swift'in eşi.
 */
class Ney(baglam: Context) : SensorEventListener {
    /** Bendirde yayılan halka; x, y bendir içinde -1…1, zaman uptimeMillis. */
    class Halka(val x: Float, val y: Float, val dum: Boolean, val zaman: Long)

    var perdeSirasi by mutableIntStateOf(0); private set
    var makamSirasi by mutableIntStateOf(0); private set
    var usulSirasi by mutableIntStateOf(-1); private set
    var halkalar by mutableStateOf(listOf<Halka>()); private set
    /** Ekrana parmak basılıyken de nefes verilir (hareketsiz çalmak için). */
    var dokunuyor = false

    // Ayar sabitleri: telefonda denerken buradan inceltilir (iOS ile aynı birimler).
    private val nefesEsigi = 0.12f       // rad/s; altı "durgun"
    private val nefesAraligi = 1.3f      // rad/s; eşik + bu = tam nefes (sakin salınım yeter)
    private val aciAlt = -15f            // derece; telefonun üst kenarı bu açıdayken en pes perde
    private val aciUst = 80f             // derece; en tiz perde (8 perde → perde başına ≈12°)
    private val aciYumusatma = 0.15f     // ≈50 Hz'de; el titremesi perdeyi oynatmasın (τ ≈ 0,12 s)
    private val perdeTutma = 0.35f       // perde sınırında pay (perde genişliği oranı, ≈4°)
    private val perdeBekleme = 120L      // ms; yeni perde bu kadar sabit kalınca geçilir

    val ses = NeySesi(baglam)
    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val yercekimi = algilayicilar.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val titresim = Titresim(baglam)
    private var nefes = 0f
    private var sonDum = 0
    private var sonTek = 0
    private var acik = false
    private var aci = Float.NaN
    private var adayPerde = 0
    private var adayZamani = 0L

    val makam get() = Makam.HEPSI[makamSirasi]
    val perdeAdi get() = makam.perdeler[perdeSirasi]
    val usulAdi get() = if (usulSirasi >= 0) Usul.HEPSI[usulSirasi].ad else "kapalı"

    fun makamDegistir() { makamSirasi = (makamSirasi + 1) % Makam.HEPSI.size; notaGuncelle() }
    fun usulDegistir() {
        usulSirasi = if (usulSirasi + 1 < Usul.HEPSI.size) usulSirasi + 1 else -1
        ses.usul = if (usulSirasi >= 0) Usul.HEPSI[usulSirasi] else null
    }

    fun baslat() {
        if (acik) return
        acik = true
        notaGuncelle()
        ses.baslat()
        listOfNotNull(jiroskop, yercekimi).forEach {
            runCatching { algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    fun durdur() {
        if (!acik) return
        acik = false
        algilayicilar.unregisterListener(this)
        ses.nefes = 0f
        ses.durdur()
        titresim.surekli(0f)
    }

    /** Bendire dokunuş; x, y bendirin içinde -1…1 (merkez 0). Ortası düm, kenarı tek. */
    fun bendir(x: Float, y: Float) {
        val r = sqrt(x * x + y * y)
        if (r > 1.05f) return
        val dum = r < 0.55f
        if (dum) { ses.dum(1f); titresim.vurus(1f, sure = 60) } else { ses.tek(0.9f); titresim.vurus(0.5f, sure = 18) }
        halkaEkle(x, y, dum)
    }

    private fun halkaEkle(x: Float, y: Float, dum: Boolean) {
        val simdi = SystemClock.uptimeMillis()
        halkalar = halkalar.filter { simdi - it.zaman < 800 } + Halka(x, y, dum, simdi)
    }

    private fun notaGuncelle() { ses.notaHz = makam.hz(perdeSirasi) }

    override fun onSensorChanged(olay: SensorEvent) {
        val (x, y, z) = olay.values
        when (olay.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val w = sqrt(x * x + y * y + z * z)
                val hedef = maxOf(((w - nefesEsigi) / nefesAraligi).coerceIn(0f, 1f), if (dokunuyor) 0.6f else 0f)
                nefes += (hedef - nefes) * 0.08f  // ani kıpırtılar nefesi kesmesin
                ses.nefes = nefes
                titresimGuncelle()
            }
            Sensor.TYPE_GRAVITY -> {
                // Android yerçekimini yukarı yönlü verir: üst kenar yukarı baktıkça y artar; açıya çevrilip yumuşatılır.
                val hamAci = Math.toDegrees(asin((y / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f).toDouble())).toFloat()
                aci = if (aci.isNaN()) hamAci else aci + (hamAci - aci) * aciYumusatma
                val sayi = makam.komalar.size
                val konum = (aci - aciAlt) / (aciUst - aciAlt) * sayi
                var yeni = perdeSirasi
                if (konum < perdeSirasi - perdeTutma || konum > perdeSirasi + 1 + perdeTutma) {
                    yeni = konum.toInt().coerceIn(0, sayi - 1)
                }
                val simdi = SystemClock.uptimeMillis()
                when {
                    yeni == perdeSirasi -> adayPerde = perdeSirasi
                    yeni != adayPerde -> { adayPerde = yeni; adayZamani = simdi }
                    simdi - adayZamani > perdeBekleme -> { perdeSirasi = yeni; notaGuncelle() }
                }
            }
        }
    }

    /** Titreşim: nefesle birlikte yumuşak akış; usûl vuruşlarında tık. */
    private fun titresimGuncelle() {
        if (ses.usulDum != sonDum) { sonDum = ses.usulDum; titresim.vurus(0.7f, sure = 50); halkaEkle(0f, 0f, true); return }
        if (ses.usulTek != sonTek) { sonTek = ses.usulTek; titresim.vurus(0.3f, sure = 15); halkaEkle(0.75f, -0.3f, false); return }
        titresim.surekli(nefes * 0.32f * (0.85f + 0.15f * ses.titremeSimdi))
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}
}
