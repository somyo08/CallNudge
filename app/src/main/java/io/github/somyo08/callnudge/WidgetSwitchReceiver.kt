package io.github.somyo08.callnudge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Placeholder until the widget is built: its taps will turn buzzing on or off. */
class WidgetSwitchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit

    companion object {
        /** Each names the state that is wanted, so repeated taps do no harm. */
        const val TURN_ON = "io.github.somyo08.callnudge.TURN_ON"
        const val TURN_OFF = "io.github.somyo08.callnudge.TURN_OFF"
    }
}
