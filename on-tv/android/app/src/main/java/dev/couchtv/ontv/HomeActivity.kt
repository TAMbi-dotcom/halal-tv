package dev.couchtv.ontv

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * The TV home screen: the same page as the computer-bridge mode (tv-home/web), served by this
 * app's own server at 127.0.0.1. It is the home screen only when "Use as home screen" is switched
 * on in setup (the HOME filter is on an alias that is off by default).
 */
class HomeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var ready = false
    private val banners = ConcurrentHashMap<String, ByteArray>()
    private val base get() = "http://127.0.0.1:${Store.port}"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        App.startService(this)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().setCookie(base, "couchtv_token=${Auth.internalToken}; path=/")
        window.setFormat(android.graphics.PixelFormat.OPAQUE)   // nothing below the home ever shows through it
        root = FrameLayout(this).apply { setBackgroundColor(GROUND) }
        setContentView(root)
        val w = makeWeb()
        web = w
        shown = java.lang.ref.WeakReference(this)
        showPage(w)
        hideBars()
        registerScreenOn()
        noteHome(intent)
        load()
    }

    /** The TV woke from a long standby with the home in front: some WebViews stay black until they are told to draw (couch-tv #442). */
    private val screenOn = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            if (!front) return
            web?.resumeTimers(); web?.onResume(); web?.invalidate()
            js("window.tv && tv.resume()")
        }
    }
    private fun registerScreenOn() {
        val f = android.content.IntentFilter(Intent.ACTION_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenOn, f, android.content.Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenOn, f)
    }

    /**
     * Low-memory TVs (1 GB): BridgeService keeps this process important, so Android never reclaims
     * the home page while another app is in front. Only when Android says memory is critical, and
     * the page is out of sight, drop the WebView; onStart builds it again. No timer, so normal use
     * never pays for a rebuild. The activity stays, so Back still lands here.
     */
    private val letGo = Runnable { runCatching { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }

    private fun release() {
        val w = web ?: return
        if (front || isFinishing || isDestroyed) return
        layCover()   // behind a see-through screen (the TV's settings) the home is only paused: its picture is not up yet
        web = null; ready = false
        banners.clear(); AppIcons.clear()
        root.removeView(w)   // the picture of the home (cover) stays in its place
        w.stopLoading(); w.removeAllViews(); w.destroy()
        android.util.Log.i("couchtv.home", "home page released (memory critical)")
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Only the most severe states: RUNNING_CRITICAL (this process runs a service) or COMPLETE (cached).
        // On a 1 GB TV, RUNNING_LOW arrives every time YouTube or Netflix starts; releasing then made every
        // return take 3 to 7 seconds, so it is left alone, as are UI_HIDDEN and RUNNING_MODERATE.
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE) release()
    }

    override fun onStart() { super.onStart(); stopped = false; softenIfOld(); rebuildIfReleased() }

    /** Also called from onResume: the page can be released while this activity is paused but not stopped
     *  (partly covered), and then onStart never runs again, so it would stay blank. */
    private fun rebuildIfReleased() {
        if (web != null || isFinishing || isDestroyed) return
        val w = makeWeb()
        web = w
        showPage(w)
        hideBars()
        load()
    }

    // ---------------------------------------------------------------- no coloured flash on the way back (couch-tv 0.13.44)
    //
    // Coming back from an app, the page is not there at once: Chromium let its drawing and its decoded photos go while the
    // home was out of sight, and on a TV short of memory the whole page was released (release) and loads again. What showed
    // meanwhile was the plain ground, on every Home or Back. So a picture of the home is taken as it is left and laid over
    // the page while it is out of sight; back in front it is there from the first frame, and goes once the live page has
    // drawn under it.
    private lateinit var root: FrameLayout
    private var cover: ImageView? = null
    private var copy: Bitmap? = null
    private var copyAt = 0L
    private var stopped = false
    private var leaving = 0      // which leave a copy belongs to: a late one from an earlier leave is dropped
    private var coverGen = 0     // which return is waiting to uncover

    private fun filling() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
    private fun showPage(w: WebView) = root.addView(w, 0, filling())

    /** The home as it is on screen now, small: 1280 wide, or 960 in 16 bit (1 MB) on a TV with little memory. */
    private fun takeCopy() {
        copy = null
        val turn = ++leaving
        val v = window.decorView
        if (android.os.Build.VERSION.SDK_INT < 26 || !ready || cover != null || v.width <= 0 || v.height <= 0) return
        val low = Device.weak(this)
        val wide = minOf(if (low) 960 else 1280, v.width)
        runCatching {
            // copied in full colour and made small after: Android 9 answers "unknown error" to a 16 bit picture
            val b = Bitmap.createBitmap(wide, wide * v.height / v.width, Bitmap.Config.ARGB_8888)
            android.view.PixelCopy.request(window, b, { res ->
                if (res != android.view.PixelCopy.SUCCESS) android.util.Log.i("couchtv.home", "no picture of the home: $res")
                if (res == android.view.PixelCopy.SUCCESS && turn == leaving && !front) {
                    copy = (if (low) b.copy(Bitmap.Config.RGB_565, false)?.also { b.recycle() } else null) ?: b
                    copyAt = now(); if (stopped) layCover()
                } else b.recycle()
            }, main)
        }.onFailure { android.util.Log.i("couchtv.home", "no picture of the home: ${it.message}") }
    }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    /** Over the page while nobody sees it. Not when the screen went off. */
    private fun layCover() {
        val b = copy ?: return
        copy = null
        if (cover != null || getSystemService(android.os.PowerManager::class.java)?.isInteractive == false) return
        val v = ImageView(this).apply {
            setImageBitmap(b); tag = b; scaleType = ImageView.ScaleType.FIT_XY
            isFocusable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(v, filling())
        cover = v
    }

    /**
     * After a film the picture's clock and prayer times are hours old, and nobody may read those as now's, not even for a
     * second (Halal TV): a picture older than [COVER_SHARP_MS] is shown out of focus, only the colours of the scene.
     */
    private fun softenIfOld() {
        val v = cover ?: return
        val b = v.tag as? Bitmap ?: return
        if (now() - copyAt < COVER_SHARP_MS) return
        v.tag = null
        runCatching {
            var x = b
            while (x.width > 40) x = Bitmap.createScaledBitmap(x, x.width / 2, x.height / 2, true)   // halved each time: every pixel counts
            for (k in 0 until 3) x = Bitmap.createScaledBitmap(x, x.width * 2, x.height * 2, true)
            v.setImageBitmap(x)
        }.onFailure { cover = null; root.removeView(v) }
    }

    private fun uncover() {
        val v = cover ?: return
        cover = null
        v.animate().alpha(0f).setDuration(120).withEndAction { root.removeView(v) }.start()
    }

    /** Back in front: the picture goes once the live page has drawn, and in any case after [COVER_MAX_MS]. */
    private fun uncoverWhenDrawn() {
        if (cover == null) return
        val gen = ++coverGen
        val until = now() + COVER_MAX_MS
        main.postDelayed({ if (gen == coverGen && front) uncover() }, COVER_MAX_MS)
        fun look() {
            if (gen != coverGen || !front || cover == null) return
            val again = { if (now() < until) main.postDelayed({ look() }, 60) }
            val w = web
            if (w == null || !ready) { again(); return }
            // a page that loaded afresh is black until it has its photo and its apps (home-in.js): wait for that, and
            // skip its fade in from black, which the picture stands in for
            w.evaluateJavascript(pageShown(gen)) { r ->
                if (gen != coverGen || !front || web !== w) return@evaluateJavascript
                if (r != "1") { again(); return@evaluateJavascript }
                w.postVisualStateCallback(gen.toLong(), object : WebView.VisualStateCallback() {
                    override fun onComplete(id: Long) { main.postDelayed({ if (gen == coverGen && front) uncover() }, 50) }
                })
            }
        }
        look()
    }

    override fun onStop() { super.onStop(); stopped = true; layCover() }

    private fun makeWeb(): WebView = WebView(this).apply {
            setBackgroundColor(GROUND)
            isFocusable = true; isFocusableInTouchMode = true
            // no ring round the whole screen when the page has the focus (a thin line round the welcome on the
            // TCL, 23 Nov 2026): the page draws its own focus
            if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.textZoom = 100
            addJavascriptInterface(Native(), "TVOS")
            addJavascriptInterface(Update.Page(this@HomeActivity, this, base), "TVUP")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { ready = true; view.requestFocus() }
                override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
                    // The server may still be starting: try again shortly.
                    if (req.isForMainFrame) { ready = false; main.postDelayed({ load() }, 700) }
                }
                /**
                 * Android took the page's process away (memory, usually while the TV sleeps) or it crashed. Not handled, that
                 * ends the whole app, and the TV falls back to its own home. Drop the dead page; in front it is built again at
                 * once, else when the home shows. From couch-tv (0.13.41, #442).
                 */
                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                    android.util.Log.w("couchtv.home", "home page process gone (crashed=${detail.didCrash()})")
                    if (web === view) {
                        if (!front) layCover()
                        web = null; ready = false
                        banners.clear(); AppIcons.clear()
                        root.removeView(view)
                        main.postDelayed({ if (front) rebuildIfReleased() }, 1_000)
                    }
                    view.destroy()
                    return true
                }
                // Only the home page itself may load here: its restart() (a new look, scenes, timer)
                // reloads it with location.replace, which was cancelled along with everything else.
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) = !req.url.toString().startsWith("$base/tv/")
                override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                    val u = req.url
                    if (u.host != "tvos.invalid") return null
                    // a Watch Next card's picture the page cannot load itself (WatchNext.art, #122)
                    if (u.pathSegments.firstOrNull() == "art") {
                        val b = WatchNext.art(u.lastPathSegment ?: "") ?: return null
                        return WebResourceResponse("image/jpeg", null, ByteArrayInputStream(b))
                    }
                    val pkg = u.lastPathSegment ?: return null
                    val isIcon = u.pathSegments.firstOrNull() == "icon"
                    val img = (if (isIcon) AppIcons.png(pkg) else bannerImage(pkg)) ?: return null
                    return WebResourceResponse(if (isIcon) "image/png" else "image/jpeg", null, ByteArrayInputStream(img))
                }
            }
        }

    private fun load() { web?.loadUrl("$base/tv/") }

    override fun onResume() {
        super.onResume(); front = true; rebuildIfReleased(); hideBars()
        if (ready) js("window.tv && tv.resume()")
        uncoverWhenDrawn()
        homeCheck(false)
        Update.resumed(this)
    }
    // the video background stops while an app is in front
    override fun onPause() {
        super.onPause(); front = false; takeCopy()
        // the TV goes to sleep with this home in front (Android says "not interactive" before it pauses the screen)
        sleptHere = getSystemService(android.os.PowerManager::class.java)?.isInteractive == false
        leftAt = now()
        if (checking) wentAway = true
        js("window.tv && tv.pause && tv.pause()")
    }
    @Volatile private var front = false
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        // brought back over an app: the home is there at once, no fade through the window's ground
        @Suppress("DEPRECATION") if (!front) runCatching { overridePendingTransition(0, 0) }
        noteHome(i); js("window.tv && tv.home()")
    }

    // ---------------------------------------------------------------- becoming the home (HomeAsk.kt, welcome.js)

    /** When the home went on and Android is still to be asked; 0: nothing to ask. */
    private var askSince = 0L
    /** The welcome asked the person to press Home: the next Home press, or this screen coming back without one, is the answer. */
    private var checking = false
    private var wentAway = false
    /** A Home press went to the TV's own home although Android had been asked: this TV keeps the button too. */
    private var wentElsewhere = false

    /** The Home button opened this app: a HOME intent through the alias, or the watch brought it back (App.openHome). */
    private fun noteHome(i: Intent?) {
        if (i == null || !(i.hasCategory(Intent.CATEGORY_HOME) || i.getBooleanExtra(FROM_WATCH, false))) return
        Store.putBool("home_works", true)
        homeCheck(true)
    }

    private fun homeCheck(pressed: Boolean) {
        if (!checking) return
        when (HomeAsk.check(pressed, wentAway && askSince == 0L)) {
            HomeAsk.Check.DONE -> { checking = false; js("window.tv && tv.homeStep && tv.homeStep('done')") }
            HomeAsk.Check.HELP -> { wentAway = false; wentElsewhere = true; js("window.tv && tv.homeStep && tv.homeStep('help')") }
            HomeAsk.Check.WAIT -> {}
        }
    }

    private fun beginHome() {
        Store.putBool("home_works", false)
        if (!App.homeEnabled(this)) App.setHomeEnabled(this, true)
        // A TV that keeps the button for its own home, or one where Android's own way was tried and did not do it:
        // from now on the press itself brings this home back (HomeKey.kt). There is nothing to ask Android then.
        val keeps = HomeRole.keepsHome(this) || wentElsewhere
        if (keeps && FireHome.watchReady(this)) FireHome.watchHomes = true
        FireHome.poke()
        checking = true; wentAway = false
        if (!keeps && HomeRole.way(this) == HomeAsk.Way.ROLE && !HomeRole.held(this)) { askSince = System.currentTimeMillis(); main.post(ask) }
        else js("window.tv && tv.homeStep && tv.homeStep('press')")
    }

    private val ask = object : Runnable {
        override fun run() {
            if (askSince == 0L || isFinishing || isDestroyed) return
            if (!HomeAsk.readyToAsk(HomeRole.aliasListed(this@HomeActivity), System.currentTimeMillis() - askSince, front && hasWindowFocus())) {
                main.postDelayed(this, 250)
                return
            }
            if (HomeRole.request(this@HomeActivity)) return   // Android's question is up: onActivityResult has the answer
            askSince = 0L; wentAway = false
            js("window.tv && tv.homeStep && tv.homeStep('press')")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(req, res, data)
        if (req != HomeRole.REQUEST) return
        askSince = 0L; wentAway = false
        val held = HomeRole.held(this)
        if (!held) { checking = false; if (!FireHome.watchHomes) App.setHomeEnabled(this, false) }
        js("window.tv && tv.homeStep && tv.homeStep('${if (held) "press" else "declined"}')")
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        HomeKey.stop()   // the person is using the home: it has arrived
        // the mic or search button: the TV's own assistant opens, the page never sees it (not for a child: it can open any app)
        if (!Kids.isKid(Now.who)) VoiceKeys.handle(this, e)?.let { return it }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP && ready) js("window.tv && tv.back()"); return true }
        // Long press MENU opens setup, so the home screen can always reach it. Android marks a long
        // press on the repeated key down while the button is held (repeat 1, FLAG_LONG_PRESS), never
        // on the key up, so the old check on the key up never matched. The page opens a card's menu
        // on a short MENU press, so the press is held back until it is known: held, setup opens and
        // the page sees nothing; let go before that, the page gets the whole press then.
        if (e.keyCode == KeyEvent.KEYCODE_MENU) {
            when {
                e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 -> menuHeld = false
                e.action == KeyEvent.ACTION_DOWN -> if (!menuHeld) {
                    menuHeld = true
                    // Kids mode: a kids profile cannot reach setup; a parent switches profile with the PIN first
                    if (!Kids.isKid(Now.who)) startActivity(Intent(this, SetupActivity::class.java))
                }
                e.action == KeyEvent.ACTION_UP && !menuHeld -> {
                    super.dispatchKeyEvent(KeyEvent.changeAction(e, KeyEvent.ACTION_DOWN))
                    return super.dispatchKeyEvent(e)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(e)
    }
    private var menuHeld = false

    private fun js(code: String) { web?.takeIf { ready }?.evaluateJavascript(code, null) }

    private fun hideBars() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.decorView.windowInsetsController?.let {
                it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            // Android 9 and 10 (many Fire TV sticks and older Android TVs) only have the old flags
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    // ---------------------------------------------------------------- what the page can ask for (window.TVOS)

    inner class Native {
        @JavascriptInterface fun apps(): String {
            val out = JSONArray()
            for (a in AppList.all()) {
                if (a.pkg == packageName) continue
                val ai = a.info.activityInfo
                out.put(JSONObject().put("package", ai.packageName).put("label", a.label)
                    .put("hasBanner", ai.banner != 0 || ai.applicationInfo.banner != 0))
            }
            return out.toString()
        }
        @JavascriptInterface fun launch(pkg: String): Boolean {
            val i = Tv.launchIntent(pkg) ?: return false
            HomeKey.stop()
            main.post { runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            return true
        }
        @JavascriptInterface fun openSettings(): Boolean = runCatching { Tv.openSettings() }.isSuccess
        /** A Keep watching card from Android's Watch Next rows (#122): the page opens it here, as the TV home app does. */
        @JavascriptInterface fun openWatchNext(id: String): Boolean = runCatching { WatchNext.open(id) }.getOrDefault(false)
        @JavascriptInterface fun version(): String = BuildConfig.VERSION_NAME
        /** The TV's own 12 or 24 hour setting (couch-tv #221); a clock chosen in Home settings wins over it. */
        @JavascriptInterface fun is24Hour(): Boolean = android.text.format.DateFormat.is24HourFormat(this@HomeActivity)

        // ---- Halal TV: the welcome (tv-home/web/welcome.js) and Home settings, About ----
        /** What this TV is, for sensible defaults: memory, Android version, time zone (Device.facts). */
        @JavascriptInterface fun facts(): String = Device.facts(this@HomeActivity).toString()
        /** "held": the Home button opens this home, as far as Android and this app know. "ask": it can be asked for.
         *  Where the TV keeps the button Android's default means nothing (its own home comes up anyway), so there only
         *  a Home press that worked, or the watch being on, counts. */
        @JavascriptInterface fun homeState(): String {
            val c = this@HomeActivity
            if (!App.homeEnabled(c)) return "ask"
            if (HomeRole.keepsHome(c) && !FireHome.watchReady(c)) return "ask"   // the switch it needs has been turned off since
            val sure = Store.bool("home_works") || FireHome.watchHomes
            return if (sure || (HomeRole.held(c) && !HomeRole.keepsHome(c))) "held" else "ask"
        }
        /** on: switched on; works: the Home button has opened it; keeps: the TV keeps the button for its own home;
         *  ready: this app may bring its home back (HomeKey.kt); usage, overlay: the TV's two switches. */
        @JavascriptInterface fun home(): String = JSONObject()
            .put("on", App.homeEnabled(this@HomeActivity)).put("held", HomeRole.held(this@HomeActivity)).put("works", Store.bool("home_works"))
            .put("usage", FireHome.usageAllowed).put("overlay", android.provider.Settings.canDrawOverlays(this@HomeActivity))
            .put("overlay_needed", android.os.Build.VERSION.SDK_INT >= 29).put("watch", FireHome.watchHomes)
            .put("keeps", HomeRole.keepsHome(this@HomeActivity) || wentElsewhere).put("ready", FireHome.watchReady(this@HomeActivity))
            .put("heard", HomeKey.heardAt > 0).put("notes_ask", !PrayerNotify.mayShow(this@HomeActivity))
            .put("way", HomeRole.way(this@HomeActivity).name.lowercase()).put("google_tv", HomeRole.googleTv(this@HomeActivity)).toString()
        /** Switches the home on and asks Android; the answers come back as tv.homeStep(press, done, help, declined). */
        @JavascriptInterface fun requestHome(): Boolean { main.post { beginHome() }; return true }
        /** Back to the TV's own home. */
        @JavascriptInterface fun leaveHome(): Boolean {
            main.post { checking = false; askSince = 0L; FireHome.watchHomes = false; Store.putBool("home_works", false); App.setHomeEnabled(this@HomeActivity, false) }
            return true
        }
        /** Opens the TV's keyboard for the text box the page has just put the cursor in (some WebViews wait for another OK). */
        @JavascriptInterface fun showKeyboard(): Boolean {
            main.postDelayed({
                val v = web ?: return@postDelayed
                v.requestFocus()
                runCatching { getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
            }, 150)
            return true
        }
        /** The TV's own screen where the person switches one right on: "usage" or "overlay". */
        @JavascriptInterface fun openAccess(which: String): Boolean {
            val i = HomeRole.accessIntent(this@HomeActivity, which) ?: return false
            main.post { runCatching { startActivity(i) } }
            return true
        }
        /** The phone remote's address, a fresh code and both as a QR code (rows of 1 and 0). {} without a network. */
        @JavascriptInterface fun phoneLink(): String {
            val ip = App.lanAddress() ?: return "{}"
            val url = "http://$ip:${Store.port}/"
            val pin = Auth.pinForQr(60)
            return JSONObject().put("url", url).put("pin", pin).put("phones", Auth.phoneCount())
                .put("qr", JSONArray(Qr.rows("$url#pin=$pin"))).toString()
        }
        /** Android's own page about one app: its Uninstall button is there. */
        @JavascriptInterface fun appInfo(pkg: String): Boolean {
            if (!Store.PACKAGE.matches(pkg)) return false
            val i = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))
            if (i.resolveActivity(packageManager) == null) return false
            main.post { runCatching { startActivity(i) } }
            return true
        }
        /** The phone's screen: the QR code, the code and Service (SetupActivity). */
        @JavascriptInterface fun openPhone(): Boolean { main.post { runCatching { startActivity(Intent(this@HomeActivity, SetupActivity::class.java)) } }; return true }
        @JavascriptInterface fun openSettingsScreen(which: String): Boolean = runCatching { Tv.openSettingsScreen(which) }.isSuccess
        @JavascriptInterface fun keep(key: String, value: String) { getSharedPreferences("page", MODE_PRIVATE).edit().putString(key, value).apply() }
        @JavascriptInterface fun kept(key: String): String? = getSharedPreferences("page", MODE_PRIVATE).getString(key, null)
        @JavascriptInterface fun setScreenOff(off: Boolean): Boolean {
            main.post {
                runCatching {
                    val lp = window.attributes
                    lp.screenBrightness = if (off) 0.0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            }
            return true
        }
        /** Halal TV: keep the screen on for this many minutes while the home is in front (0: let go now),
         *  so Android's own screensaver does not start before the ayat screensaver. The window flag only
         *  counts while this window is showing, so another app or sleep is never held up. */
        @JavascriptInterface fun keepAwake(minutes: Int): Boolean {
            val m = minutes.coerceIn(0, 120)
            main.post {
                main.removeCallbacks(letGo)
                if (m > 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    main.postDelayed(letGo, m * 60_000L)
                } else letGo.run()
            }
            return true
        }
        @JavascriptInterface fun powerOff(): Boolean {
            Thread { runCatching { Tv.powerOff() } }.start()
            return true
        }

        /** The TV's inputs and switching to one: the home's Input menu and pinned input tiles (Tv.inputs). */
        @JavascriptInterface fun tvInputs(): String = Tv.inputs().toString()
        @JavascriptInterface fun openInput(id: String): Boolean = Tv.openInput(id)
        @JavascriptInterface fun openInputs(): Boolean = Tv.openInputs()
    }

    // ---------------------------------------------------------------- app tiles (same drawing as the computer-bridge launcher)

    private fun bannerImage(pkg: String): ByteArray? {
        banners[pkg]?.let { return it }
        val ri = AppList.of(pkg)?.info ?: return null
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(FLAP)
        val banner = AppIcons.sharp(ri.activityInfo.packageName, ri.activityInfo.bannerResource) ?: ri.activityInfo.loadBanner(packageManager)
            ?: ri.activityInfo.applicationInfo.loadBanner(packageManager)
        if (banner != null) { banner.setBounds(0, 0, 640, 360); banner.draw(c) }
        else iconTile(AppIcons.sharp(ri.activityInfo.packageName, ri.activityInfo.iconResource) ?: ri.loadIcon(packageManager), c)
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it); bmp.recycle() }.toByteArray()
        banners[pkg] = bytes
        return bytes
    }

    private fun iconTile(icon: Drawable, c: Canvas) {
        val n = 432
        val sq = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sq)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && icon is AdaptiveIconDrawable) {
            icon.background?.apply { setBounds(0, 0, n, n); draw(sc) }; icon.foreground?.apply { setBounds(0, 0, n, n); draw(sc) }
        } else { icon.setBounds(0, 0, n, n); icon.draw(sc) }
        val edge = sq.getPixel(2, n / 2)
        c.drawColor(edge)
        val size = 220
        c.drawBitmap(sq, null, android.graphics.Rect(320 - size / 2, 180 - size / 2, 320 + size / 2, 180 + size / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        sq.recycle()
    }

    override fun onDestroy() {
        if (shown?.get() === this) shown = null
        runCatching { unregisterReceiver(screenOn) }
        web?.let { web = null; it.stopLoading(); it.destroy() }
        super.onDestroy()
    }

    companion object {
        @Volatile private var shown: java.lang.ref.WeakReference<HomeActivity>? = null

        /** True while the home is resumed (in front). FireHome checks this after a move to front on Android 10 (issue #202). */
        fun isInFront(): Boolean = shown?.get()?.front == true

        /**
         * Shows settings saved by a phone or a setup tool straight away (#96). The home page reads
         * them again only in tv.resume(), when it comes back on screen, so after a save from
         * another device the dock and weather stayed as they were until Home was pressed.
         * Only while the home is on screen: behind another app, tv.resume() would start the
         * background video under it, and onResume reads everything again anyway. Saves that come
         * close together (a phone saving several things) make one refresh, not one each.
         */
        fun refresh() {
            refresher.removeCallbacks(refreshNow)
            refresher.postDelayed(refreshNow, 400)
        }

        /** An app came, went or changed (AppList): the dock shows it now if the home is on screen, else when it comes back. */
        fun appsChanged(pkg: String?) {
            refresher.post {
                val a = shown?.get()?.takeIf { !it.isFinishing && !it.isDestroyed } ?: return@post
                pkg?.let { a.banners.remove(it) }
                if (a.front) a.js("window.tv && tv.appsChanged && tv.appsChanged()")
            }
        }

        /**
         * Words from the phone into the field that is open on this home (the city, a person's name), in any language and with no
         * debugging at all. null: this home is not in front. false: it is, but no field is open. Not on the main thread.
         */
        fun type(text: String): Boolean? {
            val a = shown?.get()?.takeIf { it.front && it.ready } ?: return null
            val done = java.util.concurrent.CountDownLatch(1)
            var answer: String? = null
            refresher.post {
                val w = a.web
                if (w == null) done.countDown()
                else w.evaluateJavascript("window.tv && tv.typed ? tv.typed(${JSONObject.quote(text)}) : false") { answer = it; done.countDown() }
            }
            done.await(2, java.util.concurrent.TimeUnit.SECONDS)
            return answer == "true"
        }

        /**
         * The phone remote's arrows, OK and Back while the home is in front: pressed in this app's own window, so they need no
         * debugging. False: another screen is in front (another app takes keys only from Android itself), or no such key.
         */
        fun press(code: String, hold: Boolean): Boolean {
            val a = shown?.get()?.takeIf { it.front && it.ready } ?: return false
            val k = KeyEvent.keyCodeFromString(code)
            if (k !in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU)) return false
            refresher.post {
                a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k))
                refresher.postDelayed({ a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k)) }, if (hold) 800 else 40)
            }
            return true
        }

        /** What onNewIntent does, for when the home came back without a new intent (FireHome.bringForward). */
        fun home() {
            refresher.post {
                shown?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }?.let {
                    it.noteHome(Intent().putExtra(FROM_WATCH, true))
                    it.js("window.tv && tv.home()")
                }
            }
        }

        /** Extra on the intent that opens the home: the watch saw the TV's own home come forward (FireHome). */
        const val FROM_WATCH = "from_watch"

        private val refresher = Handler(Looper.getMainLooper())
        private val refreshNow = Runnable {
            val a = shown?.get()
            if (a != null && a.front && !a.isFinishing && !a.isDestroyed) a.js("window.tv && tv.resume()")
        }

        /**
         * 1 once the page can be looked at: its start cover gone, the scene showing done with its own fade in, and that
         * scene's photos decoded again and drawn. Chromium lets decoded photos go while the home is out of sight, and on a
         * TV with 2 GB the page was plain dark for 1.7 s until they were back.
         */
        private fun pageShown(turn: Int) = "(function(){var d=document,w=window,c=d.documentElement.classList;if(c.contains('home-wait'))return 0;c.remove('home-in');" +
            "var s=d.querySelector('#scenes .scene.on');if(s&&+getComputedStyle(s).opacity<0.98)return 0;" +
            "var k=w.__cover;if(!k||k.t!==$turn){k=w.__cover={t:$turn,ok:0};var a=s?[].slice.call(s.querySelectorAll('img')):[];" +
            "Promise.all(a.map(function(i){return i.getAttribute('src')&&i.decode?i.decode().then(null,function(){}):0}))" +
            ".then(function(){requestAnimationFrame(function(){requestAnimationFrame(function(){k.ok=1})})})}return k.ok})()"
        /** Whether the TV went off with this home in front (FireHome.onWake). */
        @Volatile var sleptHere = false
            private set
        @Volatile private var leftAt = 0L
        /** The TV's screensaver starts, over this home if it was in front a moment ago: going off from there counts too. */
        fun dreaming() { if (isInFront() || android.os.SystemClock.elapsedRealtime() - leftAt < 3_000) sleptHere = true }
        /** Somebody ended the screensaver: whether the TV goes off from this home is decided anew. */
        fun awake() { sleptHere = false }
        private const val COVER_MAX_MS = 9_000L     // past the page's own 6 s start limit (home-in.js)
        private const val COVER_SHARP_MS = 180_000L // how old a clock on the picture may be: 3 minutes
        private val GROUND = Color.BLACK
        private val FLAP = Color.parseColor("#131614")
    }
}
