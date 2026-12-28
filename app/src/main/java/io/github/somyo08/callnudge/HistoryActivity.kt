package io.github.somyo08.callnudge

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Recent activity: the saved log in plain words, and with details as it was written. */
class HistoryActivity : Activity() {
    private lateinit var screen: HistoryScreen
    private var details = false
    private val timer = Handler(Looper.getMainLooper())
    private val redraw = Runnable { draw() }
    /** Soon, not now: a call writes to the log before it buzzes the band, and must not wait for a drawing. */
    private val onSaved = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "log") { timer.removeCallbacks(redraw); timer.post(redraw) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        details = savedInstanceState?.getBoolean("details") ?: false
        screen = HistoryScreen(this) { details = !details; draw() }
        draw()
    }

    override fun onResume() {
        super.onResume()
        Prefs.watch(this, onSaved)
        draw()
    }

    override fun onPause() {
        Prefs.unwatch(this, onSaved)
        timer.removeCallbacks(redraw)
        Motion.finishAll()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("details", details)
    }

    private fun draw() = screen.show(logDays(Prefs.log(this), Clock.of(this), details), details)
}
