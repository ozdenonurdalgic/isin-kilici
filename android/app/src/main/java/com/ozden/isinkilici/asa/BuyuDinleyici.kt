package com.ozden.isinkilici.asa

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Mikrofonu sürekli dinler, büyü adı duyunca `duyuldu` çağrılır. iOS BuyuDinleyici.swift'in eşi.
 * SpeechRecognizer tek cümle dinler; her sonuçta/hatada yeniden başlatılır. Ana iş parçacığında çalışır.
 */
class BuyuDinleyici(private val baglam: Context) : RecognitionListener {
    var duyuldu: ((Buyu) -> Unit)? = null
    /** Teşhis: tanıyıcının son yazdığı metin. */
    var metinGeldi: ((String) -> Unit)? = null
    /** Teşhis: hizmet, dil, durum, mikrofon seviyesi, son hata. */
    var durumGeldi: ((String) -> Unit)? = null

    private val el = Handler(Looper.getMainLooper())
    private val ses = baglam.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tanici: SpeechRecognizer? = null
    private var calisiyor = false
    private var sessizlestirildi = false

    // Önce İngilizce; telefonda yoksa telefonun dili (Türkçe tanıyıcı da "lumos"u yakın yazar).
    private val diller = listOf("en-US", "tr-TR")
    private var dilSirasi = 0
    private var durum = ""
    private var sonHata = ""
    private var seviye = 0
    private var ardisikHata = 0

    /** Google'ın tanıma hizmeti varsa o (Tecno'nun varsayılanı güvenilmez), yoksa sistemin varsayılanı. */
    private val hizmet: ComponentName? by lazy {
        val hizmetler = baglam.packageManager.queryIntentServices(
            Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.MATCH_ALL)
        hizmetler.map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .let { liste -> liste.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }
                ?: liste.firstOrNull { it.packageName.startsWith("com.google") } }
    }

    val kullanilabilir get() = hizmet != null || SpeechRecognizer.isRecognitionAvailable(baglam)

    fun baslat() {
        if (calisiyor || !kullanilabilir) return
        calisiyor = true
        ardisikHata = 0
        sesleriKis(true)
        yeniTanici()
        dinle()
    }

    fun durdur() {
        calisiyor = false
        el.removeCallbacksAndMessages(null)
        tanici?.run { cancel(); destroy() }
        tanici = null
        sesleriKis(false)
    }

    private fun yeniTanici() {
        tanici?.run { cancel(); destroy() }
        tanici = (hizmet?.let { SpeechRecognizer.createSpeechRecognizer(baglam, it) }
            ?: SpeechRecognizer.createSpeechRecognizer(baglam)).also { it.setRecognitionListener(this) }
    }

    /** Her yeniden başlamada çalan "bip" sistem/bildirim akışından gelir; dinlerken kısılır. */
    private fun sesleriKis(kis: Boolean) {
        if (kis == sessizlestirildi) return
        sessizlestirildi = kis
        val yon = if (kis) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (akis in listOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)) {
            runCatching { ses.adjustStreamVolume(akis, yon, 0) }
        }
    }

    private fun bildir() {
        val ad = hizmet?.packageName?.substringAfterLast('.') ?: "varsayılan"
        val cubuk = "▮".repeat(seviye) + "▯".repeat(5 - seviye)
        durumGeldi?.invoke("$ad · ${diller[dilSirasi]} · $durum $cubuk${if (sonHata.isNotEmpty()) " · $sonHata" else ""}")
    }

    private fun dinle() {
        if (!calisiyor) return
        val dil = diller[dilSirasi]
        val niyet = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, dil)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, dil)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, baglam.packageName)
            if (Build.VERSION.SDK_INT >= 33) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS,
                    ArrayList(Buyu.entries.map { it.ad } + listOf("Wingardium", "Leviosa")))
            }
        }
        durum = "başlıyor"; bildir()
        runCatching { tanici?.startListening(niyet) }.onFailure { sonHata = it.javaClass.simpleName; bildir() }
    }

    private fun yeniden(gecikme: Long = 0, sifirdan: Boolean = false) {
        el.removeCallbacksAndMessages(null)
        el.postDelayed({
            if (!calisiyor) return@postDelayed
            if (sifirdan) yeniTanici() else tanici?.cancel()
            dinle()
        }, gecikme)
    }

    /** Adayların herhangi birinde büyü varsa tetikler; true döner. */
    private fun bak(sonuclar: Bundle?): Boolean {
        val adaylar = sonuclar?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        adaylar.firstOrNull()?.let { if (it.isNotBlank()) metinGeldi?.invoke(it) }
        val b = adaylar.firstNotNullOfOrNull { Buyu.eslestir(it) } ?: return false
        duyuldu?.invoke(b)
        yeniden()  // aynı sözcük bir daha tetiklemesin
        return true
    }

    override fun onPartialResults(sonuclar: Bundle?) { if (calisiyor) bak(sonuclar) }
    override fun onResults(sonuclar: Bundle?) {
        if (!calisiyor) return
        ardisikHata = 0
        if (!bak(sonuclar)) yeniden()
    }

    override fun onError(hata: Int) {
        if (!calisiyor) return
        sonHata = hataAdi(hata)
        durum = "hata"; seviye = 0; bildir()
        when (hata) {
            // Sessizlik: olağan, hemen yeniden dinle.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> yeniden(100)
            // Dil paketi yok: sıradaki dile geç.
            12, 13 -> { dilSirasi = (dilSirasi + 1) % diller.size; yeniden(300, sifirdan = true) }
            else -> {
                // Meşgul/istemci/sunucu hatası: tanıyıcıyı baştan kur, art arda gelirse yavaşla.
                ardisikHata++
                yeniden(minOf(300L * ardisikHata, 3000L), sifirdan = true)
            }
        }
    }

    override fun onReadyForSpeech(p: Bundle?) { durum = "dinliyor"; bildir() }
    override fun onBeginningOfSpeech() { durum = "duyuyor"; ardisikHata = 0; sonHata = ""; bildir() }
    override fun onRmsChanged(rms: Float) {
        val s = ((rms + 2f) / 2.5f).toInt().coerceIn(0, 5)  // rms ≈ -2…10 dB
        if (s != seviye) { seviye = s; bildir() }
    }
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() { durum = "işliyor"; bildir() }
    override fun onEvent(tur: Int, p: Bundle?) {}

    private fun hataAdi(kod: Int) = when (kod) {
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ağ zaman aşımı"
        SpeechRecognizer.ERROR_NETWORK -> "ağ yok"
        SpeechRecognizer.ERROR_AUDIO -> "mikrofon hatası"
        SpeechRecognizer.ERROR_SERVER -> "sunucu"
        SpeechRecognizer.ERROR_CLIENT -> "istemci"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "sessiz"
        SpeechRecognizer.ERROR_NO_MATCH -> "eşleşme yok"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "meşgul"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "izin yok"
        12 -> "dil desteklenmiyor"
        13 -> "dil paketi yok"
        else -> "hata $kod"
    }
}
