package io.github.somyo08.callnudge

import android.R.attr.state_focused
import android.R.attr.state_pressed
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.LineHeightSpan
import android.text.style.TextAppearanceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Space
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

// The pieces that every screen shares, so that they look and behave the same everywhere.

fun Context.dp(length: Int): Int = (length * resources.displayMetrics.density).roundToInt()

/** The text styles of design.md, with the resources that describe them. */
enum class Type(val view: Int, val look: Int, val size: Int, val line: Int) {
    TITLE(R.style.View_Title, R.style.Text_Title, R.dimen.title, R.dimen.title_line),
    BODY(R.style.View_Body, R.style.Text_Body, R.dimen.body, R.dimen.body_line),
    BODY_QUIET(R.style.View_Body_Quiet, R.style.Text_Body_Quiet, R.dimen.body, R.dimen.body_line),
    STRONG(R.style.View_Strong, R.style.Text_Strong, R.dimen.body, R.dimen.body_line),
    SMALL(R.style.View_Small, R.style.Text_Small, R.dimen.small, R.dimen.small_line),
    SECTION(R.style.View_Section, R.style.Text_Section, R.dimen.small, R.dimen.small_line),
}

/** A text view in one of the text styles. */
fun textView(c: Context, type: Type, words: CharSequence = "") = TextView(c, null, 0, type.view).apply { text = words }

/** For a text from [twoLines], which brings its own line heights. */
fun twoLineView(c: Context) = TextView(c, null, 0, R.style.View_TwoLines)

/**
 * A title with a second line below it, [gap] pixels apart, as one text: TalkBack then reads one item.
 * For [twoLineView], [LinkRow] and the switches; other views would add a line height of their own.
 */
fun twoLines(c: Context, title: CharSequence, second: CharSequence?, titleType: Type = Type.BODY, secondType: Type = Type.SMALL, gap: Int = 0): CharSequence {
    val all = SpannableStringBuilder()
    fun add(words: CharSequence, type: Type, before: Int) {
        val start = all.length
        all.append(words)
        fun span(what: Any) = all.setSpan(what, start, all.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        span(TextAppearanceSpan(c, type.look))
        span(LineSpan(lineHeight(c, type), before))
    }
    add(title, titleType, 0)
    if (!second.isNullOrEmpty()) { all.append('\n'); add(second, secondType, gap) }
    return all
}

/** In proportion to the text: Android 14 enlarges big sizes less than small ones, which would squeeze the lines. */
private fun lineHeight(c: Context, type: Type): Int {
    fun sp(id: Int) = TypedValue().also { c.resources.getValue(id, it, true) }.let { TypedValue.complexToFloat(it.data) }
    return (c.resources.getDimension(type.size) * sp(type.line) / sp(type.size)).roundToInt()
}

private class LineSpan(private val height: Int, private val gapBefore: Int) : LineHeightSpan {
    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        val natural = fm.descent - fm.ascent
        if (natural <= 0) return
        fm.descent = (fm.descent * height.toFloat() / natural).roundToInt()
        fm.ascent = fm.descent - height
        if (start == (text as Spanned).getSpanStart(this)) fm.ascent -= gapBefore
        fm.top = fm.ascent
        fm.bottom = fm.descent
    }
}

/** The ripple of a shape and its ring for keyboard focus, to use as a view's foreground. */
class TouchLayer private constructor(
    private val mask: GradientDrawable,
    private val ring: GradientDrawable,
    ripple: Drawable,
    ringPlace: Drawable,
    private val ringOffset: Float,
) : LayerDrawable(arrayOf(ripple, ringPlace)) {

    /** None: a list would draw its selector larger than the row by the ring's inset. */
    override fun getPadding(padding: Rect): Boolean { padding.setEmpty(); return false }

    fun setRadius(radius: Float) = setRadii(FloatArray(8) { radius })

    /** Eight values, as [GradientDrawable.setCornerRadii] takes them. */
    fun setRadii(radii: FloatArray) {
        mask.cornerRadii = radii
        ring.cornerRadii = FloatArray(8) { max(0f, radii[it] + ringOffset) }
    }

    companion object {
        /**
         * The ring is 2 outside the shape, for which the parents need clipChildren false, or with
         * [ringInside] just inside its edge. [onInk] is for a solid fill.
         */
        fun of(c: Context, radius: Float = 0f, ringInside: Boolean = false, onInk: Boolean = false): TouchLayer {
            val mask = GradientDrawable().apply { setColor(Color.BLACK) }
            // Not while pressed: a list that has focus would flash the ring at every touch.
            val ringColor = c.getColor(if (onInk && ringInside) R.color.on_ink else R.color.ink)
            val ring = GradientDrawable().apply {
                setStroke(c.dp(2), ColorStateList(
                    arrayOf(intArrayOf(state_focused, -state_pressed), intArrayOf()), intArrayOf(ringColor, Color.TRANSPARENT)))
            }
            val ripple = RippleDrawable(ColorStateList.valueOf(c.getColor(if (onInk) R.color.ripple_on_ink else R.color.ripple)), null, mask)
            val inset = c.dp(if (ringInside) 2 else -4)
            // The radius of a stroke is that of its middle.
            return TouchLayer(mask, ring, ripple, InsetDrawable(ring, inset), -inset - c.dp(1).toFloat()).apply { setRadius(radius) }
        }
    }
}

/**
 * Gives a view the ripple and focus ring of its shape. They go in the foreground because a Switch
 * would otherwise shrink the ripple to its thumb.
 */
fun View.touchable(radius: Float = 0f, ringInside: Boolean = false, onInk: Boolean = false): TouchLayer {
    defaultFocusHighlightEnabled = false
    return TouchLayer.of(context, radius, ringInside, onInk).also { foreground = it }
}

/** A `surface` shape: the main switch, an unchosen tile, the search field. */
fun surface(c: Context, radius: Float) = GradientDrawable().apply { setColor(c.getColor(R.color.surface)); cornerRadius = radius }

/** Whether the user raised the contrast. Read it in onResume and pass it to [raise]. */
fun raisedContrast(c: Context) =
    Build.VERSION.SDK_INT >= 34 && c.getSystemService(UiModeManager::class.java).contrast >= 0.5f

/** The outline that a `surface` shape has only with raised contrast. */
fun GradientDrawable.raise(c: Context, raised: Boolean) =
    if (raised) setStroke(c.dp(1), c.getColor(R.color.edge)) else setStroke(0, Color.TRANSPARENT)

/** A button 48 high whose corners tighten while it is pressed. [solid] is for the headline only. */
@SuppressLint("ViewConstructor")
class Pill(c: Context, solid: Boolean) : Button(c, null, 0, R.style.Control_Pill) {
    private val shape = GradientDrawable()
    private val layer: TouchLayer
    private val round = resources.getDimension(R.dimen.corner)
    private val tight = resources.getDimension(R.dimen.corner_pressed)
    private var radius = round
        set(value) { field = value; shape.cornerRadius = value; layer.setRadius(value) }
    private var target = round
    private var motion: ValueAnimator? = null

    init {
        if (solid) { shape.setColor(c.getColor(R.color.ink)); setTextColor(c.getColor(R.color.on_ink)) }
        else shape.setStroke(c.dp(1), c.getColor(R.color.quiet))
        background = shape
        layer = touchable(round, onInk = solid)
        radius = round
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        // The state changes while the parent class is still being set up, before there is a shape.
        @Suppress("SENSELESS_COMPARISON")
        if (layer == null) return
        val next = if (isPressed) tight else round
        if (next == target) return
        target = next
        motion?.cancel()
        // Android lets go of a quick tap a moment later, when a dialog or screen may already cover this one.
        if (!hasWindowFocus()) { radius = next; return }
        motion = ValueAnimator.ofFloat(radius, next).apply {
            interpolator = Motion.Curve.SPATIAL.of(context)
            duration = Motion.Curve.SPATIAL.millis(context)
            addUpdateListener { radius = it.animatedValue as Float }
        }.also(Motion::play)
    }

    override fun onDetachedFromWindow() { motion?.end(); super.onDetachedFromWindow() }
}

/** Words that act as a button, such as "Details" in a top bar. */
fun textButton(c: Context, words: CharSequence, click: () -> Unit) = Button(c, null, 0, R.style.Control_TextButton).apply {
    text = words
    touchable(resources.getDimension(R.dimen.corner), ringInside = true)
    setOnClickListener { click() }
}

/** An icon with a 48 x 48 touch area. */
fun iconButton(c: Context, icon: Int, description: Int, click: () -> Unit) = ImageButton(c, null, 0, R.style.Control_IconButton).apply {
    setImageResource(icon)
    contentDescription = c.getString(description)
    touchable(resources.getDimension(R.dimen.corner), ringInside = true)
    setOnClickListener { click() }
}

/** A full-width row that leads somewhere: a title, perhaps a second line, and a chevron. */
@SuppressLint("ViewConstructor")
class LinkRow(c: Context, click: () -> Unit) : TextView(c, null, 0, R.style.View_Row_Link) {
    private var shown: Pair<String, String?>? = null

    init {
        touchable(ringInside = true)
        setOnClickListener { click() }
    }

    fun show(title: String, second: String? = null) {
        if (shown == title to second) return
        shown = title to second
        minHeight = resources.getDimensionPixelSize(if (second.isNullOrEmpty()) R.dimen.row else R.dimen.row_two_lines)
        text = twoLines(context, title, second)
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
}

/** One choice of a radio group, as a full-width row. */
fun radioRow(c: Context, words: CharSequence) = RadioButton(c, null, 0, R.style.Control_Radio).apply {
    text = words
    isSaveEnabled = false
    touchable(ringInside = true)
}

/** A row of a list to tick, for words from [twoLines]. The list handles the touch; see [listTouch]. */
fun checkRow(c: Context) = CheckedTextView(c, null, 0, R.style.View_Row).apply {
    checkMarkDrawable = c.getDrawable(R.drawable.check_mark_row)!!.apply { layoutDirection = c.resources.configuration.layoutDirection }
    // The check mark sets a minimum height of its own.
    minHeight = resources.getDimensionPixelSize(R.dimen.row)
}

/** Ripple and focus ring for a list's rows: `list.selector = listTouch(this)`, drawn on top. */
fun listTouch(c: Context): Drawable = TouchLayer.of(c, ringInside = true)

/** The fixed bar at the top of the other screens: back at the start, room for one more thing. */
@SuppressLint("ViewConstructor")
class BackBar(activity: Activity) : LinearLayout(activity) {
    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = resources.getDimensionPixelSize(R.dimen.bar)
        setPaddingRelative(activity.dp(12), 0, activity.dp(12), 0)
        clipChildren = false
        clipToPadding = false
        addView(iconButton(activity, R.drawable.ic_back, R.string.back) { activity.finish() })
    }

    /** At the end, as wide as it needs. The words of a [textButton] then end at the side margin. */
    fun atEnd(view: View) {
        addView(Space(context), LayoutParams(0, 0, 1f))
        addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    /** Over the rest of the bar, up to the side margin. */
    fun fill(view: View) = addView(view, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
        marginStart = context.dp(4)
        marginEnd = context.dp(12)
    })
}

/** Draws behind the system bars on every Android version. Before setContentView; pair it with [padForBars]. */
@Suppress("DEPRECATION")
fun Activity.drawEdgeToEdge() { if (Build.VERSION.SDK_INT < 35) window.setDecorFitsSystemWindows(false) }

/**
 * Keeps a view that is as wide as the window clear of system bars and camera, and its content at
 * most 560 wide and centred. The side margin of 24 belongs to the rows, so that they can be
 * touched up to the edge. Anything that scrolls also needs clipToPadding false. Padding the view
 * already has is kept.
 */
fun View.padForBars(top: Boolean = false, bottom: Boolean = false, keyboard: Boolean = false) {
    val own = intArrayOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    val widest = resources.getDimensionPixelSize(R.dimen.content_max) + 2 * resources.getDimensionPixelSize(R.dimen.page_margin)
    val types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or (if (keyboard) WindowInsets.Type.ime() else 0)
    setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(types)
        val window = v.context.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.width()
        val spare = max(0, window - bars.left - bars.right - widest) / 2
        v.setPadding(own[0] + bars.left + spare, own[1] + (if (top) bars.top else 0),
            own[2] + bars.right + spare, own[3] + (if (bottom) bars.bottom else 0))
        insets
    }
}
