package com.ozden.isinkilici.ney

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val ALTIN = Color(0.95f, 0.8f, 0.5f)

/** iOS NeyEkrani.swift'in eşi: üstte nefesle soluyan halkalar ve perde adı, altta dokunulan bendir. */
@Composable
fun NeyEkrani(ney: Ney) {
    LocalView.current.keepScreenOn = true
    var zaman by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { zaman = it / 1e9f } }

    BoxWithConstraints(Modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(Color(0.03f, 0.05f, 0.12f), Color(0.02f, 0.15f, 0.17f))))) {
        val cap = min(maxWidth * 0.78f, 310.dp)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.padding(top = 60.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dugme("Makam: ${ney.makam.ad}") { ney.makamDegistir() }
                Dugme("Usûl: ${ney.usulAdi}") { ney.usulDegistir() }
            }

            // Nefes alanı: parmağı basılı tutmak da üfler.
            Box(
                Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        ney.dokunuyor = true
                        waitForUpOrCancellation()
                        ney.dokunuyor = false
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = zaman.toDouble()
                    val nefes = ney.ses.nefesSimdi
                    val titreme = ney.ses.titremeSimdi
                    val taban = minOf(size.width, size.height) * 0.22f
                    drawCircle(Brush.radialGradient(listOf(ALTIN.copy(alpha = 0.18f * nefes), Color.Transparent), center, taban * 2),
                        taban * 2, center)
                    for (k in 0 until 6) {
                        val r = taban * (0.7f + 0.22f * k) * (1 + 0.18f * nefes + 0.015f * titreme * nefes) +
                            (3 * sin(t * 0.6 + k)).toFloat()
                        val alfa = (0.08f + 0.4f * nefes) * (1 - k / 7f)
                        // Hafif dalgalı çember: sema dönüşü gibi yavaşça döner.
                        val halka = Path()
                        for (i in 0..120) {
                            val a = i / 120.0 * 2 * PI
                            val yon = if (k % 2 == 0) 1 else -1
                            val dalga = 1 + 0.02 * sin(a * (3 + k) + t * (0.3 + 0.1 * k) * yon)
                            val x = center.x + (cos(a) * r * dalga).toFloat()
                            val y = center.y + (sin(a) * r * dalga).toFloat()
                            if (i == 0) halka.moveTo(x, y) else halka.lineTo(x, y)
                        }
                        drawPath(halka, ALTIN.copy(alpha = alfa), style = Stroke(1.5.dp.toPx()))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ney.perdeAdi, color = ALTIN, fontSize = 44.sp, fontFamily = FontFamily.Serif)
                    Text("hafifçe salla: nefes · eğ: perde\nbasılı tut: üfle", color = Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }

            Bendir(ney, zaman, Modifier.size(cap).padding(bottom = 0.dp))
            Box(Modifier.padding(bottom = 36.dp))
        }
    }
}

/** Ahşap çemberli, deri yüzlü bendir; dokunulan yerde halka yayılır. Ortası düm, kenarı tek. */
@Composable
private fun Bendir(ney: Ney, zaman: Float, degistirici: Modifier) {
    Canvas(degistirici.pointerInput(Unit) {
        detectTapGestures { p ->
            val yari = size.width / 2f
            val ic = yari - 12.dp.toPx()
            ney.bendir((p.x - yari) / ic, (p.y - yari) / ic)
        }
    }) {
        zaman  // her karede yeniden çiz
        val r = size.width / 2
        val ic = r - 12.dp.toPx()
        drawCircle(Color(0.36f, 0.22f, 0.11f), r, center)
        drawCircle(Brush.radialGradient(listOf(Color(0.93f, 0.85f, 0.68f), Color(0.72f, 0.6f, 0.42f)), center, r), ic, center)
        drawCircle(Color.Black.copy(alpha = 0.08f), ic * 0.55f, center, style = Stroke(1.dp.toPx()))
        val simdi = SystemClock.uptimeMillis()
        clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, ic)) }) {
            for (h in ney.halkalar) {
                val p = (simdi - h.zaman) / 1000f
                if (p >= 0.8f) continue
                val m = Offset(center.x + h.x * ic, center.y + h.y * ic)
                val yc = ((if (h.dum) 30f else 14f) + p * (if (h.dum) 160f else 90f)).dp.toPx()
                val renk = if (h.dum) Color(0.45f, 0.25f, 0.1f) else Color.White
                drawCircle(renk.copy(alpha = 0.55f * (1 - p / 0.8f)), yc, m,
                    style = Stroke((if (h.dum) 4 else 2).dp.toPx()))
            }
        }
    }
}

@Composable
private fun Dugme(baslik: String, eylem: () -> Unit) {
    Text(baslik, color = ALTIN, fontSize = 14.sp,
        modifier = Modifier.border(1.dp, ALTIN.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = eylem).padding(horizontal = 14.dp, vertical = 6.dp))
}
