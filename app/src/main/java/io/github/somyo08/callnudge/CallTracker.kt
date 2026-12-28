package io.github.somyo08.callnudge

enum class Line { IDLE, RINGING, OFFHOOK }

/** Combines every SIM: the band buzzes while any of them rings, including a second call during a call. */
class CallTracker {
    private val states = mutableMapOf<Int, Line>()

    /**
     * Returns whether the band should be buzzing now. A report for a SIM that
     * [retain] has not named is dropped: Android can still deliver one after
     * its listener is gone, and nothing would ever follow it to stop the buzz.
     */
    fun update(sim: Int, state: Line): Boolean {
        if (sim in states) states[sim] = state
        return shouldBuzz()
    }

    /** The SIMs to follow from now on. A new one starts idle; one left out is forgotten. */
    fun retain(sims: Set<Int>): Boolean {
        states.keys.retainAll(sims)
        sims.forEach { states.putIfAbsent(it, Line.IDLE) }
        return shouldBuzz()
    }

    private fun shouldBuzz() = Line.RINGING in states.values
}

/**
 * Counts answers of "the phone is not ringing" while the app believes it is.
 * Two in a row end the buzz; a single one may be a moment's disagreement.
 */
class RingDoubt(private val limit: Int = 2) {
    private var doubts = 0

    /** Returns whether the buzz should end. */
    fun heard(stillRinging: Boolean): Boolean {
        doubts = if (stillRinging) 0 else doubts + 1
        return doubts >= limit
    }

    fun reset() { doubts = 0 }
}
