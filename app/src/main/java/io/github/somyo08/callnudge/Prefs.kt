package io.github.somyo08.callnudge

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import dev.airpulse.fitbit_air.FitbitAir
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything the app keeps between runs, a short activity log (no phone numbers), and permission checks. */
object Prefs {
    private fun prefs(c: Context) = c.getSharedPreferences("callnudge", Context.MODE_PRIVATE)

    /** [listener] hears of every change, on the main thread. The caller must keep a reference to it. */
    fun watch(c: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(c).registerOnSharedPreferenceChangeListener(listener)
    fun unwatch(c: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(c).unregisterOnSharedPreferenceChangeListener(listener)

    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("enabled", on).apply { if (!on) remove("startBlocked") }.apply()
        NudgeWidget.refresh(c)
    }

    /** Whether Android refused the last start, so that nothing watches for calls although it should. */
    fun startBlocked(c: Context) = prefs(c).getBoolean("startBlocked", false)
    fun setStartBlocked(c: Context, blocked: Boolean) {
        if (blocked == startBlocked(c)) return
        prefs(c).edit().putBoolean("startBlocked", blocked).apply()
        NudgeWidget.refresh(c)
    }

    fun style(c: Context) = BuzzStyle.fromSaved(prefs(c).getString("style", null))
    fun setStyle(c: Context, style: BuzzStyle) {
        prefs(c).edit().putString("style", style.name).apply()
        NudgeWidget.refresh(c)
    }

    /** Pauses between bursts save the band's battery. [BuzzRhythm.ECO] unless something else was saved. */
    fun rhythm(c: Context) = BuzzRhythm.fromSaved(prefs(c).getString("rhythm", null))
    fun setRhythm(c: Context, rhythm: BuzzRhythm) = prefs(c).edit().putString("rhythm", rhythm.name).apply()

    /**
     * Slows the band's link after each reconnect: over half of its radio wake-ups go, all day, but a
     * call that comes within 15 s of a reconnect buzzes about 1.8 s later.
     */
    fun calmLink(c: Context) = prefs(c).getBoolean("calmLink", true)
    fun setCalmLink(c: Context, on: Boolean) = prefs(c).edit().putBoolean("calmLink", on).apply()

    /** Buzz until the call stops ringing, rather than for a few seconds. */
    fun wholeCall(c: Context) = prefs(c).getBoolean("wholeCall", true)
    fun setWholeCall(c: Context, on: Boolean) = prefs(c).edit().putBoolean("wholeCall", on).apply()

    fun callNote(c: Context): CallNote.Saved? = prefs(c).takeIf { it.contains("noteAt") }
        ?.let { p -> CallNote.Saved(p.getLong("noteAt", 0), p.getLong("noteLeft", -1).takeIf { it >= 0 }) }
    fun setCallNote(c: Context, note: CallNote.Saved?) = prefs(c).edit().run {
        if (note == null) remove("noteAt").remove("noteLeft")
        else putLong("noteAt", note.at).putLong("noteLeft", note.left?.coerceAtLeast(0) ?: -1)
    }.apply()

    /** Written at once, so it survives the process dying mid-ring. */
    fun strength(c: Context) = StrengthMemory(
        knownLow = if (prefs(c).contains("knownLow")) prefs(c).getBoolean("knownLow", false) else null,
        owedLow = prefs(c).getBoolean("owedLow", false),
        save = { known, owed ->
            prefs(c).edit().putBoolean("owedLow", owed).apply { if (known != null) putBoolean("knownLow", known) }.commit()
        },
    )

    /** Attempts in a row to put the wearer's strength back that could not reach the band. */
    fun repairFailures(c: Context) = prefs(c).getInt("repairFailures", 0)
    fun setRepairFailures(c: Context, count: Int) = prefs(c).edit().putInt("repairFailures", count).apply()

    fun mode(c: Context): BuzzMode =
        runCatching { BuzzMode.valueOf(prefs(c).getString("mode", null)!!) }.getOrDefault(BuzzMode.EVERYONE)
    fun setMode(c: Context, mode: BuzzMode) {
        prefs(c).edit().putString("mode", mode.name).apply()
        NudgeWidget.refresh(c)
    }

    fun people(c: Context): List<Person> = Person.decode(prefs(c).getString("people", "").orEmpty())
    fun setPeople(c: Context, people: List<Person>) {
        prefs(c).edit().putString("people", Person.encode(people)).apply()
        NudgeWidget.refresh(c)
    }

    /** Only needed when some callers should not buzz. */
    val callerPermissions = arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
    fun canSeeCallers(c: Context) =
        callerPermissions.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** How the last questions for a group of permissions ended. */
    fun refusal(c: Context, group: AccessGroup) =
        Refusal(prefs(c).getInt("refused${group.name}", 0), prefs(c).getBoolean("refusedForGood${group.name}", false))
    fun setRefusal(c: Context, group: AccessGroup, refusal: Refusal) {
        if (refusal == refusal(c, group)) return
        prefs(c).edit().putInt("refused${group.name}", refusal.silent).putBoolean("refusedForGood${group.name}", refusal.forGood).apply()
    }

    fun log(c: Context): String = prefs(c).getString("log", "").orEmpty()
    fun addLog(c: Context, line: String) {
        // Call times do not belong in the system log of a released app, where bug reports pick them up.
        if (c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Log.i("CallNudge", line)
        val time = SimpleDateFormat("d MMM HH:mm:ss", Locale.getDefault()).format(Date())
        val lines = listOf("$time  $line") + log(c).lines().filter { it.isNotBlank() }
        prefs(c).edit().putString("log", lines.take(30).joinToString("\n")).apply()
    }

    fun permissions(): Array<String> = FitbitAir.requiredPermissions() +
        arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS)

    /** Notifications are optional: the service still runs if they are refused. */
    fun ready(c: Context) = FitbitAir.hasPermissions(c) &&
        c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
}
