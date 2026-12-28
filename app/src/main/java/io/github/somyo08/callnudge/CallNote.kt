package io.github.somyo08.callnudge

/**
 * A note about the call being buzzed, kept up to date while it rings. If the
 * process dies mid-call, Android restarts the service in a second or two and
 * reports the call as if it were new; a fresh note says it is the same one.
 */
class CallNote(
    private var saved: Saved?,
    private val now: () -> Long,
    private val save: (Saved?) -> Unit,
) {
    /** [left] is the buzzing time still due; null means until the call stops. */
    data class Saved(val at: Long, val left: Long?)

    /** The interrupted call, or null if there is none. Times restart with the phone, hence the lower bound. */
    fun interrupted(): Saved? = saved?.takeIf { now() - it.at in 0 until FRESH_MILLIS }

    fun write(left: Long?) = set(Saved(now(), left))
    fun clear() = set(null)
    private fun set(note: Saved?) { saved = note; save(note) }

    companion object {
        const val EVERY_MILLIS = 2_000L
        const val FRESH_MILLIS = 6_000L
    }
}
