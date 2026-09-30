package com.ozden.isinkilici.ar

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.ozden.isinkilici.Kilic
import com.ozden.isinkilici.KilicRengi
import com.ozden.isinkilici.duello.Evre

/** Kamera görünümü: nişanda ve düelloda rakibin bıçağını gerçek yerinde çizer. iOS ArEkrani.swift'in eşi. */
@Composable
fun ArEkrani(kilic: Kilic) {
    val duello = kilic.duello
    val etkinlik = LocalContext.current as Activity
    val sahne = remember { ArSahne() }
    val cizici = remember { ArCizici(sahne) }
    var hata by remember { mutableStateOf<String?>(null) }
    var izin by remember {
        mutableStateOf(etkinlik.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val izinIste = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        izin = it
        if (!it) hata = "Kamera izni verilmedi"
    }
    var oturum by remember { mutableStateOf<Session?>(null) }

    LaunchedEffect(Unit) { if (!izin) izinIste.launch(Manifest.permission.CAMERA) }
    LaunchedEffect(izin) {
        if (!izin) return@LaunchedEffect
        try {
            when (ArCoreApk.getInstance().requestInstall(etkinlik, true)) {
                ArCoreApk.InstallStatus.INSTALLED -> {
                    val s = Session(etkinlik)
                    s.configure(Config(s).apply {
                        focusMode = Config.FocusMode.AUTO
                        updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                        // Nişan kilidinde ekran ortasına mesafe için.
                        depthMode = if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) Config.DepthMode.AUTOMATIC
                            else Config.DepthMode.DISABLED
                    })
                    s.resume()
                    oturum = s
                    cizici.oturum = s
                }
                else -> hata = "ARCore kuruluyor…"
            }
        } catch (e: Exception) {
            hata = "ARCore: ${e.javaClass.simpleName}"
        }
    }
    DisposableEffect(Unit) {
        duello.pozGeldi = { sahne.rakipYon = it }
        duello.kalibreOldu = { sahne.duelloKilitle() }
        sahne.kilitlendi = { duello.kilitle() }
        onDispose {
            duello.pozGeldi = null
            duello.kalibreOldu = null
            sahne.kilitlendi = null
        }
    }

    val kirmizi = remember { Animatable(0f) }
    val ilkIsabet = remember { kilic.isabetSayaci }
    LaunchedEffect(kilic.isabetSayaci) {
        if (kilic.isabetSayaci == ilkIsabet) return@LaunchedEffect
        kirmizi.snapTo(1f)
        kirmizi.animateTo(0f, tween(600))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (oturum != null) {
            var gorunum by remember { mutableStateOf<GLSurfaceView?>(null) }
            AndroidView(
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        preserveEGLContextOnPause = true
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                        setRenderer(cizici)
                        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    }.also { gorunum = it }
                },
                modifier = Modifier.fillMaxSize(),
            )
            DisposableEffect(Unit) {
                onDispose {
                    gorunum?.onPause()   // GL iş parçacığı durana kadar bekler
                    cizici.oturum = null
                    oturum?.run { pause(); close() }
                }
            }
        }

        val renk = KilicRengi.entries.getOrElse(duello.rakipRenk) { KilicRengi.MAVI }.renk
        Canvas(Modifier.fillMaxSize()) {
            val b = sahne.bicak ?: return@Canvas
            val w = b.kalinlik.coerceIn(2f, 120f)
            for (i in 8 downTo 1) {
                drawLine(renk.copy(alpha = 0.07f + 0.02f * (8 - i)), b.taban, b.uc, w * (1f + 2.5f * i / 8), StrokeCap.Round)
            }
            drawLine(renk, b.taban, b.uc, w, StrokeCap.Round)
            drawLine(Color.White, b.taban, b.uc, w * 0.45f, StrokeCap.Round)
        }
        if (kirmizi.value > 0f) Box(Modifier.fillMaxSize().background(Color.Red.copy(alpha = 0.45f * kirmizi.value)))

        UstBilgi(kilic, sahne, hata)
    }
}

@Composable
private fun UstBilgi(kilic: Kilic, sahne: ArSahne, hata: String?) {
    val duello = kilic.duello
    Box(Modifier.fillMaxSize().padding(top = 40.dp, bottom = 36.dp)) {
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hata != null) Etiket(hata)
            when (val e = duello.evre) {
                Evre.NisanIzliyor -> Etiket(sahne.durum)
                Evre.Oyun, is Evre.Bitti -> {
                    Canlar(kilic)
                    if (duello.teshis.isNotEmpty()) Etiket(duello.teshis)
                    if (e is Evre.Bitti) {
                        Spacer(Modifier.padding(top = 80.dp))
                        Text(if (e.kazandim) "Kazandın!" else "Kaybettin", fontSize = 34.sp, fontWeight = FontWeight.Bold,
                            color = if (e.kazandim) Color.Green else Color.Red)
                    }
                }
                is Evre.Sayim -> {
                    Spacer(Modifier.padding(top = 120.dp))
                    Text("${e.kalan}", color = Color.White, fontSize = 80.sp, fontWeight = FontWeight.Bold)
                    Etiket("Kılıcını rakibine doğrult")
                }
                else -> {}
            }
        }
        if (duello.evre == Evre.NisanIzliyor) {
            Text("+", color = Color.White, fontSize = 44.sp, modifier = Modifier.align(Alignment.Center))
        }
        Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            when (duello.evre) {
                Evre.NisanIzliyor -> {
                    Dugme("Kapat") { duello.nisanBitir() }
                    Dugme("Kilitle") { sahne.nisanKilitle() }
                }
                Evre.Oyun -> Dugme("Bitir") { duello.durdur() }
                is Evre.Bitti -> {
                    Dugme("Çık") { duello.sonucuKapat() }
                    Dugme("Rövanş") { duello.basla() }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun Canlar(kilic: Kilic) {
    val d = kilic.duello
    Row(Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("Sen " + "♥".repeat(d.benimCan), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Rakip " + "♥".repeat(d.rakipCan), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Etiket(metin: String) {
    Text(metin, color = Color.White, fontSize = 13.sp,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(8.dp))
}

@Composable
private fun Dugme(baslik: String, eylem: () -> Unit) {
    Text(baslik, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
            .clickable(onClick = eylem).padding(horizontal = 22.dp, vertical = 10.dp))
}
