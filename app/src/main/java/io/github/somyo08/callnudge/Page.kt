package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** What the screens with a back button have in common. */
object Page {
    /** Shows [bar], which stays, and [below] it views of which the last one fills the screen and scrolls. */
    fun show(activity: Activity, bar: BackBar, vararg below: View) {
        activity.drawEdgeToEdge()
        bar.padForBars(top = true)
        activity.setContentView(column(activity).apply {
            addView(bar)
            below.dropLast(1).forEach { addView(it) }
            addView(below.last(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
    }

    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    fun scrolling(content: View) = ScrollView(content.context).apply {
        // With an id, Android keeps the position through rotation.
        id = android.R.id.list
        clipToPadding = false
        defaultFocusHighlightEnabled = false
        scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
        addView(content)
        padForBars(bottom = true)
    }

    fun title(c: Context, words: CharSequence) = inMargins(textView(c, Type.TITLE, words), top = 24).apply { isAccessibilityHeading = true }

    fun heading(c: Context, words: CharSequence, top: Int, bottom: Int) =
        inMargins(textView(c, Type.SECTION, words), top, bottom).apply { isAccessibilityHeading = true }

    /** Puts the side margins, and [top] and [bottom] in dp, inside the view. */
    fun <T : TextView> inMargins(view: T, top: Int = 0, bottom: Int = 0): T = view.apply {
        val side = resources.getDimensionPixelSize(R.dimen.page_margin)
        setPaddingRelative(side, context.dp(top), side, context.dp(bottom))
    }
}
