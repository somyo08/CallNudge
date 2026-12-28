package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class CallLogTest {
    /** A log from messages in the order they were written, a minute apart from 09:00 on 26 December. */
    private fun log(vararg messages: String) =
        messages.mapIndexed { i, message -> "26 Dec 09:%02d:07  %s".format(i, message) }.reversed().joinToString("\n")

    private fun check(log: String, newest: CallEnd?, minute: Int? = null, missed: String? = null) {
        val last = lastCall(log)
        assertEquals(newest, last.newest?.end)
        if (minute != null) assertEquals("26 Dec 09:%02d:07".format(minute), last.newest?.line?.time)
        assertEquals(missed, last.missed?.reason?.english)
    }

    @Test fun anEmptyLogHasNoCalls() { check("", null); check(log("Watching for calls", "Test: band accepted 33 buzzes"), null) }

    @Test fun buzzed() = check(log("Incoming call", "Band buzzed 40 times", "Call answered or ended"), CallEnd.BUZZED, 1)

    @Test fun theBuzzedLineMayComeAfterTheEnd() =
        check(log("Incoming call", "Call answered or ended", "Band buzzed 40 times"), CallEnd.BUZZED, 2)

    @Test fun buzzedAfterAFailedTry() =
        check(log("Incoming call", "Band did not respond: GATT_CONNECT", "Call answered or ended", "Band buzzed 12 times"), CallEnd.BUZZED, 3)

    @Test fun didNotBuzzForTheLatestReason() =
        check(log("Incoming call", "Band did not respond: GATT_CONNECT", "Band did not respond: NO_LINK", "Call answered or ended"),
            CallEnd.MISSED, 2, "The band was out of reach")

    @Test fun lostTheBand() {
        check(log("Incoming call", "Lost the band while buzzing: GATT_DISCONNECTED", "Band did not respond: NO_LINK", "Call answered or ended"),
            CallEnd.BUZZED_THEN_LOST, 1)
        check(log("Incoming call", "Lost the band while buzzing: GATT_DISCONNECTED", "Band buzzed 9 times", "Call answered or ended"), CallEnd.BUZZED, 2)
    }

    @Test fun noPulsesSayNothing() {
        check(log("Incoming call", "Call answered or ended", "Band buzzed 0 times"), null)
        check(log("Incoming call", "Band did not respond: NO_LINK", "Call answered or ended", "Band buzzed 0 times"),
            CallEnd.MISSED, 1, "The band was out of reach")
        // The call before it still counts.
        check(log("Incoming call", "Band did not respond: NO_LINK", "Call answered or ended", "Incoming call", "Call answered or ended"),
            CallEnd.MISSED, 1, "The band was out of reach")
    }

    @Test fun aRestartDoesNotSplitACall() =
        check(log("Incoming call", "Band did not respond: NO_LINK", "Watching for calls", "Restarted during a call", "Band buzzed 5 times", "Call answered or ended"),
            CallEnd.BUZZED, 4)

    @Test fun aCallCountsOnceItHasEnded() {
        check(log("Incoming call", "Band did not respond: NO_LINK"), null)
        check(log("Incoming call", "Band buzzed 40 times", "Call answered or ended", "Incoming call", "Band did not respond: NO_LINK"), CallEnd.BUZZED, 1)
    }

    @Test fun aCallThatBuzzesClearsTheMissedOne() =
        check(log("Incoming call", "Band did not respond: NO_LINK", "Call answered or ended", "Incoming call", "Call answered or ended", "Band buzzed 3 times"),
            CallEnd.BUZZED, 5)

    @Test fun aSkippedCallStandsAlone() {
        val skipped = "Call from someone you set not to buzz"
        check(log(skipped), CallEnd.SKIPPED, 0)
        check(log("Incoming call", "Band did not respond: BLUETOOTH_OFF", "Call answered or ended", skipped), CallEnd.SKIPPED, 3, "Bluetooth was off")
        check(log(skipped, "Incoming call", "Band buzzed 8 times", "Call answered or ended"), CallEnd.BUZZED, 2)
    }

    private val zone = ZoneId.of("Europe/London")
    private fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) =
        Date.from(LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant())
    private fun clock(now: Date, locale: Locale = Locale.UK) = Clock(now, locale, "HH:mm", "HH:mm:ss", zone)
    private val now = date(2026, 12, 28, 15, 0)

    @Test fun aTimeIsTheLatestThatIsNotInTheFuture() {
        assertEquals(date(2026, 12, 28, 14, 2, 33), clock(now).read("28 Dec 14:02:33"))
        assertEquals(date(2025, 12, 28, 15, 0, 1), clock(now).read("28 Dec 15:00:01"))
        assertEquals(date(2025, 12, 31, 23, 59, 59), clock(date(2026, 1, 1, 0, 5)).read("31 Dec 23:59:59"))
        assertEquals(date(2024, 2, 29, 8, 0, 0), clock(now).read("29 Feb 08:00:00"))
    }

    @Test fun anUnreadableTimeIsNull() {
        listOf("", "yesterday", "28 Dez 14:02:33", "28 Dec 14:02:33 pm", "31 Feb 10:00:00").forEach { assertNull(it, clock(now).read(it)) }
    }

    @Test fun shortTimesHaveTheDateOnlyOnOtherDays() {
        assertEquals("14:02", clock(now).short("28 Dec 14:02:33"))
        assertEquals("26 Dec 14:02", clock(now).short("26 Dec 14:02:33"))
        assertEquals("28 Dez 14:02:33", clock(now).short("28 Dez 14:02:33"))
    }

    private val mixed = listOf(
        "28 Dec 14:03:05  Call answered or ended",
        "28 Dec 14:03:01  Band buzzed 40 times",
        "28 Dec 14:02:10  Band did not respond: GATT_CONNECT",
        "28 Dec 14:02:07  Incoming call",
        "28 Dec 13:41:20  Test: band accepted 33 buzzes",
        "28 Dec 13:41:12  Test started",
        "27 Dec 19:26:02  Band did not respond: NO_LINK",
        "27 Dec 19:26:00  Incoming call",
        "26 Dec 08:00:00  Watching for calls",
        "26 Dec 07:59:00  Turned on from the widget",
        "3 Dez 07:00:00  Something new",
        "not a line of ours",
    ).joinToString("\n")

    @Test fun recentActivityByDay() = assertEquals(
        listOf(
            "Today" to listOf("14:03 Buzzed for a call", "13:41 Test: your band got the buzz"),
            "Yesterday" to listOf("19:26 Didn't buzz: the band was out of reach"),
            "26 Dec" to listOf("07:59 Turned on from the widget"),
            "Earlier" to listOf("3 Dez 07:00:00 Something new", " not a line of ours"),
        ),
        logDays(mixed, clock(now), details = false).map { day ->
            assertEquals(emptyList<String>(), day.entries.mapNotNull { it.saved })
            day.heading.english to day.entries.map { "${it.time} ${it.words.english}" }
        })

    @Test fun detailsShowEveryLineAsSaved() {
        val days = logDays(mixed, clock(now), details = true)
        assertEquals(mixed.lines().map { it.substringAfter("  ") }, days.flatMap { it.entries }.map { it.saved })
        assertEquals("14:02:10", days[0].entries[2].time)
        assertEquals("Didn't buzz: the band didn't answer", days[0].entries[2].words.english)
        assertEquals("Phone rang", days[0].entries[3].words.english)
    }

    @Test fun aFailedTryIsHiddenOnlyIfItsOwnCallBuzzed() {
        val log = log("Incoming call", "Band did not respond: NO_LINK", "Call answered or ended",
            "Incoming call", "Band did not respond: BLUETOOTH_OFF", "Lost the band while buzzing: GATT_DISCONNECTED", "Call answered or ended")
        assertEquals(listOf("Buzzed for a call, then lost the band", "Didn't buzz: the band was out of reach"),
            logDays(log, clock(now), details = false).flatMap { it.entries }.map { it.words.english })
    }

    @Test fun anEmptyLogHasNoDays() = assertEquals(emptyList<LogDay>(), logDays("", clock(now), details = true))
}
