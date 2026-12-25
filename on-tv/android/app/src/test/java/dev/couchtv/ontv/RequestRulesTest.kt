package dev.couchtv.ontv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestRulesTest {
    @Test fun addressesAndHomeNamesAreThisTv() {
        for (h in listOf("127.0.0.1:5400", "192.168.1.50:5400", "192.168.1.50", "localhost:5400", "[::1]:5400", "[fe80::1a2b]:5400",
            "mibox:5400", "MIBOX4.local:5400", "tv.lan", "tv.home.arpa:5400", "tv.home", "tv.localdomain:5400")) assertTrue(h, RequestRules.ownHost(h))
    }

    @Test fun namesFromTheInternetAreNot() {
        for (h in listOf(null, "", "evil.example:5400", "192.168.1.50.evil.example:5400", "300.1.1.1", "halal-tv.com", "a.local.evil.example")) assertFalse("$h", RequestRules.ownHost(h))
    }

    @Test fun onlyPagesFromThisServerMayAsk() {
        assertTrue(RequestRules.sameOrigin(null, "192.168.1.50:5400"))
        assertTrue(RequestRules.sameOrigin("http://192.168.1.50:5400", "192.168.1.50:5400"))
        assertFalse(RequestRules.sameOrigin("https://evil.example", "192.168.1.50:5400"))
        assertFalse(RequestRules.sameOrigin("null", "192.168.1.50:5400"))
        assertFalse(RequestRules.sameOrigin("http://192.168.1.50:8080", "192.168.1.50:5400"))
    }

    @Test fun formsAreNotJson() {
        assertTrue(RequestRules.isJson("application/json; charset=utf-8"))
        assertFalse(RequestRules.isJson("text/plain"))
        assertFalse(RequestRules.isJson(null))
    }
}
