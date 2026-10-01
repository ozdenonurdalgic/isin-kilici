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
import com.ozden.isinkilici.ortak.EgimSecici
import com.ozden.isinkilici.ortak.Nefes
import kotlin.math.sqrt

/**
 * Ney modu: nefes (Nefes: üfle/bas/salla) neyi çalar, eğim perdeyi seçer (makam dizisinde),
 * ekrandaki bendire dokunmak düm/tek çalar; isteğe bağlı usûl döngüsü. iOS Ney.swift'in eşi.
 */
class Ney(baglam: Context) : SensorEventListener {
    /** Bendirde yayılan halka; x, y bendir içinde -1…1, zaman uptimeMillis. */
    class Halka(val x: Float, val y: Float, val dum: Boolean, val zaman: Long)

    var perdeSirasi by mutableIntStateOf(0); private set
    var makamSirasi by mutableIntStateOf(0); private set
    var usulSirasi by mutableIntStateOf(-1); private set
    var halkalar by mutableStateOf(listOf<Halka>()); private set

    val nefes = Nefes(baglam, "neyNefes")
    val ses = NeySesi(baglam)
    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val yercekimi = algilayicilar.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val titresim = Titresim(baglam)
    /** Eğim → perde: perde başına ≈12°, el titremesine karşı yumuşatmalı. */
    private val egim = EgimSecici(8)
    private var sonDum = 0
    private var sonTek = 0
    private var acik = false

    init { nefes.degisti = { if (acik) { durdur(); baslat() } } }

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
        ses.nefes = 0f
        nefes.durdur()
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
                ses.nefes = nefes.guncelle(sqrt(x * x + y * y + z * z))
                titresimGuncelle()
            }
            Sensor.TYPE_GRAVITY -> {
                // Android yerçekimini yukarı yönlü verir: üst kenar yukarı baktıkça y artar.
                egim.guncelle(y)?.let { perdeSirasi = it; notaGuncelle() }
            }
        }
    }

    /** Titreşim: nefesle birlikte yumuşak akış; usûl vuruşlarında tık. */
    private fun titresimGuncelle() {
        if (ses.usulDum != sonDum) { sonDum = ses.usulDum; titresim.vurus(0.7f, sure = 50); halkaEkle(0f, 0f, true); return }
        if (ses.usulTek != sonTek) { sonTek = ses.usulTek; titresim.vurus(0.3f, sure = 15); halkaEkle(0.75f, -0.3f, false); return }
        titresim.surekli(minOf(1f, nefes.deger * 0.75f * (0.8f + 0.2f * ses.titremeSimdi)))
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}
}
