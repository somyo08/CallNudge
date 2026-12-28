package io.github.somyo08.callnudge

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * The buzzing for a call, one for the whole process. The service drives it for
 * real calls and the debug lab for pretend ones, so both take the same path:
 * the ring retries, the wake lock, and the note that survives a restart.
 */
object CallBuzz {
    const val REAL = "call"
    /** Longer than the longest single ring, including its set-up and clean-up. */
    private const val WAKE_MILLIS = RingController.MAX_RING_MILLIS + 60_000
    private val main = Handler(Looper.getMainLooper())
    private val askers = mutableSetOf<String>()
    private var parts: Parts? = null

    private class Parts(val ringer: RingController, val note: CallNote)

    private fun parts(c: Context): Parts = parts ?: c.applicationContext.let { app ->
        val wakeLock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callnudge:ring").apply { setReferenceCounted(false) }
        val note = CallNote(Prefs.callNote(app), SystemClock::elapsedRealtime) { Prefs.setCallNote(app, it) }
        val ringer = RingController(
            band = object : Band {
                override fun ring(maxMillis: Long, onBuzzing: () -> Unit, done: (Int, String?) -> Unit) =
                    SharedAir.ringForCall(app, maxMillis, onBuzzing, done)
                override fun stop() = SharedAir.stopRing(app)
            },
            later = { delay, action -> main.postDelayed(action, delay) },
            now = SystemClock::elapsedRealtime,
            wholeCall = { Prefs.wholeCall(app) },
            log = { Prefs.addLog(app, it) },
            note = note,
            // Held through the ring and the band's clean-up, and renewed for every ring.
            onStart = { SharedAir.callActive = true; wakeLock.acquire(WAKE_MILLIS) },
            onFinished = {
                SharedAir.callActive = false
                SharedAir.repairSoon(app)
                if (wakeLock.isHeld) wakeLock.release()
            },
        )
        Parts(ringer, note).also { parts = it }
    }

    /**
     * Buzzes while anyone asks. A real call takes over from a pretend one and starts
     * afresh; a pretend call that ends leaves a real one alone.
     */
    fun setRinging(c: Context, on: Boolean, asker: String = REAL) {
        val ringer = parts(c).ringer
        if (on && asker == REAL && askers.any { it != REAL }) {
            askers.clear()
            ringer.setRinging(false)
        }
        if (on) askers += asker else askers -= asker
        ringer.setRinging(askers.isNotEmpty())
    }

    /** Whether the call now ringing was already being handled before the app was restarted. A pretend call's record does not count. */
    fun interrupted(c: Context) = askers.none { it != REAL } && parts(c).note.interrupted() != null

    /** Whether that record says nothing is left to buzz. */
    fun nothingLeft(c: Context) = interrupted(c) && parts(c).note.interrupted()?.left == 0L

    /** Records, while it rings, that a call is not to buzz: nothing is left to buzz, so a restarted app stays quiet. */
    fun keepQuiet(c: Context, on: Boolean) = parts(c).note.run { if (on) write(0) else clear() }
}
