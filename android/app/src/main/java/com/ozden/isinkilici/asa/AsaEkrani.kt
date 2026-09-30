package com.ozden.isinkilici.asa

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** iOS AsaEkrani.swift'in eşi. Parlamalar blur yerine radyal gradyanla çizilir (blur her cihazda yok). */
@Composable
fun AsaEkrani(asa: Asa) {
    LocalView.current.keepScreenOn = true
    var zaman by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { zaman = it / 1e9f } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val asaBoyu = maxHeight * 0.46f
        Canvas(Modifier.fillMaxSize()) {
            val t = zaman.toDouble()
            val boy = asaBoyu.toPx()
            val uc = Offset(size.width / 2, size.height - 30.dp.toPx() - boy)
            if (asa.isikAcik) {
                drawRect(Brush.radialGradient(listOf(Color(1f, 0.96f, 0.85f, 0.55f), Color.Transparent),
                    center = uc, radius = size.height * 0.7f))
            }
            asaCiz(uc, boy)
            BuyuCizimi(asa, t, uc).run { ciz() }
        }

        Column(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 60.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BuyuCipleri { asa.hazirla(it) }
            when (val e = asa.evre) {
                is AsaEvre.Hazir -> {
                    Text(e.buyu.ad + "!", color = e.buyu.renk, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif, textAlign = TextAlign.Center)
                    Text(e.buyu.ipucu, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp)
                }
                is AsaEvre.Etki -> Text(e.buyu.ad, color = e.buyu.renk.copy(alpha = 0.7f), fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Serif, textAlign = TextAlign.Center)
                AsaEvre.Bos -> Text(if (asa.dinliyor) "Büyünün adını söyle" else "Bir büyü seç",
                    color = Color.White.copy(alpha = 0.55f), fontSize = 20.sp, fontFamily = FontFamily.Serif)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val hata = asa.dinlemeHatasi
                if (hata != null) Text(hata, color = Color(1f, 0.6f, 0.2f, 0.8f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                else if (asa.dinliyor) Text("🎙 " + asa.dinlemeDurumu, color = Color.Green.copy(alpha = 0.7f), fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
                if (asa.duyulanMetin.isNotEmpty()) Text("“${asa.duyulanMetin.takeLast(40)}”",
                    color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun BuyuCipleri(sec: (Buyu) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Buyu.entries.chunked(4).forEach { satir ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                satir.forEach { b ->
                    Text(b.kisaAd, color = b.renk, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false)
                            .border(1.dp, b.renk.copy(alpha = 0.7f), CircleShape)
                            .clickable { sec(b) }
                            .padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/** Uca doğru incelen tahta asa; altta kalın kabza, oyma halkalar ve topuz. */
private fun DrawScope.asaCiz(uc: Offset, boy: Float) {
    val w = 36.dp.toPx()
    val cx = uc.x
    val y0 = uc.y
    val kabzaUst = y0 + boy * 0.68f
    val alt = y0 + boy
    val p = Path().apply {
        moveTo(cx - 3.dp.toPx(), y0)
        lineTo(cx + 3.dp.toPx(), y0)
        lineTo(cx + w * 0.22f, kabzaUst)
        quadraticTo(cx + w * 0.34f, kabzaUst, cx + w * 0.34f, kabzaUst + 10.dp.toPx())
        lineTo(cx + w * 0.3f, alt - 22.dp.toPx())
        quadraticTo(cx + w * 0.55f, alt, cx, alt)
        quadraticTo(cx - w * 0.55f, alt, cx - w * 0.3f, alt - 22.dp.toPx())
        lineTo(cx - w * 0.34f, kabzaUst + 10.dp.toPx())
        quadraticTo(cx - w * 0.34f, kabzaUst, cx - w * 0.22f, kabzaUst)
        close()
    }
    drawPath(p, Brush.horizontalGradient(
        listOf(Color(0.22f, 0.12f, 0.06f), Color(0.55f, 0.36f, 0.2f), Color(0.25f, 0.14f, 0.07f)),
        startX = cx - w / 2, endX = cx + w / 2))
    for ((oran, genislik) in listOf(0.72f to 0.62f, 0.8f to 0.58f, 0.88f to 0.56f)) {
        val g = w * genislik
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(cx - g / 2, y0 + boy * oran),
            androidx.compose.ui.geometry.Size(g, 3.dp.toPx()))
    }
}

/** Uç parıltısı, ışınlar, kalkan, tüy, uçan nesne. iOS BuyuCizimi'nin eşi. */
private class BuyuCizimi(val asa: Asa, val t: Double, val uc: Offset) {
    private val yazi = Paint().apply { textAlign = Paint.Align.CENTER; isAntiAlias = true }

    fun DrawScope.ciz() {
        when (val e = asa.evre) {
            AsaEvre.Bos -> if (asa.isikAcik) parilti(Buyu.LUMOS.renk, 26f) else parilti(Color(0.8f, 0.8f, 0.8f), 3f)
            is AsaEvre.Hazir -> {
                parilti(e.buyu.renk, (16 * (0.75 + 0.25 * sin(t * 9))).toFloat())
                yoruge(e.buyu.renk)
            }
            is AsaEvre.Etki -> {
                val p = (SystemClock.uptimeMillis() - e.baslangic) / 1000.0
                when (e.buyu) {
                    Buyu.EXPELLIARMUS -> isin(e.buyu.renk, p, simsek = false)
                    Buyu.STUPEFY -> isin(e.buyu.renk, p, simsek = true)
                    Buyu.PROTEGO -> kalkan(e.buyu.renk, p)
                    Buyu.LEVIOSA -> tuy(p)
                    Buyu.ACCIO -> nesne(p)
                    Buyu.LUMOS, Buyu.NOX -> {}
                }
                val solma = max(0.0, 1 - p / 0.6).toFloat()
                parilti(e.buyu.renk, (if (asa.isikAcik) 26f else 6f) + 30f * solma)
                if (e.buyu != Buyu.NOX) kivilcim(e.buyu.renk, p, if (e.buyu == Buyu.LUMOS) 40 else 24)
            }
        }
    }

    private fun DrawScope.parilti(renk: Color, yaricapDp: Float) {
        val r = yaricapDp.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(renk, renk.copy(alpha = 0.4f), Color.Transparent), uc, r * 2f), r * 2f, uc)
        drawCircle(Color.White, max(2.dp.toPx(), r * 0.35f), uc)
    }

    private fun DrawScope.yoruge(renk: Color) {
        for (i in 0 until 8) {
            val a = t * 3 + i * PI / 4
            val r = (22 + 6 * sin(t * 5 + i)).dp.toPx()
            drawCircle(renk.copy(alpha = 0.9f), 3.5.dp.toPx() / 2 + 1,
                Offset(uc.x + (cos(a) * r).toFloat(), uc.y + (sin(a) * r * 0.8).toFloat()))
        }
    }

    private fun DrawScope.isin(renk: Color, p: Double, simsek: Boolean) {
        val uzama = min(p / 0.12, 1.0).toFloat()
        val alfa = (if (p < 0.35) 1.0 else max(0.0, 1 - (p - 0.35) / 0.65)).toFloat()
        if (alfa <= 0f) return
        val hedefY = uc.y - (uc.y + 40) * uzama
        val yol = Path().apply {
            moveTo(uc.x, uc.y)
            if (simsek) {
                var tohum = (t * 30).toLong()
                val adim = 14
                for (i in 1..adim) {
                    val y = uc.y + (hedefY - uc.y) * i / adim
                    tohum = tohum * 6364136223846793005L + 1442695040888963407L
                    val sapma = ((tohum ushr 33).toDouble() / 4294967295.0 - 0.5) * 50
                    lineTo(uc.x + if (i == adim) 0f else sapma.dp.toPx(), y)
                }
            } else lineTo(uc.x, hedefY)
        }
        // Parlama: gittikçe incelen, gittikçe koyulaşan katmanlar.
        val genis = (if (simsek) 20 else 30).dp.toPx() * 2
        for (i in 6 downTo 1) {
            drawPath(yol, renk.copy(alpha = alfa * 0.12f), style = Stroke(genis * i / 6, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(yol, renk.copy(alpha = alfa), style = Stroke((if (simsek) 7 else 12).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(yol, Color.White.copy(alpha = alfa), style = Stroke((if (simsek) 2.5 else 4.0).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    private fun DrawScope.kalkan(renk: Color, p: Double) {
        val sure = Buyu.PROTEGO.etkiSuresi
        val buyume = (1 - (1 - min(p / 0.3, 1.0)).pow(3)).toFloat()
        val alfa = (if (p > sure - 0.5) max(0.0, (sure - p) / 0.5) else 1.0).toFloat()
        val merkez = Offset(size.width / 2, uc.y - size.height * 0.08f)
        val r = size.width * 0.46f * buyume
        if (r <= 0f) return
        drawCircle(Brush.radialGradient(listOf(renk.copy(alpha = 0.05f * alfa), renk.copy(alpha = 0.35f * alfa)), merkez, r), r, merkez)
        for (i in 0 until 3) {
            val titreme = 1 + 0.015 * sin(t * 7 + i * 2)
            drawCircle(renk.copy(alpha = (0.9f - i * 0.25f) * alfa), (r * titreme - i * 5.dp.toPx()).toFloat(), merkez,
                style = Stroke(3.dp.toPx()))
        }
    }

    private fun DrawScope.tuy(p: Double) {
        val sure = Buyu.LEVIOSA.etkiSuresi
        val alfa = (min(p / 0.4, 1.0) * if (p > sure - 0.6) max(0.0, (sure - p) / 0.6) else 1.0).toFloat()
        val altY = uc.y - 70.dp.toPx()
        val ustY = size.height * 0.3f
        val y = altY + (ustY - altY) * asa.yukseklik + (8 * sin(t * 2.1)).dp.toPx()
        val nokta = Offset(size.width / 2 + (40 * sin(t * 1.3)).dp.toPx(), y)
        for (i in 0 until 10) {
            val s = i / 10f
            val a = Offset(uc.x + (nokta.x - uc.x) * s + (4 * sin(t * 6 + s * 9)).dp.toPx(), uc.y + (nokta.y - uc.y) * s)
            drawCircle(Buyu.LEVIOSA.renk.copy(alpha = alfa * (0.35f + 0.3f * sin(t * 8 + s * 12).toFloat())), 1.5.dp.toPx(), a)
        }
        translate(nokta.x, nokta.y) {
            rotate((20 * sin(t * 1.3)).toFloat(), Offset.Zero) { emoji("🪶", 70f, alfa) }
        }
    }

    private fun DrawScope.nesne(p: Double) {
        val s = min(p / 1.2, 1.0)
        val e = (s * s * s).toFloat()  // uzaktan yavaş, yaklaşırken hızlı
        if (s >= 1) {
            val parlama = max(0.0, 1 - (p - 1.2) / 0.5).toFloat()
            val r = (160 * parlama).dp.toPx() / 2
            if (r > 0f) drawCircle(Brush.radialGradient(listOf(Buyu.ACCIO.renk.copy(alpha = parlama), Color.Transparent), uc, r), r, uc)
            return
        }
        val bas = Offset(size.width * 0.7f, size.height * 0.22f)
        val hedef = Offset(uc.x, uc.y - 50.dp.toPx())
        val nokta = bas + (hedef - bas) * e
        translate(nokta.x, nokta.y) {
            scale(0.3f + 1.3f * e, Offset.Zero) {
                rotate((-40 + 40 * e + 6 * sin(t * 20)).toFloat(), Offset.Zero) { emoji("🧹", 64f, 1f) }
            }
        }
    }

    private fun DrawScope.kivilcim(renk: Color, p: Double, sayi: Int) {
        if (p >= 0.9) return
        val alfa = (1 - p / 0.9).toFloat()
        for (i in 0 until sayi) {
            val aci = ((i * 7919) % 1000) / 1000.0 * 2 * PI
            val hiz = (120 + 260 * ((i * 104729) % 1000) / 1000.0)
            val nokta = Offset(uc.x + (cos(aci) * hiz * p).dp.toPx(), uc.y + (sin(aci) * hiz * p + 300 * p * p).dp.toPx())
            drawCircle((if (i % 3 == 0) Color.White else renk).copy(alpha = alfa), (3.5f * alfa + 1).dp.toPx() / 2, nokta)
        }
    }

    private fun DrawScope.emoji(metin: String, boyutSp: Float, alfa: Float) {
        yazi.textSize = boyutSp.sp.toPx()
        yazi.alpha = (alfa * 255).toInt().coerceIn(0, 255)
        drawContext.canvas.nativeCanvas.drawText(metin, 0f, yazi.textSize / 3, yazi)
    }
}
