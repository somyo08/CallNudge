package io.github.somyo08.callnudge

import android.content.Context
import android.os.SystemClock

/** How a test ended. [at] is on the clock that runs since the phone started. */
data class TestEnd(
    val pulses: Int,
    val error: String?,
    val callActive: Boolean,
    val bluetoothOff: Boolean,
    val style: BuzzStyle,
    val at: Long,
) {
    val words get() = testWords(pulses, error, callActive, bluetoothOff, style)
    fun isOld(now: Long) = now - at > KEPT_MILLIS

    companion object { const val KEPT_MILLIS = 10 * 60_000L }
}

/** Plays tests and keeps the last result while the process lives, whatever happens to the screen. Main thread only. */
object LastTest {
    var end: TestEnd? = null
        private set

    /** Whether [start] would reach for the band, rather than do nothing or fail at once. */
    fun canPlay(c: Context) = Prefs.ready(c) && bluetoothOn(c) && !SharedAir.testing && !SharedAir.callActive

    /**
     * Plays the chosen strength, unless a test is running. With Bluetooth off there is only a result.
     * The log line that closes a test changes a saved value, and so redraws an open screen.
     */
    fun start(c: Context) {
        if (SharedAir.testing) return
        val app = c.applicationContext
        val style = Prefs.style(app)
        fun ended(pulses: Int, error: String?) =
            TestEnd(pulses, error, SharedAir.callActive, !bluetoothOn(app), style, SystemClock.elapsedRealtime())
        if (!bluetoothOn(app)) { end = ended(0, "BLUETOOTH_OFF"); return }
        end = null
        Prefs.addLog(app, "Test started")
        SharedAir.test(app) { pulses, error ->
            end = ended(pulses, error)
            Prefs.addLog(app, if (error == null) "Test: band accepted $pulses buzzes" else "Test failed: $error")
        }
    }

    /** For the return to the app. */
    fun forgetOld() { if (end?.isOld(SystemClock.elapsedRealtime()) == true) end = null }
}
