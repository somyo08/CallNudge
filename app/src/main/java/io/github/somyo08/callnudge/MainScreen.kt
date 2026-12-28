package io.github.somyo08.callnudge

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.text.StaticLayout
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.Transition
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.math.min

/** What stands before the words of the test row. */
enum class Mark { NONE, BAND, TICK, ALERT }

/** The row below the strengths. [endedAt] tells one result from the next, which may read the same. */
data class TestRow(
    val words: Phrase,
    val mark: Mark = Mark.NONE,
    val running: Boolean = false,
    val failed: Boolean = false,
    val endedAt: Long? = null,
) {
    /** Neither running nor a result: it describes the chosen strength. */
    val isCaption get() = !running && endedAt == null
}

/** After this long, a running test asks for patience. */
const val SLOW_TEST_MILLIS = 8_000L

/** [runningFor] is null when no test is running, and [end] is the last result still worth showing. */
fun testRow(style: BuzzStyle, runningFor: Long?, end: TestEnd?): TestRow {
    if (runningFor != null) {
        val words = if (runningFor < SLOW_TEST_MILLIS) R.string.test_reaching else R.string.test_slow
        return TestRow(say(words), Mark.BAND, running = true)
    }
    val result = end?.words ?: return TestRow(caption(style))
    val mark = when (result.kind) {
        TestKind.ACCEPTED -> Mark.TICK
        TestKind.FAILED -> Mark.ALERT
        TestKind.STOPPED, TestKind.BUSY -> Mark.NONE
    }
    return TestRow(result.text, mark, failed = result.kind == TestKind.FAILED, endedAt = end.at)
}

/** The log without the newest call, whose last line has not been written yet. */
fun beforeNewestCall(log: String): String =
    log.lines().dropWhile { !it.endsWith("  ${Saved.RANG}") }.drop(1).joinToString("\n")

/** The parts of the screen that come and go. */
enum class Part { ALERT, BUTTON, MISSED, BACKGROUND, ADD_WIDGET }

/** What was tapped; [action] tells one headline button from the next. */
data class Tapped(val part: Part, val action: HeadlineAction? = null)

/** Everything the main screen shows. Two equal ones look the same. */
data class ScreenState(
    val headline: Headline,
    /** Why and when the last call did not buzz; null hides the row. */
    val missed: Phrase?,
    val on: Boolean,
    val style: BuzzStyle,
    val test: TestRow,
    val wholeCall: Boolean,
    val wholeCallLine: Phrase,
    /** Whether to offer the battery exemption here, because the headline does not. */
    val background: Boolean,
    val who: Phrase,
    val recent: Phrase,
    val addWidget: Boolean,
) {
    val parts: Set<Part> get() = buildSet {
        if (headline.state.alert) add(Part.ALERT)
        if (headline.button != null) add(Part.BUTTON)
        if (missed != null) add(Part.MISSED)
        if (background) add(Part.BACKGROUND)
        if (addWidget) add(Part.ADD_WIDGET)
    }

    /** Whether what was tapped is still there to tap. */
    fun offers(tapped: Tapped) =
        tapped.part in parts && (tapped.part != Part.BUTTON || headline.button?.action == tapped.action)
}

/** Whether a try ended with the very words it began with: they do not change, so they have to be said again. */
fun failedAgain(old: Headline, next: Headline) =
    old.button?.words == say(R.string.checking) && old.copy(button = null) == next.copy(button = null) && old.button != next.button

/** The same for a test, such as a second one with Bluetooth off, which has no "Testing" in between. */
fun endedAlike(old: TestRow, next: TestRow) = next.endedAt != null && next.endedAt != old.endedAt && next.words == old.words

/** [headline] is given while an older one has to stay on screen; [time] turns a saved time into a shown one. */
fun screenState(
    facts: Facts, style: BuzzStyle, wholeCall: Boolean, rhythm: BuzzRhythm, call: LastCall, test: TestRow,
    canAddWidget: Boolean, time: (String) -> String, headline: Headline = headline(facts),
) = ScreenState(
    headline = headline,
    missed = call.missed?.let { say(R.string.words_and_time, it.reason, time(it.line.time)) },
    on = facts.enabled,
    style = style,
    test = test,
    wholeCall = wholeCall,
    wholeCallLine = wholeCallLine(wholeCall, rhythm),
    background = !facts.exempt && !headline.offersExemption,
    who = whoCanBuzz(facts.mode, facts.chosen, facts.callersVisible),
    recent = call.newest?.let { say(R.string.words_and_time, logWords(it.line.message), time(it.line.time)) }
        ?: say(R.string.no_recent_calls),
    addWidget = canAddWidget,
)

/**
 * The main screen: it draws a [ScreenState] and passes taps on. It reads and saves nothing itself,
 * so the debug build can show it in any state.
 */
class MainScreen(private val c: Context, private val taps: Taps) {
    interface Taps {
        fun main(on: Boolean)
        fun headline(action: HeadlineAction)
        /** Also for the strength that was chosen already. If it is going to play, call [play] before it does. */
        fun strength(style: BuzzStyle)
        fun tryIt()
        fun wholeCall(on: Boolean)
        fun background()
        fun people()
        fun history()
        fun addWidget()
        fun about()
    }

    /** What is on screen now; null before the first drawing. */
    var shown: ScreenState? = null
        private set
    private val largeText = c.resources.configuration.fontScale > 1.15f
    private val margin = c.resources.getDimensionPixelSize(R.dimen.page_margin)
    /** Icons have an empty edge of 3, which would set them in from the text. */
    private val iconMargin = margin - c.dp(3)
    /** While a switch is set from here, so that it does not count as a tap. */
    private var updating = false
    /**
     * The last tap on something that can go. Such taps mostly open another window, and Android then
     * takes TalkBack's focus away, so that later nothing shows where it was.
     */
    private var tapped: Tapped? = null
    /** While [showHeadline] draws: TalkBack is about to read the headline anyway. */
    private var headlineNext = false
    private var tickedAt = 0L

    private val alert = icon(R.drawable.ic_alert)
    private val headline = twoLineView(c).apply { isAccessibilityHeading = true }
    private val action = Pill(c, solid = true).apply {
        setOnClickListener { shown?.headline?.button?.let { tapped = Tapped(Part.BUTTON, it.action); taps.headline(it.action) } }
    }
    private val missed = LinkRow(c) { tapped = Tapped(Part.MISSED); taps.history() }
    private val mainShape = surface(c, c.resources.getDimension(R.dimen.corner_main_switch))
    private val main = switch(taps::main).apply {
        setTextAppearance(R.style.Text_Strong)
        text = c.getString(R.string.main_switch)
        minHeight = resources.getDimensionPixelSize(R.dimen.main_switch)
        setPaddingRelative(margin, paddingTop, c.dp(20), paddingBottom)
        background = mainShape
        touchable(resources.getDimension(R.dimen.corner_main_switch))
    }
    private val tiles = BuzzStyle.entries.map { style ->
        PulseOption(c, style).apply {
            id = View.generateViewId()
            // A click, not a change: tapping the chosen one plays it again.
            setOnClickListener { taps.strength(style) }
        }
    }
    private val strengths = strengthGroup()
    private val mark = icon(R.drawable.ic_stat_callnudge)
    private val testWords = textView(c, Type.SMALL)
    private val tryIt = Pill(c, solid = false).apply { setOnClickListener { taps.tryIt() } }
    private val test = testRowView()
    private val whole = switch(taps::wholeCall).apply {
        minHeight = resources.getDimensionPixelSize(R.dimen.row_two_lines)
        touchable(ringInside = true)
    }
    private val keepRunning = LinkRow(c) { tapped = Tapped(Part.BACKGROUND); taps.background() }
    private val who = LinkRow(c) { taps.people() }
    private val recent = LinkRow(c) { taps.history() }
    private val addWidget = LinkRow(c) { tapped = Tapped(Part.ADD_WIDGET); taps.addWidget() }

    private val optional = mapOf(
        Part.ALERT to alert, Part.BUTTON to action, Part.MISSED to missed, Part.BACKGROUND to keepRunning, Part.ADD_WIDGET to addWidget)

    private val column = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        fun add(view: View, top: Int = 0, side: Int = 0, bottom: Int = 0, width: Int = MATCH_PARENT) = addView(view,
            LinearLayout.LayoutParams(width, WRAP_CONTENT).apply { topMargin = top; bottomMargin = bottom; marginStart = side; marginEnd = side })
        add(appName(), bottom = c.dp(16))
        add(alert, side = iconMargin, bottom = c.dp(8), width = WRAP_CONTENT)
        add(headline, side = margin)
        add(action, top = c.dp(16), side = margin, width = WRAP_CONTENT)
        add(missed, top = c.dp(16))
        add(main, top = c.dp(24), side = margin)
        add(textView(c, Type.SECTION, c.getString(R.string.strength_heading)).apply { isAccessibilityHeading = true },
            top = resources.getDimensionPixelSize(R.dimen.gap_section), side = margin)
        add(strengths, top = resources.getDimensionPixelSize(R.dimen.gap_heading), side = margin)
        add(test, top = c.dp(12), side = margin)
        add(whole, top = c.dp(8), bottom = c.dp(16))
        add(keepRunning)
        add(who)
        add(recent)
        add(addWidget)
        add(LinkRow(c) { taps.about() }.apply { show(c.getString(R.string.about_title)) })
    }

    val root = ScrollView(c).apply {
        id = R.id.main_page
        clipToPadding = false
        addView(column)
        padForBars(top = true, bottom = true)
    }

    /** Null unless it is running. */
    private var pulse: ValueAnimator? = null
    private var markMotion: ValueAnimator? = null
    private val headlineFade = FadeIn(headline)
    private val testFade = FadeIn(testWords)
    private var afterLayout: ViewTreeObserver.OnGlobalLayoutListener? = null

    /** [seen]: the change happens before the wearer's eyes, so it may move and be felt. */
    fun draw(next: ScreenState, seen: Boolean) {
        val old = shown
        shown = next
        if (next != old) {
            val move = seen && old != null
            val leaving = old?.parts.orEmpty() - next.parts
            val tapGone = tapped?.let { !next.offers(it) } ?: false
            if (tapGone) tapped = null
            // Back from another window, the reading place is lost. Later the wearer may have chosen a new one.
            val toHeadline = leaving.any { optional.getValue(it).isAccessibilityFocused } || (tapGone && (!seen || !root.holdsReading()))
            if (leaving.any { optional.getValue(it).isFocused }) main.requestFocus()

            if (move && (old.parts != next.parts || testRowResizes(old.test, next.test) || layoutMoves())) animateLayout()
            drawHeadline(old?.headline, next.headline, move, spoken = !toHeadline && !headlineNext)
            next.missed?.let { missed.show(c.getString(R.string.last_call_missed), it.text(c)) }
            drawTest(old?.test, next.test, move)
            if (old?.wholeCallLine != next.wholeCallLine)
                whole.text = twoLines(c, c.getString(R.string.whole_call), next.wholeCallLine.text(c))
            if (next.background) keepRunning.show(c.getString(R.string.background), c.getString(R.string.background_line))
            who.show(c.getString(R.string.people_title), next.who.text(c))
            recent.show(c.getString(R.string.history_title), next.recent.text(c))
            if (next.addWidget) addWidget.show(c.getString(R.string.add_widget))
            optional.forEach { (part, view) -> show(view, part in next.parts) }
            if (toHeadline) headline.readHere()
        }
        // Outside the comparison: a tap changes these views by itself.
        updating = true
        if (main.isChecked != next.on) main.isChecked = next.on
        if (whole.isChecked != next.wholeCall) whole.isChecked = next.wholeCall
        updating = false
        val chosen = tiles.first { it.style == next.style }
        if (!chosen.isChecked) strengths.check(chosen.id)
        if (!seen) root.jumpDrawablesToCurrentState()
        // Also on the way back to a screen that was paused during a test.
        if (next.test.running && pulse == null) startPulse()
    }

    /** From onResume: the outline of grey shapes for people who raised the contrast. */
    fun raise(raised: Boolean) {
        mainShape.raise(c, raised)
        tiles.forEach { it.raise(raised) }
    }

    /** Makes a [change], if there is one, then brings the headline on screen and moves both kinds of focus there. */
    fun showHeadline(change: () -> Unit = {}) {
        headlineNext = true
        try { change() } finally { headlineNext = false }
        if (Motion.allowed) root.smoothScrollTo(0, 0) else root.scrollTo(0, 0)
        headline.readHere()
        if (!root.isInTouchMode) action.requestFocus()
    }

    /** For a strength that is about to play on the band: felt in the hand and lit in its rhythm. */
    fun play(style: BuzzStyle) {
        haptic(root, HapticFeedbackConstants.SEGMENT_TICK)
        tickedAt = SystemClock.uptimeMillis()
        tiles.first { it.style == style }.sweep()
    }

    /** From onPause: everything takes its final state, and nothing is left to run. */
    fun still() {
        stopPulse()
        forgetAfterLayout()
        TransitionManager.endTransitions(column)
        Motion.finishAll()
        // Also ends the switches' own slide.
        root.jumpDrawablesToCurrentState()
    }

    private fun drawHeadline(old: Headline?, next: Headline, move: Boolean, spoken: Boolean) {
        if (old?.title != next.title || old.line != next.line) {
            headline.setWords(twoLines(c, next.title.text(c), next.line.text(c), Type.TITLE, Type.BODY_QUIET, c.dp(8)), spoken)
            if (move) headlineFade.play()
        } else if (move && spoken && failedAgain(old, next)) sayAgain(headline)
        // A button that goes keeps its words while it fades.
        if (next.button != null && old?.button?.words != next.button.words) action.text = next.button.words.text(c)
    }

    private fun drawTest(old: TestRow?, next: TestRow, move: Boolean) {
        if (next == old) return
        if (old?.running != next.running) tryIt.text = c.getString(if (next.running) R.string.testing else R.string.try_it)
        if (old?.words != next.words) {
            // Each strength says its caption itself, so TalkBack would read it twice.
            testWords.importantForAccessibility = if (next.isCaption) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
            testWords.setWords(next.words.text(c), spoken = !next.isCaption)
        } else if (move && endedAlike(old, next)) sayAgain(testWords)
        val started = next.running && old?.running != true
        val ended = next.endedAt != null && next.endedAt != old?.endedAt
        if (next.running) {
            if (started) showMark(Mark.BAND)
        } else if (move && ended) endMark(next.mark) else showMark(next.mark)
        show(mark, next.mark != Mark.NONE)
        if (!move) return
        if (ended) {
            testFade.play()
            // A test that fails at once belongs to the tap that has just been felt.
            if (next.failed && SystemClock.uptimeMillis() - tickedAt > SAME_TAP_MILLIS) haptic(root, HapticFeedbackConstants.REJECT)
        }
        if (started || ended) afterLayout {
            // The scroll view does not count its own padding, where the system bars are.
            test.requestRectangleOnScreen(Rect(0, -root.paddingTop, test.width, test.height + root.paddingBottom), !Motion.allowed)
        }
    }

    /** Without asking the view first: while it fades out it still says it is visible. */
    private fun show(view: View, visible: Boolean) { view.visibility = if (visible) View.VISIBLE else View.GONE }

    /** For words that stay the same, about which a live region is silent. */
    @Suppress("DEPRECATION")
    private fun sayAgain(view: TextView) = view.announceForAccessibility(view.text)

    // Motion

    /**
     * Whether an earlier change is still under way. Android holds back the layout meanwhile, so
     * anything new has to join in, or it would show in its old place and size until the end.
     */
    private fun layoutMoves() = listOf(column, test, mark.parent as ViewGroup).any { it.isLayoutSuppressed }

    /** Whether the row's parts will need other room: the pill and the mark by what they show, the words by their lines. */
    private fun testRowResizes(old: TestRow, next: TestRow): Boolean {
        if (old.running != next.running || (old.mark == Mark.NONE) != (next.mark == Mark.NONE)) return true
        return old.words != next.words && testWords.width > 0 && lines(next.words.text(c)) != testWords.lineCount
    }

    private fun lines(words: String) =
        StaticLayout.Builder.obtain(words, 0, words.length, testWords.paint, testWords.width).build().lineCount

    private fun animateLayout() {
        if (!Motion.allowed) return TransitionManager.endTransitions(column)
        fun timed(what: Transition, curve: Motion.Curve) =
            what.apply { duration = curve.millis(c); interpolator = curve.of(c) }
        TransitionManager.beginDelayedTransition(column, TransitionSet()
            // Not the column itself: the page scrolls by its height, which must be the final one. Said
            // to the whole set, this would leave out everything in the column too.
            .addTransition(timed(ChangeBounds().excludeTarget(column, true), Motion.Curve.SPATIAL))
            .addTransition(timed(Fade(Fade.IN), Motion.Curve.EFFECT))
            .addTransition(timed(Fade(Fade.OUT), Motion.Curve.EFFECT_FAST)))
    }

    private fun showMark(mark: Mark) {
        stopPulse()
        markMotion?.cancel()
        markMotion = null
        drawMark(mark)
        this.mark.scaleX = 1f
        this.mark.scaleY = 1f
    }

    private fun drawMark(mark: Mark) = this.mark.setImageResource(when (mark) {
        Mark.TICK -> R.drawable.ic_tick
        Mark.ALERT -> R.drawable.ic_alert
        // Without a mark the view is on its way out and keeps its picture.
        Mark.BAND, Mark.NONE -> R.drawable.ic_stat_callnudge
    })

    /** The band's icon breathes while a test runs. */
    private fun startPulse() {
        if (!Motion.allowed || c.savesPower()) return
        pulse = ValueAnimator.ofFloat(1f, 0.5f).apply {
            startDelay = 300
            duration = 800
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { mark.alpha = it.animatedValue as Float }
        }.also(Motion::play)
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        mark.alpha = 1f
    }

    /** The band's icon comes back to full strength, and then the result takes its place. */
    private fun endMark(result: Mark) {
        val faint = mark.alpha
        showMark(if (result == Mark.NONE || faint == 1f) result else Mark.BAND)
        if (result == Mark.NONE) return
        val effect = Motion.Curve.EFFECT_FAST.of(c)
        val lively = Motion.Curve.LIVELY.of(c)
        val before = if (faint < 1f) Motion.Curve.EFFECT_FAST.millis(c) else 0L
        val length = before + if (result == Mark.TICK) Motion.Curve.LIVELY.millis(c) else 0L
        if (length == 0L) return
        mark.alpha = faint
        var changed = before == 0L
        // One animator for both steps, so that ending it early always ends at the result.
        markMotion = ValueAnimator.ofFloat(0f, length.toFloat()).apply {
            duration = length
            interpolator = LinearInterpolator()
            addUpdateListener {
                val at = it.animatedValue as Float
                if (before > 0) mark.alpha = faint + (1 - faint) * effect.getInterpolation(min(1f, at / before))
                if (at < before) return@addUpdateListener
                if (!changed) { changed = true; drawMark(result) }
                if (result != Mark.TICK) return@addUpdateListener
                val scale = 0.6f + 0.4f * lively.getInterpolation((at - before) / (length - before))
                mark.scaleX = scale
                mark.scaleY = scale
            }
        }.also(Motion::play)
    }

    /** New words are there at once and come up to full strength. */
    private inner class FadeIn(private val view: View) {
        private var motion: ValueAnimator? = null
        fun play() {
            // One that is still under way goes on from where it is.
            if (motion?.isRunning == true) return
            motion = ValueAnimator.ofFloat(0.3f, 1f).apply {
                duration = Motion.Curve.EFFECT.millis(c)
                interpolator = Motion.Curve.EFFECT.of(c)
                addUpdateListener { view.alpha = it.animatedValue as Float }
            }.also(Motion::play)
        }
    }

    /** Once, when the views have their new sizes, and before a transition sets them back to the old ones. */
    private fun afterLayout(what: () -> Unit) {
        forgetAfterLayout()
        afterLayout = ViewTreeObserver.OnGlobalLayoutListener { forgetAfterLayout(); what() }
            .also(root.viewTreeObserver::addOnGlobalLayoutListener)
        test.requestLayout()
    }

    private fun forgetAfterLayout() {
        afterLayout?.let(root.viewTreeObserver::removeOnGlobalLayoutListener)
        afterLayout = null
    }

    // Building

    private fun icon(drawable: Int) = ImageView(c).apply {
        setImageResource(drawable)
        imageTintList = c.getColorStateList(R.color.ink)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun switch(change: (Boolean) -> Unit): Switch = Switch(c, null, 0, R.style.Control_Switch).apply {
        // Android would restore an old position after a rotation, which would count as a tap.
        isSaveEnabled = false
        setOnCheckedChangeListener { view, on ->
            if (updating) return@setOnCheckedChangeListener
            haptic(view, if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            change(on)
        }
    }

    /** Not while a test runs: it would blur what the wrist feels. */
    private fun haptic(view: View, kind: Int) {
        if (shown?.test?.running == true) return
        val known = Build.VERSION.SDK_INT >= 34 || kind == HapticFeedbackConstants.REJECT
        view.performHapticFeedback(if (known) kind else HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun appName() = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = resources.getDimensionPixelSize(R.dimen.touch)
        setPaddingRelative(iconMargin, 0, margin, 0)
        addView(icon(R.drawable.ic_stat_callnudge))
        addView(textView(c, Type.STRONG, c.getString(R.string.app_name)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = c.dp(8) })
    }

    private fun strengthGroup() = RadioGroup(c).apply {
        val gap = c.dp(4)
        val screen = resources.configuration
        val width = min(c.dp(screen.screenWidthDp) - 2 * margin, resources.getDimensionPixelSize(R.dimen.content_max))
        val room = tiles.first().roomForLabel((width - (tiles.size - 1) * gap) / tiles.size)
        val stacked = largeText || screen.screenWidthDp < 360 ||
            // Rather than break a word, with a wide font for example.
            tiles.any { it.paint.measureText(it.style.label) > room }
        orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        isBaselineAligned = false
        val rightToLeft = screen.layoutDirection == View.LAYOUT_DIRECTION_RTL
        tiles.forEachIndexed { i, option ->
            option.place(outsideCorners(i, tiles.size, stacked, rightToLeft))
            addView(option, if (stacked) RadioGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = gap }
                else RadioGroup.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) marginStart = gap })
        }
        if (Build.VERSION.SDK_INT >= 34) accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.containerTitle = c.getString(R.string.strength)
            }
        }
    }

    private fun testRowView() = LinearLayout(c).apply {
        orientation = if (largeText) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = if (largeText) Gravity.START else Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        clipChildren = false
        minimumHeight = resources.getDimensionPixelSize(R.dimen.touch)
        val words = LinearLayout(c).apply {
            isBaselineAligned = false
            addView(mark, LinearLayout.LayoutParams(c.dp(20), c.dp(20)).apply { marginEnd = c.dp(8) })
            addView(testWords, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        addView(words, if (largeText) LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT) else LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(tryIt, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (largeText) topMargin = c.dp(12) else marginStart = c.dp(16) })
    }

    private companion object { const val SAME_TAP_MILLIS = 500L }
}
