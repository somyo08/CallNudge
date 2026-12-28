package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuzzRhythmTest {
    private val beat = BuzzStyle.HARD.beatMillis!!
    private fun beats(rhythm: BuzzRhythm, seconds: Int, off: Long = 0) =
        (0 until seconds * 1_000L step beat).filter { rhythm.plays(it + off, beat) }

    @Test fun fullNeverPauses() = assertEquals(184, beats(BuzzRhythm.FULL, 22).size)
    @Test fun ecoIsSolidForThreeSecondsThenBursts() {
        val played = beats(BuzzRhythm.ECO, 22)
        assertEquals((0 until 3_000L step beat).toList(), played.takeWhile { it < 3_000 })
        assertEquals(25 + 6 * 4, played.size)
    }
    @Test fun ecoSavesAsMuchOnTheSlowerBeatOfMediumAndLight() {
        val medium = BuzzStyle.MEDIUM.beatMillis!!
        val due = (0 until 22_000L step medium)
        val share = due.count { BuzzRhythm.ECO.plays(it, medium) } * 100 / due.count()
        assertTrue("$share%", share in 20..35)
    }
    @Test fun sparseIsThreePulsesEveryFiveSeconds() = assertEquals(5 * 3, beats(BuzzRhythm.SPARSE, 22).size)
    @Test fun everyRhythmStartsAtOnceAndNeverRestsLongerThanItsPeriod() {
        for (rhythm in BuzzRhythm.entries) {
            val played = beats(rhythm, 300)
            assertEquals(0L, played.first())
            assertTrue(rhythm.name, played.zipWithNext().all { (a, b) -> b - a <= 5_000 })
        }
    }
    @Test fun lateBeatsDoNotChangeTheCount() {
        for (rhythm in BuzzRhythm.entries) assertEquals(rhythm.name, beats(rhythm, 22).size, beats(rhythm, 22, off = 25).size)
    }
    @Test fun aSolidStartCutByALostLinkIsNoticed() {
        var now = 5_000L
        val clock = RhythmClock(BuzzRhythm.ECO, 120) { now }
        assertFalse(clock.cutShort())
        clock.plays()
        now += 300
        assertTrue(clock.cutShort())
        now += 2_700
        assertFalse(clock.cutShort())
    }

    @Test fun theClockRunsOnThroughALostLink() {
        var now = 50_000L
        val clock = RhythmClock(BuzzRhythm.ECO, beat) { now }
        assertTrue(clock.plays())
        now += 4_500
        assertFalse(clock.plays())
        now += 1_200
        assertTrue(clock.plays())
    }
    @Test fun unknownNamesPlayEco() {
        assertEquals(BuzzRhythm.ECO, BuzzRhythm.fromSaved(null)); assertEquals(BuzzRhythm.ECO, BuzzRhythm.fromSaved("x"))
        BuzzRhythm.entries.forEach { assertEquals(it, BuzzRhythm.fromSaved(it.name)) }
    }
}
