package io.github.somyo08.callnudge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Woken by the app's own alarm while the wearer's strength is still to be put back. */
class RepairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SharedAir.repairSoon(context)
}
