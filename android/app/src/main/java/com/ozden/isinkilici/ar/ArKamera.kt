package com.ozden.isinkilici.ar

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.sqrt

/** iOS Arena.swift'teki ölçüler; ikisini birlikte değiştir. */
object ArenaOlcu {
    const val EL_ARASI = 1.0f
    const val KABZA_PAYI = 0.15f
    const val BICAK_BOYU = 1.0f
    const val BICAK_KALINLIGI = 0.035f
}

/** Ekrana izdüşmüş bıçak: taban ve uç (piksel) ve oradaki kalınlık (piksel). */
data class BicakCizimi(val taban: Offset, val uc: Offset, val kalinlik: Float)

/**
 * Kamera sahnesi: rakibin elini ARCore dünyasına sabitler, her karede bıçağı ekrana izdüşürür.
 * Kilit ve izdüşüm GL iş parçacığında; sonuçlar ana iş parçacığında Compose durumuna yazılır.
 */
class ArSahne {
    var bicak by mutableStateOf<BicakCizimi?>(null); private set
    var durum by mutableStateOf("Artıyı rakibin kabzasına getir, Kilitle'ye bas"); private set
    var kilitlendi: (() -> Unit)? = null

    @Volatile var rakipYon: DoubleArray? = null
    @Volatile private var kilitIstegi = 0   // 1 nişan (kameranın baktığı yer), 2 düello (kılıcın gösterdiği yön)

    private val ana = Handler(Looper.getMainLooper())
    private var el: FloatArray? = null
    private var ileri = floatArrayOf(0f, 0f, -1f)   // arena +Y'nin (iPhone → Android) dünyadaki yönü
    private val gorus = FloatArray(16)
    private val izdusum = FloatArray(16)

    fun nisanKilitle() { kilitIstegi = 1 }
    fun duelloKilitle() { kilitIstegi = 2 }

    /** GL iş parçacığı. */
    fun kareIsle(kare: Frame, en: Int, boy: Int) {
        val kamera = kare.camera
        if (kamera.trackingState != TrackingState.TRACKING) return
        val poz = kamera.displayOrientedPose   // +X ekran sağı, +Y ekran üstü (telefonun üst kenarı), −Z bakış
        val istek = kilitIstegi
        if (istek != 0) {
            kilitIstegi = 0
            val konum = floatArrayOf(poz.tx(), poz.ty(), poz.tz())
            if (istek == 1) {
                val z = poz.zAxis
                val bakis = floatArrayOf(-z[0], -z[1], -z[2])
                val yatay = yatayla(bakis)
                if (yatay == null) {
                    ana.post { durum = "Telefonu daha yatay tut" }
                } else {
                    val isabet = kare.hitTest(en / 2f, boy / 2f).firstOrNull()?.distance
                    val mesafe = isabet?.takeIf { it in 0.2f..5f } ?: 1.2f
                    el = FloatArray(3) { konum[it] + bakis[it] * mesafe }
                    ileri = FloatArray(3) { -yatay[it] }   // Tecno iPhone'a −Y yönünde bakar
                    val metin = "Kilitlendi · %.2f m%s".format(mesafe, if (isabet == null) " (varsayılan)" else "")
                    ana.post { durum = metin; kilitlendi?.invoke() }
                }
            } else {
                val yatay = yatayla(poz.yAxis)
                if (yatay != null) {
                    el = FloatArray(3) { konum[it] + yatay[it] * ArenaOlcu.EL_ARASI }
                    ileri = FloatArray(3) { -yatay[it] }
                }
            }
        }
        val sonuc = izdusur(kamera, en, boy)
        ana.post { bicak = sonuc }
    }

    private fun izdusur(kamera: com.google.ar.core.Camera, en: Int, boy: Int): BicakCizimi? {
        val el = el ?: return null
        val y = rakipYon ?: return null
        val yukari = floatArrayOf(0f, 1f, 0f)
        val sag = capraz(ileri, yukari)
        val d = normal(FloatArray(3) { (y[0] * sag[it] + y[1] * ileri[it] + y[2] * yukari[it]).toFloat() }) ?: return null
        val taban = FloatArray(3) { el[it] + d[it] * ArenaOlcu.KABZA_PAYI }
        val uc = FloatArray(3) { el[it] + d[it] * (ArenaOlcu.KABZA_PAYI + ArenaOlcu.BICAK_BOYU) }

        kamera.getViewMatrix(gorus, 0)
        kamera.getProjectionMatrix(izdusum, 0, 0.05f, 30f)
        var a = FloatArray(4); Matrix.multiplyMV(a, 0, gorus, 0, floatArrayOf(taban[0], taban[1], taban[2], 1f), 0)
        var b = FloatArray(4); Matrix.multiplyMV(b, 0, gorus, 0, floatArrayOf(uc[0], uc[1], uc[2], 1f), 0)
        // Kameranın arkasında kalan kısmı yakın düzlemde kes.
        val yakin = -0.06f
        if (a[2] > yakin && b[2] > yakin) return null
        if (a[2] > yakin) a = kes(b, a, yakin) else if (b[2] > yakin) b = kes(a, b, yakin)

        val odak = izdusum[5] * boy / 2f
        fun ekran(v: FloatArray): Offset {
            val c = FloatArray(4); Matrix.multiplyMV(c, 0, izdusum, 0, v, 0)
            return Offset((c[0] / c[3] * 0.5f + 0.5f) * en, (0.5f - c[1] / c[3] * 0.5f) * boy)
        }
        val kalinlik = ArenaOlcu.BICAK_KALINLIGI * odak * 0.5f * (1f / -a[2] + 1f / -b[2])
        return BicakCizimi(ekran(a), ekran(b), kalinlik)
    }

    private fun kes(ic: FloatArray, dis: FloatArray, z: Float): FloatArray {
        val t = (z - ic[2]) / (dis[2] - ic[2])
        return FloatArray(4) { if (it == 3) 1f else ic[it] + (dis[it] - ic[it]) * t }
    }

    private fun yatayla(v: FloatArray) = normal(floatArrayOf(v[0], 0f, v[2]))?.takeIf { sqrt(v[0] * v[0] + v[2] * v[2]) > 0.1f }
    private fun normal(v: FloatArray): FloatArray? {
        val u = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return if (u < 1e-4f) null else floatArrayOf(v[0] / u, v[1] / u, v[2] / u)
    }
    private fun capraz(a: FloatArray, b: FloatArray) =
        floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
}

/** Kamera görüntüsünü çizer, her karede sahneye verir. */
class ArCizici(private val sahne: ArSahne) : GLSurfaceView.Renderer {
    @Volatile var oturum: Session? = null
        set(deger) { field = deger; geometriDegisti = true; dokuVerildi = false }

    private val arka = ArkaPlan()
    private var en = 1
    private var boy = 1
    @Volatile private var geometriDegisti = true
    @Volatile private var dokuVerildi = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        arka.kur()
        dokuVerildi = false
    }

    override fun onSurfaceChanged(gl: GL10?, genislik: Int, yukseklik: Int) {
        GLES20.glViewport(0, 0, genislik, yukseklik)
        en = genislik; boy = yukseklik
        geometriDegisti = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = oturum ?: return
        if (!dokuVerildi) { s.setCameraTextureName(arka.doku); dokuVerildi = true }
        if (geometriDegisti) { s.setDisplayGeometry(Surface.ROTATION_0, en, boy); geometriDegisti = false }
        val kare = try { s.update() } catch (e: Exception) { return }
        arka.ciz(kare)
        sahne.kareIsle(kare, en, boy)
    }
}

/** ARCore kamera dokusunu tam ekran dörtgene çizer. */
private class ArkaPlan {
    var doku = 0; private set
    private var program = 0
    private var aKonum = 0
    private var aDoku = 0
    private val konumlar = tampon(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val dokuKoord = tampon(FloatArray(8))

    fun kur() {
        val d = IntArray(1)
        GLES20.glGenTextures(1, d, 0)
        doku = d[0]
        val hedef = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
        GLES20.glBindTexture(hedef, doku)
        GLES20.glTexParameteri(hedef, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(hedef, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(hedef, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(hedef, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, golgelendirici(GLES20.GL_VERTEX_SHADER, KOSE))
            GLES20.glAttachShader(it, golgelendirici(GLES20.GL_FRAGMENT_SHADER, PARCA))
            GLES20.glLinkProgram(it)
        }
        aKonum = GLES20.glGetAttribLocation(program, "a_Konum")
        aDoku = GLES20.glGetAttribLocation(program, "a_Doku")
    }

    fun ciz(kare: Frame) {
        if (kare.hasDisplayGeometryChanged()) {
            konumlar.position(0); dokuKoord.position(0)
            kare.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, konumlar,
                Coordinates2d.TEXTURE_NORMALIZED, dokuKoord)
        }
        if (kare.timestamp == 0L) return
        konumlar.position(0); dokuKoord.position(0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, doku)
        GLES20.glUseProgram(program)
        GLES20.glVertexAttribPointer(aKonum, 2, GLES20.GL_FLOAT, false, 0, konumlar)
        GLES20.glVertexAttribPointer(aDoku, 2, GLES20.GL_FLOAT, false, 0, dokuKoord)
        GLES20.glEnableVertexAttribArray(aKonum)
        GLES20.glEnableVertexAttribArray(aDoku)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aKonum)
        GLES20.glDisableVertexAttribArray(aDoku)
        GLES20.glDepthMask(true)
    }

    private fun golgelendirici(tur: Int, kaynak: String) = GLES20.glCreateShader(tur).also {
        GLES20.glShaderSource(it, kaynak)
        GLES20.glCompileShader(it)
    }

    private companion object {
        const val KOSE = """
            attribute vec4 a_Konum;
            attribute vec2 a_Doku;
            varying vec2 v_Doku;
            void main() { gl_Position = a_Konum; v_Doku = a_Doku; }
        """
        const val PARCA = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_Doku;
            uniform samplerExternalOES u_Doku;
            void main() { gl_FragColor = texture2D(u_Doku, v_Doku); }
        """

        fun tampon(d: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(d.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(d); position(0) }
    }
}
