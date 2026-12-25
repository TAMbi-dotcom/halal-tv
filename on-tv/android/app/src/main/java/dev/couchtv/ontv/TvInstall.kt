package dev.couchtv.ontv

import android.content.Context
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/**
 * The phone puts this very app on a TV that has USB debugging on: it connects to the TV's ADB (the TV asks
 * its owner "Allow?"), copies its own APK over, installs it, gives it the rights a person would otherwise
 * switch on by hand, and opens it. The TV's welcome takes over from there. Nothing else on the TV changes.
 */
class TvInstall(private val c: Context, private val onStep: (String, Int) -> Unit) {
    private val link: AbsAdbConnectionManager = Adb.newLink(c)

    /** Why it stopped, for the phone's page (on-tv/web/phone/words.js has the sentences). */
    class Stopped(val why: String, msg: String = why) : IOException(msg)

    /** port: 5555, or the one wireless debugging announced. */
    fun run(host: String, port: Int) {
        try {
            onStep("connecting", 0)
            link.setTimeout(ALLOW_SECONDS, TimeUnit.SECONDS)
            onStep("allow", 0)
            val ok = try { link.connect(host, port) } catch (e: Exception) { Log.w(TAG, "connect $host:$port", e); throw Stopped("unreachable", e.message ?: "") }
            if (!ok) throw Stopped("refused")
            val sdk = shell("getprop ro.build.version.sdk").trim().toIntOrNull() ?: 0
            if (sdk in 1 until MIN_SDK) throw Stopped("old")
            val apk = File(c.applicationInfo.sourceDir)
            onStep("copying", 0)
            shell("rm -f $TMP")
            push(apk, TMP) { p -> onStep("copying", p) }
            onStep("installing", 0)
            val said = shell("pm install -r $TMP; rm -f $TMP", 240_000)
            TvInstallRules.failure(said)?.let { Log.w(TAG, "pm install: ${said.trim().take(300)}"); throw Stopped(it, said.trim().take(300)) }
            for (cmd in TvInstallRules.grants(c.packageName, sdk)) runCatching { shell(cmd) }
            runCatching { shell("am start -n ${c.packageName}/dev.couchtv.ontv.StartActivity") }
            onStep("done", 100)
        } finally { runCatching { link.disconnect() } }
    }

    /** Wireless debugging (Android 11 and newer): once, with the six digits the TV shows. */
    fun pair(host: String, port: Int, code: String): Boolean = link.pair(host, port, code)

    private fun shell(cmd: String, ms: Long = 20_000): String {
        val s = link.openStream("shell:$cmd")
        val out = java.io.ByteArrayOutputStream()
        val t = Thread {
            runCatching { s.openInputStream().use { i -> val b = ByteArray(8192); while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n) } } }
        }
        t.start(); t.join(ms)
        runCatching { s.close() }
        if (t.isAlive) throw Stopped("slow")
        return out.toString("UTF-8")
    }

    /** What `adb push` does: the sync service, as ADB's shell user, so pm install can read the file. */
    private fun push(file: File, remote: String, onPercent: (Int) -> Unit) {
        val s = link.openStream("sync:")
        try {
            val out = s.openOutputStream(); val inp = DataInputStream(s.openInputStream())
            fun head(id: String, n: Int) = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(id.toByteArray(Charsets.US_ASCII)).putInt(n).array()
            val spec = "$remote,${0x8000 or 0x1a4}".toByteArray()   // a plain file, rw-r--r--
            out.write(head("SEND", spec.size) + spec)
            val total = file.length().coerceAtLeast(1); var sent = 0L; var shown = -1
            file.inputStream().use { fin ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = fin.read(buf); if (n < 0) break
                    out.write(head("DATA", n)); out.write(buf, 0, n)
                    sent += n
                    val p = (sent * 100 / total).toInt()
                    if (p != shown) { shown = p; onPercent(p) }
                }
            }
            out.write(head("DONE", (System.currentTimeMillis() / 1000).toInt())); out.flush()
            val id = ByteArray(4).also { inp.readFully(it) }.toString(Charsets.US_ASCII)
            val len = ByteBuffer.wrap(ByteArray(4).also { inp.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN).int
            if (id != "OKAY") {
                val why = if (id == "FAIL" && len in 1..4096) ByteArray(len).also { inp.readFully(it) }.toString(Charsets.UTF_8) else id
                throw Stopped(if (why.contains("space", true)) "space" else "copy", why)
            }
        } catch (e: Stopped) { throw e } catch (e: Exception) { throw Stopped("copy", e.message ?: "") } finally { runCatching { s.close() } }
    }

    companion object {
        private const val TAG = "halaltv.install"
        const val TMP = "/data/local/tmp/halal-tv.apk"
        const val MIN_SDK = 23
        const val ALLOW_SECONDS = 90L
    }
}

/** The plain rules, tested on a computer (TvInstallRulesTest). */
object TvInstallRules {
    /** null: installed. Else why not, from what pm said. */
    fun failure(out: String): String? {
        if (out.lines().any { it.trim() == "Success" }) return null
        return when {
            out.contains("INSUFFICIENT_STORAGE") || out.contains("No space left", true) -> "space"
            out.contains("UPDATE_INCOMPATIBLE") || out.contains("INCONSISTENT_CERTIFICATES") || out.contains("signatures do not match", true) -> "other_key"
            out.contains("VERSION_DOWNGRADE") -> "newer"
            out.contains("USER_RESTRICTED") || out.contains("VERIFICATION_FAILURE") || out.contains("ABORTED") -> "blocked"
            out.contains("OLDER_SDK") -> "old"
            else -> "failed"
        }
    }

    /**
     * The rights a person would switch on in the TV's settings: notes over other apps, the Home button watch
     * (FireHome), and Android's own "continue watching" rows. All of them for this app only.
     */
    fun grants(pkg: String, sdk: Int): List<String> {
        require(Regex("[A-Za-z0-9_.]+").matches(pkg))
        val out = arrayListOf("appops set $pkg SYSTEM_ALERT_WINDOW allow", "appops set $pkg GET_USAGE_STATS allow",
            "pm grant $pkg " + if (sdk >= 29) "android.permission.READ_TV_LISTINGS" else "com.android.providers.tv.permission.READ_EPG_DATA")
        if (sdk >= 30) out += "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"
        return out
    }
}
