package dev.couchtv.ontv

/**
 * An app that says "playing" while its picture stands still (couch-tv #392): it reports again and again, always from the
 * same place. The same place twice means nothing by itself. An app may tell Android its place once, at the start, and leave
 * the rest to the clock (PlaybackState): counted as standing still, such a film never got into Keep watching, and the smart
 * idle timer would have switched the TV off in the middle of it. So only a fresh report counts. Plain Kotlin, StandStillTest.
 */
class StandStill(private val reports: Int = 2) {
    private var pkg: String? = null
    private var place = 0L
    private var at: Long? = null
    private var same = 0

    /** One reading of an app that says it plays: its place, and when it reported that. True: it does not move. */
    fun stands(pkg: String, place: Long, at: Long?): Boolean {
        if (pkg != this.pkg || place != this.place) same = 0
        else if (at != null && at != this.at) same++
        this.pkg = pkg; this.place = place; this.at = at
        return same >= reports
    }
    /** Paused, stopped or gone: start again. */
    fun clear() { pkg = null; same = 0; at = null }
}
