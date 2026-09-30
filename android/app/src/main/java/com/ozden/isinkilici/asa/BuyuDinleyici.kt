package com.ozden.isinkilici.asa

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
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

    private val el = Handler(Looper.getMainLooper())
    private val ses = baglam.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tanici: SpeechRecognizer? = null
    private var calisiyor = false
    private var sessizlestirildi = false

    val kullanilabilir get() = SpeechRecognizer.isRecognitionAvailable(baglam)

    fun baslat() {
        if (calisiyor || !kullanilabilir) return
        calisiyor = true
        sesleriKis(true)
        tanici = SpeechRecognizer.createSpeechRecognizer(baglam).also { it.setRecognitionListener(this) }
        dinle()
    }

    fun durdur() {
        calisiyor = false
        el.removeCallbacksAndMessages(null)
        tanici?.run { cancel(); destroy() }
        tanici = null
        sesleriKis(false)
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

    private fun dinle() {
        if (!calisiyor) return
        val niyet = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (Build.VERSION.SDK_INT >= 33) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS,
                    ArrayList(Buyu.entries.map { it.ad } + listOf("Wingardium", "Leviosa")))
            }
        }
        runCatching { tanici?.startListening(niyet) }
    }

    private fun yeniden(gecikme: Long = 0) {
        el.removeCallbacksAndMessages(null)
        el.postDelayed({ tanici?.cancel(); dinle() }, gecikme)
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
    override fun onResults(sonuclar: Bundle?) { if (calisiyor && !bak(sonuclar)) yeniden() }
    // Sessizlik ya da tanıyıcı meşgul: kısa bekleyip yeniden dinle.
    override fun onError(hata: Int) {
        if (!calisiyor) return
        yeniden(if (hata == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 600L else 150L)
    }
    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rms: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(tur: Int, p: Bundle?) {}
}
