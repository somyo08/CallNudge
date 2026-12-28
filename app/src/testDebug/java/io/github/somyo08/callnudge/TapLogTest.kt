package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapLogTest {
    private val lines = mutableListOf<String>()
    private val log = TapLog("r1", 1_000) { lines += it }

    @Test fun linesAreNumberedAndTimedFromTheStart() {
        log.add("trk", "n=57", 1_250); log.add("cue", "1", 4_000)
        assertEquals(listOf("r1 0 250 trk n=57", "r1 1 3000 cue 1"), lines)
    }
    @Test fun theEndCarriesTotalsWithoutCountingThem() {
        log.add("rep", "code=2.4 n=0 ms=30", 1_100); log.add("rep", "code=2.4 n=0 ms=99", 1_200); log.add("trk", "n=57", 1_200)
        log.end("complete", 9_000)
        assertEquals(listOf("r1 3 8000 sum 2 x rep code=2.4", "r1 4 8000 sum 1 x trk n=57", "r1 5 8000 end outcome=complete"), lines.drop(3))
    }
    @Test fun everyCueLeavesItsWindowBeforeTheNextCueAndTheStop() {
        val window = 3_500L // WINDOW_MS in tools/compare_taps.py
        (TapPlan.cues + TapPlan.STOP).zipWithNext { a, b -> assertTrue(b - a > window) }
    }
}
