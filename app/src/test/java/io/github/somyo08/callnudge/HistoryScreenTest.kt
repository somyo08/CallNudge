package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryScreenTest {
    private fun check(old: String, new: String, dropLast: Int, dropFirst: Int, added: String) {
        val change = listChange(old.toList(), new.toList())
        assertEquals(ListChange(dropLast, dropFirst, added.toList()), change)
        assertEquals(new, change.added.joinToString("") + old.dropLast(change.dropLast).drop(change.dropFirst))
    }

    @Test fun nothingChanged() = check("Tabc", "Tabc", 0, 0, "")
    @Test fun aNewEventLeavesTheRest() = check("Tbcd", "Tabcd", 0, 1, "Ta")
    @Test fun theOldestFallsOff() = check("TbcYd", "Tabc", 2, 1, "Ta")
    @Test fun firstAndLast() { check("", "Tab", 0, 0, "Tab"); check("Tab", "N", 3, 0, "N") }
    @Test fun equalLinesTwice() = check("Taab", "Taaab", 0, 1, "Ta")

    @Test fun anEmptyLogSaysSo() = assertEquals(listOf(HistoryItem.Nothing), historyItems(emptyList()))

    @Test fun headingsComeBeforeTheirEvents() {
        val entry = LogEntry(Phrase.Raw("x"), "14:02", null)
        assertEquals(listOf(HistoryItem.Day(say(R.string.today)), HistoryItem.Event(entry)),
            historyItems(listOf(LogDay(say(R.string.today), listOf(entry)))))
    }
}
