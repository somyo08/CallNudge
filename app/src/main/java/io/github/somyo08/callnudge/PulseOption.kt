package io.github.somyo08.callnudge

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.PowerManager
import android.view.Gravity
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.animation.LinearInterpolator
import android.widget.RadioButton
import kotlin.math.max
import kotlin.math.min

/**
 * Which corners of a tile lie on the outside of its group: top left, top right, bottom right, bottom left.
 * The tiles stand side by side in reading order, or [stacked].
 */
fun outsideCorners(index: Int, count: Int, stacked: Boolean, rightToLeft: Boolean): List<Boolean> {
    val first = index == 0
    val last = index == count - 1
    if (stacked) return listOf(first, first, last, last)
    val left = if (rightToLeft) last else first
    val right = if (rightToLeft) first else last
    return listOf(left, right, right, left)
}

fun Context.savesPower() = getSystemService(PowerManager::class.java).isPowerSaveMode

/** One strength: a radio button drawn as a tile, with the true rhythm of its pulses. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class PulseOption(c: Context, val style: BuzzStyle) : RadioButton(c, null, 0, R.style.View_Strong) {
    /** False while the parent class is still setting itself up, before any field here has a value. */
    private var ready = false
    private val shape = surface(c, 0f)
    private var touch = touchable(ringInside = true)
    private val tick = c.getDrawable(R.drawable.ic_tick)!!.mutate().apply { setTint(c.getColor(R.color.on_ink)) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blend = ArgbEvaluator()
    private val starts = Pulses.starts(style)
    private val round = resources.getDimension(R.dimen.corner)
    private val inner = resources.getDimension(R.dimen.corner_inner)
    private var outside = List(4) { true }
    private var raised = false
    private var motion: ValueAnimator? = null

    /** From 0, not chosen, to 1, chosen: the colours and the tick, and apart from them the corners. */
    private var fill = 0f
    private var corners = 0f
    /** Bars that start later than this many milliseconds are dimmed. */
    private var litUntil = ALL_LIT

    init {
        text = style.label
        contentDescription = say(R.string.words_and_time, style.label, caption(style)).text(c)
        gravity = Gravity.TOP or Gravity.START
        includeFontPadding = false
        isClickable = true
        isFocusable = true
        isSaveEnabled = false
        minHeight = resources.getDimensionPixelSize(R.dimen.tile)
        // Room for the tick, whose own empty edge is gap enough, beside the label and for the strip below it.
        setPaddingRelative(c.dp(EDGE), c.dp(EDGE), c.dp(EDGE + TICK), c.dp(EDGE + STRIP_HEIGHT + 4))
        background = shape
        ready = true
        rest()
    }

    /** What a tile of this width leaves for its label. */
    fun roomForLabel(tileWidth: Int) = tileWidth - paddingStart - paddingEnd

    fun place(corners: List<Boolean>) { outside = corners; apply() }

    fun raise(on: Boolean) { raised = on; shape.raise(context, raised && !isChecked) }

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!changed || !ready) return
        shape.raise(context, raised && !checked)
        // The ring for keyboard focus has to stand out from the new fill. A ripple does not carry over.
        touch = touchable(ringInside = true, onInk = checked).also { it.jumpToCurrentState() }
        if (isLaidOut) move(sweep = false) else rest()
    }

    /** Lights the bars once at the speed the band will play them. */
    fun sweep() { if (!context.savesPower()) move(sweep = true) }

    private fun move(sweep: Boolean) {
        motion?.cancel()
        val spatial = Motion.Curve.SPATIAL.of(context)
        val spatialMillis = Motion.Curve.SPATIAL.millis(context)
        val effect = Motion.Curve.EFFECT_FAST.of(context)
        val effectMillis = Motion.Curve.EFFECT_FAST.millis(context)
        val fillBefore = fill
        val cornersBefore = corners
        val to = if (isChecked) 1f else 0f
        // One animator for all of it, on a clock of milliseconds.
        val length = if (sweep) max(Pulses.STRIP_MILLIS, spatialMillis) else spatialMillis
        litUntil = ALL_LIT
        motion = ValueAnimator.ofFloat(0f, length.toFloat()).apply {
            duration = length
            interpolator = LinearInterpolator()
            addUpdateListener {
                val at = it.animatedValue as Float
                fill = fillBefore + (to - fillBefore) * effect.getInterpolation(min(1f, at / effectMillis))
                corners = cornersBefore + (to - cornersBefore) * spatial.getInterpolation(min(1f, at / spatialMillis))
                if (sweep) litUntil = at
                apply()
            }
        }.also(Motion::play)
    }

    /** The final look, at once. */
    private fun rest() {
        motion?.cancel()
        fill = if (isChecked) 1f else 0f
        corners = fill
        litUntil = ALL_LIT
        apply()
    }

    private fun apply() {
        shape.setColor(mix(R.color.surface, R.color.ink))
        setTextColor(mix(R.color.ink, R.color.on_ink))
        val radii = FloatArray(8) {
            val apart = if (outside[it / 2]) round else inner
            max(0f, apart + (round - apart) * corners)
        }
        shape.cornerRadii = radii
        touch.setRadii(radii)
        invalidate()
    }

    private fun mix(from: Int, to: Int) =
        blend.evaluate(fill.coerceIn(0f, 1f), context.getColor(from), context.getColor(to)) as Int

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val edge = context.dp(EDGE)
        val mirrored = layoutDirection == LAYOUT_DIRECTION_RTL
        if (fill > 0f) {
            val size = context.dp(TICK)
            val left = if (mirrored) edge else width - edge - size
            // In the middle of the label's first line.
            val top = totalPaddingTop + (lineHeight - size) / 2
            tick.setBounds(left, top, left + size, top + size)
            tick.alpha = (255 * fill.coerceIn(0f, 1f)).toInt()
            tick.draw(canvas)
        }
        val strip = min(width - 2 * edge, context.dp(STRIP_WIDTH))
        // It stands at the start, but time runs from left to right in every language.
        val left = if (mirrored) width - edge - strip else edge
        val middle = height - edge - context.dp(STRIP_HEIGHT) / 2f
        val half = context.dp(if (style.high) STRIP_HEIGHT else STRIP_HEIGHT / 2) / 2f
        val bar = context.dp(BAR).toFloat()
        for (start in starts) {
            paint.color = currentTextColor
            if (start > litUntil) paint.alpha = 128
            val x = left + strip * start.toFloat() / Pulses.STRIP_MILLIS
            canvas.drawRoundRect(x, middle - half, x + bar, middle + half, bar / 2, bar / 2, paint)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, context.getString(R.string.strength_click)))
    }

    override fun jumpDrawablesToCurrentState() { super.jumpDrawablesToCurrentState(); if (ready) rest() }

    override fun onDetachedFromWindow() { rest(); super.onDetachedFromWindow() }

    companion object {
        private const val ALL_LIT = Float.MAX_VALUE
        private const val EDGE = 12
        private const val BAR = 3
        private const val STRIP_WIDTH = 160
        private const val STRIP_HEIGHT = 16
        private const val TICK = 16
    }
}
