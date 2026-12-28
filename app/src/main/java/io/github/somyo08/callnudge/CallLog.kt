package io.github.somyo08.callnudge

import android.content.Context
import android.text.format.DateFormat
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One saved line: when, as it was written, and what. */
data class LogLine(val time: String, val message: String)

/** The saved log, newest first. */
fun logLines(log: String): List<LogLine> = log.lines().filter { it.isNotBlank() }.map { line ->
    if ("  " in line) LogLine(line.substringBefore("  "), line.substringAfter("  ")) else LogLine("", line)
}

enum class CallEnd { BUZZED, BUZZED_THEN_LOST, MISSED, SKIPPED }

/** How a call went, and the line that says so. */
data class CallOutcome(val end: CallEnd, val line: LogLine) {
    /** Why it did not buzz. Only for [CallEnd.MISSED]. */
    val reason get() = missedReason(line.message.removePrefix(Saved.MISSED))
}

/**
 * [newest] is the newest outcome of all. [missed] is the last call, if it should have buzzed and did
 * not; calls without an outcome and those the wearer chose to skip do not count for it.
 */
data class LastCall(val newest: CallOutcome?, val missed: CallOutcome?)

fun lastCall(log: String): LastCall {
    val lines = logLines(log)
    val call = calls(lines).filter { range -> range.any { lines[it].message == Saved.ENDED } }
        .firstNotNullOfOrNull { outcome(lines, it) }
    val skipped = lines.indexOfFirst { it.message == Saved.SKIPPED }.takeIf { it >= 0 }
    // The lower index is the newer line.
    val newest = if (skipped != null && (call == null || skipped < call.first)) CallOutcome(CallEnd.SKIPPED, lines[skipped]) else call?.second
    return LastCall(newest, call?.second?.takeIf { it.end == CallEnd.MISSED })
}

/** Which lines belong to which call, newest call first. Lines older than the oldest saved "Incoming call" belong to none. */
private fun calls(lines: List<LogLine>): List<IntRange> {
    var newest = 0
    return lines.indices.filter { lines[it].message == Saved.RANG }.map { start -> (newest..start).also { newest = start + 1 } }
}

private fun outcome(lines: List<LogLine>, call: IntRange): Pair<Int, CallOutcome>? {
    fun latest(end: CallEnd, fits: (String) -> Boolean) =
        call.firstOrNull { fits(lines[it].message) }?.let { it to CallOutcome(end, lines[it]) }
    return latest(CallEnd.BUZZED) { (Saved.buzzes(it) ?: 0) > 0 }
        ?: latest(CallEnd.BUZZED_THEN_LOST) { it.startsWith(Saved.LOST) }
        ?: latest(CallEnd.MISSED) { it.startsWith(Saved.MISSED) }
}

/** What turning a saved time into a shown one depends on. */
class Clock(val now: Date, val locale: Locale, private val minutes: String, private val seconds: String, private val zone: ZoneId) {
    /**
     * When a line was written. Its time has no year, so this is the latest one that is not in the
     * future; null if it cannot be read, as after a change of language.
     */
    fun read(saved: String): Date? {
        val format = SimpleDateFormat("yyyy $SAVED_TIME", locale).apply { isLenient = false; timeZone = TimeZone.getTimeZone(zone) }
        val year = SimpleDateFormat("yyyy", Locale.ROOT).apply { timeZone = format.timeZone }.format(now).toInt()
        // Eight years back, for 29 February.
        return (year downTo year - 8).firstNotNullOfOrNull { y ->
            val text = "$y $saved"
            val end = ParsePosition(0)
            format.parse(text, end)?.takeIf { end.index == text.length && !it.after(now) }
        }
    }

    fun time(at: Date, withSeconds: Boolean = false) = format(if (withSeconds) seconds else minutes, at)
    fun date(at: Date) = format("d MMM", at)
    fun day(at: Date): LocalDate = at.toInstant().atZone(zone).toLocalDate()

    /** "14:02" today, otherwise "26 Dec 14:02". */
    fun short(saved: String): String {
        val at = read(saved) ?: return saved
        return if (day(at) == day(now)) time(at) else "${date(at)} ${time(at)}"
    }

    private fun format(pattern: String, at: Date) =
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone(zone) }.format(at)

    companion object {
        /** As [Prefs.addLog] writes it. */
        private const val SAVED_TIME = "d MMM HH:mm:ss"

        /** The phone's clock, language and 12 or 24-hour setting as they are now. */
        fun of(c: Context): Clock {
            val locale = Locale.getDefault()
            val hour = if (DateFormat.is24HourFormat(c)) "H" else "h"
            return Clock(Date(), locale, DateFormat.getBestDateTimePattern(locale, "${hour}mm"),
                DateFormat.getBestDateTimePattern(locale, "${hour}mmss"), ZoneId.systemDefault())
        }
    }
}

/** One line of Recent activity. [saved] is the message as saved, shown only with details. */
data class LogEntry(val words: Phrase, val time: String, val saved: String?)

data class LogDay(val heading: Phrase, val entries: List<LogEntry>)

/** The log as Recent activity shows it, newest first. Lines whose time cannot be read come last. */
fun logDays(log: String, clock: Clock, details: Boolean): List<LogDay> {
    val lines = logLines(log)
    val routine = setOf(Saved.RANG, Saved.ENDED, Saved.TEST_STARTED, Saved.WATCHING)
    // A failed try says "Didn't buzz", which would be wrong once a later one has buzzed.
    val overtaken = calls(lines).filter { outcome(lines, it)?.second?.end in setOf(CallEnd.BUZZED, CallEnd.BUZZED_THEN_LOST) }
        .flatMap { call -> call.filter { lines[it].message.startsWith(Saved.MISSED) } }.toSet()
    val today = clock.day(clock.now)
    return lines.filterIndexed { i, line -> details || (line.message !in routine && i !in overtaken) }
        .map { it to clock.read(it.time) }
        .groupBy { (_, at) -> at?.let(clock::day) }
        .entries.sortedBy { it.key == null }
        .map { (day, entries) ->
            val heading = when (day) {
                null -> say(R.string.earlier)
                today -> say(R.string.today)
                today.minusDays(1) -> say(R.string.yesterday)
                else -> Phrase.Raw(clock.date(entries.first().second!!))
            }
            LogDay(heading, entries.map { (line, at) ->
                LogEntry(logWords(line.message), if (at == null) line.time else clock.time(at, details), line.message.takeIf { details })
            })
        }
}
