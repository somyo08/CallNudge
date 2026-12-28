package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenStateTest {
    private val ready = Facts(
        enabled = true, missing = emptySet(), startBlocked = false, bluetoothOn = true, paired = true, simCount = 1,
        mode = BuzzMode.EVERYONE, chosen = 0, restricted = false, exempt = true,
    )

    private fun log(vararg newestFirst: String) = newestFirst.joinToString("\n") { "26 Dec 14:02:07  $it" }

    private fun state(
        facts: Facts = ready, log: String = "", rhythm: BuzzRhythm = BuzzRhythm.ECO, wholeCall: Boolean = true, headline: Headline = headline(facts),
    ) = screenState(facts, BuzzStyle.HARD, wholeCall, rhythm, lastCall(log), testRow(BuzzStyle.HARD, null, null),
        canAddWidget = true, time = { if (it == "26 Dec 14:02:07") "14:02" else error(it) }, headline)

    @Test fun equalFactsGiveEqualScreens() {
        assertEquals(state(), state())
        assertNotEquals(state(), state(ready.copy(bluetoothOn = false)))
    }

    @Test fun theExemptionIsOfferedOnceAndOnlyWhileItIsMissing() {
        assertFalse(state().background)
        // The headline offers it itself.
        assertFalse(state(ready.copy(exempt = false)).background)
        assertTrue(state(ready.copy(exempt = false, bluetoothOn = false)).background)
        assertTrue(state(ready.copy(exempt = false, enabled = false)).background)
    }

    @Test fun aMissedCallHasItsOwnRow() {
        val missed = state(log = log("Call answered or ended", "Band did not respond: NO_LINK", "Incoming call"))
        assertEquals("The band was out of reach, 14:02", missed.missed?.english)
        assertEquals("Didn't buzz: the band was out of reach, 14:02", missed.recent.english)
        val buzzed = state(log = log("Band buzzed 40 times", "Call answered or ended", "Incoming call"))
        assertNull(buzzed.missed)
        assertEquals("Buzzed for a call, 14:02", buzzed.recent.english)
        assertNull(state().missed)
        assertEquals("No recent calls", state().recent.english)
    }

    @Test fun partsComeAndGo() {
        assertEquals(setOf(Part.ADD_WIDGET), state().parts)
        assertEquals(setOf(Part.BUTTON, Part.ADD_WIDGET), state(ready.copy(exempt = false)).parts)
        assertEquals(Part.entries.toSet(), state(ready.copy(exempt = false, bluetoothOn = false),
            log("Call answered or ended", "Band did not respond: NO_LINK", "Incoming call")).parts)
    }

    @Test fun aTappedButtonIsGoneOnceItWouldDoSomethingElse() {
        val tapped = Tapped(Part.BUTTON, HeadlineAction.TURN_ON_BLUETOOTH)
        assertTrue(state(ready.copy(bluetoothOn = false)).offers(tapped))
        assertFalse(state().offers(tapped))
        assertFalse(state(ready.copy(exempt = false)).offers(tapped))
        assertTrue(state().offers(Tapped(Part.ADD_WIDGET)))
        assertFalse(state().offers(Tapped(Part.BACKGROUND)))
    }

    @Test fun onlyAFailureWithTheSameWordsIsSaidAgain() {
        val fault = ready.copy(paired = false)
        val plain = headline(fault)
        val failed = headline(fault.copy(retry = Retry.FAILED))
        fun checking(from: Headline) = from.copy(button = HeadlineButton(say(R.string.checking), HeadlineAction.CHECK_PAIRED))
        assertTrue(failedAgain(checking(failed), failed))
        // The first failure brings new words, which are read by themselves.
        assertFalse(failedAgain(checking(plain), failed))
        assertFalse(failedAgain(failed, checking(failed)))
        assertFalse(failedAgain(checking(failed), headline(ready)))
        assertFalse(failedAgain(checking(failed), checking(failed)))
        assertFalse(failedAgain(failed, failed))
    }

    @Test fun onlyASecondResultWithTheSameWordsIsSaidAgain() {
        fun row(error: String?, at: Long) = testRow(BuzzStyle.HARD, null, end(33, error, at))
        assertTrue(endedAlike(row("BLUETOOTH_OFF", 1), row("BLUETOOTH_OFF", 2)))
        assertFalse(endedAlike(row("BLUETOOTH_OFF", 1), row("BLUETOOTH_OFF", 1)))
        assertFalse(endedAlike(row("BLUETOOTH_OFF", 1), row("NO_LINK", 2)))
        assertFalse(endedAlike(testRow(BuzzStyle.HARD, 0, null), row(null, 2)))
    }

    @Test fun theSwitchShowsTheWishWhateverTheHeadlineSays() {
        val refused = state(ready.copy(missing = setOf(Access.PHONE)))
        assertTrue(refused.on)
        assertEquals(HeadlineState.PERMISSION, refused.headline.state)
        assertFalse(state(ready.copy(enabled = false)).on)
    }

    @Test fun anOlderHeadlineCanStay() {
        val checking = headline(ready.copy(paired = false, retry = Retry.CHECKING))
        val shown = state(ready, headline = checking).headline
        assertEquals("Checking…", shown.button?.words?.english)
        assertEquals("No Fitbit Air paired", shown.title.english)
    }

    @Test fun theWholeCallLine() {
        assertEquals("Buzzes for 3 seconds, then briefly every 3 seconds.", state().wholeCallLine.english)
        assertEquals("Buzzes until the phone stops ringing.", state(rhythm = BuzzRhythm.FULL).wholeCallLine.english)
        assertEquals("Stops after 5 seconds at most.", state(wholeCall = false).wholeCallLine.english)
    }

    private fun end(pulses: Int, error: String?, at: Long = 1) = TestEnd(pulses, error, callActive = false, bluetoothOff = false, BuzzStyle.HARD, at)

    @Test fun withoutAResultTheRowDescribesTheStrength() {
        val row = testRow(BuzzStyle.MEDIUM, null, null)
        assertEquals(TestRow(caption(BuzzStyle.MEDIUM)), row)
        assertTrue(row.isCaption)
    }

    @Test fun aRunningTestAsksForPatienceAfterEightSeconds() {
        assertEquals("Reaching your band.", testRow(BuzzStyle.HARD, 0, null).words.english)
        assertEquals("Reaching your band.", testRow(BuzzStyle.HARD, 7_999, null).words.english)
        val slow = testRow(BuzzStyle.HARD, 8_000, null)
        assertEquals("Still working. This can take up to a minute.", slow.words.english)
        assertEquals(Mark.BAND, slow.mark)
        assertTrue(slow.running)
        assertFalse(slow.isCaption)
    }

    @Test fun aRunningTestHidesAnOldResult() = assertTrue(testRow(BuzzStyle.HARD, 0, end(33, null)).running)

    @Test fun resultsHaveTheirMarks() {
        fun row(pulses: Int, error: String?) = testRow(BuzzStyle.HARD, null, end(pulses, error))
        assertEquals(Mark.TICK, row(33, null).mark)
        assertEquals(Mark.NONE, row(0, null).mark)
        assertEquals(Mark.NONE, row(0, "BUSY").mark)
        assertEquals(Mark.ALERT, row(0, "NO_LINK").mark)
        assertEquals(listOf(false, false, false, true), listOf(row(33, null), row(0, null), row(0, "BUSY"), row(0, "NO_LINK")).map { it.failed })
        assertFalse(row(33, null).isCaption)
    }

    @Test fun twoResultsThatReadTheSameAreStillTwo() =
        assertNotEquals(testRow(BuzzStyle.HARD, null, end(0, "NO_LINK", at = 1)), testRow(BuzzStyle.HARD, null, end(0, "NO_LINK", at = 2)))

    @Test fun aCallInProgressIsLeftOut() {
        val before = arrayOf("Band buzzed 40 times", "Call answered or ended", "Incoming call")
        val now = log("Call answered or ended", "Band did not respond: NO_LINK", "Incoming call", *before)
        assertEquals(CallEnd.MISSED, lastCall(now).newest?.end)
        assertEquals(CallEnd.BUZZED, lastCall(beforeNewestCall(now)).newest?.end)
        assertNull(lastCall(beforeNewestCall(now)).missed)
        assertEquals("", beforeNewestCall(log("Watching for calls")))
        assertEquals("", beforeNewestCall(""))
    }
}
