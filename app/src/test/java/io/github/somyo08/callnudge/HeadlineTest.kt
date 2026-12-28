package io.github.somyo08.callnudge

import io.github.somyo08.callnudge.HeadlineState.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlineTest {
    private val ready = Facts(
        enabled = true, missing = emptySet(), startBlocked = false, bluetoothOn = true, paired = true, simCount = 1,
        mode = BuzzMode.EVERYONE, chosen = 0, restricted = false, exempt = true,
    )
    private val callers = setOf(Access.CALL_LOG, Access.CONTACTS)

    /** For each state, what makes it apply, without undoing what makes a later one apply. */
    private val causes: Map<HeadlineState, (Facts) -> Facts> = mapOf(
        SETUP to { it.copy(enabled = false, missing = it.missing + Access.PHONE) },
        PERMISSION to { it.copy(missing = it.missing + Access.PHONE) },
        OFF to { it.copy(enabled = false) },
        NOT_RUNNING to { it.copy(startBlocked = true) },
        BLUETOOTH_OFF to { it.copy(bluetoothOn = false) },
        NOT_PAIRED to { it.copy(paired = false) },
        NO_SIM to { it.copy(simCount = 0) },
        NOBODY to { it.copy(mode = BuzzMode.ONLY_CHOSEN, chosen = 0) },
        RESTRICTED to { it.copy(restricted = true) },
        NO_CALLER_ACCESS to { it.copy(mode = BuzzMode.ALL_EXCEPT_CHOSEN, missing = it.missing + callers) },
        NOT_EXEMPT to { it.copy(exempt = false) },
        READY to { it },
    )

    private fun check(facts: Facts, state: HeadlineState, title: String, line: String, button: String? = null, action: HeadlineAction? = null) {
        val shown = headline(facts)
        assertEquals(state, shown.state)
        assertEquals(title, shown.title.english)
        assertEquals(line, shown.line.english)
        assertEquals(button, shown.button?.words?.english)
        assertEquals(action, shown.button?.action)
    }

    @Test fun everyStateHasItsOwnCause() {
        assertEquals(HeadlineState.entries, causes.keys.toList())
        causes.forEach { (state, cause) -> assertEquals(state, headline(cause(ready)).state) }
    }

    @Test fun ofTwoNeighboursTheFirstWins() {
        HeadlineState.entries.zipWithNext { first, second ->
            val both = when (first) {
                // These two differ only in the switch, so they cannot apply together; nor can "off" and a refused permission.
                SETUP -> causes.getValue(SETUP)(ready)
                PERMISSION -> causes.getValue(PERMISSION)(ready).copy(enabled = true)
                else -> causes.getValue(first)(causes.getValue(second)(ready))
            }
            assertEquals("$first before $second", first, headline(both).state)
        }
    }

    @Test fun permissionComesBeforeEverythingButSetup() {
        val everything = causes.filterKeys { it !in setOf(SETUP, OFF) }.values.fold(ready) { facts, cause -> cause(facts) }
        assertEquals(PERMISSION, headline(everything).state)
        assertEquals(SETUP, headline(everything.copy(enabled = false)).state)
        assertEquals(OFF, headline(everything.copy(enabled = false, missing = callers)).state)
    }

    @Test fun nobodyChosenAndMissingAccessNeverApplyTogether() {
        val nobody = causes.getValue(NOBODY)(ready)
        assertEquals(NO_CALLER_ACCESS, headline(nobody.copy(missing = callers)).state)
        assertEquals(RESTRICTED, headline(nobody.copy(missing = callers, restricted = true)).state)
    }

    @Test fun unknownIsNotAFault() {
        assertEquals(READY, headline(ready.copy(paired = null)).state)
        assertEquals(READY, headline(ready.copy(simCount = null)).state)
        assertEquals(READY, headline(ready.copy(paired = null, simCount = null)).state)
    }

    @Test fun alertIconOnlyForFaults() {
        assertEquals(setOf(PERMISSION, NOT_RUNNING, BLUETOOTH_OFF, NOT_PAIRED, NO_SIM, NOBODY, RESTRICTED),
            HeadlineState.entries.filter { it.alert }.toSet())
    }

    @Test fun setup() {
        fun line(vararg missing: Access) = headline(ready.copy(enabled = false, missing = missing.toSet())).line.english
        check(ready.copy(enabled = false, missing = setOf(Access.PHONE, Access.NEARBY)), SETUP, "Feel calls on your wrist",
            "Android will ask for Phone and Nearby devices, to notice calls and reach your band. Notifications are optional.",
            "Turn on", HeadlineAction.TURN_ON)
        assertEquals("Android will ask for Phone, to notice calls. Notifications are optional.", line(Access.PHONE))
        assertEquals("Android will ask for Nearby devices, to reach your band. Notifications are optional.", line(Access.NEARBY))
    }

    @Test fun permission() {
        check(ready.copy(missing = setOf(Access.PHONE)), PERMISSION, "Needs permission",
            "Allow Phone so CallNudge can notice calls.", "Allow access", HeadlineAction.ASK_ACCESS)
        assertEquals("Allow Nearby devices so CallNudge can reach your band.",
            headline(ready.copy(missing = setOf(Access.NEARBY))).line.english)
        assertEquals("Allow Phone and Nearby devices so CallNudge can notice calls and reach your band.",
            headline(ready.copy(missing = setOf(Access.PHONE, Access.NEARBY))).line.english)
    }

    @Test fun refusedForGoodLeadsToSettings() {
        val both = ready.copy(missing = setOf(Access.PHONE, Access.NEARBY), basicRefused = true)
        check(both, PERMISSION, "Needs permission", "Allow Phone and Nearby devices in Android's settings, under Permissions.",
            "Open settings", HeadlineAction.APP_SETTINGS)
        check(both.copy(enabled = false, missing = setOf(Access.NEARBY)), SETUP, "Feel calls on your wrist",
            "Allow Nearby devices in Android's settings, under Permissions.", "Open settings", HeadlineAction.APP_SETTINGS)
        val list = ready.copy(mode = BuzzMode.ONLY_CHOSEN, callersRefused = true)
        check(list.copy(missing = callers), NO_CALLER_ACCESS, "Buzzing for everyone",
            "Allow Call logs and Contacts in Android's settings, under Permissions.", "Open settings", HeadlineAction.APP_SETTINGS)
        assertEquals("Allow Call logs in Android's settings, under Permissions.",
            headline(list.copy(missing = setOf(Access.CALL_LOG))).line.english)
        assertEquals("Allow Contacts in Android's settings, under Permissions.",
            headline(list.copy(missing = setOf(Access.CONTACTS))).line.english)
    }

    @Test fun off() = check(ready.copy(enabled = false), OFF, "Off", "Calls won't buzz your Fitbit Air.")

    @Test fun notRunning() {
        val facts = ready.copy(startBlocked = true)
        val title = "Not watching for calls"
        check(facts, NOT_RUNNING, title, "Calls won't buzz until it starts.", "Try again", HeadlineAction.START)
        check(facts.copy(retry = Retry.CHECKING), NOT_RUNNING, title, "Calls won't buzz until it starts.", "Checking…", HeadlineAction.START)
        check(facts.copy(retry = Retry.FAILED), NOT_RUNNING, title, "It still won't start. Calls won't buzz until it does.", "Try again", HeadlineAction.START)
    }

    @Test fun bluetoothOff() = check(ready.copy(bluetoothOn = false), BLUETOOTH_OFF, "Bluetooth is off",
        "CallNudge needs it to reach your band.", "Turn on Bluetooth", HeadlineAction.TURN_ON_BLUETOOTH)

    @Test fun notPaired() {
        val facts = ready.copy(paired = false)
        val title = "No Fitbit Air paired"
        val line = "Pair it in the Google Health app, then come back."
        check(facts, NOT_PAIRED, title, line, "Check again", HeadlineAction.CHECK_PAIRED)
        check(facts.copy(retry = Retry.CHECKING), NOT_PAIRED, title, line, "Checking…", HeadlineAction.CHECK_PAIRED)
        check(facts.copy(retry = Retry.FAILED), NOT_PAIRED, title, "Still no Fitbit Air paired. $line", "Check again", HeadlineAction.CHECK_PAIRED)
    }

    @Test fun noSim() = check(ready.copy(simCount = 0), NO_SIM, "No active SIM", "Put in a SIM or turn one on. Internet calls don't buzz.")

    @Test fun nobody() = check(ready.copy(mode = BuzzMode.ONLY_CHOSEN), NOBODY, "Choose someone to start",
        "Until you do, no call will buzz.", "Choose people", HeadlineAction.PEOPLE)

    @Test fun restricted() = check(ready.copy(restricted = true), RESTRICTED, "Android limits CallNudge",
        "Calls may not buzz. In settings, open Battery and allow background use.", "Open settings", HeadlineAction.APP_SETTINGS)

    @Test fun noCallerAccess() = BuzzMode.entries.minus(BuzzMode.EVERYONE).forEach { mode ->
        check(ready.copy(mode = mode, missing = setOf(Access.CONTACTS)), NO_CALLER_ACCESS, "Buzzing for everyone",
            "To pick people, allow Call logs and Contacts. They stay on this phone.", "Allow access", HeadlineAction.PEOPLE)
    }

    @Test fun callerAccessIsNotNeededForEveryone() = assertEquals(READY, headline(ready.copy(missing = callers)).state)

    @Test fun notExempt() {
        check(ready.copy(exempt = false), NOT_EXEMPT, "Ready for calls",
            "Android may stop CallNudge to save battery. Then calls won't buzz.", "Let it keep running", HeadlineAction.ASK_EXEMPTION)
        assertTrue(headline(ready.copy(exempt = false)).offersExemption)
        assertFalse(headline(ready.copy(exempt = false, bluetoothOn = false)).offersExemption)
    }

    @Test fun readyByMode() {
        fun line(mode: BuzzMode, chosen: Int) = headline(ready.copy(mode = mode, chosen = chosen)).run {
            assertEquals(READY, state); assertEquals("Ready for calls", title.english); assertNull(button); line.english
        }
        assertEquals("Your band buzzes when this phone rings. Internet calls, like WhatsApp, don't count.", line(BuzzMode.EVERYONE, 0))
        assertEquals("Only the person you chose can buzz your band.", line(BuzzMode.ONLY_CHOSEN, 1))
        assertEquals("Only the 3 people you chose can buzz your band.", line(BuzzMode.ONLY_CHOSEN, 3))
        assertEquals("Everyone except the person you chose can buzz your band.", line(BuzzMode.ALL_EXCEPT_CHOSEN, 1))
        assertEquals("Everyone except the 2 people you chose can buzz your band.", line(BuzzMode.ALL_EXCEPT_CHOSEN, 2))
        assertEquals("Everyone can buzz your band until you choose who can't.", line(BuzzMode.ALL_EXCEPT_CHOSEN, 0))
    }

    private fun widget(state: HeadlineState, style: BuzzStyle = BuzzStyle.HARD) = widgetState(headline(causes.getValue(state)(ready)), style)

    @Test fun widgetAlerts() {
        mapOf(NOT_RUNNING to "Not running", NOT_PAIRED to "No band paired",
            NO_SIM to "No SIM", NOBODY to "No one chosen", RESTRICTED to "May not buzz").forEach { (state, words) ->
            val shown = widget(state)
            assertEquals(words, shown.text.english); assertEquals(words, shown.longText.english)
            assertTrue(shown.alert); assertFalse(shown.on)
            assertEquals(WidgetTap.OPEN_APP, shown.tap)
            assertEquals("CallNudge. $words. Opens the app.", shown.smallDescription.english)
            assertEquals(shown.smallDescription, shown.wideDescription)
        }
        listOf(SETUP, PERMISSION).map(::widget).forEach { shown ->
            assertEquals("Set up", shown.text.english); assertEquals("Needs permission", shown.longText.english)
            assertTrue(shown.alert); assertFalse(shown.on)
            assertEquals(WidgetTap.OPEN_APP, shown.tap)
            assertEquals("CallNudge. Set up. Opens the app.", shown.smallDescription.english)
            assertEquals("CallNudge. Needs permission. Opens the app.", shown.wideDescription.english)
        }
        val bluetooth = widget(BLUETOOTH_OFF)
        assertEquals("Bluetooth off", bluetooth.text.english)
        assertTrue(bluetooth.alert); assertFalse(bluetooth.on)
        assertEquals(WidgetTap.BLUETOOTH_SETTINGS, bluetooth.tap)
        assertEquals("CallNudge. Bluetooth off. Opens Bluetooth settings.", bluetooth.wideDescription.english)
    }

    @Test fun widgetOff() {
        val shown = widget(OFF)
        assertEquals("Off", shown.text.english); assertEquals("Off", shown.longText.english)
        assertFalse(shown.alert); assertFalse(shown.on)
        assertEquals(WidgetTap.TURN_ON, shown.tap)
        assertEquals("CallNudge. Call buzzing is off. Turns it on.", shown.smallDescription.english)
        assertEquals("CallNudge. Off. Opens the app.", shown.wideDescription.english)
    }

    @Test fun widgetOn() = listOf(NO_CALLER_ACCESS, NOT_EXEMPT, READY).forEach { state ->
        BuzzStyle.entries.forEach { style ->
            val shown = widget(state, style)
            assertEquals("On", shown.text.english); assertEquals("On · ${style.label}", shown.longText.english)
            assertFalse(shown.alert); assertTrue(shown.on)
            assertEquals(WidgetTap.TURN_OFF, shown.tap)
            assertEquals("CallNudge. Call buzzing is on. Turns it off.", shown.smallDescription.english)
            assertEquals("CallNudge. On, ${style.label}. Opens the app.", shown.wideDescription.english)
        }
    }
}
