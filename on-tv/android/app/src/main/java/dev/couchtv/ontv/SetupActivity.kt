package dev.couchtv.ontv

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The phone's screen on the TV: a QR code that opens the phone remote and pairs the phone in one go, with
 * the address and the code beside it for typing. It comes up when a phone asks for a code (App.showPin),
 * from Home settings, and on a long press of Menu. Below it, Service: the TV's own USB debugging, which is
 * optional, and giving the Home button back to the TV. Setting up itself is the home's welcome
 * (tv-home/web/welcome.js). Everything here is native, so it also works when the TV's WebView does not.
 */
class SetupActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var w: android.content.Context
    private lateinit var qr: ImageView
    private lateinit var address: TextView
    private lateinit var code: TextView
    private lateinit var phones: TextView
    private lateinit var adb: TextView
    private lateinit var leave: Button
    private var shownLink = ""
    private var note: String? = null   // said instead of the debugging line, once
    private val tick = object : Runnable { override fun run() { refresh(); main.postDelayed(this, 1500) } }
    private val pinListener: (String?) -> Unit = { main.post { refresh() } }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, size: Float, colour: Int = CREAM, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(colour); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, px(4), 0, px(4)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun button(t: String, on: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(CREAM); stateListAnimator = null
        setPadding(px(20), px(10), px(20), px(10))
        val face = GradientDrawable().apply { setColor(FLAP); cornerRadius = px(24).toFloat() }
        background = face
        setOnFocusChangeListener { _, has -> face.setColor(if (has) CREAM else FLAP); setTextColor(if (has) GROUND else CREAM) }
        setOnClickListener { on() }
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(12); topMargin = px(8) }
    }

    private fun row(vararg v: View) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; v.forEach { addView(it) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        App.startService(this)
        w = Words.context(this)
        window.decorView.layoutDirection = w.resources.configuration.layoutDirection

        qr = ImageView(this).apply {
            setBackgroundColor(Color.WHITE); setPadding(px(12), px(12), px(12), px(12)); scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(px(210), px(210)).apply { marginEnd = px(36) }
        }
        address = text("", 17f, CREAM_2)
        code = text("", 40f, GOLD, true)
        phones = text("", 15f, CREAM_2)
        val steps = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            addView(text(w.getString(R.string.phone_step1), 19f)); addView(text(w.getString(R.string.phone_step2), 19f))
            addView(address); addView(code); addView(phones)
        }
        val open = button(w.getString(R.string.btn_home)) { startActivity(Intent(this, HomeActivity::class.java)); finish() }
        leave = button(w.getString(R.string.btn_leave)) {
            FireHome.watchHomes = false; Store.putBool("home_works", false); App.setHomeEnabled(this, false)
            note = w.getString(R.string.leave_done); open.requestFocus(); refresh()
        }
        adb = text("", 15f, CREAM_2)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(48), px(27), px(48), px(27))
            addView(text(w.getString(R.string.phone_title), 32f, CREAM, true))
            addView(row(qr, steps).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(10), 0, px(6)) })
            addView(row(open, button(w.getString(R.string.btn_new_code)) { Auth.newPin(); refresh() },
                button(w.getString(R.string.btn_forget)) { Auth.forgetAll(); refresh() }))
            addView(text(w.getString(R.string.service_title), 20f, CREAM, true).apply { setPadding(0, px(22), 0, 0) })
            addView(text(w.getString(R.string.service_text), 15f, CREAM_2))
            addView(adb)
            addView(row(button(w.getString(R.string.btn_adb)) {
                note = null; adb.text = w.getString(R.string.adb_waiting)
                Thread { Adb.ensure(interactive = true); main.post { refresh() } }.start()
            }, button(w.getString(R.string.btn_dev)) { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }, leave))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(GROUND); addView(col, MATCH_PARENT, WRAP_CONTENT) })
        open.requestFocus()
        Auth.pinForQr(60)
        refresh()
    }

    override fun onResume() { super.onResume(); Auth.onPin(pinListener); main.post(tick) }
    override fun onPause() { super.onPause(); Auth.offPin(pinListener); main.removeCallbacks(tick) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); refresh() }

    private fun refresh() {
        val ip = App.lanAddress()
        val base = ip?.let { "http://$it:${Store.port}" }
        val pin = Auth.currentPin() ?: Auth.newPin()   // the last one ran out while this screen is up
        address.text = if (base != null) w.getString(R.string.phone_or, base) else w.getString(R.string.no_network)
        code.text = "${pin.take(3)} ${pin.drop(3)}"
        val link = if (base != null) "$base/#pin=$pin" else ""
        if (link != shownLink) {
            shownLink = link
            qr.visibility = if (link.isEmpty()) View.INVISIBLE else View.VISIBLE
            if (link.isNotEmpty()) qr.setImageDrawable(qrDrawable(link))
        }
        phones.text = w.getString(R.string.phones_paired, Auth.phoneCount())
        leave.visibility = if (App.homeEnabled(this)) View.VISIBLE else View.GONE
        val s = Adb.status()["state"]
        adb.text = note ?: when {
            Adb.connected -> w.getString(R.string.adb_on)
            s == "waiting_for_allow" || s == "connecting" -> w.getString(R.string.adb_waiting)
            s == "needs_pairing" -> w.getString(R.string.adb_pairing, "${base ?: ""}/setup")
            else -> w.getString(R.string.adb_off)
        }
    }

    private fun qrDrawable(link: String): BitmapDrawable {
        val m = Qr.matrix(link); val n = m.size
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        for (y in 0 until n) for (x in 0 until n) bmp.setPixel(x, y, if (m[y][x]) Color.BLACK else Color.WHITE)
        return BitmapDrawable(resources, bmp).apply { isFilterBitmap = false; setAntiAlias(false) }   // sharp squares, not a blur
    }

    companion object {
        private val GROUND = Color.parseColor("#0E1420")
        private val FLAP = Color.parseColor("#1E2738")
        private val CREAM = Color.parseColor("#F5F1E6")
        private val CREAM_2 = Color.parseColor("#B9BDC9")
        private val GOLD = Color.parseColor("#ECC980")
    }
}
