package dev.couchtv.ontv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandStillTest {
    @Test fun anAppThatLeavesItsPlaceToTheClockIsPlaying() {
        val s = StandStill()
        repeat(500) { assertFalse(s.stands("com.film", 1_000, 42_000)) }   // an hour of one single report
        assertFalse(s.stands("com.film", 900_000, 95_000))                 // it jumped ahead
    }
    @Test fun theSamePlaceReportedAgainAndAgainStandsStill() {
        val s = StandStill()
        assertFalse(s.stands("com.film", 1_000, 10))
        assertFalse(s.stands("com.film", 1_000, 20))
        assertTrue(s.stands("com.film", 1_000, 30))
        assertFalse(s.stands("com.film", 2_000, 40))                       // moving again
    }
    @Test fun anotherAppOrAPauseStartsAgain() {
        val s = StandStill()
        s.stands("com.film", 1_000, 10); s.stands("com.film", 1_000, 20)
        assertFalse(s.stands("com.other", 1_000, 30))
        s.stands("com.other", 1_000, 40)
        s.clear()
        assertFalse(s.stands("com.other", 1_000, 50))
    }
    @Test fun noTimeOfReportSaysNothing() {
        val s = StandStill()
        repeat(9) { assertFalse(s.stands("com.film", 1_000, null)) }
    }
}
