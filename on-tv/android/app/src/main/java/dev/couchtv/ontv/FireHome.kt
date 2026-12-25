package dev.couchtv.ontv

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.os.PowerManager
import android.os.Process
import android.util.Log

/**
 * Fire OS and the home button. Amazon's TVs start Amazon's launcher from the Home key by explicit
 * component: the default-home setting is ignored, and the launcher is a protected package that can
 * be neither disabled nor suspended. This watches for Amazon's home coming on screen and puts this
 * app's home back on top. Amazon's home still flashes up for a moment; without root that is as
 * good as Fire OS allows.
 *
 * Some Fire OS builds also block the TV's own ADB (adbd drops any connection made from the TV
 * itself), so there are three ways to watch, tried in this order:
 *
 *  1. The accessibility watcher (WatchService), event-driven. Needs two one-off grants over ADB
 *     from a computer, kept across reboots:
 *       adb shell pm grant org.halaltv.tv android.permission.WRITE_SECURE_SETTINGS
 *       adb shell appops set org.halaltv.tv SYSTEM_ALERT_WINDOW allow
 *     Fire OS 6 runs Amazon's own accessibility manager and never binds it (issue #50), so the
 *     setting reads as on while nothing listens: the app then falls through to the next way.
 *  2. App-usage events, polled while the screen is on. Needs usage access, the third grant (give it
 *     on every Fire TV: it is only used where the watcher is not connected):
 *       adb shell appops set org.halaltv.tv GET_USAGE_STATS allow
 *  3. The activity log over the TV's own ADB, where that still works (no polling).
 *
 * Runs only on a Fire TV (Amazon's launcher is installed) with "Use as home screen" on, so it does
 * nothing on Google TV or any other Android TV. Poked at boot, on every ADB connect and from the
 * home-screen switch; looks after its own reconnects, so no computer has to stay on.
 */
object FireHome {
    private const val TAG = "couchtv.firehome"
    const val AMAZON_HOME = "com.amazon.tv.launcher"
    // The Home key shows up as ActivityTaskManager starting Amazon's launcher with CATEGORY_HOME.
    // -T1 skips everything already logged, so an old line never causes a jump at start.
    private const val WATCH = "shell:logcat -T1 -v brief ActivityTaskManager:I '*:S'"
    private val lock = Any()
    @Volatile private var running = false
    @Volatile private var lastJump = 0L

    val isFireTv: Boolean get() = Tv.hasPackage(AMAZON_HOME)

    /** Usage access, the no-ADB way to see Amazon's home come forward. */
    val usageAllowed: Boolean
        get() = runCatching {
            App.instance.getSystemService(AppOpsManager::class.java)
                .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), App.instance.packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)

    /**
     * Halal TV, any other TV: the Home button of a Google TV, and of many makers' TVs, opens their own home whatever
     * the person chose (HomeRole.keepsHome). With this on, the press itself brings our home back (HomeKey.kt); the
     * usage events watch below is the second way, for a TV that opens its home without telling anyone. Both work with
     * no computer, no ADB and no accessibility service (Google Play Protect blocks a downloaded app that has one).
     * The welcome (tv-home/web/welcome.js) switches it on. Off until then.
     */
    var watchHomes: Boolean
        get() = Store.bool("home_watch")
        set(v) { Store.putBool("home_watch", v); if (v) { readHomes(); poke() } }

    val wanted: Boolean
        get() = App.homeEnabled(App.instance) && (isFireTv || watchHomes)

    /** What bringing our home back needs on this Android: from Android 10 on, the right to open a screen from behind. */
    fun watchReady(c: android.content.Context): Boolean = android.os.Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(c)

    /**
     * After a restart such a TV opens its own home first, and nobody has pressed Home. A box gets ours straight away.
     * A TV set may be on its way back to an HDMI input, so there only when usage access says its own home is in front.
     * Not when Android tells us late: the person may be watching something by then.
     */
    fun onBoot() {
        val c = App.instance
        if (!wanted || isFireTv || !HomeRole.keepsHome(c) || android.os.SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) return
        later.postDelayed({
            if (HomeActivity.isInFront()) return@postDelayed
            val home = frontIsHome()
            if (home == true || (home == null && Tv.inputs().length() == 0)) App.openHome(fromWatch = true)
            else Log.i(TAG, "after the restart something else is in front, Halal TV stays back")
        }, 2_000)
    }
    private const val BOOT_WINDOW_MS = 240_000L

    /**
     * The TV is switched on again. A TV that keeps the Home button for its own home often shows that home then, though the
     * person chose this one (couch-tv 0.13.26 and later, here in small). Two seconds on, when the TV has brought back what it
     * wants to, ours goes on top of the TV's own home and of nothing else: never over an HDMI input, a film or an app. Usage
     * access says what is in front. Without it: only on a box, which has no inputs, and only if this home was on when it went off.
     */
    fun onWake() {
        if (!wanted || isFireTv) return
        later.postDelayed({
            if (!wanted || HomeActivity.isInFront()) return@postDelayed
            val home = frontIsHome()
            if (home == true || (home == null && HomeActivity.sleptHere && Tv.inputs().length() == 0)) {
                Log.i(TAG, "switched on: the TV's own home is in front, Halal TV goes on top")
                App.openHome(fromWatch = true)
            }
        }, 2_000)
    }

    /** Is one of the TV's own homes the last screen that came forward? null: this app may not know (no usage access). */
    private fun frontIsHome(): Boolean? {
        if (!usageAllowed) return null
        if (homeClasses.isEmpty()) readHomes()
        return runCatching {
            val now = System.currentTimeMillis()
            val events = App.instance.getSystemService(UsageStatsManager::class.java).queryEvents(now - BOOT_WINDOW_MS, now)
            val e = UsageEvents.Event()
            var last: String? = null
            while (events.getNextEvent(e)) if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) last = e.className
            last?.let { it in homeClasses }
        }.getOrNull()
    }

    /**
     * Amazon's launcher package also holds Fire OS's Settings screens (`.ui.MainSettingsActivity`)
     * and search screens. Only an actual HOME activity counts, never the whole package.
     */
    fun isAmazonHome(pkg: String?, cls: String?) = FireHomeWindow.isHome(pkg, cls, homeClasses)

    /** The WatchService saw Amazon's home come on screen. */
    fun onAmazonHome() {
        if (wanted) jump()
    }

    /**
     * Any other TV (a Haier, a TCL, Google TV, issue #98): the Home key can open the maker's own
     * home by name and ignore the default home, so a home screen that is not this app coming
     * forward gets this one put back on top. Only the activities the TV lists as a HOME screen
     * count (never its Settings or setup screens), only with "Use as home screen" on, and only
     * while the person has switched the Home watch on in Accessibility (or a computer did).
     */
    @Volatile private var homeClasses: Set<String> = emptySet()
    fun readHomes() {
        val c = App.instance
        homeClasses = runCatching {
            c.packageManager.queryIntentActivities(
                android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)
                .filter { it.activityInfo.packageName != c.packageName }
                .map { it.activityInfo.name }.toSet()
        }.getOrDefault(emptySet())
    }
    /**
     * Xiaomi (opt-in, "patchwall_replace" on the setup page): Couch TV takes PatchWall's place.
     * On Xiaomi's Android TV builds PatchWall (com.mitv.tvhome.atv) is a launcher app, not the HOME:
     * the TV's partnercustomizer opens it by name from the remote's PatchWall button (KEYCODE_BUTTON_5,
     * see WatchService.onKeyEvent) and when the screen comes on, so no intent filter can claim it.
     * With the switch on, PatchWall coming forward (its tile, the button, power-on) opens Couch TV
     * instead (its own Settings screens are left alone), and at power-on Couch TV opens unless the TV
     * is going back to an HDMI or TV input. Tested on a Redmi MiTV-AXFR0 (Android 11).
     */
    const val PATCHWALL = "com.mitv.tvhome.atv"
    private const val TV_APP = "com.android.tv"
    val isXiaomi: Boolean = android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
    val replacePatchWall: Boolean get() = isXiaomi && Store.bool("patchwall_replace")

    fun isPatchWall(pkg: String?, cls: String?) =
        pkg == PATCHWALL && cls != null && cls.startsWith("com.mitv.") && !cls.contains("Settings", ignoreCase = true)
    /**
     * PatchWall coming forward. Not in the first moments after the screen came on (or the TV booted): the TV
     * opens PatchWall itself then, even when it is about to go back to an HDMI or TV input, and opening Couch
     * TV here would cover the input. onScreenOn decides for that window, after the input has had its say.
     */
    fun onPatchWall() {
        if (!replacePatchWall) return
        if (wakeAt > 0 && android.os.SystemClock.elapsedRealtime() - wakeAt < WAKE_WINDOW_MS) {
            Log.i(TAG, "PatchWall during a wake: left to the screen-on check")
            return
        }
        jump(force = true)
    }
    @Volatile private var wakeAt = 0L
    private const val WAKE_WINDOW_MS = 6_000L

    // The last real screen that came forward (the watch sees them all), so power-on needs no extra calls.
    private val notScreens = setOf("android", "com.android.systemui", "com.google.android.inputmethod.latin")
    @Volatile private var lastPkg: String? = null
    @Volatile private var amazonHomeInFront = false
    private val later = android.os.Handler(android.os.Looper.getMainLooper())
    fun seen(pkg: String?, cls: String?) {
        if (pkg == null || pkg in notScreens) return
        lastPkg = pkg
        amazonHomeInFront = isAmazonHome(pkg, cls)
    }

    /** Screen on or boot. The 2 s wait lets the TV bring its input back first (1.1 s after screen-on on the MiTV-AXFR0). */
    fun onScreenOn() {
        if (!replacePatchWall) return
        wakeAt = android.os.SystemClock.elapsedRealtime()
        later.removeCallbacksAndMessages(null)
        later.postDelayed({
            if (lastPkg == TV_APP) Log.i(TAG, "screen on: the TV is going back to an input, Halal TV stays back")
            else App.openHome()
        }, 2_000)
    }

    fun onOtherHome(pkg: String?, cls: String?) {
        if (pkg == null || cls == null || pkg == BuildConfig.APPLICATION_ID) return
        if (App.homeEnabled(App.instance) && cls in homeClasses) jump(force = true)
    }

    /** Cheap to call often: starts the watcher once, only while it is wanted. */
    fun poke() {
        if (!wanted) return
        selfEnableWatch()
        if (WatchService.connected) return   // event-driven: nothing to poll
        if (!isFireTv && !usageAllowed) return   // the ADB log route below only knows Amazon's home
        if (!isFireTv && homeClasses.isEmpty()) readHomes()
        if (!(usageAllowed || Adb.everAllowed || Adb.paired)) return
        synchronized(lock) {
            if (running) return
            running = true
        }
        Thread({ watch() }, "firehome").start()
    }

    /**
     * With the secure-settings grant (`pm grant ... WRITE_SECURE_SETTINGS`, once over ADB from a
     * computer), switch the accessibility watcher on, and back on when an update or a settings
     * reset switches it off.
     */
    private fun selfEnableWatch() {
        val c = App.instance
        if (!WatchService.present(c)) return   // the app people download has no accessibility service (src/watch)
        if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val cr = c.contentResolver
            val me = "${c.packageName}/${WatchService::class.java.name}"
            val cur = android.provider.Settings.Secure.getString(cr, "enabled_accessibility_services") ?: ""
            if (me !in cur.split(':')) {
                android.provider.Settings.Secure.putString(cr, "enabled_accessibility_services", if (cur.isEmpty()) me else "$cur:$me")
                Log.i(TAG, "switched the home watch service on")
            }
            android.provider.Settings.Secure.putInt(cr, "accessibility_enabled", 1)
        }.onFailure { Log.w(TAG, "could not switch the watch service on: ${it.message}") }
    }

    private fun watch() {
        try {
            while (wanted && !WatchService.connected) {
                if (usageAllowed) watchUsage() else if (isFireTv) watchAdb()
                Thread.sleep(3_000)
            }
        } catch (e: InterruptedException) {
        } finally {
            synchronized(lock) { running = false }
            Log.i(TAG, "watcher stopped")
            // "Use as home screen" may have come back on while the thread was winding down.
            if (wanted) poke()
        }
    }

    /** App-usage events, polled while the screen is on. No ADB involved. */
    private fun watchUsage() {
        Log.i(TAG, "watching for the TV's own home (usage events)")
        val usm = App.instance.getSystemService(UsageStatsManager::class.java)
        val power = App.instance.getSystemService(PowerManager::class.java)
        var since = System.currentTimeMillis()
        var lastStamp = since   // newest event already handled
        while (wanted && usageAllowed && !WatchService.connected) {
            Thread.sleep(if (power.isInteractive) 500 else 3_000)
            val now = System.currentTimeMillis()
            // Look back well past the last poll: on Fire OS 6 (Android 7.1) Amazon's home took 3 to 9 s to
            // come up after Netflix or Prime Video, and its MOVE_TO_FOREGROUND arrived in the usage log that
            // late, stamped with the earlier time, so a 1 s overlap missed it and Home stayed on Amazon's.
            // Events at or before lastStamp were handled already, so none causes a second jump.
            val events = runCatching { usm.queryEvents(since - USAGE_LOOKBACK_MS, now) }.getOrNull() ?: continue
            since = now
            val e = UsageEvents.Event()
            var amazonInFront = false
            while (events.getNextEvent(e)) {
                if (e.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
                if (e.timeStamp <= lastStamp) continue
                lastStamp = e.timeStamp
                Log.i(TAG, "front: ${e.packageName}")
                seen(e.packageName, e.className)   // keeps amazonHomeInFront true to the screen without the accessibility watch
                when {
                    isAmazonHome(e.packageName, e.className) -> amazonInFront = true
                    // the homes this TV lists (readHomes), by their own screen: never their settings or search
                    !isFireTv && e.packageName != BuildConfig.APPLICATION_ID && e.className != null && e.className in homeClasses -> amazonInFront = true
                    !isFireTv || e.packageName == BuildConfig.APPLICATION_ID || e.packageName == AMAZON_HOME -> amazonInFront = false
                }
            }
            if (amazonInFront) { Log.i(TAG, "the TV's own home came forward, jumping"); jump() }
        }
    }

    /** The activity log over the TV's own ADB: event-driven, for Fire OS builds that still allow it. */
    private fun watchAdb() {
        Log.i(TAG, "watching for Amazon's home (ADB log)")
        var guarded = false
        while (wanted && !usageAllowed && !WatchService.connected) {
            if (!Adb.connected) {
                guarded = false
                // Silent reconnect (the TV slept, adbd restarted). Never pops "Allow debugging?".
                if (!runCatching { Adb.ensure() }.getOrDefault(false)) { Thread.sleep(15_000); continue }
            }
            if (!guarded) { guard(); guarded = true }
            try {
                val stream = Adb.stream(WATCH)
                stream.openInputStream().bufferedReader().use { r ->
                    while (wanted) {
                        val line = r.readLine() ?: break
                        if ("android.intent.category.HOME" in line && AMAZON_HOME in line) jump()
                    }
                }
            } catch (e: Exception) { Log.w(TAG, "watch: ${e.message}") }
            Thread.sleep(3_000)
        }
    }

    private fun jump(force: Boolean = false) {
        if (!force && !wanted) return
        val now = System.currentTimeMillis()
        if (now - lastJump < JUMP_GAP_MS) {
            // One jump per press, not one per event. A second press inside the gap brings Amazon's home
            // back with no later window event to react to, so look again once the gap is over.
            recheck.removeCallbacks(again)
            recheck.postDelayed(again, lastJump + JUMP_GAP_MS - now)
            return
        }
        lastJump = now
        bringForward()
    }
    private const val JUMP_GAP_MS = 1200L
    private const val FRONT_CHECK_MS = 800L   // Android 10 and 11: how long to wait before checking the start worked
    private const val APP_SWITCH_MS = 5_500L  // Android 9 and older: just past the 5 s app-switch delay
    private const val USAGE_LOOKBACK_MS = 20_000L   // how far back each usage poll looks for late events
    private val recheck = android.os.Handler(android.os.Looper.getMainLooper())
    private val again = Runnable { if (amazonHomeInFront) { Log.i(TAG, "Amazon's home still in front after the gap"); jump() } }

    /**
     * Fire TV on Android 9 and older: Android holds an app's activity starts for 5 s after a Home press
     * (the app-switch delay). Seen on a Fire TV Cube (3rd gen, Fire OS 7.7.1.7): Amazon's home stayed up
     * for 5 s, and another press in that time buried the held start under Amazon's home for good.
     * Moving this app's own task to the front is not an activity start and was not held there. Only
     * when the home is the top of that task (setup shares it). Before the home has ever opened: a normal start.
     *
     * Halal TV: every TV with Android 9 or older, not only a Fire TV, moves the task: the same 5 s apply there, and
     * the Home press is what brings this home forward on them (HomeKey.kt).
     *
     * Android 10 and 11 hold a start for the same 5 s, and a moved task as well (issue #202, a Hisense; 4.5 to 5 s on the
     * Android 11 TV emulator), but not one that the system makes for the app: startBySystem. [FRONT_CHECK_MS] later we
     * look whether the home is in front and start it normally if not. Android 12 and newer hold nothing back.
     */
    fun bringForward() {
        val sdk = android.os.Build.VERSION.SDK_INT
        if (sdk >= 31) { App.openHome(fromWatch = true); return }
        if (sdk >= 29) {
            val asked = startBySystem()
            if (!asked) App.openHome(fromWatch = true)
            else recheck.postDelayed({
                if (!HomeActivity.isInFront()) {
                    Log.i(TAG, "the system did not start the home: starting it the plain way")
                    App.openHome(fromWatch = true)
                }
            }, FRONT_CHECK_MS)
            return
        }
        val task = runCatching {
            App.instance.getSystemService(android.app.ActivityManager::class.java).appTasks.firstOrNull {
                it.taskInfo.topActivity?.className == HomeActivity::class.java.name
            }
        }.getOrNull()
        if (task != null && runCatching { task.moveToFront() }.isSuccess) {
            Log.i(TAG, "the TV's own home came forward: moved the home's task to the front")
            HomeActivity.home()
            // Fire OS 6 and other old boxes (Android 7.1): the move is dropped silently inside the app-switch delay after a
            // Home press, and the usage watch sees no later event to react to, so Amazon's home stayed.
            // Look once the delay is over and start the home if Amazon's is still the one in front.
            if (sdk < 29) recheck.postDelayed({
                if (amazonHomeInFront && !HomeActivity.isInFront()) {
                    Log.i(TAG, "the move to front was dropped (app-switch delay): starting the home")
                    App.openHome(fromWatch = true)
                }
            }, APP_SWITCH_MS)
        } else {
            Log.i(TAG, "the TV's own home came forward: starting the home")
            App.openHome(fromWatch = true)
        }
    }

    /**
     * Hands Android a ready made "open the home" that the system itself carries out: ConnectivityManager sends one as soon as
     * there is a network like the one asked for, which on a TV in use is at once. A start made by the system is not held
     * after a Home press. The person has asked for this home on that button and allowed the app over others; the 5 s are
     * there against apps nobody asked. False: this Android would not take it.
     */
    private fun startBySystem(): Boolean = runCatching {
        val c = App.instance
        val open = android.app.PendingIntent.getActivity(c, 7,
            android.content.Intent(c, HomeActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(HomeActivity.FROM_WATCH, true),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm.activeNetwork == null) return false
        runCatching { cm.unregisterNetworkCallback(open) }   // the one from an earlier press
        cm.registerNetworkCallback(android.net.NetworkRequest.Builder().build(), open)
        recheck.postDelayed({ runCatching { cm.unregisterNetworkCallback(open) } }, 3_000)   // or a network that comes back later would open it again
        true
    }.onFailure { Log.w(TAG, "start by the system: ${it.message}") }.getOrDefault(false)

    /** The home the system falls back to for everything that is not the Home key itself. Best-effort. */
    private fun guard() {
        runCatching { Adb.shell("cmd package set-home-activity ${BuildConfig.APPLICATION_ID}/${App.HOME_ALIAS}", 8_000) }
    }
}
