package com.ozden.isinkilici

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ozden.isinkilici.asa.Asa
import com.ozden.isinkilici.asa.AsaEkrani
import com.ozden.isinkilici.bas.Bas
import com.ozden.isinkilici.bas.BasEkrani
import com.ozden.isinkilici.ney.Ney
import com.ozden.isinkilici.ney.NeyEkrani
import com.ozden.isinkilici.org.Org
import com.ozden.isinkilici.org.OrgEkrani

enum class Mod(val ad: String) { KILIC("Kılıç"), ASA("Asa"), BAS("Bas"), NEY("Ney"), ORG("Org") }

class AnaEtkinlik : ComponentActivity() {
    private lateinit var kilic: Kilic
    private lateinit var asa: Asa
    private lateinit var bas: Bas
    private lateinit var ney: Ney
    private lateinit var org: Org
    private var mod by mutableStateOf(Mod.KILIC)
    private var onde = false

    private val mikrofonIste = registerForActivityResult(ActivityResultContracts.RequestPermission()) { izin ->
        if (!onde) return@registerForActivityResult
        if (mod == Mod.ASA) { asa.durdur(); asa.baslat(izin) }
        else if (izin) { modBitir(); modBaslat() }  // ney/org: üfleme için mikrofon açılsın
    }

    private val mikrofonVar get() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).run {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        kilic = Kilic(this)
        asa = Asa(this)
        bas = Bas(this)
        ney = Ney(this)
        ney.nefes.izinIste = { mikrofonIste.launch(Manifest.permission.RECORD_AUDIO) }
        org = Org(this)
        org.nefes.izinIste = { mikrofonIste.launch(Manifest.permission.RECORD_AUDIO) }
        val tercihler = getSharedPreferences("ayarlar", MODE_PRIVATE)
        mod = runCatching { Mod.valueOf(tercihler.getString("mod", "KILIC")!!) }.getOrDefault(Mod.KILIC)
        setContent {
            var renk by remember {
                mutableStateOf(runCatching { KilicRengi.valueOf(tercihler.getString("renk", "MAVI")!!) }
                    .getOrDefault(KilicRengi.MAVI))
            }
            kilic.duello.renkSirasi = renk.ordinal
            Box(Modifier.fillMaxSize()) {
                when (mod) {
                    Mod.KILIC -> KilicEkrani(kilic, renk) {
                        renk = it
                        kilic.duello.renkSirasi = it.ordinal
                        tercihler.edit().putString("renk", it.name).apply()
                    }
                    Mod.ASA -> AsaEkrani(asa)
                    Mod.BAS -> BasEkrani(bas)
                    Mod.NEY -> NeyEkrani(ney)
                    Mod.ORG -> OrgEkrani(org)
                }
                ModSecici(mod, Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                    .alpha(if (kilic.acik) 0.3f else 1f)) {
                    if (it == mod) return@ModSecici
                    modBitir()
                    mod = it
                    tercihler.edit().putString("mod", it.name).apply()
                    modBaslat()
                }
            }
        }
    }

    private fun modBaslat() {
        if (!onde) return
        when (mod) {
            Mod.KILIC -> kilic.baslat()
            Mod.ASA -> if (mikrofonVar) asa.baslat(true)
                else { asa.baslat(false); mikrofonIste.launch(Manifest.permission.RECORD_AUDIO) }
            Mod.BAS -> bas.baslat()
            Mod.NEY -> ney.baslat()
            Mod.ORG -> org.baslat()
        }
    }

    private fun modBitir() = when (mod) {
        Mod.KILIC -> kilic.durdur()
        Mod.ASA -> asa.durdur()
        Mod.BAS -> bas.durdur()
        Mod.NEY -> ney.durdur()
        Mod.ORG -> org.durdur()
    }

    override fun onStart() {
        super.onStart()
        onde = true
        modBaslat()
    }

    // Uygulamadan çıkınca açık mod kapanır ve ses motoru durur. onPause değil: izin penceresi de onPause
    // tetikler, düello orada kopmasın.
    override fun onStop() {
        super.onStop()
        onde = false
        modBitir()
    }
}

@androidx.compose.runtime.Composable
private fun ModSecici(secili: Mod, degistirici: Modifier, sec: (Mod) -> Unit) {
    Row(degistirici.border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).padding(3.dp)) {
        Mod.entries.forEach { m ->
            Text(m.ad, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = if (m == secili) 1f else 0.55f),
                modifier = Modifier.width(58.dp)
                    .background(Color.White.copy(alpha = if (m == secili) 0.22f else 0f), CircleShape)
                    .clickable { sec(m) }
                    .padding(vertical = 6.dp))
        }
    }
}
