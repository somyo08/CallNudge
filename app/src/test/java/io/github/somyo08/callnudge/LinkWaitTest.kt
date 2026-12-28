package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkWaitTest {
    private var clock = 100_000L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val results = mutableListOf<LinkWait.Result>()
    private val wait = LinkWait({ clock }, { delay, action -> timers += clock + delay to action })
    private fun advance(millis: Long) {
        val end = clock + millis
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next); clock = next.first; next.second()
        }
        clock = end
    }

    @Test fun unknownOrOldLinkStartsAtOnce() {
        wait.whenSettled { results += it }
        wait.link(true)
        wait.whenSettled { results += it }
        assertEquals(listOf(LinkWait.Result.SETTLED, LinkWait.Result.SETTLED), results)
    }
    @Test fun waitsForTheLinkToComeBackAndSettle() {
        wait.link(true); wait.link(false)
        wait.whenSettled { results += it }
        advance(400); wait.link(true)
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun aLostCommandWaitsEvenIfAndroidReportsTheDropLate() {
        wait.link(true); wait.dropped(); advance(300)
        wait.whenSettled { results += it }
        advance(200); wait.link(false); advance(100); wait.link(true)
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun anotherDropWhileSettlingStartsTheWaitAgain() {
        wait.link(false); wait.whenSettled { results += it }
        wait.link(true); advance(1_000); wait.link(false); advance(500); wait.link(true)
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun repeatedUpReportsDoNotRestartTheWait() {
        wait.link(false); wait.link(true); advance(1_000); wait.link(true)
        wait.whenSettled { results += it }
        advance(LinkWait.SETTLE_MILLIS - 1_000)
        assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun absentBandIsReportedOnce() {
        wait.link(false); wait.whenSettled { results += it }
        advance(60_000)
        assertEquals(listOf(LinkWait.Result.NO_LINK), results)
    }
    @Test fun stoppingWhileWaitingEndsItOnce() {
        wait.link(false); wait.whenSettled { results += it }
        assertTrue(wait.cancel()); assertEquals(false, wait.cancel())
        wait.link(true); advance(60_000)
        assertEquals(listOf(LinkWait.Result.CANCELLED), results)
    }

    private var linkUp = false
    private var returns = 0
    /** As the app builds it: Android can be asked, and a long absence is noticed. */
    private val asking = LinkWait({ clock }, { delay, action -> timers += clock + delay to action }, probe = { it(linkUp) }, onReturn = { returns++ })

    @Test fun lostLinkIsFollowedByAskingRatherThanByLateReports() {
        asking.link(true); asking.dropped()
        asking.whenSettled { results += it }
        advance(600); linkUp = true; advance(150) // asked every 100 ms: down until 600, up at 700
        advance(750); asking.link(false); advance(50); asking.link(true) // Android reports the same loss 1.5 s late
        advance(700 + LinkWait.SETTLE_MILLIS - 1_550 - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun linkIsFoundEvenIfAndroidNeverReportsIt() {
        asking.link(true); asking.dropped(); advance(5_000)
        linkUp = true
        asking.whenSettled { results += it }
        advance(LinkWait.PROBE_MILLIS + LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun neverSoonerThanTheSettleTimeAfterTheLinkWasSeen() {
        asking.link(true); asking.dropped(); advance(LinkWait.PROBE_MILLIS); linkUp = true // seen down at 100, up at 200
        asking.whenSettled { results += it }
        advance(LinkWait.SETTLE_MILLIS); assertTrue(results.isEmpty())
        advance(LinkWait.PROBE_MILLIS); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun guessThatTheLinkIsBackIsOverturnedWhenAndroidCatchesUp() {
        asking.link(true); linkUp = true; asking.dropped() // Android has not noticed the loss yet
        asking.whenSettled { results += it }
        advance(350); linkUp = false // now it has
        advance(650); linkUp = true; advance(100) // back at 1000, seen at 1100
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun upReportAboutAnEarlierReturnIsNotBelievedAfterANewLoss() {
        asking.link(true); asking.link(false) // Android is a whole drop behind
        asking.dropped() // the link, long back, is lost again
        asking.whenSettled { results += it }
        advance(200); asking.link(true) // only now does Android report the earlier return
        advance(3_000); assertTrue(results.isEmpty())
        linkUp = true; advance(LinkWait.PROBE_MILLIS)
        asking.link(false); asking.link(true) // and now the loss and return already seen here
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun downReportThatIsTrueIsObeyedWhileACommandWaits() {
        asking.link(true); linkUp = true; asking.dropped()
        asking.whenSettled { results += it }
        advance(1_200); linkUp = false; asking.link(false) // the guess had stood; this is a real loss
        advance(2_000); assertTrue(results.isEmpty())
        linkUp = true
        advance(LinkWait.PROBE_MILLIS + LinkWait.SETTLE_MILLIS); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun commandFailureWithTheLinkStillUpWaitsOnlyTheSettleTime() {
        asking.link(true); linkUp = true; asking.dropped()
        asking.whenSettled { results += it }
        advance(LinkWait.SETTLE_MILLIS - 1); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
    @Test fun withNoCommandWaitingAndroidIsNotAsked() {
        asking.link(true); asking.link(false); asking.link(true)
        assertTrue(timers.isEmpty())
    }
    @Test fun askingStopsOnceTheBandStaysAway() {
        asking.link(true); asking.dropped(); advance(60_000)
        assertTrue(timers.isEmpty())
    }
    @Test fun bandBackAfterALongAbsenceIsNoticedButNotItsRoutineDrop() {
        asking.link(true); asking.link(false); advance(1_200); asking.link(true)
        assertEquals(0, returns)
        asking.link(false); advance(LinkWait.AWAY_MILLIS); asking.link(true)
        assertEquals(1, returns)
    }
    @Test fun settleTimeCanBeChangedForTrials() {
        wait.settleMillis = 900
        wait.link(false); wait.whenSettled { results += it }; wait.link(true)
        advance(899); assertTrue(results.isEmpty())
        advance(1); assertEquals(listOf(LinkWait.Result.SETTLED), results)
    }
}
