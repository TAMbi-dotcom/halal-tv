package dev.couchtv.ontv

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Halal TV opened on a phone: "put it on my TV". It finds the TVs on the Wi-Fi (TvScan) and installs itself
 * on the chosen one, over the TV's USB debugging (TvInstall) or by handing its file to the TV's browser or
 * Downloader (ApkShare). The page is on-tv/web/phone/index.html, from the app's own files; window.PHONE is
 * all it can ask for. Nothing runs once this screen is closed.
 */
class PhoneActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newCachedThreadPool()
    private lateinit var web: WebView
    private var scan: TvScan? = null
    private var share: ApkShare? = null
    private var multicast: WifiManager.MulticastLock? = null
    @Volatile private var installing = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        web = WebView(this).apply {
            setBackgroundColor(0xFF0E1420.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.textZoom = 100
            addJavascriptInterface(Phone(), "PHONE")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !r.url.toString().startsWith(PAGE)
            }
        }
        setContentView(web)
        multicast = runCatching { applicationContext.getSystemService(WifiManager::class.java).createMulticastLock("halaltv-scan")
            .apply { setReferenceCounted(false); acquire() } }.getOrNull()
        web.loadUrl(PAGE)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { web.evaluateJavascript("window.phone && phone.back()") { r -> if (r != "true") finish() } }

    override fun onDestroy() {
        scan?.stop(); share?.stop(); runCatching { multicast?.release() }
        web.destroy(); work.shutdownNow()
        super.onDestroy()
    }

    /** Calls phone.<name>(json) on the page. */
    private fun tell(name: String, data: Any) = main.post { if (!isDestroyed) web.evaluateJavascript("window.phone && phone.$name && phone.$name($data)", null) }

    private fun keepOn(on: Boolean) = main.post {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun list(l: List<FoundTv>) = JSONArray().also { a -> l.forEach { a.put(it.json()) } }

    inner class Phone {
        /** version, this phone's address on the Wi-Fi, and whether to ask if this is a TV after all (a cheap box, a tablet). */
        @JavascriptInterface fun info(): String = JSONObject().put("version", BuildConfig.VERSION_NAME).put("ip", App.lanAddress() ?: "")
            .put("ask", Device.kind(this@PhoneActivity) == DeviceRules.Kind.ASK).put("port", Store.port).put("site", SITE).toString()

        @JavascriptInterface fun scan() {
            main.post {
                scan?.stop()
                val s = TvScan(this@PhoneActivity) { tell("found", list(it)) }
                scan = s
                work.execute { runCatching { s.run(App.lanAddress()) }; if (scan === s) tell("scanned", list(s.list())) }
            }
        }

        /** Copies and installs over the TV's debugging; phone.step({step, percent}) and phone.stopped({why}). */
        @JavascriptInterface fun install(host: String, port: Int) {
            if (installing || !Regex("[0-9.]{7,15}").matches(host) || port !in 1..65535) return
            installing = true; keepOn(true)
            work.execute {
                try {
                    TvInstall(this@PhoneActivity) { step, p -> tell("step", JSONObject().put("step", step).put("percent", p)) }.run(host, port)
                } catch (e: TvInstall.Stopped) {
                    tell("stopped", JSONObject().put("why", e.why))
                } catch (e: Exception) {
                    android.util.Log.w("halaltv.install", "install", e)
                    tell("stopped", JSONObject().put("why", "failed"))
                } finally { installing = false; keepOn(share != null) }
            }
        }

        /** Wireless debugging's six digits; phone.paired({ok}). */
        @JavascriptInterface fun pair(host: String, port: Int, code: String) {
            if (!Regex("[0-9.]{7,15}").matches(host) || port !in 1..65535 || !Regex("[0-9]{6}").matches(code)) return
            work.execute {
                val ok = runCatching { TvInstall(this@PhoneActivity) { _, _ -> }.pair(host, port, code) }.getOrDefault(false)
                tell("paired", JSONObject().put("ok", ok))
            }
        }

        /** Starts handing the file out; phone.sent({percent}) as a TV takes it. "" when there is no Wi-Fi. */
        @JavascriptInterface fun share(): String {
            val ip = App.lanAddress() ?: return ""
            val s = share ?: ApkShare.start(this@PhoneActivity) { p -> tell("sent", JSONObject().put("percent", p)) }?.also { share = it } ?: return ""
            keepOn(true)
            return "$ip:${s.listeningPort}"
        }

        /** The phone remote of a TV that already has Halal TV, in the phone's browser. */
        @JavascriptInterface fun remote(host: String) {
            if (Regex("[0-9.]{7,15}").matches(host)) open("http://$host:${Store.port}/")
        }
        @JavascriptInterface fun site() = open(SITE)

        /** The link for a friend, through the phone's own share sheet. */
        @JavascriptInterface fun tellFriend(text: String) {
            main.post { runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${text.take(300)} $SITE"), null)) } }
        }

        /** "This is the TV": a box or tablet this app took for a phone. */
        @JavascriptInterface fun thisIsTheTv() {
            main.post {
                Device.choose("tv")
                App.startService(this@PhoneActivity)
                startActivity(Intent(this@PhoneActivity, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
            }
        }

        private fun open(url: String) { main.post { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } } }
    }

    companion object {
        const val PAGE = "file:///android_asset/www/ontv/phone/index.html"
        /** Halal TV's page with the install steps (site/ in the repo). */
        const val SITE = "https://tambi-dotcom.github.io/halal-tv/"
    }
}
