package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The record of the wearer's own strength, across rings and restarts. */
class StrengthTest {
    private var saved: Pair<Boolean?, Boolean> = null to false
    /** Built from what was saved, as the app does once per process. */
    private fun memory() = StrengthMemory(saved.first, saved.second) { k, o -> saved = k to o }
    private val strong = true
    private val gentle = false

    @Test fun firstStrongRingReadsBeforeItBuzzesAndOwesNothingAfterwards() {
        memory().run {
            val ring = begin(strong)
            assertEquals(StrengthMemory.Plan(high = true, readFirst = true, restoreLow = false), ring)
            original(ring, low = true); assertEquals(true to true, saved)
            ended(ring, restored = true)
        }
        assertEquals(true to false, saved)
    }
    @Test fun knownLowBuzzesAtOnceAndIsOwedFromTheStart() {
        saved = true to false
        assertFalse(memory().begin(strong).readFirst)
        assertEquals(true to true, saved)
    }
    @Test fun wearerLastSeenOnHighWaitsForTheRead() {
        // They may have gone back to Low since. A lost read would otherwise leave High behind unrecorded.
        saved = false to false
        memory().run { val ring = begin(strong); assertTrue(ring.readFirst); assertFalse(owed); original(ring, low = true) }
        assertEquals(true to true, saved)
    }
    @Test fun wearersOwnHighIsRespected() {
        saved = true to false
        memory().run { val ring = begin(strong); assertFalse(ring.restoreLow); original(ring, low = false); ended(ring, restored = true) }
        assertEquals(false to false, saved)
    }
    @Test fun lowLostInADropIsPutBackByTheNextRing() {
        saved = true to false
        memory().run {
            ended(begin(strong), restored = false)
            assertEquals(true to true, saved)
            val next = begin(strong)
            assertTrue(next.restoreLow)
            original(next, low = false) // the band reports the High the first ring left
            ended(next, restored = true)
        }
        assertEquals(true to false, saved)
    }
    @Test fun lowStaysOwedWhileNoRingCouldPutItBack() {
        saved = true to true
        memory().run { val ring = begin(strong); original(ring, low = false); ended(ring, restored = false) }
        assertEquals(true to true, saved)
        assertTrue(memory().repaired()); assertEquals(true to false, saved)
    }
    @Test fun gentleRingAfterALostStrongOneBuzzesAtLowAndClearsTheDebt() {
        saved = true to true
        memory().run {
            val ring = begin(gentle)
            assertEquals(StrengthMemory.Plan(high = false, readFirst = false, restoreLow = true), ring)
            original(ring, low = false); ended(ring, restored = true)
        }
        assertEquals(true to false, saved)
    }
    @Test fun gentleRingKeepsTheWearersStrengthAndLearnsIt() {
        memory().run {
            val ring = begin(gentle)
            assertEquals(StrengthMemory.Plan(null, readFirst = false, restoreLow = false), ring)
            original(ring, low = true); ended(ring, restored = true)
        }
        assertEquals(true to false, saved)
        memory().run { original(begin(gentle), low = false) }
        assertEquals(false to false, saved)
    }
    @Test fun ringThatSentNothingOwesNothingNew() {
        saved = true to false
        memory().run { notSent(begin(strong)) }
        assertEquals(true to false, saved)
        saved = true to true
        memory().run { notSent(begin(strong)) }
        assertEquals(true to true, saved)
    }
    @Test fun lowIsStillOwedAfterACrashMidRing() {
        memory().run { original(begin(strong), low = true) } // the process died here, with the band on High
        assertTrue(memory().owed)
    }

    @Test fun testThatGaveWayCannotEraseTheCallsDebt() {
        saved = true to false
        memory().run {
            val test = begin(strong)   // stopped before it reached the band, but its answer is still on its way
            val call = begin(strong)   // the call that took over, now buzzing at High
            assertTrue(call.restoreLow)
            notSent(test)              // the late answer
            assertEquals(true to true, saved)
            original(test, low = false); ended(test, restored = true)
            assertEquals(true to true, saved)
            ended(call, restored = true)
        }
        assertEquals(true to false, saved)
    }
    @Test fun repairAnsweredAfterARingBeganRecordsNothing() {
        saved = true to true
        memory().run {
            val ring = begin(strong)
            assertFalse(repaired()); assertEquals(true to true, saved)
            ended(ring, restored = false)
            assertTrue(repaired())
        }
        assertEquals(true to false, saved)
    }

    @Test fun errorsThatProveNothingWasSent() {
        listOf("BUSY", "AIR_NOT_FOUND", "AIR_NO_REPLY", "HANDSHAKE_TIMEOUT", "INVALID_GAP")
            .forEach { assertTrue(it, BandError.nothingSent(it)) }
        // These also happen mid-ring. Whether the session had begun decides then, not the code.
        listOf("GATT_DISCONNECTED", "GATT_CONNECT", "BLUETOOTH_PERMISSION", "HAPTIC_UNCONFIRMED", "RING_FAILED", "TIMEOUT", "DTLS")
            .forEach { assertFalse(it, BandError.nothingSent(it)) }
    }

    @Test fun repairIsTriedLessAndLessOftenForAnAbsentBand() {
        val minute = 60_000L
        assertEquals(listOf(2, 4, 8, 16, 32, 60, 60).map { it * minute }, (0..6).map(RepairPolicy::delay))
        assertEquals(60 * minute, RepairPolicy.delay(500))
        assertEquals(2 * minute, RepairPolicy.delay(-1))
    }
}
