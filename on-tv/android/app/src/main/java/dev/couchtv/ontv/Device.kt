package dev.couchtv.ontv

import android.app.Activity
import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/**
 * Halal TV is one file for the TV and the phone. On a TV it is the home screen; on a phone it finds
 * the TV on the Wi-Fi and puts itself there (PhoneActivity). This decides which one this device is.
 */
object DeviceRules {
    enum class Kind { TV, PHONE, ASK }

    /**
     * chosen: what the person answered before ("tv" or "phone"). usedAsTv: this app has already been a
     * home here, so an update never turns a working TV into a phone. ASK: a tablet, or a cheap box whose
     * firmware says it has a touch screen; only the person can tell.
     */
    fun kind(chosen: String?, usedAsTv: Boolean, tvMode: Boolean, leanback: Boolean, fireTv: Boolean,
             telephony: Boolean, touch: Boolean, smallestDp: Int): Kind = when {
        chosen == "tv" -> Kind.TV
        chosen == "phone" -> Kind.PHONE
        usedAsTv || tvMode || leanback || fireTv -> Kind.TV
        telephony -> Kind.PHONE
        !touch -> Kind.TV
        smallestDp < 600 -> Kind.PHONE
        else -> Kind.ASK
    }

    /** A box that struggles with blur, big shadows and moving scenes: 2 GB of memory or less (it reports a little under). */
    fun weak(ramMb: Long, lowRam: Boolean, cores: Int, sdk: Int): Boolean = lowRam || ramMb in 1..2300 || cores in 1..2 || sdk < 26
}

object Device {
    private const val CHOSEN = "device_kind"

    fun kind(c: Context): DeviceRules.Kind {
        val pm = c.packageManager
        fun has(f: String) = pm.hasSystemFeature(f)
        return DeviceRules.kind(Store.str(CHOSEN), Store.str("internal_token") != null || App.homeEnabled(c),
            c.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION,
            has(PackageManager.FEATURE_LEANBACK) || has("android.software.leanback_only") || @Suppress("DEPRECATION") has(PackageManager.FEATURE_TELEVISION),
            has("amazon.hardware.fire_tv"), has(PackageManager.FEATURE_TELEPHONY), has(PackageManager.FEATURE_TOUCHSCREEN),
            c.resources.configuration.smallestScreenWidthDp)
    }

    fun isTv(c: Context) = kind(c) == DeviceRules.Kind.TV
    fun choose(kind: String) = Store.putStr(CHOSEN, kind)

    private fun ramMb(c: Context): Long = runCatching {
        ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem / (1024 * 1024)
    }.getOrDefault(0L)

    private fun lowRam(c: Context) = runCatching { c.getSystemService(ActivityManager::class.java).isLowRamDevice }.getOrDefault(false)
    /** A TV or box with little to spare (DeviceRules.weak). */
    fun weak(c: Context) = DeviceRules.weak(ramMb(c), lowRam(c), Runtime.getRuntime().availableProcessors(), Build.VERSION.SDK_INT)

    /** What the home page may know about this TV, to pick sensible defaults (nothing of it leaves the TV). */
    fun facts(c: Context): JSONObject {
        val ram = ramMb(c)
        val cores = Runtime.getRuntime().availableProcessors()
        return JSONObject().put("sdk", Build.VERSION.SDK_INT).put("brand", Build.MANUFACTURER).put("model", Build.MODEL)
            .put("ram", ram).put("cores", cores).put("weak", weak(c))
            .put("timezone", TimeZone.getDefault().id).put("country", Locale.getDefault().country).put("language", Locale.getDefault().toLanguageTag())
    }
}

/** The app's icon, on a TV and on a phone: opens the home or the "put it on my TV" screen, and goes. */
class StartActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val next = if (Device.isTv(this)) HomeActivity::class.java else PhoneActivity::class.java
        runCatching { startActivity(Intent(this, next).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}
