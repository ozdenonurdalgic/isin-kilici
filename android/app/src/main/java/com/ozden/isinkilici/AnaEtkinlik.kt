package com.ozden.isinkilici

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class AnaEtkinlik : ComponentActivity() {
    private lateinit var kilic: Kilic

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).run {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        kilic = Kilic(this)
        val tercihler = getSharedPreferences("ayarlar", MODE_PRIVATE)
        setContent {
            var renk by remember {
                mutableStateOf(runCatching { KilicRengi.valueOf(tercihler.getString("renk", "MAVI")!!) }
                    .getOrDefault(KilicRengi.MAVI))
            }
            kilic.duello.renkSirasi = renk.ordinal
            KilicEkrani(kilic, renk) {
                renk = it
                kilic.duello.renkSirasi = it.ordinal
                tercihler.edit().putString("renk", it.name).apply()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        kilic.baslat()
    }

    // Uygulamadan çıkınca kılıç kapanır ve ses motoru durur. onPause değil: izin penceresi de onPause
    // tetikler, düello orada kopmasın.
    override fun onStop() {
        super.onStop()
        kilic.durdur()
    }
}
