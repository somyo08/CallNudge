package io.github.somyo08.callnudge

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** A tap on the widget's switch. */
class WidgetSwitchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TURN_ON ->
                // A permission was taken away since the widget was drawn. The new picture says so.
                if (!Prefs.ready(context)) NudgeWidget.refresh(context)
                else {
                    save(context, true)
                    CallWatchService.start(context)
                }
            TURN_OFF -> {
                save(context, false)
                CallWatchService.stop(context)
            }
        }
    }

    /** Saves even without a change, as that also redraws a widget whose switch was tapped twice. */
    private fun save(context: Context, on: Boolean) {
        if (on != Prefs.enabled(context)) Prefs.addLog(context, if (on) "Turned on from the widget" else "Turned off from the widget")
        Prefs.setEnabled(context, on)
    }

    companion object {
        /** Each names the state that is wanted, so repeated taps do no harm. */
        const val TURN_ON = "io.github.somyo08.callnudge.TURN_ON"
        const val TURN_OFF = "io.github.somyo08.callnudge.TURN_OFF"

        /** In the foreground queue: someone is looking at the switch. */
        fun intent(app: Context, action: String): PendingIntent = PendingIntent.getBroadcast(app, 0,
            Intent(app, WidgetSwitchReceiver::class.java).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE)
    }
}
