package dev.couchtv.ontv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Small JSON files and settings kept on the TV. Nothing here leaves the TV. */
object Store {
    private lateinit var dir: File
    private lateinit var ctx: Context
    private val prefs by lazy { ctx.getSharedPreferences("couchtv", Context.MODE_PRIVATE) }

    fun init(c: Context) {
        ctx = c.applicationContext
        dir = File(ctx.filesDir, "data").apply { mkdirs() }
    }

    /** The app's context, for the few readers that need Android itself (WatchNext). */
    fun context(): Context = ctx

    fun str(key: String, def: String? = null): String? = prefs.getString(key, def)
    fun putStr(key: String, v: String?) = prefs.edit().apply { if (v == null) remove(key) else putString(key, v) }.apply()
    fun bool(key: String, def: Boolean = false) = prefs.getBoolean(key, def)
    fun has(key: String) = prefs.contains(key)
    fun putBool(key: String, v: Boolean) = prefs.edit().putBoolean(key, v).apply()
    fun int(key: String, def: Int) = prefs.getInt(key, def)
    fun putInt(key: String, v: Int) = prefs.edit().putInt(key, v).apply()

    @Synchronized fun readJson(name: String): Any? = try {
        val f = File(dir, name)
        if (!f.isFile) null else f.readText().trim().let { if (it.startsWith("[")) JSONArray(it) else JSONObject(it) }
    } catch (e: Exception) { null }

    @Synchronized fun writeJson(name: String, v: Any) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(v.toString())
        tmp.renameTo(File(dir, name))
    }

    // ---------- settings the household can change from the phone (/setup) ----------
    val port get() = int("port", 5400)

    /** The people on the home's switch. Halal TV starts with nobody (couch-tv: "Person 1" and "Person 2"), so there is
     *  no switch until the household adds names in Home settings, People. */
    fun people(): JSONArray = (str("people")?.let { runCatching { JSONArray(it) }.getOrNull() }) ?: JSONArray()

    /** Weather place for the home screen. Defaults to a public example place; set your own in /setup. */
    fun weather(): JSONObject = (str("weather")?.let { runCatching { JSONObject(it) }.getOrNull() })
        ?: JSONObject().put("lat", 36.8969).put("lon", 30.7133).put("place", "Antalya").put("timezone", "Europe/Istanbul")   // Halal TV: Antalya until a place is chosen

    /** Where shows stream (JustWatch): the setup page's Country; without it, the country of the city chosen for the
     *  prayer times (Halal TV), then the TV's own region. */
    fun country(): String {
        val two = Regex("[A-Z]{2}")
        return str("country")?.takeIf { two.matches(it) }
            ?: (readJson("home-settings.json") as? JSONObject)?.optJSONObject("place")?.optString("country")?.takeIf { two.matches(it) }
            ?: java.util.Locale.getDefault().country?.takeIf { two.matches(it) } ?: "TR"
    }

    /** The public config the TV home and the phone remote read (same shape as the computer bridge). */
    fun publicConfig(): JSONObject = JSONObject()
        .put("people", Kids.attach(people()))   // a kids profile carries its shelf and its PIN's hash, never the PIN
        .put("weather", weather())
        .put("tvs", JSONArray().put(JSONObject().put("id", TV_ID).put("name", tvName()).also {
            // Only a Fire TV changes: its quick buttons gain Bluetooth and Network (its long-press
            // Home menu has neither) and Input (the TV's own HDMI picker).
            // Every other TV keeps the home's default buttons, exactly as before.
            if (FireHome.isFireTv) it.put("quick", JSONArray(listOf("sleep", "bluetooth", "network", "look", "input")))
        }))
        .put("default_tv", TV_ID)
        .put("mode", "on-tv")
        // the phone remote hides its Ask button and the ideas until somebody has set the assistant up
        .put("ask", JSONObject().put("enabled", Ask.enabled))
        // hi_res: the 4K copies of the photos are not in this app (build.gradle.kts, copyWeb).
        // inputs: HDMI ports pinned as dock tiles, in the TV home's home.inputs shape (docs/CONFIG.md),
        // left out when none are set.
        .put("home", JSONObject().put("hi_res", false).also { h -> inputs().takeIf { it.length() > 0 }?.let { h.put("inputs", it) } })

    /** Pinned inputs: [{port, label, icon, id?}], set from /api/settings "inputs". */
    fun inputs(): JSONArray = str("inputs")?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()

    fun tvName(): String = str("tv_name", "This TV") ?: "This TV"

    /** Watch Next in Keep watching (#122), with the TV home app's names and limits (docs/CONFIG.md):
     *  packages never listed, and at most this many cards from any one app (1 to 20, 5 if unset). */
    fun skipWatchNext(): Set<String> = runCatching {
        val a = JSONArray(str("skip_watch_next") ?: "[]")
        (0 until a.length()).map { a.optString(it) }.filter { PACKAGE.matches(it) }.toSet()
    }.getOrDefault(emptySet())
    /** The apps hidden on this TV's home (the streaming services asked about in the welcome, or by hand): an app nobody signed
     *  in to still posts Watch Next rows, and they do not belong in Keep watching either (couch-tv #504). */
    fun hiddenApps(): Set<String> = runCatching {
        val a = (readJson("home-settings.json") as? JSONObject)?.optJSONArray("hidden_apps") ?: JSONArray()
        (0 until a.length()).map { a.optString(it) }.filter { PACKAGE.matches(it) }.toSet()
    }.getOrDefault(emptySet())
    fun watchNextPerApp(): Int = (str("watch_next_per_app")?.toIntOrNull() ?: 5).coerceIn(1, 20)
    val PACKAGE = Regex("[A-Za-z0-9_.]{1,200}")

    const val TV_ID = "this-tv"

    // ---------- watch history (plays started from the phone, and what apps report) ----------
    @Synchronized fun history(): JSONArray = (readJson("history.json") as? JSONArray) ?: JSONArray()

    @Synchronized fun historyItem(id: String): JSONObject? {
        val h = history()
        for (i in 0 until h.length()) h.optJSONObject(i)?.let { if (it.optString("id") == id) return it }
        return null
    }

    /** Who is on the couch, kept across restarts (it was only in memory, so after a restart every
     *  play was logged to nobody). */
    fun who(): String? = str("who")
    fun saveWho(v: String?) = putStr("who", v)

    fun smartIdle(): JSONObject {
        val hs = (readJson("home-settings.json") as? JSONObject)?.optJSONObject("smart_idle") ?: JSONObject()
        val qh = hs.optJSONObject("quiet_hours") ?: JSONObject()
        val paused = hs.optInt("paused_idle_minutes", 30).let { if (it in listOf(0, 10, 15, 20, 30, 45, 60)) it else 30 }
        val qMin = qh.optInt("idle_minutes", 15).let { if (it in listOf(5, 10, 15, 20, 30)) it else 15 }
        return JSONObject()
            .put("enabled", hs.optBoolean("enabled", false))
            .put("paused_idle_minutes", paused)
            .put("quiet_hours", JSONObject()
                .put("enabled", qh.optBoolean("enabled", false))
                .put("start", qh.optString("start", "23:00"))
                .put("end", qh.optString("end", "06:00"))
                .put("idle_minutes", qMin))
    }

    /** Test knobs for the emulator tests only, set with `adb shell setprop`; a TV never has them.
     *  debug.couchtv.seen_after_s: seconds a title plays before it counts (default 60).
     *  debug.couchtv.clock_offset_s: moves Keep watching's clock forward, to test the 30 day drop off.
     *  debug.couchtv.keep_log: 1 logs every "what is playing" reading Keep watching sees (couchtv.keep). */
    fun testProp(name: String): Long? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.couchtv.$name") as String
    }.getOrNull()?.trim()?.toLongOrNull()

    /** Every new line gets its own id and this TV's id, so a Keep watching card opens the line it
     *  shows and only lines made since 0.9 (which say who and where) are listed. */
    @Synchronized fun addHistory(item: JSONObject) {
        val old = history()
        if (!item.has("id")) item.put("id", java.util.UUID.randomUUID().toString().replace("-", "").take(16))
        if (!item.has("tv")) item.put("tv", TV_ID)
        val out = JSONArray().put(item)
        for (i in 0 until minOf(old.length(), 499)) out.put(old.get(i))
        writeJson("history.json", out)
    }
}
