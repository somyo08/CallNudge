package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuzzStyleTest {
    @Test fun offersLightMediumHard() {
        assertEquals(listOf("Light", "Medium", "Hard"), BuzzStyle.entries.map { it.label })
    }
    @Test fun oldSavedStylesMoveToTheNewOnes() {
        assertEquals(BuzzStyle.LIGHT, BuzzStyle.fromSaved("LIGHT"))
        assertEquals(BuzzStyle.MEDIUM, BuzzStyle.fromSaved("STRONG"))
        assertEquals(BuzzStyle.HARD, BuzzStyle.fromSaved("RAPID"))
        assertEquals(BuzzStyle.HARD, BuzzStyle.fromSaved("VERY_RAPID"))
    }
    @Test fun missingOrUnknownIsHard() {
        assertEquals(BuzzStyle.HARD, BuzzStyle.fromSaved(null))
        assertEquals(BuzzStyle.HARD, BuzzStyle.fromSaved("other"))
    }
    @Test fun newStylesSurviveSaving() {
        BuzzStyle.entries.forEach { assertEquals(it, BuzzStyle.fromSaved(it.name)) }
    }
    @Test fun onlyLightKeepsTheWearersStrengthAndHardIsFastest() {
        assertFalse(BuzzStyle.LIGHT.high); assertTrue(BuzzStyle.MEDIUM.high); assertTrue(BuzzStyle.HARD.high)
        assertTrue(BuzzStyle.HARD.beatMillis!! < BuzzStyle.MEDIUM.beatMillis!!)
    }
}
