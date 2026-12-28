package io.github.somyo08.callnudge

import android.app.Activity
import android.view.View
import android.widget.LinearLayout

/** One line of the screen below its title. */
sealed interface HistoryItem {
    data class Day(val words: Phrase) : HistoryItem
    data class Event(val entry: LogEntry) : HistoryItem
    data object Nothing : HistoryItem
}

fun historyItems(days: List<LogDay>): List<HistoryItem> =
    if (days.isEmpty()) listOf(HistoryItem.Nothing)
    else days.flatMap { day -> listOf(HistoryItem.Day(day.heading)) + day.entries.map { HistoryItem.Event(it) } }

/** How to get from one list to the next: drop so many at the end and at the start, then put [added] first. */
data class ListChange<T>(val dropLast: Int, val dropFirst: Int, val added: List<T>)

/** New events come first and old ones fall off the end, so most of the list can stay as it is. */
fun <T> listChange(old: List<T>, new: List<T>): ListChange<T> {
    val left = old.dropLastWhile { it !in new }
    val same = left.asReversed().zip(new.asReversed()).takeWhile { (a, b) -> a == b }.size
    return ListChange(old.size - left.size, left.size - same, new.dropLast(same))
}

/** Draws the log. A line that stays keeps its view, and with it TalkBack's place. */
class HistoryScreen(private val activity: Activity, onDetails: () -> Unit) {
    private var items = emptyList<HistoryItem>()
    private var withDetails: Boolean? = null
    private val button = textButton(activity, "", onDetails)
    private val lines = Page.column(activity)

    init {
        Page.show(activity, BackBar(activity).apply { atEnd(button) }, Page.scrolling(Page.column(activity).apply {
            addView(Page.title(activity, activity.getString(R.string.history_title)))
            addView(Page.inMargins(textView(activity, Type.BODY_QUIET, activity.getString(R.string.history_line)), top = 8))
            addView(lines)
            setPadding(0, 0, 0, activity.dp(24))
        }))
    }

    fun show(days: List<LogDay>, details: Boolean) {
        if (details != withDetails) {
            withDetails = details
            button.text = activity.getString(if (details) R.string.details_hide else R.string.details_show)
        }
        val next = historyItems(days)
        if (next == items) return
        val change = listChange(items, next)
        items = next
        lines.removeViews(lines.childCount - change.dropLast, change.dropLast)
        lines.removeViews(0, change.dropFirst)
        change.added.forEachIndexed { i, item -> lines.addView(view(item), i) }
    }

    private fun view(item: HistoryItem): View = when (item) {
        is HistoryItem.Day -> Page.heading(activity, item.words.text(activity), top = 24, bottom = 4)
        is HistoryItem.Event -> event(item.entry)
        HistoryItem.Nothing -> Page.inMargins(textView(activity, Type.BODY_QUIET, activity.getString(R.string.history_empty)), top = 24)
    }

    private fun event(entry: LogEntry) = LinearLayout(activity).apply {
        val side = resources.getDimensionPixelSize(R.dimen.page_margin)
        val padding = resources.getDimensionPixelSize(R.dimen.row_padding)
        setPaddingRelative(side, padding, side, padding)
        minimumHeight = resources.getDimensionPixelSize(R.dimen.touch)
        // One stop for TalkBack: what and when.
        isScreenReaderFocusable = true
        addView(twoLineView(activity).apply { text = twoLines(activity, entry.words.text(activity), entry.saved) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(textView(activity, Type.SMALL, entry.time),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = activity.dp(16) })
    }
}
