package com.ozden.isinkilici.duello

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/** Android tarafı: iPhone'un `_isinkilici._udp` servisini NsdManager ile bulur, UDP ile konuşur (PROTOKOL.md). */
class AgIstemci(baglam: Context) {
    var alindi: ((ByteArray) -> Unit)? = null
    var hataOldu: ((String) -> Unit)? = null

    private val ana = Handler(Looper.getMainLooper())
    private val nsd = baglam.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = baglam.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val yazici = Executors.newSingleThreadExecutor()
    private var kilit: WifiManager.MulticastLock? = null
    private var soket: DatagramSocket? = null
    private var kesif: NsdManager.DiscoveryListener? = null
    @Volatile private var hedef: InetSocketAddress? = null
    @Volatile private var cozuluyor = false

    val hedefVar get() = hedef != null

    fun baslat() {
        if (soket != null) return
        // Bazı cihazlar kilit olmadan mDNS paketlerini süzüyor.
        kilit = wifi.createMulticastLock("isinkilici").apply { setReferenceCounted(false); acquire() }
        val s = DatagramSocket()
        soket = s
        Thread {
            val tampon = ByteArray(64)
            while (!s.isClosed) {
                val p = DatagramPacket(tampon, tampon.size)
                try { s.receive(p) } catch (e: Exception) { break }
                val veri = p.data.copyOf(p.length)
                ana.post { alindi?.invoke(veri) }
            }
        }.start()
        kesfet()
    }

    fun durdur() {
        kesfiDurdur()
        soket?.close(); soket = null
        kilit?.release(); kilit = null
        hedef = null
    }

    /** Bağlantı koptuğunda: iPhone yeniden açılmışsa portu değişmiştir. */
    fun yenidenKesfet() {
        hedef = null
        kesfiDurdur()
        kesfet()
    }

    fun gonder(veri: ByteArray) {
        val h = hedef ?: return
        val s = soket ?: return
        yazici.execute { runCatching { s.send(DatagramPacket(veri, veri.size, h)) } }
    }

    private fun kesfet() {
        val d = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(s: NsdServiceInfo) { if (s.serviceType.contains("_isinkilici")) coz(s) }
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onDiscoveryStarted(tur: String) {}
            override fun onDiscoveryStopped(tur: String) {}
            override fun onStartDiscoveryFailed(tur: String, kod: Int) { ana.post { hataOldu?.invoke("Keşif başlamadı ($kod)") } }
            override fun onStopDiscoveryFailed(tur: String, kod: Int) {}
        }
        kesif = d
        runCatching { nsd.discoverServices("_isinkilici._udp", NsdManager.PROTOCOL_DNS_SD, d) }
    }

    private fun kesfiDurdur() {
        kesif?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        kesif = null
        cozuluyor = false
    }

    @Suppress("DEPRECATION")
    private fun coz(s: NsdServiceInfo) {
        if (cozuluyor || hedef != null) return
        cozuluyor = true
        nsd.resolveService(s, object : NsdManager.ResolveListener {
            override fun onServiceResolved(c: NsdServiceInfo) {
                hedef = InetSocketAddress(c.host, c.port)
                cozuluyor = false
            }
            override fun onResolveFailed(c: NsdServiceInfo, kod: Int) { cozuluyor = false }
        })
    }
}
