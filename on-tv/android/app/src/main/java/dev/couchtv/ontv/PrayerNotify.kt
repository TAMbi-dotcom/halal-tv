package dev.couchtv.ontv

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray

/**
 * Halal TV: the prayer note over whatever is on screen (YouTube, a film, Settings).
 *
 * The home page works the times out (prayer.js, with the method, madhab and offsets chosen in Home
 * settings) and hands this app the next eight days' notes through POST /api/prayer: [{at: epoch ms,
 * text}]. BridgeService, which stays running, looks every 15 seconds and shows each note once, for
 * ten seconds, as a small card at the top right, drawn over other apps ("Display over other apps").
 * Without that permission: up to Android 10 the same card as a toast, which needs none (so the welcome
 * does not ask there); newer Androids let an app in the background show plain words only, if at all.
 * While the home itself is on screen the page shows the note, so this stays quiet. No sound.
 */
object PrayerNotify {
    private const val KEY = "prayer.schedule"
    private const val TAG = "halaltv"
    private val main = Handler(Looper.getMainLooper())
    private val fired = HashSet<Long>()
    @Volatile private var started = false

    fun save(items: JSONArray) {
        val clean = JSONArray()
        for (i in 0 until minOf(items.length(), 120)) {
            val o = items.optJSONObject(i) ?: continue
            val at = o.optLong("at"); val text = o.optString("text").take(120)
            if (at > 0 && text.isNotBlank()) clean.put(org.json.JSONObject().put("at", at).put("text", text))
        }
        Store.putStr(KEY, clean.toString())
    }

    fun start(c: Context) {
        if (started) return
        started = true
        val ctx = c.applicationContext
        val tick = object : Runnable {
            override fun run() {
                runCatching { check(ctx) }.onFailure { Log.w(TAG, "prayer note", it) }
                main.postDelayed(this, 15_000)
            }
        }
        main.postDelayed(tick, 5_000)
    }

    private fun check(ctx: Context) {
        val list = Store.str(KEY)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return
        val now = System.currentTimeMillis()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val at = o.optLong("at")
            if (now < at || now - at > 90_000 || at in fired) continue
            fired.add(at)
            if (fired.size > 200) fired.clear()
            if (App.inForeground) continue          // the home page shows its own note
            show(ctx, o.optString("text"))
        }
    }

    private fun dp(ctx: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    /** Can the card show over other apps as things are? From Android 11 on only with "Display over other apps". */
    fun mayShow(ctx: Context): Boolean = Settings.canDrawOverlays(ctx) || Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q

    fun show(ctx: Context, text: String) {
        when {
            Settings.canDrawOverlays(ctx) -> overlay(ctx, text)
            mayShow(ctx) -> toast(ctx, text)
            else -> runCatching { Toast.makeText(ctx, "☾  $text", Toast.LENGTH_LONG).show() }
        }
    }

    /** A toast stays 3.5 seconds, and Android 8 and 9 keep only one of an app's at a time: three, one after the other, make the ten of the card. */
    @Suppress("DEPRECATION")
    private fun toast(ctx: Context, text: String) {
        for (k in 0L..2L) main.postDelayed({
            if (k == 0L || !App.inForeground) runCatching {
                Toast(ctx).apply {
                    view = card(ctx, text); duration = Toast.LENGTH_LONG
                    setGravity(Gravity.TOP or Gravity.END, dp(ctx, 32f), dp(ctx, 28f))
                }.show()
            }.onFailure { Log.w(TAG, "prayer note", it) }
        }, k * 3_500)
    }

    private fun card(ctx: Context, text: String) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(ctx, 18f), dp(ctx, 12f), dp(ctx, 22f), dp(ctx, 12f))
        background = GradientDrawable().apply {
            cornerRadius = dp(ctx, 18f).toFloat()
            setColor(Color.argb(232, 14, 18, 30))
            setStroke(dp(ctx, 1f), Color.argb(150, 236, 201, 128))
        }
        addView(TextView(ctx).apply {
            this.text = "☾"
            setTextColor(Color.rgb(236, 201, 128))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(0, 0, dp(ctx, 12f), 0)
        })
        addView(TextView(ctx).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        })
    }

    private fun overlay(ctx: Context, text: String) {
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return
        val card = card(ctx, text)
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(ctx, 32f); y = dp(ctx, 28f)
        }
        main.post {
            runCatching {
                wm.addView(card, lp)
                main.postDelayed({ runCatching { wm.removeView(card) } }, 10_000)
            }.onFailure { Log.w(TAG, "prayer note", it) }
        }
    }
}
