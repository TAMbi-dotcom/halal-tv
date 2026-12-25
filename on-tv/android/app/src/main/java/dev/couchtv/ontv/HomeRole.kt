package dev.couchtv.ontv

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Making Halal TV the home screen with no computer (couch-tv issue #98). The home is an alias that is off
 * until the welcome (or Home settings, About) turns it on, so installing never takes the Home button. On
 * Android TV 10 or newer Android has its own "default home app" request; older ones ask at the next Home
 * press. On a TV whose own launcher keeps the Home button (keepsHome), the press itself brings this home back
 * (HomeKey.kt). It never switches off or removes the TV's own launcher.
 */
object HomeRole {
    const val REQUEST = 42
    private const val GOOGLE_TV_LAUNCHER = "com.google.android.apps.tv.launcherx"

    /** Google TV (the Google TV launcher is installed). Plain Android TV and the makers' own homes are not. */
    fun googleTv(c: Context): Boolean = installed(c, GOOGLE_TV_LAUNCHER)

    /**
     * The Home button opens the TV's own home here whatever the person chooses, so Android is not even asked:
     * Google TV opens its home by name, and another maker's home may have a higher priority than an app can have.
     */
    fun keepsHome(c: Context): Boolean = googleTv(c) || HomeAsk.outranked(c.packageName, homes(c))

    private fun homes(c: Context): List<Pair<String, Int>> = try {
        c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .mapNotNull { r -> r.activityInfo?.packageName?.let { it to r.priority } }
    } catch (e: Exception) { emptyList() }

    private fun installed(c: Context, pkg: String): Boolean = try {
        c.packageManager.getPackageInfo(pkg, 0); true
    } catch (e: Exception) { false }

    /** Whether Android lists this app's home alias as a home now (it takes a moment after the alias is switched on). */
    fun aliasListed(c: Context): Boolean = try {
        c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .any { it.activityInfo?.packageName == c.packageName }
    } catch (e: Exception) { false }

    /** Whether Android says this app is the default home right now. */
    fun held(c: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = c.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val ri = c.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == c.packageName
    }

    fun way(c: Context): HomeAsk.Way = HomeAsk.way(Build.VERSION.SDK_INT, Build.VERSION.SDK_INT >= 29 && runCatching {
        c.getSystemService(RoleManager::class.java)?.isRoleAvailable(RoleManager.ROLE_HOME) == true }.getOrDefault(false))

    /** Opens Android's own request; the answer comes back in onActivityResult. False when there is nothing to open. */
    fun request(a: Activity, code: Int = REQUEST): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val rm = a.getSystemService(RoleManager::class.java) ?: return false
            if (!rm.isRoleAvailable(RoleManager.ROLE_HOME)) return false
            a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), code)
            true
        } catch (e: Exception) { false }
    }

    /** The TV's own screens for the things only the person can switch on. The first one this TV has. */
    fun accessIntent(c: Context, which: String): Intent? {
        val me = android.net.Uri.parse("package:${c.packageName}")
        val tries = when (which) {
            "usage" -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, me), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            "overlay" -> listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, me), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            "home" -> listOf(Intent(Settings.ACTION_HOME_SETTINGS))
            else -> emptyList()
        } + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me) + Intent(Settings.ACTION_SETTINGS)
        return tries.firstOrNull { i -> c.packageManager.resolveActivity(i, 0)?.activityInfo?.exported == true }
    }
}
