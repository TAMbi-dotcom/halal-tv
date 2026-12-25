package dev.couchtv.ontv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.os.Build
import android.util.Log
import java.util.concurrent.Executors

/**
 * Halal TV: the apps this TV can open, with their names, read once and again only when an app comes, goes or changes.
 *
 * Reading them takes a slow box a good part of a second (three questions to Android, then a name out of every app), and the
 * home asked on every return to it, for every icon and for every banner, holding its page and the first presses of the
 * remote meanwhile. couch-tv keeps the list the same way in its other app (d6dd5c60).
 */
object AppList {
    class Item(val info: ResolveInfo, val label: String) { val pkg: String get() = info.activityInfo.packageName }

    @Volatile private var kept: List<Item>? = null
    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var listening = false

    /** By name. The first call reads them, the rest answer at once. */
    fun all(): List<Item> = kept ?: synchronized(lock) { kept ?: read().also { kept = it } }
    fun of(pkg: String): Item? = all().firstOrNull { it.pkg == pkg }

    private fun read(): List<Item> {
        val pm = App.instance.packageManager
        return Tv.tvLaunchables().map { Item(it, it.loadLabel(pm).toString()) }.sortedBy { it.label.lowercase() }
    }

    /** Read again behind the scenes and swapped in one step: until then the old list answers. */
    private fun again(changed: String?) = worker.execute {
        runCatching {
            val fresh = read()
            changed?.let { AppIcons.forget(it) }
            kept = fresh
            HomeActivity.appsChanged(changed)
        }.onFailure { Log.w("couchtv", "app list: ${it.message}") }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = again(i.data?.schemeSpecificPart)
    }

    fun listen(c: Context) {
        if (listening) return
        listening = true
        val apps = IntentFilter().apply {
            for (a in listOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_REPLACED, Intent.ACTION_PACKAGE_CHANGED)) addAction(a)
            addDataScheme("package")
        }
        val words = IntentFilter(Intent.ACTION_LOCALE_CHANGED)   // the names are in the TV's language
        runCatching {
            val app = c.applicationContext
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, apps, Context.RECEIVER_NOT_EXPORTED); app.registerReceiver(receiver, words, Context.RECEIVER_NOT_EXPORTED)
            } else { app.registerReceiver(receiver, apps); app.registerReceiver(receiver, words) }
        }.onFailure { listening = false; Log.w("couchtv", "app list: not listening: ${it.message}") }
        worker.execute { runCatching { all() } }   // ready before the home first asks
    }
}
