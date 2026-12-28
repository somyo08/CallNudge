package io.github.somyo08.callnudge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager

/** Stays running, listens to each SIM's call state, and buzzes the band while the phone rings. */
class CallWatchService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var gate: CallerGate
    private val tracker = CallTracker()
    private val callbacks = mutableMapOf<Int, Pair<TelephonyManager, TelephonyCallback>>()
    private var started = false
    private var warm = false
    private val warmRetry = Runnable { warmUp() }
    private val doubt = RingDoubt()
    private var checking = false
    private val recheck = Runnable { askWhetherStillRinging() }
    private val bluetoothOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) warmUp()
            NudgeWidget.refresh(context)
        }
    }

    private val simListener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
        override fun onSubscriptionsChanged() = listenToSims()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        gate = CallerGate(
            mode = { Prefs.mode(this).ifCallersVisible(Prefs.canSeeCallers(this)) },
            isChosen = { number -> People.isChosen(this, number) },
            later = { delay, action -> main.postDelayed(action, delay) },
            now = SystemClock::elapsedRealtime,
            log = { Prefs.addLog(this, it) },
            interrupted = { CallBuzz.interrupted(this) },
            nothingLeft = { CallBuzz.nothingLeft(this) },
            quiet = { CallBuzz.keepQuiet(this, it) },
            buzz = { CallBuzz.setRinging(this, it) },
        )
        CallerFeed.listener = { number, at -> gate.caller(number, at) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) {
            Prefs.addLog(this, "Could not start: ${e.javaClass.simpleName}")
            Prefs.setStartBlocked(this, true)
            stopSelf()
            return START_NOT_STICKY
        }
        Prefs.setStartBlocked(this, false)
        if (!Prefs.enabled(this) || !Prefs.ready(this)) {
            NudgeWidget.refresh(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            running = true
            registerReceiver(bluetoothOn, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), RECEIVER_NOT_EXPORTED)
            getSystemService(SubscriptionManager::class.java)
                .addOnSubscriptionsChangedListener(mainExecutor, simListener)
            SharedAir.repairSoon(this)
            listenToSims()
            Prefs.addLog(this, "Watching for calls")
        }
        SharedAir.watchLink(this)
        warmUp()
        NudgeWidget.refresh(this)
        return START_STICKY
    }

    /**
     * Keeps a listen-only link, so a call buzzes in about a second instead of
     * several. Fails while Bluetooth is off or no band is paired, so it retries.
     */
    private fun warmUp() {
        main.removeCallbacks(warmRetry)
        if (warm) return
        SharedAir.get(this).keepLinkWarm(true, Prefs.calmLink(this)) { r ->
            if (!started) return@keepLinkWarm
            warm = r.isSuccess
            if (!warm) main.postDelayed(warmRetry, 60_000)
        }
    }

    private fun listenToSims() {
        // A SIM change already on its way when the service was destroyed must not bring its listeners back.
        if (!started) return
        val list = try {
            getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList
        } catch (e: SecurityException) {
            emptyList()
        }
        // Null means Android cannot say just now, not that the SIMs are gone. It calls again when it can.
        val sims = (list ?: return).map { it.subscriptionId }.toSet()
        (callbacks.keys - sims).forEach { id -> callbacks.remove(id)?.let { (t, c) -> t.unregisterTelephonyCallback(c) } }
        ringing(tracker.retain(sims))
        for (id in sims - callbacks.keys) {
            val telephony = getSystemService(TelephonyManager::class.java).createForSubscriptionId(id)
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) = ringing(tracker.update(id, line(state)))
            }
            try {
                telephony.registerTelephonyCallback(mainExecutor, callback)
                callbacks[id] = telephony to callback
            } catch (e: SecurityException) {
                Prefs.addLog(this, "Phone permission missing")
            }
        }
        NudgeWidget.refresh(this)
    }

    private fun line(state: Int) = when (state) {
        TelephonyManager.CALL_STATE_RINGING -> Line.RINGING
        TelephonyManager.CALL_STATE_OFFHOOK -> Line.OFFHOOK
        else -> Line.IDLE
    }

    private fun ringing(on: Boolean) {
        gate.ringing(on)
        // Only on a change: further reports while it rings must not keep putting the check off.
        if (on == checking) return
        checking = on
        main.removeCallbacks(recheck)
        doubt.reset()
        if (on) main.postDelayed(recheck, RECHECK_MILLIS)
    }

    /**
     * A missed "call ended" would buzz until the band's battery ran out, so
     * while the phone rings Android is asked directly now and then.
     */
    private fun askWhetherStillRinging() {
        val states = callbacks.mapValues { (_, watched) ->
            try { watched.first.callStateForSubscription } catch (e: SecurityException) { TelephonyManager.CALL_STATE_RINGING }
        }
        if (!doubt.heard(stillRinging = TelephonyManager.CALL_STATE_RINGING in states.values)) {
            main.postDelayed(recheck, RECHECK_MILLIS)
            return
        }
        Prefs.addLog(this, "The call ended without Android saying so")
        var on = false
        states.forEach { (id, state) -> on = tracker.update(id, line(state)) }
        ringing(on)
    }

    override fun onDestroy() {
        running = false
        if (started) {
            started = false
            getSystemService(SubscriptionManager::class.java).removeOnSubscriptionsChangedListener(simListener)
            unregisterReceiver(bluetoothOn)
            main.removeCallbacks(warmRetry)
            SharedAir.get(this).keepLinkWarm(false)
        }
        callbacks.values.forEach { (t, c) -> t.unregisterTelephonyCallback(c) }
        callbacks.clear()
        CallerFeed.listener = null
        ringing(tracker.retain(emptySet()))
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("watch", "Call watching", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "watch")
            .setSmallIcon(R.drawable.ic_buzz)
            .setContentTitle(getString(R.string.notification_title))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val RECHECK_MILLIS = 20_000L

        /** Whether the service is watching for calls in this process. */
        var running = false
            private set

        fun start(c: Context) {
            if (!Prefs.enabled(c) || !Prefs.ready(c)) return
            try {
                c.startForegroundService(Intent(c, CallWatchService::class.java))
            } catch (e: IllegalStateException) {
                // Android refused a start from the background.
                Prefs.addLog(c, "Android blocked a background start. Open the app once.")
                if (!running) Prefs.setStartBlocked(c, true)
            }
        }
        fun stop(c: Context) { c.stopService(Intent(c, CallWatchService::class.java)) }
    }
}
