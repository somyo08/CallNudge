package io.github.somyo08.callnudge

/**
 * When pulses play during a call. The band's motor is nearly all of what a call costs its battery,
 * so the only real saving is fewer pulses. Every rhythm starts at once and lasts the whole call:
 * [solidMillis] without a pause, then a rest and a burst of [burstMillis], [everyMillis] together.
 */
enum class BuzzRhythm(val solidMillis: Long, private val burstMillis: Long, private val everyMillis: Long) {
    /** Never pauses. */
    FULL(Long.MAX_VALUE, 0, 0),
    /** About 30% of the pulses of [FULL] in a 22 s call, and fewer in a longer one. */
    ECO(3_000, 480, 3_000),
    SPARSE(360, 360, 5_000);

    /** Whether the pulse due [sinceFirst] milliseconds after the call's first one plays, on a beat of [beatMillis]. */
    fun plays(sinceFirst: Long, beatMillis: Long): Boolean {
        // Beats arrive a few milliseconds off, so the limits lie halfway between two of them.
        val at = sinceFirst + beatMillis / 2
        if (this == FULL || at < solidMillis) return true
        return (at - solidMillis) % everyMillis >= everyMillis - burstMillis
    }

    companion object {
        fun fromSaved(name: String?) = entries.firstOrNull { it.name == name } ?: ECO
    }
}

/**
 * One call's place in its rhythm. It runs on through a lost link, so a solid start that was felt is
 * not repeated; one that the lost link [cutShort] needs a new clock.
 */
class RhythmClock(private val rhythm: BuzzRhythm, private val beatMillis: Long, private val now: () -> Long) {
    private var first: Long? = null

    /** Asked before every beat, from any thread. The first question starts the clock. */
    @Synchronized fun plays(): Boolean {
        val start = first ?: now().also { first = it }
        return rhythm.plays(now() - start, beatMillis)
    }

    /** Whether the solid start has begun and is not over. */
    @Synchronized fun cutShort() = first?.let { now() - it < rhythm.solidMillis } ?: false
}
