package io.github.somyo08.callnudge

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

/** Reads the phone's contacts. Nothing leaves the phone: the app has no internet permission. */
object People {
    fun isChosen(c: Context, number: String): Boolean {
        val people = Prefs.people(c)
        if (people.isEmpty()) return false
        // Decides how a number without a country code is read. With no network and no SIM, the phone's region.
        val country = c.getSystemService(TelephonyManager::class.java).run { networkCountryIso.ifBlank { simCountryIso } }
            .ifBlank { Locale.getDefault().country }.uppercase()
        if (people.any { p -> p.numbers.any { PhoneNumberUtils.areSamePhoneNumber(it, number, country) } }) return true
        // Also ask the contacts app, which knows numbers added since the person was chosen.
        val keys = people.map { it.key }.toSet()
        return runCatching {
            c.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(PhoneLookup.LOOKUP_KEY), null, null, null)?.use { q ->
                generateSequence { if (q.moveToNext()) q.getString(0) else null }.any { it in keys }
            }
        }.getOrNull() ?: false
    }

    /** Every contact with a phone number, by name. Call off the main thread. */
    fun all(c: Context): List<Person> {
        val found = linkedMapOf<String, Person>()
        c.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.LOOKUP_KEY, Phone.DISPLAY_NAME, Phone.NUMBER),
            null, null, "${Phone.DISPLAY_NAME} COLLATE LOCALIZED").let { checkNotNull(it) { "No answer from the contacts" } }.use { q ->
            while (q.moveToNext()) {
                val key = q.getString(0) ?: continue
                val number = q.getString(2) ?: continue
                val old = found[key]
                found[key] = old?.copy(numbers = (old.numbers + number).distinct())
                    ?: Person(key, q.getString(1) ?: number, listOf(number))
            }
        }
        return found.values.toList()
    }
}
