package com.ozden.isinkilici.duello

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private const val PING: Byte = 0x02
private const val PONG: Byte = 0x03
private const val CARPISMA: Byte = 0x10

/** Karşı telefonla bağlantı, gecikme ölçümü ve olay aynalama. iOS Duello.swift'in eşi (PROTOKOL.md). */
class Duello(baglam: Context) {
    var aktif by mutableStateOf(false); private set
    var bagli by mutableStateOf(false); private set
    var gecikme by mutableStateOf<Int?>(null); private set
    var hata by mutableStateOf<String?>(null); private set

    var carpismaGeldi: (() -> Unit)? = null

    private val ag = AgIstemci(baglam)
    private val ana = Handler(Looper.getMainLooper())
    private var sira = 0
    private var sonAlinan = 0L
    private val tikGorevi = object : Runnable {
        override fun run() { tik(); ana.postDelayed(this, 1000) }
    }

    init {
        ag.alindi = { al(it) }
        ag.hataOldu = { hata = it }
    }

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
    }

    fun carpismaBildir() {
        if (bagli) gonder(CARPISMA)
    }

    private fun ms() = SystemClock.uptimeMillis().toInt()

    private fun tik() {
        if (bagli && SystemClock.uptimeMillis() - sonAlinan > 3000) {
            bagli = false
            gecikme = null
            ag.yenidenKesfet()
        }
        // iPhone ancak ilk paketimizle bizi tanır; bağlantıyı PING başlatır.
        if (ag.hedefVar) gonder(PING, bayt(ms()))
    }

    private fun gonder(tur: Byte, veri: ByteArray = ByteArray(0)) {
        sira = (sira + 1) and 0xFF
        ag.gonder(byteArrayOf(tur, sira.toByte()) + veri)
    }

    private fun al(b: ByteArray) {
        if (b.size < 2) return
        sonAlinan = SystemClock.uptimeMillis()
        if (!bagli) { bagli = true; hata = null }
        val veri = b.copyOfRange(2, b.size)
        when (b[0]) {
            PING -> gonder(PONG, veri)
            PONG -> if (veri.size == 4) gecikme = (ms() - sayi(veri)) / 2
            CARPISMA -> carpismaGeldi?.invoke()
        }
    }

    private fun bayt(s: Int) = ByteArray(4) { (s ushr (8 * it)).toByte() }
    private fun sayi(b: ByteArray) = (0..3).fold(0) { t, i -> t or ((b[i].toInt() and 0xFF) shl (8 * i)) }
}
