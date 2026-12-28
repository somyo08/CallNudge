package io.github.somyo08.callnudge

/**
 * Remembers that the wearer's own strength is Low while a strong buzz may
 * leave the band on High. A lost link can hide what happened, so Low counts as
 * owed from before the first pulse until it is confirmed back.
 *
 * One of these serves the whole process. A ring's last report can arrive after
 * the next ring has begun, so every report names its ring's [Plan], and only
 * the latest ring's reports count.
 */
class StrengthMemory(
    private var knownLow: Boolean?,
    owedLow: Boolean,
    private val save: (knownLow: Boolean?, owedLow: Boolean) -> Unit,
) {
    /**
     * What one ring should ask of the band. [high] null keeps whatever strength
     * the band has. [readFirst] holds the first pulse until the band's strength
     * has been read. [restoreLow] has the ring put Low back by name.
     */
    data class Plan(val high: Boolean?, val readFirst: Boolean, val restoreLow: Boolean)

    var owed = owedLow
        private set
    private var owedBefore = owedLow
    private var readLow = false
    private var plan = Plan(null, readFirst = false, restoreLow = false)
    /** The ring that has begun and not yet ended. */
    private var running: Plan? = null

    /** Call before every ring; [strong] asks for High. */
    fun begin(strong: Boolean): Plan {
        owedBefore = owed
        readLow = false
        // An earlier ring left High behind. The band would report that High as if it were the wearer's.
        val restoreLow = knownLow == true && owedBefore
        plan = when {
            // Unless the wearer is known to use Low, the first pulse waits for the read:
            // if that read were lost, High would stay behind with nothing on record.
            strong -> Plan(high = true, readFirst = knownLow != true, restoreLow = restoreLow)
            // A gentle ring would otherwise buzz at the High still on the band.
            restoreLow -> Plan(high = false, readFirst = false, restoreLow = true)
            else -> Plan(high = null, readFirst = false, restoreLow = false)
        }
        running = plan
        if (strong && knownLow == true) update(true, true)
        return plan
    }

    /** What the band reported before this ring changed anything. */
    fun original(of: Plan, low: Boolean) {
        if (of !== running) return
        readLow = low
        when {
            // Nothing is owed, so this is the wearer's own strength. Knowing it lets a strong ring start sooner.
            plan.high == null -> if (!owed) update(low, false)
            plan.high == false -> Unit
            low -> update(true, true)
            // High with nothing owed before: the wearer chose it. Otherwise an earlier ring left it.
            !owedBefore -> update(false, false)
        }
    }

    /** The ring is over. [restored] says the band confirmed the strength it was asked to leave. */
    fun ended(of: Plan, restored: Boolean) {
        if (of !== running) return
        running = null
        if (plan.high != null && restored && (readLow || plan.restoreLow)) update(knownLow, false)
    }

    /** The ring changed nothing on the band, so it owes nothing more than was owed before. */
    fun notSent(of: Plan) {
        if (of !== running) return
        running = null
        if (!owedBefore && owed) update(knownLow, false)
    }

    /**
     * A repair put Low back. Returns false and records nothing if a ring has begun
     * since: it may already have changed the strength again, and will settle it itself.
     */
    fun repaired(): Boolean {
        if (running != null) return false
        update(true, false)
        return true
    }

    private fun update(known: Boolean?, owe: Boolean) {
        if (known == knownLow && owe == owed) return
        knownLow = known; owed = owe
        save(known, owe)
    }
}

/** How long to wait before trying again to put the wearer's strength back. */
object RepairPolicy {
    const val FIRST_MILLIS = 120_000L
    const val LONGEST_MILLIS = 3_600_000L

    /** Doubles with every attempt that could not reach the band, so an absent band is not tried all day. */
    fun delay(failures: Int): Long = (FIRST_MILLIS shl failures.coerceIn(0, 10)).coerceAtMost(LONGEST_MILLIS)
}
