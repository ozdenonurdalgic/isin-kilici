package com.ozden.isinkilici.org

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ozden.isinkilici.Titresim
import com.ozden.isinkilici.ortak.EgimSecici
import com.ozden.isinkilici.ortak.Nefes
import kotlin.math.sqrt

/**
 * Org modu (Interstellar havası): nefes (üfle/bas/salla) orgu kabartır, eğim akoru seçer; arpej ve saat tikleri
 * açılıp kapanır. Titreşim kabarmayla derinden akar, tiklerde tıklar. iOS Org.swift'in eşi.
 */
class Org(baglam: Context) : SensorEventListener {
    private val tercihler = baglam.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var akorSirasi by mutableIntStateOf(0); private set
    var arpejAcik by mutableStateOf(tercihler.getBoolean("orgArpej", false)); private set
    var saatAcik by mutableStateOf(tercihler.getBoolean("orgSaat", false)); private set
    /** Son tik ve akor değişimi anı (uptimeMillis; görüntüde nabız). */
    var tikZamani by mutableLongStateOf(0L); private set
    var akorZamani by mutableLongStateOf(0L); private set

    val nefes = Nefes(baglam, "orgNefes")
    val ses = OrgSesi()
    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val yercekimi = algilayicilar.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val titresim = Titresim(baglam)
    /** Eğim → akor: akor başına ≈16°; akorlar yavaş değişsin diye bekleme daha uzun. */
    private val egim = EgimSecici(OrgAkoru.HEPSI.size, beklemeMs = 200)
    private var sonTik = 0
    private var sonArpej = 0
    private var acik = false

    init {
        ses.arpejAcik = arpejAcik
        ses.saatAcik = saatAcik
        nefes.degisti = { if (acik) { durdur(); baslat() } }
    }

    val akorAdi get() = OrgAkoru.HEPSI[akorSirasi].ad

    fun arpejDegistir() {
        arpejAcik = !arpejAcik; ses.arpejAcik = arpejAcik
        tercihler.edit().putBoolean("orgArpej", arpejAcik).apply()
    }

    fun saatDegistir() {
        saatAcik = !saatAcik; ses.saatAcik = saatAcik
        tercihler.edit().putBoolean("orgSaat", saatAcik).apply()
    }

    fun baslat() {
        if (acik) return
        acik = true
        nefes.baslat()
        ses.baslat()
        listOfNotNull(jiroskop, yercekimi).forEach {
            runCatching { algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    fun durdur() {
        if (!acik) return
        acik = false
        algilayicilar.unregisterListener(this)
        ses.guc = 0f
        nefes.durdur()
        ses.durdur()
        titresim.surekli(0f)
    }

    override fun onSensorChanged(olay: SensorEvent) {
        val (x, y, z) = olay.values
        when (olay.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                ses.guc = nefes.guncelle(sqrt(x * x + y * y + z * z))
                titresimGuncelle()
            }
            Sensor.TYPE_GRAVITY -> egim.guncelle(y)?.let {
                akorSirasi = it
                ses.akorSirasi = it
                akorZamani = SystemClock.uptimeMillis()
                if (ses.gucSimdi > 0.05f) titresim.vurus(0.5f, sure = 60)
            }
        }
    }

    /** Titreşim: kabarmayla güçlenen derin akış; arpej notalarında hafif, tiklerde çıtır tık. */
    private fun titresimGuncelle() {
        if (ses.tikSayaci != sonTik) {
            sonTik = ses.tikSayaci
            titresim.vurus(0.45f, sure = 15)
            tikZamani = SystemClock.uptimeMillis()
            return
        }
        if (ses.arpejSayaci != sonArpej) {
            sonArpej = ses.arpejSayaci
            if (ses.gucSimdi > 0.05f) { titresim.vurus(0.25f + 0.45f * ses.gucSimdi, sure = 12); return }
        }
        titresim.surekli(minOf(1f, ses.gucSimdi * 0.8f))
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}
}
