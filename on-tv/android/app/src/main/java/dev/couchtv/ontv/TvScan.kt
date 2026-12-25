package dev.couchtv.ontv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One TV on the Wi-Fi, as the phone sees it. */
data class FoundTv(val ip: String, var name: String = "", var model: String = "", var adb: Boolean = false,
                   var tlsPort: Int = 0, var pairPort: Int = 0, var halal: String = "", var cast: Boolean = false) {
    fun json(): JSONObject = JSONObject().put("ip", ip).put("name", name).put("model", model).put("adb", adb)
        .put("tls", tlsPort).put("pair", pairPort).put("halal", halal).put("cast", cast)
}

/** The plain rules, tested on a computer (TvScanRulesTest). */
object TvScanRules {
    /** Every other address of the phone's own /24, the way a home router hands them out. */
    fun neighbours(ip: String): List<String> {
        val p = ip.split('.')
        if (p.size != 4 || p.any { it.toIntOrNull() == null || it.toInt() !in 0..255 }) return emptyList()
        return (1..254).map { "${p[0]}.${p[1]}.${p[2]}.$it" }.filter { it != ip }
    }

    /** A Cast device with a screen: the "ca" capability number has bit 0 (video out) set. A speaker does not. */
    fun castHasScreen(ca: String?, model: String?): Boolean {
        val n = ca?.trim()?.toLongOrNull()
        if (n != null) return n and 1L == 1L
        return !Regex("(?i)home|nest (mini|audio|wifi)|speaker|group|soundbar|audio").containsMatchIn(model.orEmpty())
    }

    /** Worth showing: this app is on it, it lets itself be installed to, or it says it is a TV. */
    fun isTv(t: FoundTv): Boolean = t.halal.isNotEmpty() || t.adb || t.tlsPort > 0 || t.pairPort > 0 || t.cast
}

/**
 * Finds the TVs on the phone's Wi-Fi: what they announce (Cast, Android TV remote, wireless debugging) and,
 * for the quiet ones, a look at two ports of every address in the home network: 5555 (USB debugging over the
 * network) and 5400 (Halal TV itself). It only looks; nothing is sent to a TV but a hello.
 */
class TvScan(c: Context, private val onChange: (List<FoundTv>) -> Unit) {
    private val ctx = c.applicationContext
    private val found = ConcurrentHashMap<String, FoundTv>()
    private val nsd = ctx.getSystemService(NsdManager::class.java)
    private val listeners = ArrayList<NsdManager.DiscoveryListener>()
    private val resolver = Executors.newSingleThreadExecutor()   // Android resolves one name at a time
    @Volatile private var stopped = false

    private fun tv(ip: String) = found.getOrPut(ip) { FoundTv(ip) }
    fun list(): List<FoundTv> = found.values.filter { TvScanRules.isTv(it) }.sortedBy { t -> t.ip.split('.').fold(0L) { a, x -> a * 256 + x.toLong() } }
    private fun changed() { if (!stopped) onChange(list()) }

    /** Runs to the end (about ten seconds). Call from a background thread. */
    fun run(myIp: String?) {
        for (type in listOf("_googlecast._tcp.", "_androidtvremote2._tcp.", "_adb-tls-connect._tcp.", "_adb-tls-pairing._tcp.")) discover(type)
        if (myIp != null) sweep(myIp)
        Thread.sleep(2500)
        stop()
    }

    fun stop() {
        if (stopped) return
        stopped = true
        synchronized(listeners) { listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }; listeners.clear() }
        resolver.shutdownNow()
    }

    private fun discover(type: String) {
        val l = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String?, e: Int) {}
            override fun onStopDiscoveryFailed(t: String?, e: Int) {}
            override fun onDiscoveryStarted(t: String?) {}
            override fun onDiscoveryStopped(t: String?) {}
            override fun onServiceLost(i: NsdServiceInfo?) {}
            override fun onServiceFound(i: NsdServiceInfo) { if (!stopped) runCatching { resolver.execute { resolve(i, type) } } }
        }
        runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l); synchronized(listeners) { listeners.add(l) } }
    }

    @Suppress("DEPRECATION")
    private fun resolve(i: NsdServiceInfo, type: String) {
        val done = java.util.concurrent.CountDownLatch(1)
        runCatching {
            nsd.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(s: NsdServiceInfo?, e: Int) { done.countDown() }
                override fun onServiceResolved(s: NsdServiceInfo) { runCatching { take(s, type) }; done.countDown() }
            })
            done.await(3, TimeUnit.SECONDS)
        }
    }

    private fun take(s: NsdServiceInfo, type: String) {
        @Suppress("DEPRECATION") val ip = (s.host as? java.net.Inet4Address)?.hostAddress ?: return
        if (ip == App.lanAddress()) return
        fun txt(k: String) = s.attributes[k]?.let { String(it, Charsets.UTF_8) }
        when {
            type.startsWith("_googlecast") -> {
                if (!TvScanRules.castHasScreen(txt("ca"), txt("md"))) return
                tv(ip).apply { cast = true; txt("fn")?.takeIf { it.isNotBlank() }?.let { name = it }; txt("md")?.let { model = it } }
            }
            type.startsWith("_androidtvremote2") -> tv(ip).apply { cast = true; if (name.isEmpty()) name = s.serviceName }
            type.startsWith("_adb-tls-connect") -> tv(ip).tlsPort = s.port
            else -> tv(ip).pairPort = s.port
        }
        changed()
    }

    private fun sweep(myIp: String) {
        val pool = Executors.newFixedThreadPool(48)
        for (ip in TvScanRules.neighbours(myIp)) pool.execute {
            if (stopped) return@execute
            if (open(ip, 5555)) { tv(ip).adb = true; named(ip); changed() }
            if (open(ip, Store.port)) health(ip)?.let { v -> tv(ip).halal = v; named(ip); changed() }
        }
        pool.shutdown()
        pool.awaitTermination(15, TimeUnit.SECONDS)
        pool.shutdownNow()
    }

    private fun open(ip: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), 450); true }
    } catch (e: Exception) { false }

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 1200; c.readTimeout = 1500
        c.inputStream.bufferedReader().use { it.readText().take(20_000) }
    } catch (e: Exception) { null }

    /** Halal TV's own version on that TV, "" kept for "something else answered there". */
    private fun health(ip: String): String? = get("http://$ip:${Store.port}/api/health")?.let { t ->
        runCatching { JSONObject(t).takeIf { it.optString("mode") == "on-tv" }?.optString("version") }.getOrNull()
    }?.takeIf { it.isNotEmpty() }

    /** The name the household gave the TV, from its Cast service, when it did not announce one. */
    private fun named(ip: String) {
        val t = tv(ip)
        if (t.name.isNotEmpty() || !open(ip, 8008)) return
        val j = get("http://$ip:8008/setup/eureka_info?options=detail")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        if (t.name.isEmpty()) t.name = j.optString("name")
        if (t.model.isEmpty()) t.model = j.optJSONObject("detail")?.optString("model_name").orEmpty()
    }
}
