package io.github.somyo08.callnudge

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper

/** The home screen widget. It only shows and never starts anything; see [WidgetSwitchReceiver] for its switch. */
class NudgeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private val main = Handler(Looper.getMainLooper())

        /**
         * Draws every placed widget anew, soon. The call path calls this, so nothing here may throw
         * or run before the caller is done.
         */
        fun refresh(context: Context) { main.post { runCatching { draw(context.applicationContext) } } }

        private fun draw(app: Context) {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, NudgeWidget::class.java))
            if (ids.isEmpty()) return
            // Placeholder: the widget itself is still to be built, from widgetState(headline(readFacts(app)), Prefs.style(app)).
        }
    }
}
