package io.github.somyo08.callnudge

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings

/** Reads the facts, gives them to [MainScreen], and does what a tap there asks for. */
class MainActivity : Activity(), MainScreen.Taps {
    private lateinit var screen: MainScreen
    private lateinit var asking: Asking
    private val timer = Handler(Looper.getMainLooper())
    /** The only timer: every drawing sets it anew for the next moment at which time alone changes something. */
    private val redraw = Runnable { refresh() }
    private var resumed = false
    /** While several values are saved together, so that no half-way state is drawn. */
    private var held = false
    /** Whether the wearer has seen a drawing since the last onResume. */
    private var seen = false
    private var canAddWidget = false

    /** The last call as it was before the one that is active now. */
    private var call: LastCall? = null
    private var testSince: Long? = null
    /**
     * Until then, a refused start may still turn out well. Saved is only the old refusal, so without
     * the wait the app would open with "Not watching for calls" each time.
     */
    private var startWaitEnds: Long? = null
    private var check: Check? = null
    /** The button that was tried without success since the last onResume. */
    private var failed: HeadlineAction? = null

    /** "Check again" or "Try again" at work. The headline stays as it was, apart from its button. */
    private class Check(val action: HeadlineAction, val headline: Headline, val since: Long) { var answered = false }

    /** What a rotation keeps, apart from [Asking]. */
    private class Kept(val shown: ScreenState?, val call: LastCall?, val testSince: Long?)

    /**
     * The log, a finished test and every setting are saved values, so their changes say when to redraw.
     * Soon, not now: this runs inside the save, and a call saves several values before it buzzes the band.
     */
    private val onSaved = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        timer.removeCallbacks(redraw)
        timer.post(redraw)
    }
    private val onBluetooth = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { refresh(); askPaired() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        asking = Asking(this, AccessGroup.BASIC, savedInstanceState)
        screen = MainScreen(this, this)
        drawEdgeToEdge()
        setContentView(screen.root)
        val kept = @Suppress("DEPRECATION") lastNonConfigurationInstance as? Kept ?: return
        call = kept.call
        testSince = kept.testSince
        // Behind an open question the screen stays as it was, also once it is turned.
        if (asking.waiting) kept.shown?.let { screen.draw(it.copy(on = Prefs.enabled(this)), seen = false) }
    }

    @Deprecated("The framework has no other way to keep an object through a rotation")
    override fun onRetainNonConfigurationInstance(): Any = Kept(screen.shown, call, testSince)

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); asking.save(outState) }

    override fun onResume() {
        super.onResume()
        resumed = true
        seen = false
        failed = null
        LastTest.forgetOld()
        asking.forgetIfAllowed()
        canAddWidget = canAddWidget()
        startWatching()
        SharedAir.repairSoon(this)
        Prefs.watch(this, onSaved)
        registerReceiver(onBluetooth, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), RECEIVER_NOT_EXPORTED)
        screen.raise(raisedContrast(this))
        if (startWaitEnds == null) NudgeWidget.refresh(this)
        refresh()
        askPaired()
    }

    override fun onPause() {
        resumed = false
        timer.removeCallbacks(redraw)
        Prefs.unwatch(this, onSaved)
        unregisterReceiver(onBluetooth)
        check = null
        if (startWaitEnds != null) endStartWait()
        screen.still()
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        if (asking.answered(code, permissions)) {
            CallWatchService.start(this)
            NudgeWidget.refresh(this)
        }
        // Usually this comes before onResume, which then draws. An empty answer can come at once.
        refresh()
    }

    // Drawing

    private fun refresh() {
        if (!resumed || held || (asking.waiting && screen.shown != null)) return
        val now = SystemClock.uptimeMillis()
        startWaitEnds?.let { if (now >= it || !Prefs.startBlocked(this)) endStartWait() }
        testSince = if (SharedAir.testing) testSince ?: now else null

        val saved = readFacts(this)
        val facts = if (startWaitEnds != null) saved.copy(startBlocked = false) else saved
        val headline = headlineNow(facts, now)
        val test = testRow(Prefs.style(this), testSince?.let { now - it }, LastTest.end)
        screen.draw(
            screenState(facts, Prefs.style(this), Prefs.wholeCall(this), Prefs.rhythm(this), callNow(), test,
                canAddWidget, Clock.of(this)::short, headline),
            seen)
        seen = true

        timer.removeCallbacks(redraw)
        listOfNotNull(
            startWaitEnds,
            check?.takeIf { it.answered }?.let { it.since + CHECK_MILLIS },
            testSince?.let { it + SLOW_TEST_MILLIS }?.takeIf { it > now },
            if (SharedAir.callActive) now + CALL_LOOK_MILLIS else null,
        ).minOrNull()?.let { timer.postAtTime(redraw, it) }
    }

    private fun headlineNow(facts: Facts, now: Long): Headline {
        val running = check
        if (running != null) {
            if (!running.answered || now < running.since + CHECK_MILLIS) return running.headline
            check = null
            failed = running.action
        }
        val plain = headline(facts)
        // Only if the same fault is still there; any other one has not been tried.
        return if (failed != null && plain.button?.action == failed) headline(facts.copy(retry = Retry.FAILED)) else plain
    }

    /** While a call is active its last line is still missing, so it does not count yet. */
    private fun callNow(): LastCall {
        val log = Prefs.log(this)
        return (if (SharedAir.callActive) call ?: lastCall(beforeNewestCall(log)) else lastCall(log)).also { call = it }
    }

    /** Saves and starts things together, then draws once. */
    private fun quietly(what: () -> Unit) {
        held = true
        try { what() } finally { held = false }
        refresh()
    }

    /** Starts the service and, if Android refused last time, waits for how it goes. */
    private fun startWatching() {
        if (Prefs.startBlocked(this) && Prefs.enabled(this) && Prefs.ready(this))
            startWaitEnds = SystemClock.uptimeMillis() + START_WAIT_MILLIS
        CallWatchService.start(this)
    }

    private fun endStartWait() {
        startWaitEnds = null
        check?.let { if (it.action == HeadlineAction.START) it.answered = true }
        NudgeWidget.refresh(this)
    }

    private fun askPaired() {
        val asked = check?.takeIf { it.action == HeadlineAction.CHECK_PAIRED }
        LastPaired.ask(this) { asked?.answered = true; refresh() }
    }

    // Taps

    override fun main(on: Boolean) {
        check = null
        fun change() = quietly {
            Prefs.setEnabled(this, on)
            when {
                !on -> CallWatchService.stop(this)
                Prefs.ready(this) -> CallWatchService.start(this)
                !asking.refusedForGood -> asking.ask()
            }
        }
        if (on && asking.refusedForGood) screen.showHeadline(::change) else change()
    }

    override fun headline(action: HeadlineAction) {
        // Not disabled meanwhile, which would lose the focus.
        if (check != null || asking.waiting) return
        when (action) {
            HeadlineAction.TURN_ON -> main(true)
            HeadlineAction.ASK_ACCESS -> asking.ask()
            HeadlineAction.START -> {
                startCheck(action)
                quietly {
                    startWatching()
                    if (startWaitEnds == null) check?.answered = true
                }
            }
            HeadlineAction.CHECK_PAIRED -> { startCheck(action); refresh(); askPaired() }
            HeadlineAction.TURN_ON_BLUETOOTH -> open(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            HeadlineAction.PEOPLE -> people()
            HeadlineAction.APP_SETTINGS -> open(AboutActivity.appSettings(this))
            HeadlineAction.ASK_EXEMPTION -> background()
        }
    }

    private fun startCheck(action: HeadlineAction) {
        // As it is on screen, perhaps with the words of an earlier failure.
        val now = screen.shown?.headline ?: return
        check = Check(action, now.copy(button = HeadlineButton(say(R.string.checking), action)), SystemClock.uptimeMillis())
    }

    override fun strength(style: BuzzStyle) {
        // Before the test, because the phone keeps still while one runs.
        if (LastTest.canPlay(this)) screen.play(style)
        quietly {
            if (style != Prefs.style(this)) Prefs.setStyle(this, style)
            if (Prefs.ready(this)) LastTest.start(this)
        }
    }

    override fun tryIt() = when {
        Prefs.ready(this) -> quietly { LastTest.start(this) }
        asking.refusedForGood -> screen.showHeadline()
        else -> asking.ask()
    }

    override fun wholeCall(on: Boolean) = Prefs.setWholeCall(this, on)

    /** Without this exemption Android may refuse to restart the watcher when a call arrives. */
    @SuppressLint("BatteryLife")
    override fun background() = open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", packageName, null)),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    override fun people() = open(Intent(this, PeopleActivity::class.java))
    override fun history() = open(Intent(this, HistoryActivity::class.java))
    override fun about() = open(Intent(this, AboutActivity::class.java))

    override fun addWidget() {
        getSystemService(AppWidgetManager::class.java)?.requestPinAppWidget(widget(), null, null)
    }

    private fun canAddWidget() = getSystemService(AppWidgetManager::class.java)
        ?.let { it.isRequestPinAppWidgetSupported && it.getAppWidgetIds(widget()).isEmpty() } ?: false

    private fun widget() = ComponentName(this, NudgeWidget::class.java)

    /** The first of [choices] that this phone has. A second quick tap does not open it twice. */
    private fun open(vararg choices: Intent) {
        choices.any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.isSuccess }
    }

    private companion object {
        const val START_WAIT_MILLIS = 1_000L
        const val CHECK_MILLIS = 500L
        const val CALL_LOOK_MILLIS = 1_000L
    }
}
