package dev.couchtv.ontv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Halal TV: the Home button, heard the moment it is pressed. Many TVs keep that button for their own home: it has
 * a higher priority than any app can have (Android TV's own up to Android 9, many makers'), or it is opened by
 * name (Google TV). But before Android opens a home it tells every running app to close its dialogs, and says why:
 * "homekey". This app's service always runs, so it hears that and puts its own home back on top (FireHome.bringForward).
 *
 * What it needs: nothing up to Android 9; from Android 10 "Display over other apps", the same switch the reminders
 * over films use. No accessibility service, no usage access and no computer. FireHome's usage events stay as the
 * second way, for a TV that opens its home without a word.
 */
object HomeKey {
    private const val TAG = "couchtv.homekey"
    /** After the press: the TV's own home has been started by then, so ours lands on top of it. */
    private const val FIRST_MS = 90L
    /** Then a look whether it worked: a slow TV can bring its own home up later still. */
    private val LOOKS = longArrayOf(700, 900, 1_400)

    private val main = Handler(Looper.getMainLooper())
    private var look = 0
    @Volatile private var registered = false

    /** When this app last heard the button, on the clock that runs from the TV's start. The welcome tells a TV that says nothing by it. */
    @Volatile var heardAt = 0L
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getStringExtra("reason") != "homekey") return
            heardAt = android.os.SystemClock.elapsedRealtime()
            if (!FireHome.wanted) return
            stop()
            look = 0
            main.postDelayed(bring, FIRST_MS)
        }
    }

    private val bring = object : Runnable {
        override fun run() {
            if (!FireHome.wanted) return
            if (look == 0) FireHome.bringForward()
            else if (!HomeActivity.isInFront()) { Log.i(TAG, "the TV's own home is still in front, once more"); FireHome.bringForward() }
            if (look < LOOKS.size) main.postDelayed(this, LOOKS[look++])
        }
    }

    /** The person is already doing something else (a key on our home, an app opened from it): leave the screen to them. */
    fun stop() = main.removeCallbacks(bring)

    fun listen(c: Context) {
        if (registered) return
        registered = true
        val f = IntentFilter(@Suppress("DEPRECATION") Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) c.applicationContext.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
            else c.applicationContext.registerReceiver(receiver, f)
        }.onFailure { registered = false; Log.w(TAG, "not listening: ${it.message}") }
    }
}
