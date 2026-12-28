package io.github.somyo08.callnudge

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.telephony.SubscriptionManager
import dev.airpulse.fitbit_air.FitbitAir

fun Access.permissions(): List<String> = when (this) {
    Access.PHONE -> listOf(Manifest.permission.READ_PHONE_STATE)
    Access.NEARBY -> FitbitAir.requiredPermissions().toList()
    Access.CALL_LOG -> listOf(Manifest.permission.READ_CALL_LOG)
    Access.CONTACTS -> listOf(Manifest.permission.READ_CONTACTS)
}

fun missingAccess(c: Context): Set<Access> = Access.entries.filter { access ->
    access.permissions().any { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
}.toSet()

fun bluetoothOn(c: Context): Boolean =
    runCatching { c.getSystemService(BluetoothManager::class.java).adapter.isEnabled }.getOrDefault(true)

/** Reads the facts as they are now. Changes nothing, so the widget may use it too. */
fun readFacts(c: Context): Facts {
    val missing = missingAccess(c)
    fun refused(group: AccessGroup) = group.access.any { it in missing } && Prefs.refusal(c, group).forGood
    return Facts(
        enabled = Prefs.enabled(c),
        missing = missing,
        startBlocked = Prefs.startBlocked(c),
        bluetoothOn = bluetoothOn(c),
        paired = LastPaired.answer,
        simCount = runCatching { c.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList?.size }.getOrNull(),
        mode = Prefs.mode(c),
        chosen = Prefs.people(c).size,
        restricted = runCatching { c.getSystemService(ActivityManager::class.java).isBackgroundRestricted }.getOrDefault(false),
        exempt = runCatching { c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName) }.getOrDefault(true),
        basicRefused = refused(AccessGroup.BASIC),
        callersRefused = refused(AccessGroup.CALLERS),
    )
}
