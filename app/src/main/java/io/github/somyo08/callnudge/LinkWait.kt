package io.github.somyo08.callnudge

/**
 * Holds a command until the band's link has been up for [settleMillis].
 * Sooner than that the band stays silent, and the library then drops the link
 * and waits, which turns a one-second loss into most of a minute.
 *
 * Android's reports of the link can come late, or be about an earlier loss.
 * While a command waits, Android is therefore also asked directly ([probe]).
 * Its answer can hold a command back, or stand in for a report that has not
 * come. It is never used to shorten the settle time.
 */
class LinkWait(
    private val now: () -> Long,
    private val later: (delayMillis: Long, action: () -> Unit) -> Unit,
    /** Asks Android whether the link is up at this moment. Without it, only Android's reports count. */
    private val probe: ((answer: (Boolean) -> Unit) -> Unit)? = null,
    /** The band is back after [AWAY_MILLIS] or more, which is more than its routine drop. */
    private val onReturn: () -> Unit = {},
) {
    /** Changed only by the debug lab, to find the shortest wait the band accepts. */
    var settleMillis = SETTLE_MILLIS
    private var known = false
    private var upSince: Long? = null
    private var downSince: Long? = null
    private var waiting: Waiting? = null
    /** Android is being asked directly until then; 0 when it is not. */
    private var askingUntil = 0L
    /** Until then [upSince] is only [dropped]'s guess, which a "down" from Android overturns. */
    private var guessUntil = 0L

    private class Waiting(val until: Long, val done: (Result) -> Unit)
    enum class Result { SETTLED, NO_LINK, CANCELLED }

    private val asking get() = probe != null && now() < askingUntil

    /** Android's own report of the link. */
    fun link(up: Boolean) {
        when {
            // The asking has found the link down, so this is about an earlier return. It will find the real one.
            up && asking && upSince == null -> Unit
            up -> seen(true)
            // With a command waiting, a report that may be late is checked before it costs the settle time again.
            probe != null && waiting != null -> probe.invoke { stillUp -> if (!stillUp) { seen(false); ask() } }
            else -> seen(false)
        }
    }

    /**
     * A command just lost the link. Android reports that late, often after the link is already
     * back, so it is taken to be back now unless Android, asked directly, says it is down.
     */
    fun dropped() {
        known = true
        upSince = now()
        guessUntil = now() + GUESS_MILLIS
        ask()
    }

    /** Calls [done] once, at once if the link has settled or its state is unknown. A new wait cancels the last. */
    fun whenSettled(done: (Result) -> Unit) {
        cancel()
        waiting = Waiting(now() + PATIENCE_MILLIS, done)
        // Android may never report that the link came back.
        if (known && upSince == null) ask()
        check()
    }

    /** Returns whether anything was waiting. */
    fun cancel(): Boolean = waiting != null && true.also { finish(Result.CANCELLED) }

    private fun seen(up: Boolean) {
        if (up) {
            // Already up when first seen: it has been so for an unknown time, most likely long enough.
            if (upSince == null) upSince = if (known) now() else now() - settleMillis
            val away = downSince?.let { now() - it } ?: 0
            downSince = null
            known = true
            if (away >= AWAY_MILLIS) onReturn()
        } else {
            upSince = null
            if (downSince == null) downSince = now()
            known = true
        }
        check()
    }

    /** Asks every [PROBE_MILLIS] until the link is seen up, for [PATIENCE_MILLIS] at most. */
    private fun ask() {
        if (probe == null) return
        val running = now() < askingUntil
        askingUntil = now() + PATIENCE_MILLIS
        if (!running) askSoon()
    }

    private fun askSoon() {
        later(PROBE_MILLIS) {
            if (now() >= askingUntil) askingUntil = 0 else probe?.invoke(::answered)
        }
    }

    private fun answered(up: Boolean) {
        if (!up) {
            guessUntil = 0
            seen(false)
            return askSoon()
        }
        if (upSince == null) seen(true)
        // A guess stands once Android has gone on saying "up" for a while without ever saying "down".
        if (now() < guessUntil) askSoon() else askingUntil = 0
    }

    private fun check() {
        val wait = waiting ?: return
        val up = upSince
        val left = when {
            !known -> 0
            up == null -> wait.until - now()
            else -> up + settleMillis - now()
        }
        if (left <= 0) finish(if (known && up == null) Result.NO_LINK else Result.SETTLED)
        else later(left) { if (waiting === wait) check() }
    }

    private fun finish(result: Result) {
        val done = waiting?.done
        waiting = null
        done?.invoke(result)
    }

    companion object {
        const val SETTLE_MILLIS = 1_500L
        const val PATIENCE_MILLIS = 10_000L
        const val PROBE_MILLIS = 100L
        const val GUESS_MILLIS = 1_000L
        const val AWAY_MILLIS = 60_000L
    }
}
