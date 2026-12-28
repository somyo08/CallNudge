package io.github.somyo08.callnudge

import android.content.Context

/** The last answer to whether a Fitbit Air is paired, kept while the process lives. Null until the first one. Main thread only. */
object LastPaired {
    var answer: Boolean? = null
        private set

    /** Asks again; [done] always comes once, on the main thread, perhaps before this returns. */
    fun ask(c: Context, done: () -> Unit) {
        val app = c.applicationContext
        if (!bluetoothOn(app)) return done()
        SharedAir.get(app).isAirPaired { result ->
            val paired = result.getOrNull()
            // With Bluetooth off Android names no paired devices, so a "no" counts only while it is on.
            if (paired != null && paired != answer && (paired || bluetoothOn(app))) {
                answer = paired
                NudgeWidget.refresh(app)
            }
            done()
        }
    }
}
