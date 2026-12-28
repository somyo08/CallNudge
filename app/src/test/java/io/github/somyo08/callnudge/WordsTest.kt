package io.github.somyo08.callnudge

import io.github.somyo08.callnudge.TestKind.*
import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    private fun test(error: String?, pulses: Int = 0, callActive: Boolean = false, bluetoothOff: Boolean = false, style: BuzzStyle = BuzzStyle.HARD) =
        testWords(pulses, error, callActive, bluetoothOff, style).let { it.kind to it.text.english }

    private val dropped = FAILED to "The connection dropped. Try again."
    private val unreadable = FAILED to "CallNudge couldn't read the band's answer. Try again. A band update may have broken it."
    private val unknown = FAILED to "The test didn't work. For the code, open Recent activity and tap Details."
    private val codes = mapOf(
        "CANCELLED" to (STOPPED to "The test stopped early."),
        "BUSY" to (BUSY to "Something else is using the band. Try again shortly."),
        "BLUETOOTH_OFF" to (FAILED to "Bluetooth is off."),
        "NO_LINK" to (FAILED to "Couldn't reach your Fitbit Air. Keep it close and try again."),
        "AIR_NOT_FOUND" to (FAILED to "No Fitbit Air is paired. Pair it in Google Health."),
        "BLUETOOTH_PERMISSION" to (FAILED to "Allow Nearby devices first."),
        "GATT_CONNECT" to dropped, "GATT_DISCONNECTED" to dropped, "GATT_NOT_ESTABLISHED" to dropped, "GATT_DISCOVERY" to dropped,
        "SUBSCRIBE" to dropped, "TX" to dropped, "RX" to dropped, "TIMEOUT" to dropped, "COMMAND_EXPIRED" to dropped,
        "AIR_NO_REPLY" to (FAILED to "Your Fitbit Air didn't answer. Try again."),
        "HANDSHAKE_TIMEOUT" to (FAILED to "Your Fitbit Air is busy, perhaps syncing. Try again shortly."),
        "HAPTIC_UNCONFIRMED" to (STOPPED to "It may have buzzed, but the band didn't confirm."),
        "RING_FAILED" to unreadable, "DTLS" to unreadable, "DTLS_ANY" to unreadable, "GOLDENGATE" to unreadable, "GOLDENGATE_TX" to unreadable,
        "TRACKER_CHANNEL" to unreadable, "INVALID_RESPONSE" to unreadable, "EMPTY_RESULT" to unreadable,
        "NATIVE_UNAVAILABLE" to (FAILED to "This phone isn't supported."),
        "IllegalStateException" to unknown, "SOMETHING_NEW" to unknown,
    )

    @Test fun everyTestCode() = codes.forEach { (code, words) -> assertEquals(code, words, test(code)) }

    @Test fun acceptedNamesHardOnlyWhenThereIsMoreToTry() {
        assertEquals(ACCEPTED to "Your band got the buzz. If you didn't feel it, wear it tighter.", test(null, pulses = 33))
        listOf(BuzzStyle.LIGHT, BuzzStyle.MEDIUM).forEach {
            assertEquals(ACCEPTED to "Your band got the buzz. If you didn't feel it, wear it tighter or try Hard.", test(null, pulses = 9, style = it))
        }
    }

    @Test fun noPulsesIsNotAccepted() = assertEquals(STOPPED to "The test stopped early.", test(null))

    @Test fun theFirstRuleThatFitsCounts() {
        val call = STOPPED to "Stopped for a call."
        listOf(null, "BUSY", "CANCELLED", "GATT_CONNECT").forEach { assertEquals(call, test(it, pulses = 5, callActive = true, bluetoothOff = true)) }
        assertEquals(ACCEPTED, test(null, pulses = 5, bluetoothOff = true).first)
        assertEquals(BUSY, test("BUSY", bluetoothOff = true).first)
        listOf("NO_LINK", "AIR_NOT_FOUND", "GATT_DISCONNECTED", "SOMETHING_NEW").forEach {
            assertEquals(FAILED to "Bluetooth is off.", test(it, bluetoothOff = true))
        }
    }

    @Test fun everyReason() {
        assertEquals("The band was out of reach", missedReason("NO_LINK").english)
        assertEquals("Bluetooth was off", missedReason("BLUETOOTH_OFF").english)
        assertEquals("Bluetooth was off, or no band was paired", missedReason("AIR_NOT_FOUND").english)
        assertEquals("The band didn't answer", missedReason("HANDSHAKE_TIMEOUT").english)
    }

    @Test fun everyLogLine() = mapOf(
        "Incoming call" to "Phone rang",
        "Restarted during a call" to "Restarted during a call",
        "Call answered or ended" to "Ringing stopped",
        "Band buzzed 43 times" to "Buzzed for a call",
        "Band buzzed 0 times" to "Ringing stopped before the next buzz",
        "Lost the band while buzzing: GATT_DISCONNECTED" to "Buzzed for a call, then lost the band",
        "Band did not respond: NO_LINK" to "Didn't buzz: the band was out of reach",
        "Band did not respond: BLUETOOTH_OFF" to "Didn't buzz: Bluetooth was off",
        "Band did not respond: AIR_NOT_FOUND" to "Didn't buzz: Bluetooth was off, or no band was paired",
        "Band did not respond: GATT_CONNECT" to "Didn't buzz: the band didn't answer",
        "Call from someone you set not to buzz" to "Didn't buzz: you chose this for the caller",
        "Android did not say who is calling, so buzzing anyway" to "Caller unknown, so it buzzed",
        "Your own vibration strength is back" to "Band set back to its own strength",
        "Could not start: SecurityException" to "Android stopped CallNudge from starting",
        "Android blocked a background start. Open the app once." to "Android blocked a start in the background",
        "Phone permission missing" to "Phone access was missing",
        "The call ended without Android saying so" to "Ringing had already stopped",
        "Test: band accepted 33 buzzes" to "Test: your band got the buzz",
        "Test: band accepted 0 buzzes" to "Test stopped early",
        "Test failed: NO_LINK" to "Test: Couldn't reach your Fitbit Air. Keep it close and try again.",
        "Watching for calls" to "Watching for calls",
        "Test started" to "Test started",
        "Turned on from the widget" to "Turned on from the widget",
        "Turned off from the widget" to "Turned off from the widget",
        "Something 100% new" to "Something 100% new",
    ).forEach { (saved, shown) -> assertEquals(shown, logWords(saved).english) }

    @Test fun aFailedTestInTheLogSaysWhatTheScreenSaid() =
        codes.forEach { (code, words) -> assertEquals("Test: ${words.second}", logWords("Test failed: $code").english) }

    @Test fun captions() = assertEquals(
        listOf("Uses your band's own strength setting.", "Strong pulses, about 3 a second.", "Strong pulses, about 8 a second."),
        BuzzStyle.entries.map { caption(it).english })

    @Test fun onlyEcoSpeaksOfThreeSeconds() {
        assertEquals("Buzzes for 3 seconds, then briefly every 3 seconds.", wholeCallLine(true, BuzzRhythm.ECO).english)
        listOf(BuzzRhythm.FULL, BuzzRhythm.SPARSE).forEach {
            assertEquals("Buzzes until the phone stops ringing.", wholeCallLine(true, it).english)
        }
        BuzzRhythm.entries.forEach { assertEquals("Stops after 5 seconds at most.", wholeCallLine(false, it).english) }
    }

    @Test fun whoCanBuzzByMode() {
        fun line(mode: BuzzMode, chosen: Int, visible: Boolean = true) = whoCanBuzz(mode, chosen, visible).english
        assertEquals("Everyone", line(BuzzMode.EVERYONE, 4, visible = false))
        assertEquals("Only 1 person", line(BuzzMode.ONLY_CHOSEN, 1))
        assertEquals("Only 4 people", line(BuzzMode.ONLY_CHOSEN, 4))
        assertEquals("Everyone except 1 person", line(BuzzMode.ALL_EXCEPT_CHOSEN, 1))
        assertEquals("Everyone except 4 people", line(BuzzMode.ALL_EXCEPT_CHOSEN, 4))
        listOf(BuzzMode.ONLY_CHOSEN, BuzzMode.ALL_EXCEPT_CHOSEN).forEach {
            assertEquals("None chosen yet", line(it, 0))
            assertEquals("Everyone buzzes until you allow Call logs and Contacts.", line(it, 4, visible = false))
        }
    }
}
