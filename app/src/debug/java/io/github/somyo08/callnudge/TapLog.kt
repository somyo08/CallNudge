package io.github.somyo08.callnudge

/**
 * The record of one recording: `<run> <line number> <ms since start> <kind> <detail>`.
 * Lines are numbered so tools/compare_taps.py can tell a dropped line from a quiet
 * band. Holds sizes, timing and codes only. Use from one thread.
 */
class TapLog(private val run: String, private val startedAt: Long, private val out: (String) -> Unit) {
    private var lines = 0
    private val counts = sortedMapOf<String, Int>()

    fun add(kind: String, detail: String, atMillis: Long) {
        out("$run ${lines++} ${atMillis - startedAt} $kind $detail")
        counts.merge("$kind ${detail.substringBefore(' ')}", 1, Int::plus)
    }

    /** The totals, then the end line, without which the run does not count. */
    fun end(outcome: String, atMillis: Long) {
        val totals = counts.toList()
        totals.forEach { (what, count) -> add("sum", "$count x $what", atMillis) }
        add("end", "outcome=$outcome", atMillis)
    }
}

/** When to beep and stop, in ms after the first pulse the band accepted. The same for every run. */
object TapPlan {
    val cues = listOf(3_000L, 8_000L, 13_000L, 18_000L)
    const val STOP = 22_000L
    /** Listening on after the buzz, for a late report. */
    const val TAIL = 6_000L
    /** Without a first pulse by then, the run is over. */
    const val NO_BUZZ = 20_000L
}
