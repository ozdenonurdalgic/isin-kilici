package com.ozden.isinkilici.org

import android.os.SystemClock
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozden.isinkilici.ortak.NefesSecici
import com.ozden.isinkilici.ortak.SeviyeCubugu
import com.ozden.isinkilici.ortak.basmaAlani
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val SICAK = Color(1f, 0.78f, 0.5f)

/** iOS OrgEkrani.swift'in eşi: yıldızlar, Gargantua orgla parlar, tiklerde nabız atar. Parlamalar blur yerine katmanlı. */
@Composable
fun OrgEkrani(org: Org) {
    LocalView.current.keepScreenOn = true
    var zaman by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { zaman = it / 1e9f } }

    Box(Modifier.fillMaxSize().background(Color.Black).basmaAlani { org.nefes.kaydirma = it }) {
        Canvas(Modifier.fillMaxSize()) {
            val simdi = SystemClock.uptimeMillis()
            gargantua(org.ses.gucSimdi, zaman.toDouble(), (simdi - org.tikZamani) / 1000f, (simdi - org.akorZamani) / 1000f)
        }
        Column(Modifier.fillMaxSize().padding(top = 60.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dugme(if (org.arpejAcik) "Arpej: açık" else "Arpej: kapalı") { org.arpejDegistir() }
                Dugme(if (org.saatAcik) "Saat: açık" else "Saat: kapalı") { org.saatDegistir() }
            }
            NefesSecici(org.nefes, SICAK)
            Spacer(Modifier.weight(1f))
            Text(org.akorAdi, color = SICAK, fontSize = 48.sp, fontWeight = FontWeight.ExtraLight)
            Text(org.nefes.kaynak.ipucu + " · eğ: akor", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            SeviyeCubugu(org.nefes, SICAK)
        }
    }
}

/** Yıldızlar + kara delik: gölge, foton halkası, bükülen arka disk, önden geçen düz disk. */
private fun DrawScope.gargantua(guc: Float, t: Double, tik: Float, akor: Float) {
    for (i in 0 until 140) {
        val x = ((i * 7919) % 1000) / 1000f * size.width
        val y = ((i * 104729) % 1000) / 1000f * size.height
        val parilti = 0.25f + 0.35f * (0.5f + 0.5f * sin(t * (0.5 + (i % 7) * 0.13) + i).toFloat())
        drawCircle(Color.White.copy(alpha = parilti), (if (i % 11 == 0) 1.6f else 0.9f).dp.toPx(), Offset(x, y))
    }
    val m = Offset(size.width / 2, size.height * 0.45f)
    val r = min(size.width, size.height) * 0.16f
    val nabiz = max(0f, 1 - tik / 0.5f) * 0.25f + max(0f, 1 - akor / 1.2f) * 0.3f
    val parlak = (0.3f + 0.7f * guc + nabiz).coerceAtMost(1.3f)
    val sicak = Color(1f, 0.72f, 0.4f)
    val beyaz = Color(1f, 0.95f, 0.85f)

    drawCircle(Brush.radialGradient(listOf(sicak.copy(alpha = (0.25f * parlak).coerceAtMost(1f)), Color.Transparent), m, r * 4), r * 4, m)
    // Arka disk ışığı gölgenin üstünden ve altından bükülür: kalın, katmanlı (bulanık gibi) halka.
    for (k in 4 downTo 1) {
        drawOval(sicak.copy(alpha = (0.2f * parlak).coerceAtMost(1f)), Offset(m.x - r * 1.35f, m.y - r * 1.3f),
            Size(r * 2.7f, r * 2.6f), style = Stroke(r * 0.12f * k))
    }
    drawCircle(beyaz.copy(alpha = (0.6f * parlak).coerceAtMost(1f)), r * 1.08f, m, style = Stroke(2.dp.toPx()))
    drawCircle(Color.Black, r, m)
    // Önden geçen yığılma diski: yassı elips, sol yanı (bize dönen) daha parlak.
    val akis = sin(t * 0.15).toFloat()
    val firca = Brush.horizontalGradient(
        0f to beyaz.copy(alpha = (0.95f * parlak).coerceAtMost(1f)),
        (0.45f + 0.05f * akis) to sicak.copy(alpha = (0.7f * parlak).coerceAtMost(1f)),
        1f to sicak.copy(alpha = (0.25f * parlak).coerceAtMost(1f)),
        startX = m.x - r * 3.2f, endX = m.x + r * 3.2f)
    for (k in 3 downTo 1) {
        drawOval(firca, Offset(m.x - r * 3.2f, m.y - r * 0.32f), Size(r * 6.4f, r * 0.64f),
            alpha = 0.35f, style = Stroke(r * 0.1f * k))
    }
    drawOval(beyaz.copy(alpha = (0.5f * parlak).coerceAtMost(1f)), Offset(m.x - r * 3.2f, m.y - r * 0.32f),
        Size(r * 6.4f, r * 0.64f), style = Stroke(1.2.dp.toPx()))
}

@Composable
private fun Dugme(baslik: String, eylem: () -> Unit) {
    Text(baslik, color = SICAK, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.border(1.dp, SICAK.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = eylem).padding(horizontal = 14.dp, vertical = 6.dp))
}
