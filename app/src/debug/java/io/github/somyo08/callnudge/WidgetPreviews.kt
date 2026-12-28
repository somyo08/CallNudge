package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView

/** One of each look. The states left out look like [HeadlineState.READY] or [HeadlineState.SETUP]. */
private val looks = HeadlineState.entries - setOf(HeadlineState.PERMISSION, HeadlineState.NO_CALLER_ACCESS, HeadlineState.NOT_EXEMPT)

/**
 * "small", "wide" and "low": every look at that size. "picker": the widget before its first update and
 * as the widget picker shows it. A look's name, such as "bluetooth_off": that look at every size.
 */
val widgetPreviews = listOf("small", "wide", "low", "picker") + looks.map { it.name.lowercase() }

/**
 * The widget as the launcher would draw it, from the same RemoteViews, on grey. Nothing in it can be
 * tapped, so that a test cannot switch calls off. [night] and [fontScale] stand in for the phone's settings.
 */
fun widgetPreview(activity: Activity, variant: String, night: Boolean? = null, fontScale: Float? = null): View {
    val context = activity.createConfigurationContext(Configuration().apply {
        if (night != null) uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        if (fontScale != null) this.fontScale = fontScale
    })
    val rows = when (variant) {
        "small" -> looks.map { tile(context, it, WidgetSize.SMALL, 180, 100) }.chunked(2)
        "wide" -> looks.map { listOf(tile(context, it, WidgetSize.WIDE_STRENGTH, 270, 80)) }
        "low" -> looks.map { listOf(tile(context, it, WidgetSize.SMALL_LOW), tile(context, it, WidgetSize.WIDE_LOW)) }
        "picker" -> listOf(R.layout.widget_small, R.layout.widget_preview).map { listOf(Tile(context, RemoteViews(context.packageName, it), 180, 100)) }
        else -> HeadlineState.valueOf(variant.uppercase()).let { look ->
            val strengths = if (look == HeadlineState.READY) BuzzStyle.entries else listOf(BuzzStyle.HARD)
            listOf(
                listOf(tile(context, look, WidgetSize.SMALL), tile(context, look, WidgetSize.SMALL, 180, 118)),
                listOf(tile(context, look, WidgetSize.WIDE)),
                *strengths.map { listOf(tile(context, look, WidgetSize.WIDE_STRENGTH, style = it)) }.toTypedArray(),
                listOf(tile(context, look, WidgetSize.WIDE_STRENGTH, 372, 100)),
                listOf(tile(context, look, WidgetSize.SMALL_LOW), tile(context, look, WidgetSize.WIDE_LOW)),
                listOf(tile(context, look, WidgetSize.WIDE_LOW_STRENGTH)),
            )
        }
    }
    val gap = (12 * context.resources.displayMetrics.density).toInt()
    val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        rows.forEach { row ->
            addView(LinearLayout(context).apply {
                row.forEach { addView(it, it.size(gap / 2)) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }
    return ScrollView(context).apply {
        setBackgroundColor(Color.GRAY)
        fitsSystemWindows = true
        addView(column)
    }
}

private fun tile(c: Context, look: HeadlineState, size: WidgetSize, width: Int = size.width.toInt(), height: Int = size.height.toInt(), style: BuzzStyle = BuzzStyle.HARD): Tile {
    val state = widgetState(Headline(look, Phrase.Raw(""), Phrase.Raw("")), style)
    return Tile(c, NudgeWidget.views(c, state, size), width, height)
}

/** One widget at [width] x [height] dp. */
private class Tile(c: Context, views: RemoteViews, private val width: Int, private val height: Int) : FrameLayout(c) {
    init { addView(views.apply(c, this)) }
    override fun onInterceptTouchEvent(event: MotionEvent) = true
    fun size(margin: Int) = resources.displayMetrics.density.let { LinearLayout.LayoutParams((width * it).toInt(), (height * it).toInt()) }
        .apply { setMargins(margin, margin, margin, margin) }
}
