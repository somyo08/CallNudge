package io.github.somyo08.callnudge

import android.app.Activity
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale

// The real screens with invented people and events. They save nothing and read nothing from the phone.

val peopleVariants = listOf("everyone", "only", "except", "nobody", "loading", "no-contacts", "search", "no-match", "unreadable",
    "no-access", "refused", "same-name", "deleted", "long-names")
val historyVariants = listOf("normal", "details", "empty")

fun previewPeople(activity: Activity, variant: String) {
    require(variant in peopleVariants) { variant }
    fun person(name: String, number: String) = Person("$name $number", name, listOf(number))
    val anna = person("Anna Berg", "020 7946 0011")
    val mum = person("Mum", "020 7946 0012")
    val sam = person("Sam Lee", "020 7946 0018")
    val otherSam = person("Sam Lee", "020 7946 0019")
    val old = person("Old Neighbour", "020 7946 0020")
    val long = person("Wilhelmina Alexandra Featherstonehaugh-Cholmondeley of the Upper Riverside Allotment Society", "020 7946 0021")
    val word = person("Donaudampfschifffahrtsgesellschaftskapitänswitwe", "020 7946 0022")
    val others = listOf("Alex Moreau", "Bea Lindqvist", "Chris Okafor", "Dentist", "Eva Novak", "Finn Hale", "Gita Rao", "Hugo Brandt",
        "Ines Costa", "Jonas Vik", "Kira Sato", "Liam Doyle").mapIndexed { i, name -> person(name, "020 7946 00${30 + i}") }

    val contacts = when (variant) {
        "loading" -> Contacts.Loading
        "no-contacts" -> Contacts.Found(emptyList())
        "unreadable" -> Contacts.Unreadable
        "same-name" -> Contacts.Found(listOf(anna, mum, sam, otherSam) + others)
        "long-names" -> Contacts.Found(listOf(long, long.copy(key = "twin", numbers = listOf("020 7946 0023")), word, anna) + others)
        else -> Contacts.Found(listOf(anna, mum, sam) + others)
    }
    var now = when (variant) {
        "everyone" -> BuzzMode.EVERYONE
        "except" -> BuzzMode.ALL_EXCEPT_CHOSEN
        else -> BuzzMode.ONLY_CHOSEN
    }
    var chosen = when (variant) {
        "nobody", "no-contacts" -> emptyList()
        "deleted" -> listOf(old, anna, mum)
        "long-names" -> listOf(long, word)
        else -> listOf(anna, mum, sam)
    }
    val listed = listPeople(contacts, chosen)
    lateinit var screen: PeopleScreen
    fun draw(moves: Boolean = false) = screen.show(peopleState(now, callersVisible = variant != "no-access" && variant != "refused",
        refusedForGood = variant == "refused", chosen, contacts, listed, screen.words.trim()), moves)
    screen = PeopleScreen(activity, object : PeopleScreen.Actions {
        override fun choose(mode: BuzzMode) { if (mode != now) { now = mode; draw(moves = true) } }
        override fun allowAccess() = Unit
        override fun typed() = draw()
        override fun tick(person: Person) { chosen = toggled(chosen, person); draw() }
        override fun readAgain() = Unit
    })
    when (variant) {
        "search" -> screen.restore("an", typing = false)
        "no-match" -> screen.restore("Zebra", typing = false)
    }
    screen.raise(raisedContrast(activity))
    draw()
}

fun previewHistory(activity: Activity, variant: String) {
    require(variant in historyVariants) { variant }
    val log = if (variant == "empty") "" else """
        28 Dec 14:02:21  Band buzzed 40 times
        28 Dec 14:02:19  Call answered or ended
        28 Dec 14:02:09  Band did not respond: GATT_CONNECT
        28 Dec 14:02:07  Incoming call
        28 Dec 13:41:30  Test: band accepted 33 buzzes
        28 Dec 13:41:24  Test started
        28 Dec 13:40:02  Turned on from the widget
        28 Dec 12:15:48  Turned off from the widget
        28 Dec 11:08:55  Call answered or ended
        28 Dec 11:08:43  Band did not respond: NO_LINK
        28 Dec 11:08:31  Incoming call
        27 Dec 19:26:20  Call answered or ended
        27 Dec 19:26:14  Lost the band while buzzing: GATT_DISCONNECTED
        27 Dec 19:26:05  Incoming call
        27 Dec 16:51:12  Call answered or ended
        27 Dec 16:51:03  Call from someone you set not to buzz
        27 Dec 16:51:01  Incoming call
        26 Dec 09:12:33  Test failed: HANDSHAKE_TIMEOUT
        26 Dec 09:12:10  Test started
        26 Dec 08:55:00  Watching for calls
        26 déc. 08:54:12  Your own vibration strength is back
    """.trimIndent()
    val zone = ZoneId.systemDefault()
    val now = Date.from(LocalDateTime.of(2026, 12, 28, 14, 38).atZone(zone).toInstant())
    val clock = Clock(now, Locale.ENGLISH, "HH:mm", "HH:mm:ss", zone)
    var details = variant == "details"
    lateinit var screen: HistoryScreen
    fun draw() = screen.show(logDays(log, clock, details), details)
    screen = HistoryScreen(activity) { details = !details; draw() }
    draw()
}

/** [variant] is not used: there is one. */
fun previewAbout(activity: Activity, variant: String = "normal") = AboutScreens.about(activity, "1.1.0", openSettings = {}, openLicences = {})

/** [variant] is not used: there is one. */
fun previewLicences(activity: Activity, variant: String = "normal") = AboutScreens.licences(activity)
