package dev.couchtv.ontv

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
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
    private val icons = ConcurrentHashMap<String, ByteArray>()
    private val base get() = "http://127.0.0.1:${Store.port}"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        App.startService(this)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().setCookie(base, "couchtv_token=${Auth.internalToken}; path=/")
        val w = makeWeb()
        web = w
        shown = java.lang.ref.WeakReference(this)
        setContentView(w)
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
        web = null; ready = false
        banners.clear(); icons.clear()
        setContentView(View(this).apply { setBackgroundColor(GROUND) })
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

    override fun onStart() { super.onStart(); rebuildIfReleased() }

    /** Also called from onResume: the page can be released while this activity is paused but not stopped
     *  (partly covered), and then onStart never runs again, so it would stay blank. */
    private fun rebuildIfReleased() {
        if (web != null || isFinishing || isDestroyed) return
        val w = makeWeb()
        web = w
        setContentView(w)
        hideBars()
        load()
    }

    private fun makeWeb(): WebView = WebView(this).apply {
            setBackgroundColor(GROUND)
            isFocusable = true; isFocusableInTouchMode = true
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
                        web = null; ready = false
                        banners.clear(); icons.clear()
                        setContentView(View(this@HomeActivity).apply { setBackgroundColor(GROUND) })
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
                    val img = (if (isIcon) iconImage(pkg) else bannerImage(pkg)) ?: return null
                    return WebResourceResponse(if (isIcon) "image/png" else "image/jpeg", null, ByteArrayInputStream(img))
                }
            }
        }

    private fun load() { web?.loadUrl("$base/tv/") }

    override fun onResume() {
        super.onResume(); front = true; rebuildIfReleased(); hideBars()
        if (ready) js("window.tv && tv.resume()")
        homeCheck(false)
        Update.resumed(this)
    }
    // the video background stops while an app is in front
    override fun onPause() { super.onPause(); front = false; if (checking) wentAway = true; js("window.tv && tv.pause && tv.pause()") }
    @Volatile private var front = false
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); noteHome(i); js("window.tv && tv.home()") }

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
            for (ri in tvApps()) {
                val ai = ri.activityInfo
                out.put(JSONObject().put("package", ai.packageName).put("label", ri.loadLabel(packageManager).toString())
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
            val pin = Auth.livePin()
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

    private fun tvApps(): List<ResolveInfo> = Tv.tvLaunchables().filter { it.activityInfo.packageName != packageName }
        .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

    // ---------------------------------------------------------------- app tiles (same drawing as the computer-bridge launcher)

    private fun bannerImage(pkg: String): ByteArray? {
        banners[pkg]?.let { return it }
        val ri = tvApps().firstOrNull { it.activityInfo.packageName == pkg } ?: return null
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(FLAP)
        val banner = sharp(ri.activityInfo.packageName, ri.activityInfo.bannerResource) ?: ri.activityInfo.loadBanner(packageManager)
            ?: ri.activityInfo.applicationInfo.loadBanner(packageManager)
        if (banner != null) { banner.setBounds(0, 0, 640, 360); banner.draw(c) }
        else iconTile(sharp(ri.activityInfo.packageName, ri.activityInfo.iconResource) ?: ri.loadIcon(packageManager), c)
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

    // The dock's app icons. Drawn at 256 px from the app's sharpest icon (xxxhdpi where it has one),
    // not the TV's own density: a TV runs at xhdpi, where most icons are 96 px, and those looked soft
    // stretched over a dock tile on a big 4K screen (issue #17).
    private fun iconImage(pkg: String): ByteArray? {
        icons[pkg]?.let { return it }
        val ri = tvApps().firstOrNull { it.activityInfo.packageName == pkg }
        val d = ri?.let { sharp(pkg, it.activityInfo.iconResource) }
            ?: try { sharp(pkg, packageManager.getApplicationInfo(pkg, 0).icon) ?: packageManager.getApplicationIcon(pkg) } catch (e: Exception) { return null }
        val n = 256
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, n, n); d.draw(Canvas(bmp))
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it); bmp.recycle() }.toByteArray()
        icons[pkg] = bytes
        return bytes
    }

    /** An app's drawable at the highest density it ships (null if it has none we can read). */
    private fun sharp(pkg: String, res: Int): Drawable? {
        if (res == 0) return null
        return try {
            packageManager.getResourcesForApplication(pkg).getDrawableForDensity(res, DisplayMetrics.DENSITY_XXXHIGH, null)
        } catch (e: Exception) { null }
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

        private val GROUND = Color.parseColor("#0E1420")
        private val FLAP = Color.parseColor("#131614")
    }
}
