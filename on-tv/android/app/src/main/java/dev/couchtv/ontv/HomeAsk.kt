package dev.couchtv.ontv

/**
 * Making Halal TV the home screen from the TV itself, as plain decisions, so HomeAskTest checks them on a
 * computer. The lessons are couch-tv's (issue #98, TCL tests of November 2026): Android needs a moment to
 * take in a new home before it can be asked about it, and a home it says yes to is not always the one the
 * Home button opens. So nothing is promised here: the welcome asks the person to press Home, and only the
 * Home button arriving in this app counts as done.
 */
object HomeAsk {
    /** After switching the home on: wait at least this long before asking Android. */
    const val SETTLE_MS = 800L
    /** Ask anyway after this long, even if Android never listed the new home (some TVs answer slowly). */
    const val MAX_WAIT_MS = 4_000L

    fun readyToAsk(listed: Boolean, msSinceOn: Long, inFront: Boolean): Boolean =
        inFront && ((listed && msSinceOn >= SETTLE_MS) || msSinceOn >= MAX_WAIT_MS)

    /**
     * Android's choice of a home when several are installed: the one with the highest priority, and it only asks the
     * person when that is a draw. An app cannot have more than 0; the TV's own home often has. Then there is no
     * question to ask, and only bringing our home back works (HomeKey.kt). homes: package name to priority.
     */
    fun outranked(mine: String, homes: List<Pair<String, Int>>): Boolean = homes.any { it.first != mine && it.second > 0 }

    /** ROLE: Android 10 and newer ask with their own screen. PRESS: older ones ask by themselves at the next Home press. */
    enum class Way { ROLE, PRESS }
    fun way(sdk: Int, roleAvailable: Boolean): Way = if (sdk >= 29 && roleAvailable) Way.ROLE else Way.PRESS

    /**
     * What the welcome shows after the person was asked to press Home and this screen is in front again.
     * pressed: the Home button opened this app (by itself, or the watch brought it back).
     */
    enum class Check { DONE, HELP, WAIT }
    fun check(pressed: Boolean, wentAway: Boolean): Check = when {
        pressed -> Check.DONE
        wentAway -> Check.HELP   // Home went somewhere else, and the person found the way back
        else -> Check.WAIT
    }
}
