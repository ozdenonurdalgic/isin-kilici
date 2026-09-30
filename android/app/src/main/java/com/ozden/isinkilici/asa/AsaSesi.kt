package com.ozden.isinkilici.asa

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh

/** Asa seslerini dosyasız sentezler. iOS AsaSesi.swift'in eşi (mikrofonu burada SpeechRecognizer tutar). */
class AsaSesi {
    private val sr = 48000
    private val kare = 256

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    @Volatile private var hazirSayaci = 0
    @Volatile private var isinSayaci = 0
    @Volatile private var simsekSayaci = 0
    @Volatile private var lumosSayaci = 0
    @Volatile private var noxSayaci = 0
    @Volatile private var accioSayaci = 0
    @Volatile private var kalkanAcik = false
    @Volatile private var calisiyor = false

    // Yalnız ses iş parçacığının durumu
    private var sonHazir = 0; private var sonIsin = 0; private var sonSimsek = 0
    private var sonLumos = 0; private var sonNox = 0; private var sonAccio = 0
    private var hazirZ = 0f; private var isinZ = 0f; private var patlamaZ = 0f; private var simsekZ = 0f
    private var lumosZ = 0f; private var noxZ = 0f; private var accioZ = 0f; private var kalkanZ = 0f
    private var fHazir = 0f; private var fHazir2 = 0f; private var fPatlama = 0f; private var fSimsek = 0f
    private var fLumos1 = 0f; private var fLumos2 = 0f; private var fNox = 0f; private var fAccio = 0f
    private var fKalkan1 = 0f; private var fKalkan2 = 0f; private var fTremolo = 0f
    private var bant1 = 0f; private var bant2 = 0f; private var alcak = 0f
    private var tohum = 0x2545F491

    private var iz: AudioTrack? = null
    private var isParcacigi: Thread? = null

    fun baslat() {
        if (calisiyor) return
        val enAz = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sr)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(enAz, kare * 4 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        iz = t
        calisiyor = true
        t.play()
        isParcacigi = Thread {
            val tampon = FloatArray(kare)
            while (calisiyor) {
                uret(tampon)
                t.write(tampon, 0, kare, AudioTrack.WRITE_BLOCKING)
            }
        }.apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun durdur() {
        calisiyor = false
        kalkanAcik = false
        isParcacigi?.join(200)
        iz?.run { stop(); release() }
        iz = null
    }

    fun hazir() { hazirSayaci++ }
    fun isin() { isinSayaci++ }
    fun simsek() { simsekSayaci++ }
    fun lumos() { lumosSayaci++ }
    fun nox() { noxSayaci++ }
    fun accio() { accioSayaci++ }
    fun kalkan(ac: Boolean) { kalkanAcik = ac }

    private fun gurultu(): Float {
        tohum = tohum xor (tohum shl 13); tohum = tohum xor (tohum ushr 17); tohum = tohum xor (tohum shl 5)
        return (tohum.toUInt().toFloat() / UInt.MAX_VALUE.toFloat()) * 2f - 1f
    }

    private fun uret(cikis: FloatArray) {
        hazirSayaci.let { if (it != sonHazir) { sonHazir = it; hazirZ = 1f } }
        isinSayaci.let { if (it != sonIsin) { sonIsin = it; isinZ = 1f; patlamaZ = 1f } }
        simsekSayaci.let { if (it != sonSimsek) { sonSimsek = it; simsekZ = 1f; isinZ = 0.7f; patlamaZ = 0.8f } }
        lumosSayaci.let { if (it != sonLumos) { sonLumos = it; lumosZ = 1f } }
        noxSayaci.let { if (it != sonNox) { sonNox = it; noxZ = 1f } }
        accioSayaci.let { if (it != sonAccio) { sonAccio = it; accioZ = 1f } }
        val kalkanHedef = if (kalkanAcik) 1f else 0f

        val dt = 1f / sr
        val ikiPi = (2 * PI).toFloat()
        val hazirS = exp(-dt / 0.35f); val isinS = exp(-dt / 0.3f); val patlamaS = exp(-dt / 0.22f)
        val simsekS = exp(-dt / 0.45f); val lumosS = exp(-dt / 0.9f); val noxS = exp(-dt / 0.35f)
        val accioS = exp(-dt / 0.7f); val kalkanK = 1f - exp(-dt / 0.15f)
        val ka = 1f - exp(-ikiPi * 400f / sr)

        for (i in cikis.indices) {
            hazirZ *= hazirS; isinZ *= isinS; patlamaZ *= patlamaS; simsekZ *= simsekS
            lumosZ *= lumosS; noxZ *= noxS; accioZ *= accioS
            kalkanZ += (kalkanHedef - kalkanZ) * kalkanK
            if (hazirZ + isinZ + patlamaZ + simsekZ + lumosZ + noxZ + accioZ + kalkanZ < 0.002f) {
                cikis[i] = 0f; continue
            }
            val g = gurultu()
            var toplam = 0f

            // Hazır: yukarı kayan parlak "şing" + ince parıltı.
            if (hazirZ > 0.001f) {
                val f = 1100f + 900f * (1f - hazirZ)
                fHazir += f * dt; fHazir -= floor(fHazir)
                fHazir2 += f * 2.76f * dt; fHazir2 -= floor(fHazir2)
                val parilti = if (abs(g) > 0.985f) g else 0f
                toplam += (0.35f * sin(ikiPi * fHazir) + 0.15f * sin(ikiPi * fHazir2) + 0.8f * parilti) * hazirZ
            }

            // Işın: kesimi süpürülen hışırtı ve alçak patlama.
            if (isinZ > 0.001f || patlamaZ > 0.001f) {
                val kesim = 300f + 3200f * isinZ
                val k1 = 1f - exp(-ikiPi * kesim / sr)
                val k2 = 1f - exp(-ikiPi * kesim * 0.35f / sr)
                bant1 += (g - bant1) * k1
                bant2 += (g - bant2) * k2
                toplam += (bant1 - bant2) * 2.2f * isinZ
                fPatlama += 58f * (1f + patlamaZ) * dt; fPatlama -= floor(fPatlama)
                alcak += (g - alcak) * ka
                toplam += (0.9f * sin(ikiPi * fPatlama) + 1.6f * alcak) * patlamaZ * patlamaZ
            }

            // Şimşek (Stupefy): vızıltılı testere + çatırtı.
            if (simsekZ > 0.001f) {
                fSimsek += 110f * dt; fSimsek -= floor(fSimsek)
                val testere = 2f * fSimsek - 1f
                val catirti = if (abs(g) > 0.93f) g * 1.5f else 0f
                toplam += (0.25f * tanh(4f * testere) + catirti) * simsekZ
            }

            // Lumos: yumuşak çan.
            if (lumosZ > 0.001f) {
                fLumos1 += 1320f * dt; fLumos1 -= floor(fLumos1)
                fLumos2 += 1980f * dt; fLumos2 -= floor(fLumos2)
                toplam += (0.3f * sin(ikiPi * fLumos1) + 0.15f * sin(ikiPi * fLumos2)) * lumosZ
            }

            // Nox: aşağı inen ton.
            if (noxZ > 0.001f) {
                fNox += (330f + 330f * noxZ) * dt; fNox -= floor(fNox)
                toplam += 0.35f * sin(ikiPi * fNox) * noxZ
            }

            // Accio: yükselen "vınn".
            if (accioZ > 0.001f) {
                fAccio += (180f + 800f * (1f - accioZ)) * dt; fAccio -= floor(fAccio)
                toplam += 0.35f * tanh(2f * sin(ikiPi * fAccio)) * accioZ * (1f - accioZ) * 3f
            }

            // Protego: dalgalanan uğultu.
            if (kalkanZ > 0.001f) {
                fKalkan1 += 220f * dt; fKalkan1 -= floor(fKalkan1)
                fKalkan2 += 331f * dt; fKalkan2 -= floor(fKalkan2)
                fTremolo += 5f * dt; fTremolo -= floor(fTremolo)
                val tremolo = 0.75f + 0.25f * sin(ikiPi * fTremolo)
                toplam += (0.3f * sin(ikiPi * fKalkan1) + 0.2f * sin(ikiPi * fKalkan2)) * tremolo * kalkanZ
            }

            cikis[i] = tanh(toplam * 0.9f) * 0.9f
        }
    }
}
