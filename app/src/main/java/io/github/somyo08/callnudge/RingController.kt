package io.github.somyo08.callnudge

/** The band, reduced to what ringing needs. */
interface Band {
    /**
     * Buzzes until [stop] or for [maxMillis]. [onBuzzing] says the band is
     * reached and buzzing; it may never come. [done] always comes once, with a
     * null error on success. A failed ring reports 0 pulses even if it buzzed.
     */
    fun ring(maxMillis: Long, onBuzzing: () -> Unit, done: (pulses: Int, error: String?) -> Unit)
    fun stop()
}

/**
 * Buzzes the band while a call rings: until it stops ringing, or for
 * [BRIEF_MILLIS] if the wearer chose that. The band drops its link about every
 * 31 s, so one call usually takes several rings. It never gives up on a ringing
 * call, but tries less and less often while the band cannot be reached. All
 * calls must come from one thread.
 */
class RingController(
    private val band: Band,
    private val later: (delayMillis: Long, action: () -> Unit) -> Unit,
    private val now: () -> Long,
    private val wholeCall: () -> Boolean,
    private val log: (String) -> Unit,
    private val note: CallNote,
    /** Before every ring, so once or more per call. */
    private val onStart: () -> Unit = {},
    /** Once per spell of ringing, when the band is no longer needed. */
    private val onFinished: () -> Unit = {},
) {
    private var wanted = false
    private var running = false
    private var active = false
    /** Changes with every call, so anything left over from an earlier call does nothing. */
    private var call = 0
    /** Buzzing time left for this call; null means the whole call. */
    private var left: Long? = null
    /** When the current ring began to buzz; null while there is no ring or it is being set up. */
    private var buzzingSince: Long? = null
    /** Failed rings in a row that never got as far as buzzing. */
    private var failures = 0
    private var lastError: String? = null

    fun setRinging(ringing: Boolean) {
        if (ringing == wanted) return
        wanted = ringing
        if (ringing) {
            call++
            active = true
            val interrupted = note.interrupted()
            left = if (interrupted != null) interrupted.left else if (wholeCall()) null else BRIEF_MILLIS
            failures = 0
            lastError = null
            buzzingSince = null
            log(if (interrupted == null) "Incoming call" else "Restarted during a call")
            keepNote()
            if (enoughLeft()) start() else finish()
        } else {
            log("Call answered or ended")
            note.clear()
            if (running) band.stop() else finish()
        }
    }

    private fun leftNow() = left?.let { it - (now() - (buzzingSince ?: now())) }
    private fun enoughLeft() = left.let { it == null || it >= MIN_RING_MILLIS }

    /** Goes on after a brief buzz too, so a restart does not repeat it. */
    private fun keepNote() {
        note.write(leftNow())
        val current = call
        later(CallNote.EVERY_MILLIS) { if (wanted && current == call) keepNote() }
    }

    private fun start() {
        if (!wanted || running) return
        running = true
        onStart()
        val ringCall = call
        var ended = false
        band.ring(left ?: MAX_RING_MILLIS, { if (!ended && ringCall == call) buzzingSince = now() }) { pulses, error ->
            ended = true
            running = false
            val buzzed = buzzingSince != null
            report(pulses, error, buzzed)
            val sameCall = ringCall == call
            if (sameCall) {
                if (buzzed) failures = 0
                left = if (error == null && left != null) 0 else leftNow()
            }
            buzzingSince = null
            val delay = retryDelay(error)
            // A new call came in while this ring was stopping: nothing of the old one counts against it.
            if (!sameCall) { failures = 0; lastError = null }
            if (!wanted || !enoughLeft()) finish() else {
                val current = call
                later(delay) { if (current == call) start() }
            }
        }
    }

    private fun retryDelay(error: String?): Long = when (error) {
        null -> 0
        // Another command is finishing; this says nothing about whether the band can be reached.
        "BUSY" -> BUSY_RETRY_MILLIS
        else -> {
            val delay = RETRY_MILLIS[failures.coerceAtMost(RETRY_MILLIS.lastIndex)]
            failures++
            // A lost link can be asked for at once. Other failures are mostly Google Health using the band.
            if (error in BandError.DROPPED) delay else maxOf(delay, OTHER_RETRY_MILLIS)
        }
    }

    private fun report(pulses: Int, error: String?, buzzed: Boolean) {
        when {
            error == null -> log("Band buzzed $pulses times")
            error == "CANCELLED" -> Unit
            buzzed -> log("Lost the band while buzzing: $error")
            // Once per run of the same failure, or an absent band would fill the log.
            error != lastError -> log("Band did not respond: $error")
        }
        lastError = error
    }

    private fun finish() {
        if (!active) return
        active = false
        onFinished()
    }

    companion object {
        const val BRIEF_MILLIS = 5_000L
        /** The limits the band library sets for one ring. */
        const val MAX_RING_MILLIS = 300_000L
        const val MIN_RING_MILLIS = 1_000L
        const val BUSY_RETRY_MILLIS = 500L
        const val OTHER_RETRY_MILLIS = 1_500L
        /** By failures in a row. Android itself waits for the band to reappear, so the first can be short. */
        val RETRY_MILLIS = longArrayOf(300, 700, 1_500, 3_000, 6_000, 10_000)
    }
}
