package com.ozden.isinkilici.bas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.sqrt

/** iOS BasEkrani.swift'in eşi: harmonikler spektrogram sütunları gibi, süzgeçle açılıp kapanır. */
@Composable
fun BasEkrani(bas: Bas) {
    LocalView.current.keepScreenOn = true
    var zaman by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { zaman = it / 1e9f } }
    val parlama = remember { Animatable(0f) }
    LaunchedEffect(bas.dropSayaci) {
        if (bas.dropSayaci == 0) return@LaunchedEffect
        parlama.snapTo(1f)
        parlama.animateTo(0f, tween(400))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) {
            zaman  // her karede yeniden çiz
            val ses = bas.ses
            val sutun = 40
            val f = ses.frekansSimdi; val kesim = ses.kesimSimdi; val guc = ses.sesSimdi
            val genislik = size.width / sutun
            val orta = size.height * 0.58f
            drawRect(Brush.radialGradient(
                listOf(Color(0.8f, 0.1f, 0.6f, 0.35f * guc), Color.Transparent),
                center = Offset(size.width / 2, orta), radius = size.height * (0.3f + 0.3f * ses.lfoSimdi)))
            for (k in 1..sutun) {
                val suzgec = 1f / sqrt(1f + (f * k / kesim).pow(4))
                val yukseklik = size.height * 0.42f * guc * suzgec / sqrt(k.toFloat()) + 2f
                val s = (k - 1f) / (sutun - 1)
                val renk = Color.hsv(((0.98f - 0.35f * s) * 360f) % 360f, 0.85f, 0.55f + 0.45f * suzgec)
                drawRoundRect(renk.copy(alpha = 0.85f), Offset((k - 1) * genislik + 1, orta - yukseklik),
                    Size(genislik - 2, yukseklik * 2), CornerRadius(2.dp.toPx()))
            }
            if (parlama.value > 0f) drawRect(Color.White.copy(alpha = 0.35f * parlama.value))
        }

        Column(
            Modifier.fillMaxSize().padding(top = 60.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(bas.notaAdi, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black)
            Text("salla: ses + wobble · eğ: parlaklık\nçevir: nota · sert vur: drop",
                color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Text(if (bas.davulAcik) "Davul: açık · ${BasSesi.TEMPO.toInt()} BPM" else "Davul: kapalı",
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                    .clickable { bas.davulDegistir() }.padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
}
