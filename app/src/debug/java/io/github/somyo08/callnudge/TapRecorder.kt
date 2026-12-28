package io.github.somyo08.callnudge

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.TelecomManager
import android.util.Log
import dev.airpulse.fitbit_air.AirSessionTrace

/**
 * Buzzes exactly as a call does while recording everything a double-tap could
 * change. [start]'s mode is only a label: a control run and a tap run do the
 * same thing, and only the wearer differs. Main thread.
 */
object TapRecorder {
    private const val TAG = "AirTap"
    private val main = Handler(Looper.getMainLooper())
    private var active: Run? = null

    fun start(c: Context, mode: String) {
        val refusal = when {
            !mode.matches(Regex("[a-z]{1,12}")) -> "bad mode"
            active != null -> "already recording"
            !Prefs.ready(c) -> "permissions missing"
            SharedAir.callActive || inCall(c) -> "a call is active"
            else -> null
        }
        if (refusal != null) { Log.w(TAG, "refused: $refusal"); return }
        active = Run(c.applicationContext, mode).also { it.begin() }
    }

    private fun inCall(c: Context) = c.getSystemService(TelecomManager::class.java).isInCall

    private class Run(private val app: Context, mode: String) {
        private val startedAt = SystemClock.elapsedRealtime()
        private val log = TapLog("r" + (System.currentTimeMillis() / 1000).toString(36), startedAt) { Log.i(TAG, it) }
        private val listener = TapListener(app, ::note)
        private val lock = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callnudge:taplab")
        private val tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 80) }.getOrNull()
        /** Only listens: the motor may keep the band from noticing taps. */
        private val quiet = mode.startsWith("quiet")
        private var ringing = false
        private var buzzing = false
        private var stopping = false
        private var over = false
        private var outcome = "complete"

        init {
            val volume = app.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM)
            note("start", "mode=$mode style=${Prefs.style(app).name} beat=${Prefs.style(app).beatMillis} beep=${tone != null && volume > 0}")
        }

        private fun note(kind: String, detail: String, at: Long = SystemClock.elapsedRealtime()) = log.add(kind, detail, at)

        fun begin() {
            lock.acquire(120_000)
            SharedAir.callActive = true
            AirSessionTrace.sink = AirSessionTrace.Sink { kind, detail, at -> main.post { traced(kind, detail, at) } }
            listener.join()
            // Subscribing first keeps its own traffic out of the recording.
            main.postDelayed({ if (quiet) cues("quiet") else ring(); watchForCall() }, 4_000)
            main.postDelayed({ if (!buzzing) stop("no_buzz") }, 4_000 + TapPlan.NO_BUZZ)
        }

        /** Rings again after a lost link until the recording stops, as a call does. */
        private fun ring() {
            if (stopping) return
            ringing = true
            SharedAir.ringForCall(app, 30_000, {}) { pulses, error ->
                ringing = false
                note("ring", "pulses=$pulses error=$error")
                // After a failure the library may let go of the link; a listener left on it would hold it.
                if (error != null && error != "BUSY") listener.close()
                if (stopping) ringOver() else main.postDelayed(::ring, if (error == "BUSY") 500 else 700)
            }
        }

        private fun traced(kind: String, detail: String, at: Long) {
            if (active !== this) return
            note(kind, detail, at)
            // A session proves the link is back after a drop.
            if (kind == "session") main.postDelayed({ if (!stopping) listener.join() }, 500)
            if (!buzzing && !stopping && kind == "rep" && detail.startsWith("code=2.")) {
                cues("buzz")
            }
        }

        private fun cues(kind: String) {
            buzzing = true
            note(kind, "started")
            TapPlan.cues.forEachIndexed { i, at -> main.postDelayed({ cue(i + 1) }, at) }
            main.postDelayed({ stop("complete") }, TapPlan.STOP)
        }

        private fun cue(number: Int) {
            if (stopping) return
            tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            note("cue", "$number")
        }

        /** A real call matters more than a recording. */
        private fun watchForCall() {
            if (stopping) return
            if (inCall(app)) stop("call") else main.postDelayed(::watchForCall, 500)
        }

        private fun stop(why: String) {
            if (stopping) return
            stopping = true
            outcome = why
            note("stop", why)
            if (ringing) SharedAir.stopRing(app) else ringOver()
        }

        /** Puts the wearer's strength back as after any call. */
        private fun ringOver() {
            if (over) return
            over = true
            if (!inCall(app)) SharedAir.callActive = false
            SharedAir.repairSoon(app)
            main.postDelayed({ finish(waited = 0) }, TapPlan.TAIL)
        }

        private fun finish(waited: Int) {
            val owed = Prefs.strength(app).owed
            if (owed && waited < 20) { main.postDelayed({ finish(waited + 1) }, 1_000); return }
            note("strength", if (owed) "still_owed" else "ok")
            log.end(outcome, SystemClock.elapsedRealtime())
            AirSessionTrace.sink = null
            listener.close()
            tone?.release()
            if (lock.isHeld) lock.release()
            active = null
        }
    }
}
