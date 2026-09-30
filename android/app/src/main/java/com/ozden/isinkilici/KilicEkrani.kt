package com.ozden.isinkilici

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

@Composable
fun KilicEkrani(kilic: Kilic, renk: KilicRengi, renkSec: (KilicRengi) -> Unit) {
    LocalView.current.keepScreenOn = kilic.acik

    val uzunluk by animateFloatAsState(
        targetValue = if (kilic.acik) 1f else 0f,
        animationSpec = tween(if (kilic.acik) 350 else 450, easing = LinearOutSlowInEasing),
        label = "uzunluk",
    )
    val parlama = remember { Animatable(0f) }
    LaunchedEffect(kilic.carpismaSayaci) {
        if (kilic.carpismaSayaci == 0) return@LaunchedEffect
        parlama.snapTo(1f)
        parlama.animateTo(0f, tween(300))
    }
    var zaman by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { zaman = it / 1e9f } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val bicakBoyu = maxHeight * 0.62f
        val hiz = kilic.hiz
        val titreme = 0.93f + 0.04f * sin(zaman * 37f) + 0.03f * sin(zaman * 13f)

        Canvas(Modifier.fillMaxSize()) {
            if (uzunluk > 0f) {
                drawRect(Brush.radialGradient(
                    listOf(renk.renk.copy(alpha = (0.22f + 0.2f * hiz) * uzunluk), Color.Transparent),
                    center = center, radius = size.height * 0.6f))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Bicak(renk.renk, hiz, parlama.value, titreme,
                Modifier.width(80.dp).height(bicakBoyu * uzunluk))
            Kabza(Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
            ) { kilic.degistir() })
        }

        Column(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        Row(
            Modifier.fillMaxWidth().alpha(if (kilic.acik) 0.35f else 1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
        ) {
            KilicRengi.entries.forEach { r ->
                Box(
                    Modifier.size(30.dp).background(r.renk, CircleShape)
                        .border(if (r == renk) 2.dp else 0.dp, Color.White, CircleShape)
                        .clickable { renkSec(r) }
                )
            }
        }
        DuelloCubugu(kilic.duello)
        }
    }
}

@Composable
private fun DuelloCubugu(duello: com.ozden.isinkilici.duello.Duello) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (duello.aktif) "Düelloyu bitir" else "Düello",
            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                .clickable { duello.degistir() }.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        if (duello.aktif) {
            Text(duello.durumMetni, fontSize = 12.sp,
                color = if (duello.bagli) Color.Green else Color.White.copy(alpha = 0.7f))
        }
    }
}

/** Parlama, ortası beyaz çekirdekli, dışa doğru sönen renkli katmanlarla çizilir (blur her cihazda yok). */
@Composable
private fun Bicak(renk: Color, hiz: Float, parlama: Float, titreme: Float, degistirici: Modifier) {
    Canvas(degistirici) {
        if (size.height <= 0f) return@Canvas
        val cekirdek = 26.dp.toPx()
        val halo = (22 + 14 * hiz).dp.toPx()
        val katman = 10
        for (i in katman downTo 1) {
            val genislik = cekirdek + halo * 2 * i / katman
            val a = 0.9f * titreme * (1f - i.toFloat() / (katman + 1)) / katman * 2.2f
            cubuk(renk.copy(alpha = a.coerceIn(0f, 1f)), genislik)
        }
        cubuk(renk.copy(alpha = titreme), cekirdek)
        cubuk(Color.White.copy(alpha = titreme), cekirdek - 12.dp.toPx())
        if (parlama > 0f) cubuk(Color.White.copy(alpha = parlama * 0.8f), cekirdek + halo)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.cubuk(renk: Color, genislik: Float) {
    drawRoundRect(renk, Offset((size.width - genislik) / 2, 0f), Size(genislik, size.height),
        CornerRadius(genislik / 2))
}

@Composable
private fun Kabza(degistirici: Modifier) {
    val metal = Brush.horizontalGradient(listOf(Color(0xFF595959), Color(0xFFD9D9D9), Color(0xFF666666)))
    val koyu = Brush.horizontalGradient(listOf(Color(0xFF141414), Color(0xFF4D4D4D), Color(0xFF1A1A1A)))
    Column(degistirici, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(50.dp, 22.dp).background(metal))
        Box(Modifier.size(40.dp, 18.dp).background(metal))
        Column(
            Modifier.size(42.dp, 110.dp).background(koyu).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            repeat(8) { Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFF050505))) }
        }
        Box(Modifier.size(44.dp, 30.dp).background(metal))
        Box(Modifier.size(36.dp, 14.dp).background(metal))
        Spacer(Modifier.height(0.dp))
    }
}
