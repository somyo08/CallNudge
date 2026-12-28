package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whole calls played out in fake time against a band that behaves like the real one. */
class WholeCallTest {
    private var now = 0L
    private val queue = mutableListOf<Pair<Long, () -> Unit>>()
    private fun after(delay: Long, action: () -> Unit) { queue += now + delay to action }
    private fun runTo(time: Long) {
        while (true) {
            val next = queue.filter { it.first <= time }.minByOrNull { it.first } ?: break
            queue.remove(next); now = next.first; next.second()
        }
        now = time
    }

    private inner class SimBand : Band {
        /** Its process died: nothing more is heard from it. */
        fun die() { ring++; done = null; silence() }
        var linkUpAt = 0L
        /** How long an attempt takes to fail while the band is absent; null when it is present. */
        var absentFailMillis: Long? = null
        val ringsAt = mutableListOf<Long>()
        val buzzes = mutableListOf<LongRange>()
        private var since: Long? = null
        private var stopping = false
        private var ring = 0
        private var buzzing: (() -> Unit)? = null
        private var done: ((Int, String?) -> Unit)? = null

        override fun ring(maxMillis: Long, onBuzzing: () -> Unit, done: (Int, String?) -> Unit) {
            check(this.done == null) { "rang while another ring was running" }
            require(maxMillis in 1_000..300_000)
            ringsAt += now
            this.done = done; buzzing = onBuzzing; stopping = false
            val id = ++ring
            absentFailMillis?.let { wait -> after(wait) { if (id == ring) end("GATT_CONNECT") }; return }
            after(maxOf(0, linkUpAt - now) + SETUP) {
                when {
                    id != ring || this.done == null -> {}
                    stopping -> after(HANDOFF) { if (id == ring) end(null) }
                    else -> { since = now; onBuzzing(); after(maxMillis) { if (id == ring) quiet() } }
                }
            }
        }
        override fun stop() {
            stopping = true
            // Stopped during set-up, the band library ends the ring at once: nothing has been sent.
            if (since == null && done != null) { val id = ring; after(0) { if (id == ring) end(null) } } else quiet()
        }
        fun drop() { linkUpAt = now + LINK_BACK; if (done != null) end("GATT_DISCONNECTED") }
        fun lateBuzzing(): () -> Unit = buzzing!!
        val total get() = buzzes.sumOf { it.last - it.first }
        val isBuzzing get() = since != null

        private fun silence() { since?.let { buzzes += it..now }; since = null }
        private fun quiet() {
            if (since == null) return
            silence()
            val id = ring
            after(HANDOFF) { if (id == ring) end(null) }
        }
        private fun end(error: String?) { silence(); val d = done ?: return; done = null; d(if (error == null) 9 else 0, error) }
    }

    private var band = SimBand()
    private var whole = true
    private var started = 0
    private var finished = 0
    private val logs = mutableListOf<String>()
    private var note: CallNote.Saved? = null
    private var alive = Any()
    /** Built from what was saved, as the service does in a new process. */
    private fun newRinger(): RingController {
        val process = Any().also { alive = it }
        return RingController(band, { d, a -> after(d) { if (alive === process) a() } }, { now }, { whole }, { logs += it },
            CallNote(note, { now }) { note = it }, { started++ }, { finished++ })
    }
    private var ringer = newRinger()
    private fun crashAndRestart(downMillis: Long = 1_200) {
        band.die(); alive = Any()
        runTo(now + downMillis)
        band = SimBand(); ringer = newRinger()
    }

    @Test fun crashMidCallResumesBuzzing() {
        ringer.setRinging(true); runTo(20_000); crashAndRestart(); ringer.setRinging(true)
        whole = false // changed meanwhile; this call keeps what it started with
        runTo(60_000); assertTrue(band.isBuzzing); assertEquals(0, finished)
        ringer.setRinging(false); assertFalse(band.isBuzzing); runTo(70_000)
        assertEquals(1, finished); assertEquals(null, note)
    }

    @Test fun crashInBriefModeBuzzesOnlyForTheTimeLeft() {
        whole = false
        ringer.setRinging(true); runTo(SETUP + 3_000); crashAndRestart(); ringer.setRinging(true); runTo(60_000)
        // The note is up to two seconds old, so up to that much may be repeated.
        assertTrue("${band.total}", band.total in 2_000..4_000); assertEquals(1, finished)
    }

    @Test fun crashAfterABriefBuzzStaysQuiet() {
        whole = false
        ringer.setRinging(true); runTo(30_000); crashAndRestart(); ringer.setRinging(true); runTo(60_000)
        assertTrue(band.ringsAt.isEmpty()); assertEquals(2, finished)
    }

    @Test fun oldNoteDoesNotSilenceALaterCall() {
        whole = false
        ringer.setRinging(true); runTo(30_000); crashAndRestart(downMillis = 20_000); ringer.setRinging(true); runTo(90_000)
        assertEquals(5_000L, band.total)
    }

    @Test fun noteFromBeforeARebootIsIgnored() {
        assertEquals(null, CallNote(CallNote.Saved(500_000, 0), { 10_000 }) {}.interrupted())
    }

    @Test fun interruptedCallNeedsNoNumberAgain() {
        var buzzed = 0
        fun gate(interrupted: Boolean) =
            CallerGate({ BuzzMode.ONLY_CHOSEN }, { false }, ::after, { now }, {}, { interrupted }) { if (it) buzzed++ }
        gate(true).ringing(true); assertEquals(1, buzzed)
        gate(false).ringing(true); assertEquals(1, buzzed)
    }

    @Test fun unwantedCallerStaysQuietAfterARestart() {
        fun gate(): CallerGate {
            val process = alive
            val record = CallNote(note, { now }) { note = it }
            return CallerGate({ BuzzMode.ONLY_CHOSEN }, { false }, { d, a -> after(d) { if (alive === process) a() } }, { now }, {},
                interrupted = { record.interrupted() != null },
                quiet = { if (it) record.write(0) else record.clear() }) { ringer.setRinging(it) }
        }
        var filter = gate()
        filter.ringing(true); filter.caller("other"); runTo(10_000)
        crashAndRestart(); filter = gate()
        filter.ringing(true) // Android reports the call as new and does not send its number again
        runTo(40_000); assertTrue(band.ringsAt.isEmpty())
        filter.ringing(false); assertEquals(null, note)
    }

    @Test fun threeMinuteCallBuzzesThroughEveryDrop() {
        for (at in 31_000L..180_000L step 31_000) after(at) { band.drop() }
        ringer.setRinging(true); runTo(180_000)
        assertTrue(band.isBuzzing)
        ringer.setRinging(false)
        assertFalse(band.isBuzzing)
        runTo(400_000)
        assertEquals(6, band.ringsAt.size)
        assertEquals(180_000L, band.buzzes.last().last)
        band.buzzes.zipWithNext { a, b -> assertEquals(LINK_BACK + SETUP, b.first - a.last) }
        assertEquals(1, finished)
    }

    @Test fun callLongerThanOneRingKeepsBuzzing() {
        ringer.setRinging(true); runTo(700_000)
        assertTrue(band.isBuzzing)
        assertEquals(3, band.ringsAt.size)
        assertEquals(3, started)
    }

    @Test fun answerDuringADropStaysQuiet() {
        ringer.setRinging(true); runTo(31_000); band.drop()
        runTo(31_100); ringer.setRinging(false)
        assertEquals(1, finished)
        runTo(100_000)
        assertEquals(1, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun answerWhileReconnectingStaysQuiet() {
        ringer.setRinging(true); runTo(31_000); band.drop()
        runTo(31_500); assertEquals(2, band.ringsAt.size)
        ringer.setRinging(false); runTo(100_000)
        assertEquals(1, band.buzzes.size); assertEquals(2, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun answerDuringSessionSetupNeverBuzzes() {
        ringer.setRinging(true); runTo(SETUP / 2); ringer.setRinging(false)
        assertEquals(0, finished)
        runTo(60_000)
        assertTrue(band.buzzes.isEmpty()); assertEquals(1, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun absentBandIsTriedLessOftenButNeverGivenUpOn() {
        band.absentFailMillis = 0
        ringer.setRinging(true); runTo(180_000)
        val waits = band.ringsAt.zipWithNext { a, b -> b - a }
        assertEquals(RingController.RETRY_MILLIS.toList(), waits.take(6))
        assertTrue(waits.drop(6).all { it == 10_000L })
        assertEquals(0, finished)
        assertEquals(1, logs.count { "did not respond" in it })

        band.absentFailMillis = null; runTo(180_000 + 10_000 + SETUP)
        assertTrue(band.isBuzzing)
        // Having worked again, the next drop is retried quickly.
        runTo(200_000); band.drop(); runTo(200_000 + LINK_BACK + SETUP)
        assertTrue(band.isBuzzing)
    }

    @Test fun briefModeBuzzesForFiveSecondsThenStaysQuiet() {
        whole = false
        ringer.setRinging(true); runTo(60_000)
        assertEquals(5_000L, band.total); assertEquals(1, band.ringsAt.size); assertEquals(1, finished)
        ringer.setRinging(false); runTo(120_000)
        assertEquals(1, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun briefModeMakesUpOnlyTheTimeLostToADrop() {
        whole = false
        ringer.setRinging(true); runTo(SETUP + 2_000); band.drop(); runTo(60_000)
        assertEquals(5_000L, band.total); assertEquals(2, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun briefModeEndsRatherThanReconnectForAMoment() {
        whole = false
        ringer.setRinging(true); runTo(SETUP + 4_500); band.drop(); runTo(60_000)
        assertEquals(4_500L, band.total); assertEquals(1, band.ringsAt.size); assertEquals(1, finished)
    }

    @Test fun briefModeStillWaitsForAnAbsentBand() {
        whole = false; band.absentFailMillis = 0
        ringer.setRinging(true); runTo(30_000); band.absentFailMillis = null; runTo(90_000)
        assertEquals(5_000L, band.total)
    }

    @Test fun settingIsReadWhenTheCallStarts() {
        ringer.setRinging(true); whole = false; runTo(60_000)
        assertTrue(band.isBuzzing)
        ringer.setRinging(false); runTo(70_000)
        val before = band.total
        ringer.setRinging(true); whole = true; runTo(130_000)
        assertEquals(before + 5_000, band.total)
    }

    @Test fun secondCallRightAfterTheFirstGetsItsOwnFullBuzz() {
        whole = false
        ringer.setRinging(true); runTo(SETUP + 3_000)
        val late = band.lateBuzzing()
        ringer.setRinging(false); runTo(now + 100); ringer.setRinging(true)
        runTo(now + HANDOFF + SETUP / 2)
        assertEquals(2, band.ringsAt.size); assertEquals(0, finished)
        late()
        runTo(60_000)
        assertEquals(8_000L, band.total); assertEquals(1, finished)
    }

    @Test fun secondCallAfterAStopDuringSetupBuzzes() {
        ringer.setRinging(true); runTo(300); ringer.setRinging(false); runTo(400)
        assertEquals(1, finished) // stopped before the band was reached, the first ring ended at once
        ringer.setRinging(true); runTo(400 + SETUP)
        assertTrue(band.isBuzzing); assertTrue(band.buzzes.isEmpty())
        ringer.setRinging(false); runTo(40_000)
        assertEquals(2, finished); assertEquals(2, band.ringsAt.size)
    }

    @Test fun secondCallBeforeTheStoppedRingHasEndedBuzzes() {
        ringer.setRinging(true); runTo(300); ringer.setRinging(false); ringer.setRinging(true)
        runTo(20_000)
        assertTrue(band.isBuzzing); assertTrue(band.buzzes.isEmpty()); assertEquals(0, finished)
        ringer.setRinging(false); runTo(40_000)
        assertEquals(1, finished); assertEquals(2, band.ringsAt.size)
    }

    @Test fun retryLeftFromTheFirstCallDoesNotTouchTheSecond() {
        ringer.setRinging(true); runTo(31_000); band.drop()
        runTo(31_100); ringer.setRinging(false); ringer.setRinging(true)
        assertEquals(2, band.ringsAt.size)
        runTo(60_000)
        assertEquals(2, band.ringsAt.size); assertTrue(band.isBuzzing); assertEquals(1, finished)
    }

    private companion object { const val SETUP = 1_000L; const val HANDOFF = 400L; const val LINK_BACK = 800L }
}
