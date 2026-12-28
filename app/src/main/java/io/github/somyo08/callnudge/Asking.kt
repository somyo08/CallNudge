package io.github.somyo08.callnudge

import android.app.Activity
import android.os.Bundle

/** One group's permission question, from the tap that asks to the answer, also through a rotation. */
class Asking(private val activity: Activity, private val group: AccessGroup, state: Bundle?) {
    private val code = group.ordinal + 1
    private var explainBefore = state?.getBoolean("explain$code") ?: false

    /** Between the question and its answer, when the screen should not be redrawn. */
    var waiting = state?.getBoolean("waiting$code") ?: false
        private set

    /** Android no longer shows the question. */
    val refusedForGood get() = missing().isNotEmpty() && Prefs.refusal(activity, group).forGood

    fun save(state: Bundle) {
        state.putBoolean("explain$code", explainBefore)
        state.putBoolean("waiting$code", waiting)
    }

    fun ask() {
        if (waiting) return
        waiting = true
        explainBefore = explain()
        activity.requestPermissions(if (group == AccessGroup.BASIC) Prefs.permissions() else Prefs.callerPermissions, code)
    }

    /** From onRequestPermissionsResult. Returns whether this group was answered; an empty answer only ends the wait. */
    fun answered(requestCode: Int, permissions: Array<out String>): Boolean {
        if (requestCode != code) return false
        waiting = false
        if (permissions.isEmpty()) return false
        Prefs.setRefusal(activity, group,
            permissionAnswer(Prefs.refusal(activity, group), missing().isNotEmpty(), explainBefore, explain()))
        return true
    }

    /** From onResume: forgets refusals once everything was allowed, perhaps in Android's settings. */
    fun forgetIfAllowed() { if (missing().isEmpty()) Prefs.setRefusal(activity, group, Refusal()) }

    private fun missing() = group.access.filter { it in missingAccess(activity) }
    private fun explain() = missing().any { access -> access.permissions().any(activity::shouldShowRequestPermissionRationale) }
}
