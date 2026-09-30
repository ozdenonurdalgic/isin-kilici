package com.ozden.isinkilici.asa

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ozden.isinkilici.Titresim
import kotlin.math.abs
import kotlin.math.sqrt

sealed interface AsaEvre {
    data object Bos : AsaEvre
    data class Hazir(val buyu: Buyu) : AsaEvre
    /** baslangic: SystemClock.uptimeMillis */
    data class Etki(val buyu: Buyu, val baslangic: Long) : AsaEvre
}

/** Asa: büyü adı duyulunca (ya da çipe dokununca) hazır olur, beklenen hareket gelince büyü çıkar. iOS Asa.swift'in eşi. */
class Asa(private val baglam: Context) : SensorEventListener {
    var evre by mutableStateOf<AsaEvre>(AsaEvre.Bos); private set
    var isikAcik by mutableStateOf(false); private set
    /** Leviosa: tüyün yüksekliği (0 alt, 1 üst), asanın eğiminden. */
    var yukseklik by mutableFloatStateOf(0f); private set
    var duyulanMetin by mutableStateOf(""); private set
    var dinliyor by mutableStateOf(false); private set
    var dinlemeHatasi by mutableStateOf<String?>(null); private set
    /** Teşhis: tanıyıcının durumu (hizmet · dil · durum · seviye · son hata). */
    var dinlemeDurumu by mutableStateOf(""); private set

    // Ayar sabitleri: telefonda denerken buradan inceltilir (iOS ile aynı birimler).
    private val savurmaEsigi = 5f       // rad/s
    private val durtmeEsigi = 1.1f      // g; cihaz +Y (asa ucu) yönünde
    private val cekmeEsigi = 1.1f       // g; ters yönde
    private val dikEsigi = 0.9f         // yerçekiminin +Y payı; asa yukarı bakıyor
    private val dikSure = 400L          // ms
    private val hazirSure = 3000L       // ms
    private val hareketAraligi = 250L   // ms; büyü hazır olur olmaz kazara tetiklenmesin

    private val algilayicilar = baglam.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val jiroskop = algilayicilar.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val ivmeOlcer = algilayicilar.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val yercekimi = algilayicilar.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val kameralar = baglam.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val fenerKamerasi = runCatching {
        kameralar.cameraIdList.firstOrNull {
            kameralar.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    private val ses = AsaSesi()
    private val titresim = Titresim(baglam)
    private val dinleyici = BuyuDinleyici(baglam).also {
        it.duyuldu = { b -> hazirla(b) }
        it.metinGeldi = { m -> duyulanMetin = m }
        it.durumGeldi = { d -> dinlemeDurumu = d }
    }
    private val el = Handler(Looper.getMainLooper())
    private val tikGorevi = object : Runnable {
        override fun run() { tik(); el.postDelayed(this, 100) }
    }
    private var hazirZamani = 0L
    private var dikBaslangic = 0L
    private var donmeHizi = 0f
    private var egim = 0f
    private var acik = false

    /** `mikrofonIzni`: RECORD_AUDIO verildi mi (AnaEtkinlik sorar). */
    fun baslat(mikrofonIzni: Boolean) {
        if (acik) return
        acik = true
        ses.baslat()
        if (mikrofonIzni && dinleyici.kullanilabilir) {
            dinleyici.baslat()
            dinliyor = true
            dinlemeHatasi = null
        } else {
            dinliyor = false
            dinlemeHatasi = if (mikrofonIzni) "Konuşma tanıma bu telefonda yok — çiplere dokun"
                else "Mikrofon izni yok — çiplere dokun"
        }
        listOfNotNull(jiroskop, ivmeOlcer, yercekimi).forEach {
            runCatching { algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
                .onFailure { _ -> algilayicilar.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        el.post(tikGorevi)
    }

    fun durdur() {
        if (!acik) return
        acik = false
        algilayicilar.unregisterListener(this)
        el.removeCallbacks(tikGorevi)
        dinleyici.durdur()
        ses.durdur()
        fener(false)
        evre = AsaEvre.Bos
        dinliyor = false
    }

    /** Büyü adı duyuldu ya da çipe dokunuldu. */
    fun hazirla(b: Buyu) {
        if (!acik) return
        (evre as? AsaEvre.Etki)?.let { if (it.buyu == Buyu.PROTEGO) ses.kalkan(false) }
        if (b.hareket == BuyuHareketi.YOK) { cikar(b); return }
        evre = AsaEvre.Hazir(b)
        hazirZamani = SystemClock.uptimeMillis()
        dikBaslangic = 0L
        ses.hazir()
        titresim.hafif()
    }

    private fun tik() {
        val simdi = SystemClock.uptimeMillis()
        when (val e = evre) {
            is AsaEvre.Hazir -> if (simdi - hazirZamani > hazirSure) evre = AsaEvre.Bos
            is AsaEvre.Etki -> if (simdi - e.baslangic > e.buyu.etkiSuresi * 1000) {
                if (e.buyu == Buyu.PROTEGO) ses.kalkan(false)
                evre = AsaEvre.Bos
            }
            AsaEvre.Bos -> {}
        }
    }

    override fun onSensorChanged(olay: SensorEvent) {
        val (x, y, z) = olay.values
        when (olay.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> donmeHizi = sqrt(x * x + y * y + z * z)
            Sensor.TYPE_GRAVITY -> {
                // Android yerçekimini yukarı yönlü verir: asa ucu (+Y) yukarı baktıkça y artar.
                egim = (y / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                if ((evre as? AsaEvre.Etki)?.buyu == Buyu.LEVIOSA) {
                    val hedef = ((egim + 0.2f) / 1.1f).coerceIn(0f, 1f)
                    if (abs(hedef - yukseklik) > 0.01f) yukseklik = hedef
                }
            }
        }
        val b = (evre as? AsaEvre.Hazir)?.buyu ?: return
        val simdi = SystemClock.uptimeMillis()
        if (simdi - hazirZamani < hareketAraligi) return
        val ay = if (olay.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) y / SensorManager.GRAVITY_EARTH else 0f
        when (b.hareket) {
            BuyuHareketi.SAVUR -> {
                if (donmeHizi > savurmaEsigi) { cikar(b); return }
                if (b == Buyu.PROTEGO) {
                    if (egim > dikEsigi) {
                        if (dikBaslangic == 0L) dikBaslangic = simdi
                        else if (simdi - dikBaslangic > dikSure) cikar(b)
                    } else dikBaslangic = 0L
                }
            }
            BuyuHareketi.DURT -> if (ay > durtmeEsigi || donmeHizi > savurmaEsigi * 1.2f) cikar(b)
            BuyuHareketi.CEK -> if (ay < -cekmeEsigi) cikar(b)
            BuyuHareketi.YOK -> cikar(b)
        }
    }

    override fun onAccuracyChanged(algilayici: Sensor?, dogruluk: Int) {}

    private fun cikar(b: Buyu) {
        evre = AsaEvre.Etki(b, SystemClock.uptimeMillis())
        when (b) {
            Buyu.LUMOS -> { fener(true); ses.lumos(); titresim.hafif() }
            Buyu.NOX -> { fener(false); ses.nox(); titresim.hafif() }
            Buyu.EXPELLIARMUS -> { ses.isin(); titresim.carp() }
            Buyu.STUPEFY -> { ses.simsek(); titresim.carp() }
            Buyu.PROTEGO -> { ses.kalkan(true); titresim.kalkan() }
            Buyu.LEVIOSA -> { yukseklik = 0f; ses.lumos(); titresim.hafif() }
            Buyu.ACCIO -> { ses.accio(); titresim.hafif() }
        }
    }

    private fun fener(ac: Boolean) {
        isikAcik = ac
        val id = fenerKamerasi ?: return
        runCatching { kameralar.setTorchMode(id, ac) }
    }
}
