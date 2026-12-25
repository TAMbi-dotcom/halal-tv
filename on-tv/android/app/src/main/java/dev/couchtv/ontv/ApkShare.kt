package dev.couchtv.ontv

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream

/**
 * The other way from the phone to the TV, for a TV without USB debugging: the phone hands out this app's own
 * file on the Wi-Fi while its screen is open. On the TV the person types the short address (192.168.1.23:8080)
 * into Downloader or the TV's browser. Any address on this port is the file, so nothing else has to be typed.
 */
class ApkShare private constructor(c: Context, port: Int, private val onSent: (Int) -> Unit) : NanoHTTPD(port) {
    private val apk = File(c.applicationInfo.sourceDir)

    override fun serve(s: IHTTPSession): Response {
        if (s.uri.endsWith("favicon.ico")) return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
        val size = apk.length()
        val head = s.method == Method.HEAD
        // Only whole files: a TV that asks for a part gets the whole one, which every downloader accepts.
        val body = if (head) java.io.ByteArrayInputStream(ByteArray(0)) else Counted(FileInputStream(apk), size, onSent)
        return newFixedLengthResponse(Response.Status.OK, "application/vnd.android.package-archive", body, if (head) 0 else size).apply {
            addHeader("Content-Disposition", "attachment; filename=\"halal-tv.apk\"")
            if (head) addHeader("Content-Length", size.toString())
            addHeader("Cache-Control", "no-store")
        }
    }

    /** Tells the page how much of the file the TV has taken. */
    private class Counted(i: FileInputStream, private val size: Long, private val onSent: (Int) -> Unit) : FilterInputStream(i) {
        private var done = 0L; private var shown = -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) { done += n; val p = (done * 100 / size.coerceAtLeast(1)).toInt(); if (p != shown) { shown = p; onSent(p) } }
            return n
        }
    }

    companion object {
        /** On 8080, or the next free port near it. null when nothing could be opened. */
        fun start(c: Context, onSent: (Int) -> Unit): ApkShare? {
            for (port in listOf(8080, 8000, 8090, 8888)) {
                val s = ApkShare(c.applicationContext, port, onSent)
                try { s.start(60_000, true); return s } catch (e: Exception) { Log.i("halaltv.share", "port $port: ${e.message}") }
            }
            return null
        }
    }
}
