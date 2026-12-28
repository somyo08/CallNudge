package io.github.somyo08.callnudge

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioGroup

/** Draws a [PeopleState]. What a tap means is up to [actions]. */
class PeopleScreen(private val activity: Activity, private val actions: Actions) {
    interface Actions {
        fun choose(mode: BuzzMode)
        fun allowAccess()
        /** The words to search for changed. */
        fun typed()
        fun tick(person: Person)
        fun readAgain()
    }

    private var shown: PeopleState? = null
    private val margin = activity.resources.getDimensionPixelSize(R.dimen.page_margin)
    private val corner = activity.resources.getDimension(R.dimen.corner)

    private val fieldShape = surface(activity, corner)
    private val search = searchField()
    private val clear = iconButton(activity, R.drawable.ic_clear, R.string.search_clear) {
        // First, because the button that has the focus is about to go.
        search.requestFocus()
        search.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        search.text.clear()
    }.apply { visibility = View.GONE }
    private val field = FrameLayout(activity).apply {
        clipChildren = false
        addView(search, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        addView(clear, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.CENTER_VERTICAL))
    }
    private val bar = BackBar(activity).apply { fill(field) }
    private val matches = Page.inMargins(textView(activity, Type.SMALL), top = 4, bottom = 4).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        padForBars()
    }

    private val radios = listOf(
        BuzzMode.EVERYONE to R.string.mode_everyone,
        BuzzMode.ONLY_CHOSEN to R.string.mode_only,
        BuzzMode.ALL_EXCEPT_CHOSEN to R.string.mode_except,
    ).associate { (mode, words) ->
        mode to radioRow(activity, activity.getString(words)).apply { setOnClickListener { actions.choose(mode) } }
    }
    private val count = Page.inMargins(textView(activity, Type.SMALL), top = 8, bottom = 8)
    /** Its question or settings page takes TalkBack's focus away, so that later nothing shows it was here. */
    private var allowTapped = false
    private val allow = Pill(activity, solid = false).apply { setOnClickListener { allowTapped = true; actions.allowAccess() } }
    private val access = Page.column(activity).apply {
        clipChildren = false
        addView(Page.inMargins(textView(activity, Type.BODY_QUIET, activity.getString(R.string.people_no_access)), top = 8, bottom = 16))
        addPill(allow, below = 16)
    }
    private val head = part().apply {
        addView(Page.title(activity, activity.getString(R.string.people_title)))
        addView(RadioGroup(activity).apply {
            setPadding(0, activity.dp(8), 0, activity.dp(8))
            radios.values.forEach { addView(it, RadioGroup.LayoutParams(RadioGroup.LayoutParams.MATCH_PARENT, RadioGroup.LayoutParams.WRAP_CONTENT)) }
            // As a content description TalkBack would stop here, right after the same words in the title.
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    if (Build.VERSION.SDK_INT >= 34) info.containerTitle = activity.getString(R.string.people_title)
                }
            }
        })
        addView(count)
        addView(access)
    }

    private val message = Page.inMargins(textView(activity, Type.BODY_QUIET), top = 12, bottom = 12).apply {
        minHeight = resources.getDimensionPixelSize(R.dimen.row)
        gravity = Gravity.CENTER_VERTICAL
    }
    private val again = Pill(activity, solid = false).apply {
        text = activity.getString(R.string.try_again)
        setOnClickListener { actions.readAgain() }
    }
    /** A part of its own, so that a search can scroll the rest away and leave this in sight. */
    private val messagePart = part().apply { addView(message); addPill(again, below = 12) }

    private val rows = object : BaseAdapter() {
        override fun getCount() = shown?.rows?.size ?: 0
        override fun getItem(position: Int) = shown!!.rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (convertView as? CheckedTextView ?: checkRow(activity)).apply {
                val (person, second) = getItem(position)
                text = twoLines(activity, person.name, second?.text(activity))
                minHeight = resources.getDimensionPixelSize(if (second == null) R.dimen.row else R.dimen.row_two_lines)
                isChecked = person.key in shown!!.chosen
                // This view may have shown someone else a moment ago; only a tap draws the tick.
                jumpDrawablesToCurrentState()
            }
    }
    private val list = ListView(activity).apply {
        divider = null
        isSaveEnabled = false
        clipToPadding = false
        scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
        defaultFocusHighlightEnabled = false
        selector = listTouch(activity)
        isDrawSelectorOnTop = true
        // Otherwise a keyboard cannot reach the radio buttons.
        itemsCanFocus = true
        addHeaderView(head, null, false)
        addHeaderView(messagePart, null, false)
        adapter = rows
        padForBars(bottom = true, keyboard = true)
        setOnItemClickListener { _, view, position, _ ->
            // Not an index into the rows: the parts above them count too.
            val row = getItemAtPosition(position) as? PersonRow ?: return@setOnItemClickListener
            actions.tick(row.person)
            (view as CheckedTextView).isChecked = row.person.key in shown!!.chosen
        }
    }

    private var restoring = false
    private var matchesDue = false
    private val sayMatches = Runnable { settleMatches() }

    init {
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                if (!restoring) actions.typed()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        Page.show(activity, bar, matches, list)
    }

    /** As typed. */
    val words get() = search.text.toString()
    val typing get() = search.hasFocus()

    fun restore(words: String, typing: Boolean) {
        restoring = true
        search.setText(words)
        search.setSelection(words.length)
        restoring = false
        if (typing) { field.visibility = View.VISIBLE; search.requestFocus() }
    }

    /** The first position in sight and how far its top is from the top of the list. */
    var place: Pair<Int, Int>
        get() = list.firstVisiblePosition to (list.getChildAt(0)?.top ?: 0)
        set(value) = list.setSelectionFromTop(value.first, value.second)

    /** From onResume. */
    fun raise(raised: Boolean) = fieldShape.raise(activity, raised)

    /** From onPause: no timer and no motion goes on behind another screen. */
    fun settle() {
        if (matchesDue) settleMatches()
        TransitionManager.endTransitions(bar)
        TransitionManager.endTransitions(head)
    }

    /** [moves] is for a change that the user just made here: what comes or goes then fades. */
    fun show(next: PeopleState, moves: Boolean = false) {
        val last = shown
        if (next == last) return
        shown = next
        if (moves) { fade(bar); fade(head) }
        val radio = radios.getValue(next.mode)
        if (!radio.isChecked) radio.isChecked = true

        val searchable = next.count != null
        if (!searchable && search.hasFocus()) {
            activity.window.insetsController?.hide(WindowInsets.Type.ime())
            passFocus(search, radio)
        }
        field.visibility = if (searchable) View.VISIBLE else View.GONE

        next.count?.let { if (it != last?.count) count.text = it.text(activity) }
        count.visibility = if (searchable) View.VISIBLE else View.GONE
        if (next.needsAccess) allow.text = activity.getString(if (next.refusedForGood) R.string.open_settings else R.string.allow_access)
        else {
            passFocus(allow, radio)
            if (allowTapped) radio.readHere()
            allowTapped = false
        }
        access.visibility = if (next.needsAccess) View.VISIBLE else View.GONE

        if (!next.canRetry) passFocus(again, radio)
        again.visibility = if (next.canRetry) View.VISIBLE else View.GONE
        if (last == null || next.message != last.message) showMessage(next)

        if (next.rows != last?.rows) rows.notifyDataSetChanged()
        // Not when the search itself comes or goes with the mode.
        val searched = searchable && last?.count != null && next.words != last.words
        // Past the title and the radio buttons, so that the keyboard leaves room for what was found.
        if (searched) list.setSelection(1)
        showMatches(next, searched)
    }

    private fun showMessage(next: PeopleState) {
        // The line under the bar says "0 matches", once and after a pause. This one changes at every key.
        val silent = next.message == say(R.string.contacts_no_match, next.words)
        message.visibility = if (next.message == null) View.GONE else View.VISIBLE
        message.setWords(next.message?.text(activity).orEmpty(), spoken = next.message != null && !silent)
    }

    private fun showMatches(next: PeopleState, searched: Boolean) {
        matches.visibility = if (next.words.isEmpty() || next.canRetry) View.GONE else View.VISIBLE
        if (searched && next.words.isNotEmpty()) {
            matches.removeCallbacks(sayMatches)
            matches.postDelayed(sayMatches, AFTER_LAST_KEY_MILLIS)
            matchesDue = true
        } else if (!matchesDue || next.words.isEmpty()) settleMatches()
    }

    private fun settleMatches() {
        matches.removeCallbacks(sayMatches)
        matchesDue = false
        val words = shown?.matches?.text(activity).orEmpty()
        if (words != matches.text.toString()) matches.text = words
    }

    /** For a control that is about to go: keyboard and TalkBack focus would be lost with it. */
    private fun passFocus(from: View, to: View) {
        if (from.isFocused) to.requestFocus()
        if (from.isAccessibilityFocused) to.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
    }

    /** Without a move of bounds: Android would hold back the list's layout, and with it the contacts, until it ends. */
    private fun fade(group: ViewGroup) {
        if (!Motion.allowed) return
        fun part(mode: Int, curve: Motion.Curve) = Fade(mode).apply { duration = curve.millis(activity); interpolator = curve.of(activity) }
        TransitionManager.beginDelayedTransition(group, TransitionSet()
            .addTransition(part(Fade.IN, Motion.Curve.EFFECT)).addTransition(part(Fade.OUT, Motion.Curve.EFFECT_FAST)))
    }

    private fun searchField(): EditText = EditText(activity).apply {
        isSaveEnabled = false
        setTextAppearance(R.style.Text_Body)
        hint = activity.getString(R.string.search_hint)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // Without the last flag the keyboard covers everything in landscape.
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        // Still one line to type in, but a hint in very large text wraps.
        setHorizontallyScrolling(false)
        maxLines = 3
        background = fieldShape
        minHeight = resources.getDimensionPixelSize(R.dimen.touch)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPaddingRelative(activity.dp(12), activity.dp(8), resources.getDimensionPixelSize(R.dimen.touch), activity.dp(8))
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
        compoundDrawablePadding = activity.dp(8)
        defaultFocusHighlightEnabled = false
        val ring = InsetDrawable(GradientDrawable().apply {
            setStroke(activity.dp(2), activity.getColor(R.color.ink))
            cornerRadius = corner + activity.dp(3)
        }, -activity.dp(4))
        // While typing by touch the cursor is enough.
        setOnFocusChangeListener { view, focused -> view.foreground = if (focused && !view.isInTouchMode) ring else null }
    }

    /** A part of the list above its rows. Unimportant itself, or TalkBack would read all of it as one item. */
    private fun part() = Page.column(activity).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        clipChildren = false
    }

    private fun LinearLayout.addPill(pill: Pill, below: Int) =
        addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = margin
            bottomMargin = activity.dp(below)
        })

    private companion object { const val AFTER_LAST_KEY_MILLIS = 1_000L }
}
