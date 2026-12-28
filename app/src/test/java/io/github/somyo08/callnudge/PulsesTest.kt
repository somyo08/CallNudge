package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Test

class PulsesTest {
    @Test fun theStripHasTheTrueRhythm() {
        assertEquals(listOf(4, 4, 10), BuzzStyle.entries.map { Pulses.starts(it).size })
        assertEquals(listOf(0L, 300L, 600L, 900L), Pulses.starts(BuzzStyle.LIGHT))
        assertEquals(listOf(0L, 300L, 600L, 900L), Pulses.starts(BuzzStyle.MEDIUM))
        assertEquals((0L..1_080L step 120).toList(), Pulses.starts(BuzzStyle.HARD))
    }
}
