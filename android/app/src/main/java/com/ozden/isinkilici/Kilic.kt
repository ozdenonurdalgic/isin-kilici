package com.ozden.isinkilici

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.ozden.isinkilici.duello.Duello
import kotlin.math.abs
import kotlin.math.sqrt

enum class KilicRengi(val renk: Color) {
    MAVI(Color(0.2f, 0.55f, 1f)),
    YESIL(Color(0.25f, 1f, 0.3f)),
    KIRMIZI(Color(1f, 0.12f, 0.08f)),
    MOR(Color(0.7f, 0.3f, 1f)),
}

/** Hareketi okur; ses, titreşim ve görüntüyü birlikte sürer. iOS Kilic.swift'in eşi. */
class Kilic(baglam: Context) : SensorEventListener {
    var acik by mutableStateOf(false); private set
    var hiz by mutableFloatStateOf(0f); private set
    /** Her çarpışmada artar; ekran parlamayı buna bakarak oynatır. */
    var carpismaSayaci by mutableIntStateOf(0); private set

    // Ayar sabitleri: telefonda denerken buradan inceltilir (iOS ile aynı birimler).
    private val hizEsigi = 0.6f          // rad/s; altı "durgun"
    private val hizAraligi = 7f          // rad/s; eşik + bu = tam hız
    private val carpismaIvmesi = 1.8f    // g
    private val carpismaSarsintisi = 1.5f // g; iki örnek arası ivme farkı
    private val carpismaAraligi = 300L   // ms

    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val ivmeOlcer = algilayicilar.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val ses = SesMotoru()
    private val titresim = Titresim(baglam)
    private val onceki = FloatArray(3)
    private var sonCarpisma = 0L

    val duello = Duello(baglam).also { it.carpismaGeldi = { carp(bildir = false) } }

    fun baslat() = ses.baslat()

    fun durdur() {
        kapat()
        duello.durdur()
        ses.durdur()
    }

    fun degistir() = if (acik) kapat() else ac()

    fun ac() {
        if (acik) return
        acik = true
        ses.ac(true)
        titresim.atesle()
        titresim.ugultuCal(true)
        listOfNotNull(jiroskop, ivmeOlcer).forEach { dinle(it) }
    }

    private fun dinle(algilayici: Sensor) {
        // İzin reddedilirse oyun hızına (≈50 Hz) düş; çökme.
        runCatching { algilayicilar.registerListener(this, algilayici, SensorManager.SENSOR_DELAY_FASTEST) }
            .onFailure { algilayicilar.registerListener(this, algilayici, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun kapat() {
        if (!acik) return
        acik = false
        algilayicilar.unregisterListener(this)
        ses.ac(false)
        ses.hizAyarla(0f)
        titresim.ugultuCal(false)
        titresim.sondur()
        hiz = 0f
    }

    override fun onSensorChanged(olay: SensorEvent) {
        val (x, y, z) = olay.values
        when (olay.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val w = sqrt(x * x + y * y + z * z)
                val h = ((w - hizEsigi) / hizAraligi).coerceIn(0f, 1f)
                ses.hizAyarla(h)
                titresim.guncelle(h)
                if (abs(h - hiz) > 0.02f) hiz = h
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val ax = x / SensorManager.GRAVITY_EARTH
                val ay = y / SensorManager.GRAVITY_EARTH
                val az = z / SensorManager.GRAVITY_EARTH
                val g = sqrt(ax * ax + ay * ay + az * az)
                val dx = ax - onceki[0]; val dy = ay - onceki[1]; val dz = az - onceki[2]
                val sarsinti = sqrt(dx * dx + dy * dy + dz * dz)
                onceki[0] = ax; onceki[1] = ay; onceki[2] = az
                val simdi = SystemClock.uptimeMillis()
                if (g > carpismaIvmesi && sarsinti > carpismaSarsintisi && simdi - sonCarpisma > carpismaAraligi) {
                    sonCarpisma = simdi
                    carp(bildir = true)
                }
            }
        }
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}

    private fun carp(bildir: Boolean) {
        if (!acik) return
        if (bildir) duello.carpismaBildir()
        ses.carp()
        titresim.carp()
        carpismaSayaci++
    }
}
