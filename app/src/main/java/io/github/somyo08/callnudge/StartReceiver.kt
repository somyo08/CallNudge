package io.github.somyo08.callnudge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.telephony.TelephonyManager

/** Starts the service after a reboot or update, and revives it if a call arrives while it is dead. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                CallWatchService.start(context)
                SharedAir.repairSoon(context)
            }
            TelephonyManager.ACTION_PHONE_STATE_CHANGED ->
                if (intent.getStringExtra(TelephonyManager.EXTRA_STATE) == TelephonyManager.EXTRA_STATE_RINGING) {
                    CallWatchService.start(context)
                    // Android sends this twice: without the number, then with it if allowed. A hidden number is blank.
                    @Suppress("DEPRECATION")
                    if (Prefs.enabled(context) && intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)) {
                        CallerFeed.post(intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty(), SystemClock.elapsedRealtime())
                    }
                }
        }
    }
}
