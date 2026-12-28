package io.github.somyo08.callnudge

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle

/** Recent activity: the saved log in plain words, and with details as it was written. */
class HistoryActivity : Activity() {
    private lateinit var screen: HistoryScreen
    private var details = false
    private val onSaved = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "log") draw() }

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
        Motion.finishAll()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("details", details)
    }

    private fun draw() = screen.show(logDays(Prefs.log(this), Clock.of(this), details), details)
}
