package io.github.somyo08.callnudge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/** Lets adb run single band commands for measurements. Debug builds only. */
class LabReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val air = SharedAir.get(context)
        val start = SystemClock.elapsedRealtime()
        fun report(name: String, r: Result<*>) =
            Log.i("AirLab", "$name after ${SystemClock.elapsedRealtime() - start}ms: ${r.getOrNull() ?: r.exceptionOrNull()}")
        fun said(name: String, pulses: Int, error: String?) {
            Log.i("AirLab", "$name after ${SystemClock.elapsedRealtime() - start}ms: $pulses ${error ?: "ok"}")
            // A saved line, so an open screen redraws and frees its Test button.
            Prefs.addLog(context, "Lab $name: $pulses ${error ?: "ok"}")
        }
        Log.i("AirLab", "start ${intent.getStringExtra("op")}")
        when (intent.getStringExtra("op")) {
            "tap" -> TapRecorder.start(context, intent.getStringExtra("mode").orEmpty())
            "read" -> air.getHapticIntensity { report("strength", it) }
            "info" -> air.readDeviceInfo { r ->
                report("info", r.map { "firmware=${it.firmware} link=${it.connectionConfiguration} status=${it.connectionStatus}" })
            }
            "test" -> {
                intent.getStringExtra("style")?.let { Prefs.setStyle(context, BuzzStyle.valueOf(it)) }
                SharedAir.test(context) { n, e -> Log.i("AirLab", "test after ${SystemClock.elapsedRealtime() - start}ms: $n $e") }
            }
            "battery" -> air.readBattery(force = true) { report("battery", it) }
            // Applies from the next reconnect.
            "calm" -> {
                Prefs.setCalmLink(context, intent.getBooleanExtra("on", true))
                air.keepLinkWarm(true, Prefs.calmLink(context)) { report("calm", it) }
            }
            // Sets how calls buzz from now on; says the current choice without "is".
            "rhythm" -> {
                intent.getStringExtra("is")?.let { Prefs.setRhythm(context, BuzzRhythm.valueOf(it)) }
                Log.i("AirLab", "rhythm ${Prefs.rhythm(context)}")
            }
            "call" -> {
                // "settle": how long the link must be back before buzzing resumes; stays until the app restarts.
                intent.getIntExtra("settle", 0).takeIf { it > 0 }?.let { SharedAir.settleAfter(context, it.toLong()) }
                pretendCall(context, intent.getIntExtra("seconds", 45) * 1_000L)
            }
            "hard" -> HardCandidate.valueOf(intent.getStringExtra("candidate") ?: "A").play(context) { n, e -> said("hard", n, e) }
            // Through the same strength record as a call, so a lost link cannot leave the wearer's alarms on High.
            "ring" -> SharedAir.play(context,
                BuzzShape(
                    high = intent.getStringExtra("strength") == "HIGH",
                    beatMillis = intent.getIntExtra("beat", 0).takeIf { it > 0 }?.toLong(),
                    gapMillis = intent.getIntExtra("gap", 900).toLong(),
                ),
                pulses = intent.getIntExtra("pulses", 5),
            ) { n, e -> said("ring", n, e); Log.i("AirLab", "metrics ${air.commandMetrics().lastOrNull()}") }
        }
    }

    /**
     * A call without a call, on the real path: everything but the SIM watching and the
     * caller filter. Its progress is logged like a call's, under the tag CallNudge.
     */
    private fun pretendCall(context: Context, millis: Long) {
        val app = context.applicationContext
        CallBuzz.setRinging(app, true, asker = "pretend")
        Handler(Looper.getMainLooper()).postDelayed({ CallBuzz.setRinging(app, false, asker = "pretend") }, millis)
    }
}
