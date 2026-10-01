package com.ozden.isinkilici.ortak

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Üfle | Bas | Salla seçici. iOS NefesSecici'nin eşi. */
@Composable
fun NefesSecici(nefes: Nefes, renk: Color) {
    Row(Modifier.border(1.dp, renk.copy(alpha = 0.4f), CircleShape).padding(3.dp)) {
        NefesKaynagi.entries.forEach { k ->
            val secili = nefes.kaynak == k
            Text(k.ad, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                color = renk.copy(alpha = if (secili) 1f else 0.55f),
                modifier = Modifier.width(64.dp)
                    .background(renk.copy(alpha = if (secili) 0.25f else 0f), CircleShape)
                    .clickable { nefes.sec(k) }
                    .padding(vertical = 5.dp))
        }
    }
}

/** Nefes hedefi (0–1) ve ham ölçüm; eşikleri telefonda ayarlamak için. iOS SeviyeCubugu'nun eşi. */
@Composable
fun SeviyeCubugu(nefes: Nefes, renk: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(140.dp, 5.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) {
            Box(Modifier.width(140.dp * nefes.seviye).fillMaxHeight().background(renk.copy(alpha = 0.8f), CircleShape))
        }
        val hata = nefes.mikrofonHatasi
        Text(hata ?: nefes.olcum, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
            color = if (hata == null) Color.White.copy(alpha = 0.45f) else Color(1f, 0.6f, 0.2f, 0.8f),
            modifier = Modifier.padding(top = 3.dp))
    }
}

/**
 * Basma modu: parmağın dokunduğu yerden ne kadar yukarı kaydığını (dp, aşağı eksi) bildirir; her dokunuş sıfırdan
 * başlar, parmak kalkınca null. iOS BasmaAlani'nın eşi.
 */
fun Modifier.basmaAlani(degisti: (Float?) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val ilk = awaitFirstDown()
        val bas = ilk.position.y
        degisti(0f)
        while (true) {
            val olay = awaitPointerEvent()
            val p = olay.changes.firstOrNull { it.id == ilk.id } ?: break
            if (!p.pressed) break
            degisti((bas - p.position.y) / density)
        }
        degisti(null)
    }
}
