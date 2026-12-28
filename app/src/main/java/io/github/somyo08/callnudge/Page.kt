package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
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
        ringWhenFocused()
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

/**
 * Shows keyboard focus on an area that only scrolls: a ring just inside its edge. In the background,
 * which stays in place, while a foreground would scroll away with the content.
 */
fun View.ringWhenFocused() {
    defaultFocusHighlightEnabled = false
    val ring = GradientDrawable().apply {
        setStroke(context.dp(2), ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(context.getColor(R.color.ink), Color.TRANSPARENT)))
    }
    background = object : InsetDrawable(ring, context.dp(2)) {
        /** None, or the view would take the inset for its own padding. */
        override fun getPadding(padding: Rect): Boolean { padding.setEmpty(); return false }
    }
}

/**
 * New words, read once by TalkBack if they are [spoken]. The words come before the live region and
 * after its end, because TalkBack takes a change of either for news.
 */
fun TextView.setWords(words: CharSequence, spoken: Boolean) {
    if (!spoken) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
    text = words
    if (spoken) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
}

/** Moves TalkBack here: now, or once the window is in front again after a question or another screen. */
fun View.readHere() {
    fun move() { performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) }
    if (hasWindowFocus()) return move()
    viewTreeObserver.addOnWindowFocusChangeListener(object : ViewTreeObserver.OnWindowFocusChangeListener {
        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus) return
            viewTreeObserver.removeOnWindowFocusChangeListener(this)
            move()
        }
    })
}

/** Whether TalkBack is at this view or one inside it. */
fun View.holdsReading(): Boolean =
    isAccessibilityFocused || (this is ViewGroup && (0 until childCount).any { getChildAt(it).holdsReading() })
