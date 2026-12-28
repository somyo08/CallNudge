package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLogicTest {
    private class FakeBand : Band {
        var rings = 0; var stops = 0
        var done: ((Int, String?) -> Unit)? = null
        override fun ring(maxMillis: Long, onBuzzing: () -> Unit, done: (Int, String?) -> Unit) { rings++; this.done = done }
        override fun stop() { stops++ }
        fun finish(error: String? = null) { val d = done!!; done = null; d(3, error) }
    }
    private val band = FakeBand()
    private val pending = mutableListOf<() -> Unit>()
    private var finished = 0
    private val ringer = RingController(band, { _, a -> pending += a }, { 0 }, { true }, {}, CallNote(null, { 0 }) {}, onFinished = { finished++ })
    private fun runPending() { val p = pending.toList(); pending.clear(); p.forEach { it() } }

    @Test fun answeredCallStopsBuzzing() {
        ringer.setRinging(true); ringer.setRinging(false)
        assertEquals(1, band.stops)
        band.finish(); runPending()
        assertEquals(1, band.rings); assertEquals(1, finished)
    }
    @Test fun failureIsRetriedWhileRinging() {
        ringer.setRinging(true); band.finish("BUSY"); runPending()
        assertEquals(2, band.rings)
    }
    @Test fun failureAfterCallEndedIsNotRetried() {
        ringer.setRinging(true); band.finish("BUSY"); ringer.setRinging(false); runPending()
        assertEquals(1, band.rings); assertEquals(1, finished)
    }
    @Test fun secondCallWhileStoppingStillBuzzes() {
        ringer.setRinging(true); ringer.setRinging(false); ringer.setRinging(true)
        band.finish(); runPending()
        assertEquals(2, band.rings)
    }
    @Test fun staleRetryDoesNotDoubleRing() {
        ringer.setRinging(true); band.finish("BUSY")
        ringer.setRinging(false); ringer.setRinging(true)
        runPending()
        assertEquals(2, band.rings)
    }
    @Test fun ringsOnEitherSimAndStopsWhenAnswered() {
        val t = CallTracker().apply { retain(setOf(1, 2)) }
        assertFalse(t.update(1, Line.IDLE)); assertTrue(t.update(2, Line.RINGING)); assertFalse(t.update(2, Line.OFFHOOK))
    }
    @Test fun secondCallDuringACallBuzzes() {
        val t = CallTracker().apply { retain(setOf(1)) }
        assertFalse(t.update(1, Line.OFFHOOK))
        assertTrue(t.update(1, Line.RINGING)); assertFalse(t.update(1, Line.OFFHOOK))
    }
    @Test fun busyBandIsRetriedForAsLongAsItRings() {
        ringer.setRinging(true)
        repeat(20) { band.finish("BUSY"); runPending() }
        assertEquals(21, band.rings); assertEquals(0, finished)
    }
    @Test fun removedSimStopsBuzzing() {
        val t = CallTracker().apply { retain(setOf(1)) }
        assertTrue(t.update(1, Line.RINGING))
        assertFalse(t.retain(setOf(2)))
    }
    @Test fun lateReportAfterTheListenerIsGoneDoesNotStartABuzz() {
        val t = CallTracker().apply { retain(setOf(1)) }
        assertFalse(t.update(2, Line.RINGING))
        t.retain(emptySet()) // the service is shutting down
        assertFalse(t.update(1, Line.RINGING))
    }
    @Test fun buzzEndsOnlyAfterAndroidTwiceSaysThePhoneIsNotRinging() {
        val doubt = RingDoubt()
        assertFalse(doubt.heard(stillRinging = false)); assertFalse(doubt.heard(stillRinging = true))
        assertFalse(doubt.heard(stillRinging = false)); assertTrue(doubt.heard(stillRinging = false))
        doubt.reset(); assertFalse(doubt.heard(stillRinging = false))
    }
    @Test fun newSimStartsIdleAndKeepsAnotherSimsRinging() {
        val t = CallTracker().apply { retain(setOf(1)) }
        t.update(1, Line.RINGING)
        assertTrue(t.retain(setOf(1, 2)))
    }

    private var mode = BuzzMode.ONLY_CHOSEN
    private var clock = 0L
    private val buzzes = mutableListOf<Boolean>()
    private val gate = CallerGate({ mode }, { it == "mum" }, { _, a -> pending += a }, { clock }, {}, buzz = { buzzes += it })

    @Test fun chosenCallerBuzzes() {
        gate.ringing(true); assertTrue(buzzes.isEmpty())
        gate.caller("mum"); runPending(); gate.ringing(false)
        assertEquals(listOf(true, false), buzzes)
    }
    @Test fun otherOrHiddenCallerStaysQuiet() {
        gate.ringing(true); gate.caller("other"); gate.caller(""); runPending()
        assertTrue(buzzes.isEmpty())
    }
    @Test fun exceptModeIsTheReverse() {
        mode = BuzzMode.ALL_EXCEPT_CHOSEN
        gate.ringing(true); gate.caller("mum"); runPending(); gate.ringing(false)
        gate.ringing(true); gate.caller("other")
        assertEquals(listOf(false, true), buzzes)
    }
    @Test fun everyoneBuzzesWithoutWaitingForTheNumber() {
        mode = BuzzMode.EVERYONE; gate.ringing(true)
        assertEquals(listOf(true), buzzes)
    }
    @Test fun numberBeforeRingingCounts() {
        gate.caller("mum"); clock = 100; gate.ringing(true)
        assertEquals(listOf(true), buzzes)
    }
    @Test fun staleNumberIsNotUsedForTheNextCall() {
        gate.caller("mum"); clock = 60_000; gate.ringing(true)
        assertTrue(buzzes.isEmpty())
    }
    @Test fun missingNumberBuzzesAnyway() {
        gate.ringing(true); runPending()
        assertEquals(listOf(true), buzzes)
    }
    @Test fun oldWaitDoesNotAffectTheNextCall() {
        gate.ringing(true); gate.ringing(false); gate.ringing(true); gate.caller("other"); runPending()
        assertEquals(listOf(false), buzzes)
    }
    @Test fun peopleSurviveSaving() {
        val people = listOf(Person("k1", "A\tB", listOf("+91 1", "2")), Person("k2", "C", emptyList()))
        assertEquals(listOf(people[0].copy(name = "A B"), people[1]), Person.decode(Person.encode(people)))
    }

    @Test fun lateNumberStopsAnUnwantedBuzz() {
        gate.ringing(true); runPending(); gate.caller("other")
        assertEquals(listOf(true, false), buzzes)
    }
    @Test fun secondUnwantedCallerDoesNotSilenceAWantedOne() {
        gate.ringing(true); gate.caller("mum"); gate.caller("other")
        assertEquals(listOf(true), buzzes)
    }
    @Test fun oldBroadcastIsIgnoredWhileRinging() {
        clock = 60_000; gate.ringing(true); gate.caller("mum", arrivedAt = 0)
        assertTrue(buzzes.isEmpty())
    }

    private val events = mutableListOf<String>()
    private val recordingGate = CallerGate({ mode }, { it == "mum" }, { _, a -> pending += a }, { clock }, {},
        quiet = { events += "quiet $it" }, buzz = { events += "buzz $it" })

    @Test fun filterWithoutLeaveToSeeCallersBuzzesAtOnce() {
        assertEquals(BuzzMode.EVERYONE, BuzzMode.ONLY_CHOSEN.ifCallersVisible(false))
        assertEquals(BuzzMode.ALL_EXCEPT_CHOSEN, BuzzMode.ALL_EXCEPT_CHOSEN.ifCallersVisible(true))
        mode = mode.ifCallersVisible(false); gate.ringing(true)
        assertEquals(listOf(true), buzzes)
    }
    @Test fun unwantedCallIsKeptOnRecordForAsLongAsItRings() {
        recordingGate.ringing(true); recordingGate.caller("other"); runPending(); runPending()
        assertEquals(listOf("quiet true", "quiet true", "quiet true"), events)
        recordingGate.ringing(false); runPending()
        assertEquals(listOf("buzz false", "quiet false"), events.drop(3))
    }
    @Test fun wantedSecondCallerClearsTheRecordBeforeItBuzzes() {
        recordingGate.ringing(true); recordingGate.caller("other"); recordingGate.caller("mum"); runPending()
        assertEquals(listOf("quiet true", "buzz false", "quiet false", "buzz true"), events)
    }
    @Test fun recordWithNothingLeftDoesNotSilenceAWantedCaller() {
        // Written for an unwanted call before the app died. That call is over; a wanted one rings now.
        val gate = CallerGate({ mode }, { it == "mum" }, { _, a -> pending += a }, { clock }, {},
            interrupted = { true }, nothingLeft = { true }, quiet = { events += "quiet $it" }, buzz = { events += "buzz $it" })
        gate.ringing(true); gate.caller("mum")
        assertEquals(listOf("buzz true", "buzz false", "quiet false", "buzz true"), events)
    }
    @Test fun lateNumberDoesNotRepeatAFinishedBriefBuzz() {
        // No number came, the band buzzed its five seconds, and the call's own record now says none are left.
        var left = false
        val gate = CallerGate({ mode }, { it == "mum" }, { _, a -> pending += a }, { clock }, {},
            interrupted = { false }, nothingLeft = { left }, quiet = { events += "quiet $it" }, buzz = { events += "buzz $it" })
        gate.ringing(true); runPending(); left = true; gate.caller("mum")
        assertEquals(listOf("buzz true", "buzz true"), events) // the second is the ringer's no-op
    }
    @Test fun wantedCallLeavesNoQuietRecord() {
        recordingGate.ringing(true); recordingGate.caller("mum"); recordingGate.ringing(false)
        assertEquals(listOf("buzz true", "buzz false"), events)
    }
}
