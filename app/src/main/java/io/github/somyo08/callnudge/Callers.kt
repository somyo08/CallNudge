package io.github.somyo08.callnudge

enum class BuzzMode {
    EVERYONE, ONLY_CHOSEN, ALL_EXCEPT_CHOSEN;

    /**
     * Without leave to see who is calling, Android never sends the number. Every call
     * then buzzes at once, instead of after a wait for a number that cannot come.
     */
    fun ifCallersVisible(visible: Boolean) = if (visible) this else EVERYONE
}

/** A chosen contact. Numbers are kept too, so an edited or re-synced contact still matches. */
data class Person(val key: String, val name: String, val numbers: List<String>) {
    companion object {
        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
        fun encode(people: List<Person>) = people.joinToString("\n") { p ->
            (listOf(p.key, p.name) + p.numbers).joinToString("\t", transform = ::clean)
        }
        fun decode(text: String) = text.lines().filter { it.isNotBlank() }.map { it.split('\t') }
            .filter { it.size >= 2 }.map { Person(it[0], it[1], it.drop(2)) }
    }
}

/** Hands the caller's number from the broadcast to the running service. Main thread only; never stored. */
object CallerFeed {
    private var missed: Pair<String, Long>? = null
    var listener: ((number: String, arrivedAt: Long) -> Unit)? = null
        set(value) {
            field = value
            // The broadcast that revived the service arrives before the service exists.
            if (value != null) missed?.let { (number, at) -> missed = null; value(number, at) }
        }
    fun post(number: String, arrivedAt: Long) { listener?.invoke(number, arrivedAt) ?: run { missed = number to arrivedAt } }
}

/**
 * Decides whether a ringing call may buzz. Android reports "ringing" and the
 * number separately and in either order. If the number never comes, the call
 * buzzes: missing a wanted call is worse than one buzz too many.
 */
class CallerGate(
    private val mode: () -> BuzzMode,
    private val isChosen: (String) -> Boolean,
    private val later: (delayMillis: Long, action: () -> Unit) -> Unit,
    private val now: () -> Long,
    private val log: (String) -> Unit,
    /** Whether this call was already being buzzed before the app was restarted. Its number is not sent again. */
    private val interrupted: () -> Boolean = { false },
    /** Whether the record of the interrupted call says nothing is left to buzz. */
    private val nothingLeft: () -> Boolean = { false },
    /**
     * Told true, again and again, while a call rings that was decided not to buzz, and false
     * when it stops. Kept on record, a restarted app does not buzz that call for want of its number.
     */
    private val quiet: (Boolean) -> Unit = {},
    private val buzz: (Boolean) -> Unit,
) {
    private var ringing = false
    private var decided = false
    private var declined = false
    /** A record of a call was already there when this ringing began, so it is not this gate's own. */
    private var inherited = false
    /** Buzzing only because no number had come yet; a late number may still stop it. */
    private var provisional = false
    private var call = 0
    /** A number that came before its ringing state, with its arrival time. */
    private var early: Pair<String, Long>? = null

    fun ringing(on: Boolean) {
        if (on == ringing) return
        ringing = on
        val number = early?.takeIf { now() - it.second < FRESH_MILLIS }?.first
        early = null
        if (!on) {
            decided = false; provisional = false
            buzz(false)
            if (declined) { declined = false; quiet(false) }
            inherited = false
            return
        }
        val current = ++call
        inherited = interrupted()
        when {
            mode() == BuzzMode.EVERYONE -> { decided = true; buzz(true) }
            number != null -> decide(number)
            inherited -> { decided = true; buzz(true) }
            else -> later(WAIT_MILLIS) {
                if (current == call && ringing && !decided) {
                    decided = true
                    provisional = true
                    log("Android did not say who is calling, so buzzing anyway")
                    buzz(true)
                }
            }
        }
    }

    fun caller(number: String, arrivedAt: Long = now()) {
        if (!ringing) { early = number to arrivedAt; return }
        if (now() - arrivedAt >= FRESH_MILLIS) return
        if (mode() != BuzzMode.EVERYONE) decide(number)
    }

    private fun decide(number: String) {
        decided = true
        val chosen = number.isNotBlank() && isChosen(number)
        val allowed = when (mode()) {
            BuzzMode.EVERYONE -> true
            BuzzMode.ONLY_CHOSEN -> chosen
            BuzzMode.ALL_EXCEPT_CHOSEN -> !chosen
        }
        if (allowed) {
            // A record with nothing left to buzz that is not this call's own is about another
            // caller, or was written before a restart. The ringer would obey it, so it goes
            // first, and so does a ringer already started on it.
            if (declined || (inherited && nothingLeft())) { declined = false; inherited = false; buzz(false); quiet(false) }
            buzz(true)
        } else {
            log("Call from someone you set not to buzz")
            if (provisional) buzz(false)
            if (!declined) { declined = true; keepQuiet(call) }
        }
        provisional = false
    }

    private fun keepQuiet(current: Int) {
        if (current != call || !ringing || !declined) return
        quiet(true)
        later(QUIET_EVERY_MILLIS) { keepQuiet(current) }
    }

    companion object {
        const val WAIT_MILLIS = 2_000L
        const val FRESH_MILLIS = 5_000L
        const val QUIET_EVERY_MILLIS = CallNote.EVERY_MILLIS
    }
}
