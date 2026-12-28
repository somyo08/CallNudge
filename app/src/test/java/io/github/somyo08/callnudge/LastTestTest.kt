package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastTestTest {
    private val end = TestEnd(pulses = 33, error = null, callActive = false, bluetoothOff = false, style = BuzzStyle.HARD, at = 1_000)

    @Test fun aResultIsKeptForTenMinutes() {
        assertFalse(end.isOld(601_000))
        assertTrue(end.isOld(601_001))
    }
    @Test fun saysHowItEnded() = assertEquals(testWords(33, null, false, false, BuzzStyle.HARD), end.words)
}
