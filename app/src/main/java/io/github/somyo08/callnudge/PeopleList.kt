package io.github.somyo08.callnudge

/** What is known of the phone's contacts. */
sealed interface Contacts {
    data object Loading : Contacts
    data object Unreadable : Contacts
    data class Found(val people: List<Person>) : Contacts
}

/** One person to tick, with a [second] line only where the name does not say enough. */
data class PersonRow(val person: Person, val second: Phrase?)

/**
 * Everyone to list, in the order that stays until the contacts are read again: those chosen now come
 * first. Someone deleted from the contacts stays, so that they can still be unticked.
 */
fun listPeople(contacts: Contacts, chosen: List<Person>): List<PersonRow> {
    val found = when (contacts) {
        Contacts.Loading -> return emptyList()
        Contacts.Unreadable -> null
        is Contacts.Found -> contacts.people
    }
    val foundKeys = found.orEmpty().map { it.key }.toSet()
    val gone = chosen.filter { it.key !in foundKeys }
    val chosenKeys = chosen.map { it.key }.toSet()
    val (first, rest) = (gone + found.orEmpty()).partition { it.key in chosenKeys }
    fun name(person: Person) = person.name.trim().lowercase()
    val times = (first + rest).groupingBy(::name).eachCount()
    return (first + rest).map { person ->
        PersonRow(person, when {
            found != null && person.key !in foundKeys -> say(R.string.contact_gone)
            times.getValue(name(person)) > 1 -> person.numbers.firstOrNull()?.let { Phrase.Raw(it) }
            else -> null
        })
    }
}

/** Whether a search for [words] finds this person: by a part of the name, or of a number however it is spaced. */
fun Person.fits(words: String): Boolean {
    if (name.contains(words, ignoreCase = true) || numbers.any { words in it }) return true
    val digits = words.filter { it.isDigit() }
    return digits.isNotEmpty() && words.all { it.isDigit() || it in "+-(). " } &&
        numbers.any { number -> digits in number.filter { it.isDigit() } }
}

/** The chosen people after a tap on [person]. */
fun toggled(chosen: List<Person>, person: Person) =
    if (chosen.any { it.key == person.key }) chosen.filter { it.key != person.key } else chosen + person

/** Everything the People screen shows. */
data class PeopleState(
    val mode: BuzzMode,
    /** The keys of the chosen people. */
    val chosen: Set<String>,
    /** In a list mode, but Android does not let the app see callers. */
    val needsAccess: Boolean = false,
    val refusedForGood: Boolean = false,
    /** What is searched for; empty while there is nothing to search. */
    val words: String = "",
    /** Null when there is no list: then there is no search either. */
    val count: Phrase? = null,
    val matches: Phrase? = null,
    val message: Phrase? = null,
    val canRetry: Boolean = false,
    val rows: List<PersonRow> = emptyList(),
)

fun peopleState(
    mode: BuzzMode, callersVisible: Boolean, refusedForGood: Boolean, chosen: List<Person>,
    contacts: Contacts, listed: List<PersonRow>, words: String,
): PeopleState {
    val keys = chosen.map { it.key }.toSet()
    if (mode == BuzzMode.EVERYONE) return PeopleState(mode, keys)
    if (!callersVisible) return PeopleState(mode, keys, needsAccess = true, refusedForGood = refusedForGood)
    val rows = if (words.isEmpty()) listed else listed.filter { it.person.fits(words) }
    return PeopleState(mode, keys,
        words = words,
        count = when {
            keys.isEmpty() -> say(R.string.none_chosen)
            mode == BuzzMode.ONLY_CHOSEN -> say(R.string.count_only, keys.size)
            else -> say(R.string.count_except, keys.size)
        },
        matches = when {
            // Only the chosen people are listed while the contacts cannot be read, so a number would mislead.
            words.isEmpty() || contacts !is Contacts.Found -> null
            rows.size == 1 -> say(R.string.match_one)
            else -> say(R.string.match_many, rows.size)
        },
        message = when {
            contacts == Contacts.Loading -> say(R.string.contacts_loading)
            contacts == Contacts.Unreadable -> say(R.string.contacts_unreadable)
            words.isNotEmpty() && rows.isEmpty() && listed.isNotEmpty() -> say(R.string.contacts_no_match, words)
            contacts == Contacts.Found(emptyList()) -> say(R.string.contacts_none)
            else -> null
        },
        canRetry = contacts == Contacts.Unreadable,
        rows = rows)
}
