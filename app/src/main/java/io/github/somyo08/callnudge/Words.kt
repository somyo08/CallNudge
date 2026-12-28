package io.github.somyo08.callnudge

enum class TestKind { ACCEPTED, STOPPED, BUSY, FAILED }

data class TestWords(val kind: TestKind, val text: Phrase)

/** What to say about a finished test. The first rule that fits counts. */
fun testWords(pulses: Int, error: String?, callActive: Boolean, bluetoothOff: Boolean, style: BuzzStyle): TestWords {
    fun stopped(words: Int) = TestWords(TestKind.STOPPED, say(words))
    fun failed(words: Int) = TestWords(TestKind.FAILED, say(words))
    return when {
        callActive -> stopped(R.string.test_stopped_for_call)
        error == null && pulses > 0 ->
            TestWords(TestKind.ACCEPTED, say(if (style == BuzzStyle.HARD) R.string.test_accepted_hard else R.string.test_accepted))
        error == null || error == "CANCELLED" -> stopped(R.string.test_stopped_early)
        error == "BUSY" -> TestWords(TestKind.BUSY, say(R.string.test_busy))
        bluetoothOff || error == "BLUETOOTH_OFF" -> failed(R.string.test_bluetooth_off)
        error == "NO_LINK" -> failed(R.string.test_no_link)
        error == "AIR_NOT_FOUND" -> failed(R.string.test_not_paired)
        error == "BLUETOOTH_PERMISSION" -> failed(R.string.test_no_permission)
        error.startsWith("GATT_") || error in DROPPED -> failed(R.string.test_dropped)
        error == "AIR_NO_REPLY" -> failed(R.string.test_no_reply)
        error == "HANDSHAKE_TIMEOUT" -> failed(R.string.test_air_busy)
        error == "HAPTIC_UNCONFIRMED" -> stopped(R.string.test_unconfirmed)
        error.startsWith("DTLS") || error.startsWith("GOLDENGATE") || error in UNREADABLE -> failed(R.string.test_unreadable)
        error == "NATIVE_UNAVAILABLE" -> failed(R.string.test_unsupported)
        else -> failed(R.string.test_unknown)
    }
}

private val DROPPED = setOf("SUBSCRIBE", "TX", "RX", "TIMEOUT", "COMMAND_EXPIRED")
private val UNREADABLE = setOf("RING_FAILED", "TRACKER_CHANNEL", "INVALID_RESPONSE", "EMPTY_RESULT")

fun caption(style: BuzzStyle): Phrase = say(when (style) {
    BuzzStyle.LIGHT -> R.string.caption_light
    BuzzStyle.MEDIUM -> R.string.caption_medium
    BuzzStyle.HARD -> R.string.caption_hard
})

/** The second line of "Keep buzzing until I answer". */
fun wholeCallLine(on: Boolean, rhythm: BuzzRhythm): Phrase = say(when {
    !on -> R.string.whole_call_off
    rhythm == BuzzRhythm.ECO -> R.string.whole_call_eco
    else -> R.string.whole_call_on
})

/** The second line of "Who can buzz you". */
fun whoCanBuzz(mode: BuzzMode, chosen: Int, callersVisible: Boolean): Phrase = when {
    mode == BuzzMode.EVERYONE -> say(R.string.who_everyone)
    !callersVisible -> say(R.string.who_no_access)
    chosen == 0 -> say(R.string.none_chosen)
    mode == BuzzMode.ONLY_CHOSEN -> if (chosen == 1) say(R.string.who_only_one) else say(R.string.who_only_many, chosen)
    else -> if (chosen == 1) say(R.string.who_except_one) else say(R.string.who_except_many, chosen)
}

/** Why a call did not buzz, for the last-call row. */
fun missedReason(code: String): Phrase = say(when (code) {
    "NO_LINK" -> R.string.missed_no_link
    "BLUETOOTH_OFF" -> R.string.missed_bluetooth_off
    "AIR_NOT_FOUND" -> R.string.missed_not_found
    else -> R.string.missed_other
})

/** The messages the call path and the test save. Those texts stay as they are, so older logs stay readable. */
object Saved {
    const val RANG = "Incoming call"
    const val ENDED = "Call answered or ended"
    const val SKIPPED = "Call from someone you set not to buzz"
    const val LOST = "Lost the band while buzzing: "
    const val MISSED = "Band did not respond: "
    const val WATCHING = "Watching for calls"
    const val TEST_STARTED = "Test started"
    const val TEST_FAILED = "Test failed: "
    private val BUZZED = Regex("Band buzzed (\\d+) times")
    private val TEST_ACCEPTED = Regex("Test: band accepted (\\d+) buzzes")

    /** The pulses in a "Band buzzed" message; null for any other. */
    fun buzzes(message: String) = BUZZED.matchEntire(message)?.run { groupValues[1].toIntOrNull() }
    fun testBuzzes(message: String) = TEST_ACCEPTED.matchEntire(message)?.run { groupValues[1].toIntOrNull() }
}

/** A saved log message in plain words. */
fun logWords(message: String): Phrase {
    Saved.buzzes(message)?.let { return say(if (it > 0) R.string.log_buzzed else R.string.log_buzzed_nothing) }
    Saved.testBuzzes(message)?.let { return say(if (it > 0) R.string.log_test_accepted else R.string.log_test_stopped) }
    return when {
        message == Saved.RANG -> say(R.string.log_rang)
        message == "Restarted during a call" -> say(R.string.log_restarted)
        message == Saved.ENDED -> say(R.string.log_ended)
        message.startsWith(Saved.LOST) -> say(R.string.log_lost)
        message.startsWith(Saved.MISSED) -> say(when (message.removePrefix(Saved.MISSED)) {
            "NO_LINK" -> R.string.log_missed_no_link
            "BLUETOOTH_OFF" -> R.string.log_missed_bluetooth_off
            "AIR_NOT_FOUND" -> R.string.log_missed_not_found
            else -> R.string.log_missed_other
        })
        message == Saved.SKIPPED -> say(R.string.log_skipped)
        message == "Android did not say who is calling, so buzzing anyway" -> say(R.string.log_unknown_caller)
        message == "Your own vibration strength is back" -> say(R.string.log_strength_back)
        message.startsWith("Could not start: ") -> say(R.string.log_start_stopped)
        message == "Android blocked a background start. Open the app once." -> say(R.string.log_start_blocked)
        message == "Phone permission missing" -> say(R.string.log_phone_access)
        message == "The call ended without Android saying so" -> say(R.string.log_already_stopped)
        // By the code alone: what else was true at the time was not saved. No code depends on the strength.
        message.startsWith(Saved.TEST_FAILED) -> say(R.string.log_test_failed,
            testWords(0, message.removePrefix(Saved.TEST_FAILED), callActive = false, bluetoothOff = false, BuzzStyle.HARD).text)
        else -> Phrase.Raw(message)
    }
}
