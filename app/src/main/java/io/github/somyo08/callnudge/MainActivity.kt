package io.github.somyo08.callnudge

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var toggle: Switch
    private lateinit var style: RadioGroup
    private lateinit var whole: Switch
    private lateinit var who: RadioGroup
    private lateinit var people: Button
    private lateinit var test: Button
    private lateinit var battery: Button
    private lateinit var log: TextView
    private var updating = false
    /** The log, a finished test and every setting are saved values, so their changes say when to redraw. */
    private val onSaved = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        fun heading(words: String) = TextView(this).apply { text = words; textSize = 18f; setPadding(0, pad, 0, pad / 4) }
        fun switch(words: String, change: (Boolean) -> Unit) = Switch(this).apply {
            text = words; textSize = 18f; setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on -> if (!updating) change(on) }
        }
        status = TextView(this).apply { textSize = 16f }
        toggle = switch("Buzz my Fitbit Air for calls", ::onToggle)
        style = RadioGroup(this).apply {
            BuzzStyle.entries.forEach { s ->
                addView(RadioButton(this@MainActivity).apply { id = s.ordinal + 1; text = s.label; textSize = 16f; isSaveEnabled = false })
            }
            setOnCheckedChangeListener { _, id ->
                if (!updating && id > 0) { Prefs.setStyle(this@MainActivity, BuzzStyle.entries[id - 1]); testBuzz() }
            }
        }
        whole = switch("Buzz for the whole call") { Prefs.setWholeCall(this, it) }
        who = RadioGroup(this).apply {
            fun choice(mode: BuzzMode, words: String) =
                addView(RadioButton(this@MainActivity).apply { id = mode.ordinal + 1; text = words; textSize = 16f; isSaveEnabled = false })
            choice(BuzzMode.EVERYONE, "Everyone")
            choice(BuzzMode.ONLY_CHOSEN, "Only people I choose")
            choice(BuzzMode.ALL_EXCEPT_CHOSEN, "Everyone except people I choose")
            setOnCheckedChangeListener { _, id -> if (!updating && id > 0) onMode(BuzzMode.entries[id - 1]) }
        }
        people = Button(this).apply { setOnClickListener { openPeople() } }
        test = Button(this).apply { text = "Test buzz"; setOnClickListener { testBuzz() } }
        battery = Button(this).apply { text = "Let it restart itself for calls"; setOnClickListener { askBatteryExemption() } }
        log = TextView(this).apply { textSize = 14f }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            listOf(toggle, status, heading("Who can buzz me"), who, people, heading("How it buzzes (tap to feel it)"), style, whole, test, battery, heading("Recent activity"), log)
                .forEach { addView(it) }
        }
        setContentView(ScrollView(this).apply {
            addView(column)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
                insets
            }
        })
    }

    override fun onResume() {
        super.onResume()
        CallWatchService.start(this)
        SharedAir.repairSoon(this)
        Prefs.watch(this, onSaved)
        refresh()
    }

    override fun onPause() { Prefs.unwatch(this, onSaved); super.onPause() }

    private fun onToggle(on: Boolean) {
        Prefs.setEnabled(this, on)
        when {
            !on -> CallWatchService.stop(this)
            Prefs.ready(this) -> CallWatchService.start(this)
            else -> requestPermissions(Prefs.permissions(), ASK_BASIC)
        }
        refresh()
    }

    private fun onMode(mode: BuzzMode) {
        Prefs.setMode(this, mode)
        if (mode != BuzzMode.EVERYONE) openPeople()
        refresh()
    }

    private fun openPeople() {
        if (Prefs.canSeeCallers(this)) startActivity(Intent(this, PeopleActivity::class.java))
        else requestPermissions(Prefs.callerPermissions, ASK_CALLERS)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        when {
            code == ASK_CALLERS && Prefs.canSeeCallers(this) -> openPeople()
            code == ASK_BASIC && Prefs.ready(this) -> CallWatchService.start(this)
            // Refused for good: Android no longer shows the question, so open the app's settings page.
            missing.isNotEmpty() && missing.none { shouldShowRequestPermissionRationale(it) } ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        refresh()
    }

    private fun testBuzz() {
        if (!Prefs.ready(this)) { requestPermissions(Prefs.permissions(), ASK_BASIC); return }
        Prefs.addLog(this, "Test started")
        // The log line it ends with redraws the screen, whichever screen is showing by then.
        SharedAir.test(this) { pulses, error ->
            Prefs.addLog(applicationContext, if (error == null) "Test: band accepted $pulses buzzes" else "Test failed: $error")
        }
        refresh()
    }

    /** Without this exemption Android may refuse to restart the watcher when a call arrives. */
    @SuppressLint("BatteryLife")
    private fun askBatteryExemption() =
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))

    private fun refresh() {
        val mode = Prefs.mode(this)
        val count = Prefs.people(this).size
        updating = true
        toggle.isChecked = Prefs.enabled(this)
        style.check(Prefs.style(this).ordinal + 1)
        whole.isChecked = Prefs.wholeCall(this)
        test.isEnabled = !SharedAir.testing
        for (i in 0 until style.childCount) style.getChildAt(i).isEnabled = test.isEnabled
        who.check(mode.ordinal + 1)
        updating = false
        people.visibility = if (mode == BuzzMode.EVERYONE) View.GONE else View.VISIBLE
        people.text = if (count == 0) "Choose people" else "Choose people ($count chosen)"
        val exempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        battery.visibility = if (exempt) View.GONE else View.VISIBLE
        status.text = when {
            !Prefs.ready(this) -> "Needs Phone and Nearby devices permission"
            !Prefs.enabled(this) -> "Off"
            mode != BuzzMode.EVERYONE && !Prefs.canSeeCallers(this) ->
                "Buzzing for everyone until you allow Call logs and Contacts, which show who is calling. They stay on this phone."
            mode == BuzzMode.ONLY_CHOSEN && count == 0 -> "No calls will buzz until you choose someone"
            else -> "On"
        }
        log.text = Prefs.log(this)
    }

    private companion object { const val ASK_BASIC = 1; const val ASK_CALLERS = 2 }
}
