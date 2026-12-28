package io.github.somyo08.callnudge

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

/** The layouts, each for places of at least [width] x [height] dp. The launcher picks the closest one that fits. */
enum class WidgetSize(val width: Float, val height: Float, val layout: Int, val wide: Boolean, val side: Float, private val strength: Boolean = false) {
    SMALL(110f, 96f, R.layout.widget_small, wide = false, side = 16f),
    WIDE(200f, 80f, R.layout.widget_wide, wide = true, side = 16f),
    WIDE_STRENGTH(270f, 80f, R.layout.widget_wide_strength, wide = true, side = 24f, strength = true),
    SMALL_LOW(110f, 40f, R.layout.widget_small_low, wide = false, side = 12f),
    WIDE_LOW(200f, 40f, R.layout.widget_wide_low, wide = true, side = 16f),
    WIDE_LOW_STRENGTH(270f, 40f, R.layout.widget_wide_low, wide = true, side = 16f, strength = true);

    /** An alert has the switch's room for its words. */
    fun words(state: WidgetState) = if (strength || (wide && state.alert)) state.longText else state.text
    fun description(state: WidgetState) = if (wide) state.wideDescription else state.smallDescription
    fun hasSwitch(state: WidgetState) = wide && !state.alert
    /** What a tap beside the switch does, or anywhere if there is none. */
    fun tap(state: WidgetState) = if (hasSwitch(state)) WidgetTap.OPEN_APP else state.tap
}

/** The home screen widget. It only shows and never starts anything; see [WidgetSwitchReceiver] for its switch. */
class NudgeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private val main = Handler(Looper.getMainLooper())

        /** Several changes at once give one drawing, and a call that wakes the app goes first. */
        private const val SOON_MILLIS = 100L
        private var app: Context? = null
        private val drawing = Runnable { runCatching { app?.let(::draw) } }

        /**
         * Draws every placed widget anew, soon. The call path calls this, so nothing here may throw
         * or run before the caller is done.
         */
        fun refresh(context: Context) {
            app = context.applicationContext
            main.removeCallbacks(drawing)
            main.postDelayed(drawing, SOON_MILLIS)
        }

        private fun draw(app: Context) {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, NudgeWidget::class.java))
            if (ids.isEmpty()) return
            val state = widgetState(headline(readFacts(app)), Prefs.style(app))
            manager.updateAppWidget(ids, RemoteViews(WidgetSize.entries.associate { SizeF(it.width, it.height) to views(app, state, it) }))
        }

        /**
         * Colours go by their resource, so that the launcher looks them up and a change of theme needs
         * nothing from us. Everything a state can change is set each time: the launcher reuses its views.
         */
        fun views(app: Context, state: WidgetState, size: WidgetSize) = RemoteViews(app.packageName, size.layout).apply {
            val root = android.R.id.background
            val ink = if (state.on) R.color.on_ink else R.color.ink
            setInt(root, "setBackgroundResource", if (state.on) R.drawable.widget_filled else R.drawable.widget_plain)
            setContentDescription(root, size.description(state).text(app))
            setOnClickPendingIntent(root, intent(app, size.tap(state)))
            setImageViewResource(R.id.widget_icon, if (state.alert) R.drawable.ic_alert else R.drawable.ic_stat_callnudge)
            setColor(R.id.widget_icon, "setColorFilter", ink)
            setTextViewText(R.id.widget_state, size.words(state).text(app))
            setColor(R.id.widget_state, "setTextColor", ink)
            setColor(R.id.widget_name, "setTextColor", if (state.on) R.color.on_ink_quiet else R.color.quiet)
            if (size.wide) {
                val switch = size.hasSwitch(state)
                setViewVisibility(R.id.widget_switch, if (switch) View.VISIBLE else View.GONE)
                // The switch brings its own space at the end.
                setViewLayoutMargin(R.id.widget_words, RemoteViews.MARGIN_END, if (switch) 0f else size.side, TypedValue.COMPLEX_UNIT_DIP)
                // Android takes the listener off while it sets this, so our own update is never taken for a tap.
                setCompoundButtonChecked(R.id.widget_switch, state.on)
                if (switch) setOnCheckedChangeResponse(R.id.widget_switch, RemoteViews.RemoteResponse.fromPendingIntent(intent(app, state.tap)))
            }
        }

        private fun intent(app: Context, tap: WidgetTap): PendingIntent = when (tap) {
            // Back to the main screen if another one is open, because the headline there has the button that helps.
            WidgetTap.OPEN_APP -> activity(app, Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            WidgetTap.BLUETOOTH_SETTINGS -> activity(app, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            WidgetTap.TURN_ON -> WidgetSwitchReceiver.intent(app, WidgetSwitchReceiver.TURN_ON)
            WidgetTap.TURN_OFF -> WidgetSwitchReceiver.intent(app, WidgetSwitchReceiver.TURN_OFF)
        }

        /** Request code 1: with 0, Android would hand back the notification's intent, without these flags. */
        private fun activity(app: Context, intent: Intent) =
            PendingIntent.getActivity(app, 1, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
    }
}
