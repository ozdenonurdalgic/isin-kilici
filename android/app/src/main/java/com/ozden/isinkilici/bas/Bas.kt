package com.ozden.isinkilici.bas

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
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sqrt

/**
 * Bas modu: telefonu salladıkça wobble bas çalar. iOS Bas.swift'in eşi.
 * Eğim = süzgeç parlaklığı, bilek çevirme = nota, savurma hızı = ses + wobble hızı, sert vuruş = drop.
 */
class Bas(baglam: Context) : SensorEventListener {
    var notaSirasi by mutableIntStateOf(0); private set
    var davulAcik by mutableStateOf(false); private set
    var dropSayaci by mutableIntStateOf(0); private set

    // Ayar sabitleri: telefonda denerken buradan inceltilir (iOS ile aynı birimler).
    private val hizEsigi = 0.6f          // rad/s; altı "durgun"
    private val hizAraligi = 7f          // rad/s; eşik + bu = tam hız
    private val dropIvmesi = 2f          // g
    private val dropAraligi = 100L       // ms; hızlı ritimde art arda vuruşlar kaçmasın
    private val cevirmeAraligi = 55.0    // derece; sola-sağa bu kadar çevirince notalar biter

    val ses = BasSesi()
    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val ivmeOlcer = algilayicilar.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val yercekimi = algilayicilar.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val titresim = Titresim(baglam)
    private var sonDrop = 0L
    private var dropTepe = 0f            // eşiği geçen vuruşun en yüksek ivmesi; 0 = beklemede, eksi = kurulmayı bekliyor
    private var sonKick = 0
    private var sonSnare = 0
    private var acik = false

    val notaAdi get() = BasSesi.NOTALAR[notaSirasi].first

    fun davulDegistir() { davulAcik = !davulAcik; ses.davulAcik = davulAcik }

    fun baslat() {
        if (acik) return
        acik = true
        ses.baslat()
        listOfNotNull(jiroskop, ivmeOlcer, yercekimi).forEach {
            runCatching { algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
                .onFailure { _ -> algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    fun durdur() {
        if (!acik) return
        acik = false
        algilayicilar.unregisterListener(this)
        ses.hiz = 0f
        ses.durdur()
        titresim.dalga(0, 0f)
    }

    override fun onSensorChanged(olay: SensorEvent) {
        val (x, y, z) = olay.values
        when (olay.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val w = sqrt(x * x + y * y + z * z)
                ses.hiz = ((w - hizEsigi) / hizAraligi).coerceIn(0f, 1f)
                titresimGuncelle()
            }
            Sensor.TYPE_GRAVITY -> {
                // Android yerçekimini yukarı yönlü verir (iOS'un tersi): asa ucu yukarı → y artar,
                // sağ kenar aşağı inince x eksiye gider.
                val gy = (y / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                val gx = (-x / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                ses.parlaklik = ((gy + 1) / 2).coerceIn(0f, 1f)
                val cevirme = asin(gx.toDouble()) * 180 / PI
                val adim = 2 * cevirmeAraligi / BasSesi.NOTALAR.size
                val sira = ((cevirme + cevirmeAraligi) / adim).toInt().coerceIn(0, BasSesi.NOTALAR.size - 1)
                if (sira != notaSirasi) notaSirasi = sira
                ses.notaHz = BasSesi.NOTALAR[sira].second
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val ax = x / SensorManager.GRAVITY_EARTH
                val ay = y / SensorManager.GRAVITY_EARTH
                val az = z / SensorManager.GRAVITY_EARTH
                val g = sqrt(ax * ax + ay * ay + az * az)
                // Vuruş tepesinde bir kez: eşiği geçince tepe izlenir, ivme düşmeye başlayınca drop çalar;
                // ivme tepenin yarısının altına inince sıradaki vuruşa kurulur.
                if (dropTepe >= 0f && g > dropIvmesi) dropTepe = maxOf(dropTepe, g)
                if (dropTepe > 0f && g < dropTepe * 0.8f) {
                    val simdi = SystemClock.uptimeMillis()
                    if (simdi - sonDrop > dropAraligi) {
                        sonDrop = simdi
                        ses.drop()
                        dropSayaci++
                        titresim.carp()
                        titresim.dalgaYenile()
                    }
                    dropTepe = -dropTepe
                }
                if (dropTepe < 0f && g < maxOf(1f, -dropTepe * 0.5f)) dropTepe = 0f
            }
        }
    }

    /** Titreşim: wobble hızında atan dalga, gücü sesle; kick/snare'de tık. */
    private fun titresimGuncelle() {
        if (ses.kickSayaci != sonKick) { sonKick = ses.kickSayaci; titresim.vurus(1f); return }
        if (ses.snareSayaci != sonSnare) { sonSnare = ses.snareSayaci; titresim.vurus(0.6f); return }
        val periyot = (1000f / BasSesi.lfoHizi(ses.hiz, davulAcik)).toLong()
        titresim.dalga(periyot, ses.sesSimdi)
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}
}
