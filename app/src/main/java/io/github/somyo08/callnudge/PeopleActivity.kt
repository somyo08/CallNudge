package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

/** Who can buzz the band: everyone, or a list of contacts to tick. Each choice is saved at once. */
class PeopleActivity : Activity(), PeopleScreen.Actions {
    private lateinit var screen: PeopleScreen
    private lateinit var asking: Asking
    private var reading: Reading? = null
    /** Whether the permission question has come up by itself since this screen was opened. */
    private var asked = false
    /** Where the list was before a rotation, until there is a list again. */
    private var place: Pair<Int, Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        asking = Asking(this, AccessGroup.CALLERS, savedInstanceState)
        @Suppress("DEPRECATION")
        reading = lastNonConfigurationInstance as? Reading
        screen = PeopleScreen(this, this)
        savedInstanceState?.run {
            asked = getBoolean("asked")
            place = getInt("position") to getInt("top")
            screen.restore(getString("words").orEmpty(), getBoolean("typing"))
        }
        draw()
    }

    override fun onResume() {
        super.onResume()
        asking.forgetIfAllowed()
        screen.raise(raisedContrast(this))
        reading?.changed = ::draw
        if (asking.waiting) return
        draw()
        askOnce()
    }

    override fun onPause() {
        reading?.changed = {}
        screen.settle()
        Motion.finishAll()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        asking.save(outState)
        val (position, top) = place ?: screen.place
        outState.putInt("position", position)
        outState.putInt("top", top)
        outState.putBoolean("asked", asked)
        outState.putString("words", screen.words)
        outState.putBoolean("typing", screen.typing)
    }

    @Deprecated("Deprecated in Java")
    override fun onRetainNonConfigurationInstance(): Any? = reading

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        asking.answered(requestCode, permissions)
        draw()
    }

    override fun choose(mode: BuzzMode) {
        if (mode == Prefs.mode(this)) return
        Prefs.setMode(this, mode)
        // If it asks, the answer draws.
        if (!askOnce()) draw(moves = true)
    }

    override fun allowAccess() {
        if (asking.refusedForGood) startActivity(AboutActivity.appSettings(this))
        else { asked = true; asking.ask() }
    }

    override fun typed() = draw()

    override fun tick(person: Person) {
        Prefs.setPeople(this, toggled(Prefs.people(this), person))
        draw()
    }

    override fun readAgain() { reading?.start(); draw() }

    private fun needsAccess() = Prefs.mode(this) != BuzzMode.EVERYONE && !Prefs.canSeeCallers(this)

    /** Asks without a tap on the button that says so, but only once: after a refusal that would be a nuisance. */
    private fun askOnce(): Boolean {
        if (asked || !needsAccess() || asking.refusedForGood) return false
        asked = true
        asking.ask()
        return true
    }

    private fun draw() = draw(moves = false)

    private fun draw(moves: Boolean) {
        val mode = Prefs.mode(this)
        val visible = Prefs.canSeeCallers(this)
        // With "Everyone" there is no reason to look at the contacts.
        if (mode != BuzzMode.EVERYONE && visible && reading == null)
            reading = Reading(applicationContext).also { it.changed = ::draw; it.start() }
        val contacts = reading?.contacts ?: Contacts.Loading
        screen.show(peopleState(mode, visible, asking.refusedForGood, Prefs.people(this), contacts,
            reading?.listed.orEmpty(), screen.words.trim()), moves)
        if (reading == null || contacts != Contacts.Loading) place?.let { place = null; screen.place = it }
    }

    /** The contacts as read once, kept through rotation together with their order. Main thread only. */
    private class Reading(private val app: Context) {
        var contacts: Contacts = Contacts.Loading
            private set
        var listed = emptyList<PersonRow>()
            private set
        var changed: () -> Unit = {}

        fun start() {
            contacts = Contacts.Loading
            listed = emptyList()
            thread {
                val found = runCatching { Contacts.Found(People.all(app)) }.getOrDefault(Contacts.Unreadable)
                Handler(Looper.getMainLooper()).post {
                    contacts = found
                    listed = listPeople(found, Prefs.people(app))
                    changed()
                }
            }
        }
    }
}
