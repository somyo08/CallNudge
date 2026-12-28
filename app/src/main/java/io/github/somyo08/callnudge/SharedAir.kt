package io.github.somyo08.callnudge

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import dev.airpulse.fitbit_air.AirSubscription
import dev.airpulse.fitbit_air.FitbitAir
import dev.airpulse.fitbit_air.FitbitAirException
import dev.airpulse.fitbit_air.HapticIntensity

/**
 * The one connection to the band for the whole app. It runs one command at a
 * time, so a real call takes over from a test. Use from the main thread.
 */
object SharedAir {
    /** About what a pulse takes with its reply and the gap, when it is not on a beat. */
    private const val UNPACED_MILLIS = 300L
    private const val TEST_MILLIS = 4_000L
    /**
     * A ring puts the wearer's Low back itself whenever it can. The repair is for
     * the times it could not, and waits this long so that a redial goes first.
     */
    private const val REPAIR_DELAY_MILLIS = 6_000L
    private const val REPAIR_LOCK_MILLIS = 60_000L
    private val main = Handler(Looper.getMainLooper())
    private var instance: FitbitAir? = null
    var testing = false
        private set
    private var repairing = false
    private var pendingRepair: Runnable? = null
    private var repairLock: PowerManager.WakeLock? = null
    private var linkWait: LinkWait? = null
    private var strength: StrengthMemory? = null
    /** A ring has been handed to the band library and its answer has not come yet. */
    private var ringOut = false
    private var watch: AirSubscription? = null

    /** True from a call's first ring until the band has finished with it. */
    var callActive = false
        set(on) { if (on != field) { field = on; rhythm = null } }
    /** This call's place in its rhythm; null before its first ring and for tests, which never pause. */
    private var rhythm: RhythmClock? = null

    fun get(c: Context): FitbitAir = instance ?: FitbitAir(c.applicationContext).also { instance = it }

    /** One record for every ring and repair, so that none of them acts on a stale copy. */
    private fun memory(c: Context): StrengthMemory = strength ?: Prefs.strength(c.applicationContext).also { strength = it }

    private fun link(c: Context): LinkWait = linkWait ?: c.applicationContext.let { app ->
        LinkWait(
            now = SystemClock::elapsedRealtime,
            later = { delay, action -> main.postDelayed(action, delay) },
            probe = { answer -> get(app).isAirConnected { answer(it.getOrDefault(false)) } },
            onReturn = { repairSoon(app) },
        ).also { linkWait = it }
    }

    /** Follows the band's link state, so commands can wait for a settled link. Safe to repeat. */
    fun watchLink(c: Context) {
        if (watch != null) return
        val wait = link(c)
        watch = get(c).watchConnection(onError = { watch = null }) { wait.link(it.connected) }
    }

    /** For the debug lab: how long the link must have been up before a command starts. */
    fun settleAfter(c: Context, millis: Long) { link(c).settleMillis = millis }

    /** Ends a ring, whether it buzzes or still waits for the link. */
    fun stopRing(c: Context) { if (!link(c).cancel()) get(c).stopRing() }

    fun ringForCall(c: Context, maxMillis: Long, onBuzzing: () -> Unit, done: (Int, String?) -> Unit) {
        // A test gives way, and so does a repair that has not reached the band yet. If either
        // is past that point this attempt gets BUSY, and the retry succeeds once it has wound down.
        if (testing) stopRing(c)
        if (repairing) get(c).cancelOperation()
        ring(c.applicationContext, Prefs.style(c).shape, maxMillis, null, onBuzzing, done)
    }

    /** Plays the chosen style for a few seconds. */
    fun test(c: Context, done: (Int, String?) -> Unit) = play(c, Prefs.style(c).shape, done = done)

    /** One short buzz, the same length for every shape so they can be compared. A call takes over from it. */
    fun play(
        c: Context, shape: BuzzShape,
        pulses: Int = (TEST_MILLIS / (shape.beatMillis ?: 400)).toInt(),
        done: (Int, String?) -> Unit,
    ) {
        if (testing || callActive) return done(0, "BUSY")
        testing = true
        play(c.applicationContext, shape, pulses, retry = true, done)
    }

    private fun play(app: Context, shape: BuzzShape, pulses: Int, retry: Boolean, done: (Int, String?) -> Unit) {
        ring(app, shape, 20_000, pulses) { count, error ->
            // The band ends its link about every 31 s; without a retry that looks like a silent style.
            if (retry && !callActive && error in BandError.DROPPED) {
                main.postDelayed({
                    if (callActive) { testing = false; done(0, "BUSY") } else play(app, shape, pulses, retry = false, done)
                }, 1_500)
            } else {
                testing = false
                done(count, error)
                repairSoon(app)
            }
        }
    }

    private fun ring(app: Context, shape: BuzzShape, maxMillis: Long, pulses: Int?, onBuzzing: () -> Unit = {}, done: (Int, String?) -> Unit) {
        watchLink(app)
        link(app).whenSettled { result ->
            if (result == LinkWait.Result.SETTLED) ringNow(app, shape, maxMillis, pulses, onBuzzing, done) else done(0, result.name)
        }
    }

    private fun ringNow(app: Context, shape: BuzzShape, maxMillis: Long, pulses: Int?, onBuzzing: () -> Unit, done: (Int, String?) -> Unit) {
        // The library has finished with the last ring, but its answer is still on its way. Starting
        // now would have two rings reporting to one strength record at once.
        if (ringOut) return done(0, "BUSY")
        ringOut = true
        if (callActive && rhythm == null) rhythm = RhythmClock(Prefs.rhythm(app), shape.beatMillis ?: UNPACED_MILLIS, SystemClock::elapsedRealtime)
        val memory = memory(app)
        val plan = memory.begin(shape.high)
        if (memory.owed) setAlarm(app, afresh = true)
        var started = false
        get(app).ring(
            intensity = when (plan.high) { true -> HapticIntensity.HIGH; false -> HapticIntensity.LOW; null -> null },
            gapMillis = shape.gapMillis, maxMillis = maxMillis, pulses = pulses,
            onOriginal = { onBuzzing(); memory.original(plan, it == HapticIntensity.LOW); if (memory.owed) setAlarm(app) },
            awaitOriginal = plan.readFirst,
            beatMillis = shape.beatMillis,
            beatPlays = rhythm?.let { it::plays },
            restoreTo = if (plan.restoreLow) HapticIntensity.LOW else null,
            onStarted = { started = true },
        ) { r ->
            ringOut = false
            val result = r.getOrNull()
            val error = r.exceptionOrNull()?.let { (it as? FitbitAirException)?.code ?: it.javaClass.simpleName }
            if (error in BandError.DROPPED) {
                link(app).dropped()
                // Otherwise a call near a drop would be a few short bursts and easy to miss.
                if (rhythm?.cutShort() == true) rhythm = null
            }
            val untouched = if (error != null) !started || BandError.nothingSent(error) else result?.sent == 0 && !plan.restoreLow
            if (untouched) memory.notSent(plan) else memory.ended(plan, result?.restored == true)
            done(result?.pulses ?: 0, error)
        }
    }

    /**
     * Puts the wearer's Low back if a ring left the band on High. The alarm
     * repeats it if this attempt fails, the phone sleeps or the process dies.
     */
    fun repairSoon(c: Context) {
        val app = c.applicationContext
        if (!memory(app).owed) return
        setAlarm(app)
        pendingRepair?.let(main::removeCallbacks)
        val lock = repairLock ?: app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callnudge:repair").apply { setReferenceCounted(false) }.also { repairLock = it }
        lock.acquire(REPAIR_LOCK_MILLIS)
        pendingRepair = Runnable { pendingRepair = null; repair(app) }.also { main.postDelayed(it, REPAIR_DELAY_MILLIS) }
    }

    private fun repair(app: Context) {
        // A running repair finishes on its own and still needs the lock.
        if (repairing) return
        // A call or test repairs when it ends.
        if (callActive || testing || !memory(app).owed) return releaseRepairLock()
        repairing = true
        watchLink(app)
        link(app).whenSettled { result ->
            when (result) {
                LinkWait.Result.SETTLED -> repairNow(app)
                LinkWait.Result.NO_LINK -> repairEnded(app, reached = false)
                LinkWait.Result.CANCELLED -> repairEnded(app, reached = null)
            }
        }
    }

    private fun repairNow(app: Context) {
        get(app).setHapticIntensity(HapticIntensity.LOW) { r ->
            val code = (r.exceptionOrNull() as? FitbitAirException)?.code
            if (code in BandError.DROPPED) link(app).dropped()
            repairEnded(app, reached = when {
                r.isSuccess -> true
                code == "BUSY" || code == "CANCELLED" -> null
                else -> false
            })
        }
    }

    /** [reached] true: Low is back. False: the band could not be reached. Null: something else had the band. */
    private fun repairEnded(app: Context, reached: Boolean?) {
        repairing = false
        // A ring that began while the answer was on its way settles the strength itself.
        when (if (reached == true && !memory(app).repaired()) null else reached) {
            true -> {
                Prefs.setRepairFailures(app, 0)
                app.getSystemService(AlarmManager::class.java).cancel(alarm(app))
                Prefs.addLog(app, "Your own vibration strength is back")
            }
            false -> { Prefs.setRepairFailures(app, Prefs.repairFailures(app) + 1); setAlarm(app) }
            null -> Unit
        }
        releaseRepairLock()
    }

    private fun releaseRepairLock() { repairLock?.let { if (it.isHeld) it.release() } }

    /** [afresh] when a ring is about to buzz: the band is in reach, so the wait starts short again. */
    private fun setAlarm(app: Context, afresh: Boolean = false) {
        if (afresh && Prefs.repairFailures(app) != 0) Prefs.setRepairFailures(app, 0)
        app.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + RepairPolicy.delay(Prefs.repairFailures(app)), alarm(app))
    }

    private fun alarm(app: Context) = PendingIntent.getBroadcast(app, 1,
        Intent(app, RepairReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
}
