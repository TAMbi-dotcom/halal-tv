package dev.couchtv.ontv

import org.junit.Assert.*
import org.junit.Test

/** Halal TV's plain rules: what this device is, how the home is asked for, what the phone finds and installs. */
class WelcomeRulesTest {
    private fun kind(chosen: String? = null, used: Boolean = false, tvMode: Boolean = false, leanback: Boolean = false,
                     fire: Boolean = false, tel: Boolean = false, touch: Boolean = false, dp: Int = 540) =
        DeviceRules.kind(chosen, used, tvMode, leanback, fire, tel, touch, dp)

    @Test fun whatThisDeviceIs() {
        assertEquals("an Android TV", DeviceRules.Kind.TV, kind(leanback = true, tvMode = true))
        assertEquals("a box with no touch screen", DeviceRules.Kind.TV, kind())
        assertEquals("a phone", DeviceRules.Kind.PHONE, kind(tel = true, touch = true, dp = 411))
        assertEquals("a phone with no SIM part", DeviceRules.Kind.PHONE, kind(touch = true, dp = 393))
        assertEquals("a tablet or a cheap box that claims a touch screen", DeviceRules.Kind.ASK, kind(touch = true, dp = 720))
        assertEquals("the person said so", DeviceRules.Kind.TV, kind(chosen = "tv", tel = true, touch = true))
        assertEquals("already the home here", DeviceRules.Kind.TV, kind(used = true, tel = true, touch = true))
    }

    @Test fun weakBoxes() {
        assertTrue("Mi Box S", DeviceRules.weak(1980, false, 4, 28))
        assertTrue("a 1 GB YaOS TV", DeviceRules.weak(900, true, 4, 30))
        assertTrue("Android 7", DeviceRules.weak(3000, false, 4, 25))
        assertFalse("a 4 GB streamer", DeviceRules.weak(3800, false, 4, 34))
        assertFalse("memory unknown", DeviceRules.weak(0, false, 4, 34))
    }

    @Test fun askingForTheHome() {
        assertEquals(HomeAsk.Way.ROLE, HomeAsk.way(29, true))
        assertEquals("Android 9 asks at the next Home press", HomeAsk.Way.PRESS, HomeAsk.way(28, true))
        assertEquals("a maker without the role", HomeAsk.Way.PRESS, HomeAsk.way(34, false))
        assertFalse("too early", HomeAsk.readyToAsk(true, 100, true))
        assertTrue(HomeAsk.readyToAsk(true, 900, true))
        assertFalse("Android has not listed the new home yet", HomeAsk.readyToAsk(false, 900, true))
        assertTrue("it never does on some TVs", HomeAsk.readyToAsk(false, 4_000, true))
        assertFalse("another screen is in front", HomeAsk.readyToAsk(true, 9_000, false))
        assertEquals(HomeAsk.Check.DONE, HomeAsk.check(true, true))
        assertEquals("Home went to the TV's own screen", HomeAsk.Check.HELP, HomeAsk.check(false, true))
        assertEquals(HomeAsk.Check.WAIT, HomeAsk.check(false, false))
    }

    @Test fun whichHomeAndroidPicksByItself() {
        val me = "org.halaltv.tv"
        assertTrue("the TV's own home stands higher", HomeAsk.outranked(me, listOf("com.google.android.tvlauncher" to 2, me to 0)))
        assertFalse("a draw: Android asks", HomeAsk.outranked(me, listOf("com.maker.launcher" to 0, me to 0, "com.android.tv.settings" to -1000)))
        assertFalse(HomeAsk.outranked(me, listOf(me to 0)))
        assertFalse(HomeAsk.outranked(me, emptyList()))
    }

    @Test fun whereThePhoneLooks() {
        val n = TvScanRules.neighbours("192.168.1.42")
        assertEquals(253, n.size)
        assertTrue("192.168.1.50" in n)
        assertFalse("192.168.1.42" in n)
        assertTrue(TvScanRules.neighbours("fe80::1").isEmpty())
        assertTrue(TvScanRules.neighbours("300.1.1.1").isEmpty())
        assertTrue("Chromecast", TvScanRules.castHasScreen("465413", "Chromecast"))
        assertFalse("a speaker says so in its capabilities", TvScanRules.castHasScreen("199172", "Google Home Mini"))
        assertFalse(TvScanRules.castHasScreen(null, "Nest Audio"))
        assertTrue(TvScanRules.castHasScreen(null, "Smart TV Pro"))
        assertFalse("something that only answered the hello", TvScanRules.isTv(FoundTv("192.168.1.9")))
        assertTrue(TvScanRules.isTv(FoundTv("192.168.1.9", adb = true)))
    }

    @Test fun whatTheTvSaysAfterInstalling() {
        assertNull(TvInstallRules.failure("Success\n"))
        assertEquals("other_key", TvInstallRules.failure("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package org.halaltv.tv signatures do not match previously installed version; ignoring!]"))
        assertEquals("newer", TvInstallRules.failure("Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"))
        assertEquals("space", TvInstallRules.failure("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"))
        assertEquals("blocked", TvInstallRules.failure("Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]"))
        assertEquals("old", TvInstallRules.failure("Failure [INSTALL_FAILED_OLDER_SDK]"))
        assertEquals("failed", TvInstallRules.failure(""))
    }

    @Test fun onlyThisAppGetsRights() {
        val pkg = "org.halaltv.tv"
        for (sdk in listOf(28, 30, 34)) for (cmd in TvInstallRules.grants(pkg, sdk)) assertTrue(cmd, " $pkg " in cmd)
        assertTrue(TvInstallRules.grants(pkg, 28).any { "READ_EPG_DATA" in it })
        assertTrue(TvInstallRules.grants(pkg, 34).any { "READ_TV_LISTINGS" in it })
        assertThrows(IllegalArgumentException::class.java) { TvInstallRules.grants("a; reboot", 34) }
    }

    @Test fun whichVersionIsNewer() {
        assertTrue(UpdateRules.newer("0.2.1", "0.2.0"))
        assertTrue(UpdateRules.newer("v0.10.0", "0.9.9"))
        assertFalse(UpdateRules.newer("0.2.0", "0.2.0"))
        assertFalse(UpdateRules.newer("0.1.9", "0.2.0"))
    }

    // Read back with OpenCV when it was written (scripts are not part of the build); this keeps it as it was.
    @Test fun theQrCode() {
        val r = Qr.rows("http://192.168.1.42:5400/#pin=482913")
        assertEquals(29, r.size)
        assertTrue(r.all { it.length == 29 && it.all { c -> c == '0' || c == '1' } })
        for (row in listOf(0, 6)) { assertEquals("1111111", r[row].take(7)); assertEquals("1111111", r[row].takeLast(7)) }
        System.getenv("QR_OUT")?.let { dir ->
            for ((i, t) in listOf("http://192.168.1.42:5400/#pin=482913", "http://10.0.0.7:5400/#pin=000001", "http://192.168.100.254:5400/#pin=999999", "https://tambi-dotcom.github.io/halal-tv/").withIndex())
                java.io.File(dir, "qr$i.txt").writeText(t + "\n" + Qr.rows(t).joinToString("\n"))
        }
    }
}
