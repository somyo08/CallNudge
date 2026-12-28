package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleListTest {
    private val anna = Person("a", "Anna Berg", listOf("020 7946 0011"))
    private val ben = Person("b", "Ben", listOf("+44 20 7946-0012"))
    private val sam = Person("s1", "Sam Lee", listOf("020 7946 0018", "020 7946 0099"))
    private val otherSam = Person("s2", "sam lee ", listOf("020 7946 0019"))

    private fun state(
        mode: BuzzMode = BuzzMode.ONLY_CHOSEN, chosen: List<Person> = listOf(ben), contacts: Contacts = Contacts.Found(listOf(anna, ben, sam)),
        words: String = "", visible: Boolean = true, refused: Boolean = false,
    ) = peopleState(mode, visible, refused, chosen, contacts, listPeople(contacts, chosen), words)

    private fun PeopleState.names() = rows.map { it.person.name }

    @Test fun thoseChosenComeFirst() = assertEquals(listOf("Ben", "Anna Berg", "Sam Lee"), state().names())

    @Test fun someoneDeletedStaysAndSaysSo() {
        val rows = listPeople(Contacts.Found(listOf(anna, ben)), listOf(ben, sam))
        assertEquals(listOf(sam, ben, anna), rows.map { it.person })
        assertEquals(listOf("No longer in your contacts", null, null), rows.map { it.second?.english })
    }

    @Test fun theNumberTellsNamesakesApart() {
        val rows = listPeople(Contacts.Found(listOf(anna, sam, otherSam, Person("s3", "Sam Lee", emptyList()))), emptyList())
        assertEquals(listOf(null, "020 7946 0018", "020 7946 0019", null), rows.map { it.second?.english })
    }

    @Test fun unreadableContactsStillListThoseChosen() {
        val state = state(contacts = Contacts.Unreadable, chosen = listOf(ben, sam))
        assertEquals(listOf(ben, sam), state.rows.map { it.person })
        assertTrue(state.rows.all { it.second == null })
        assertEquals("Couldn't read your contacts.", state.message?.english)
        assertTrue(state.canRetry)
        assertEquals("2 chosen", state.count?.english)
    }

    @Test fun findsNamesAndNumbers() {
        assertTrue(anna.fits("berg"))
        assertFalse(anna.fits("bergen"))
        assertTrue(anna.fits("7946 0011"))
        assertTrue(anna.fits("02079460011"))
        assertTrue(ben.fits("7946 0012"))
        assertFalse(ben.fits("0011"))
        // Digits in a name search do not turn it into a number search, and signs alone find nobody.
        assertFalse(anna.fits("x11"))
        assertFalse(anna.fits("("))
    }

    @Test fun everyoneHasNoListAndNoSearch() =
        assertEquals(PeopleState(BuzzMode.EVERYONE, setOf("b")), state(BuzzMode.EVERYONE, words = "an"))

    @Test fun withoutAccessThereIsOnlyTheWayToIt() {
        assertEquals(PeopleState(BuzzMode.ONLY_CHOSEN, setOf("b"), needsAccess = true), state(visible = false, words = "an"))
        assertTrue(state(visible = false, refused = true).refusedForGood)
        assertFalse(state(BuzzMode.EVERYONE, visible = false).needsAccess)
    }

    @Test fun counts() {
        assertEquals("None chosen yet", state(chosen = emptyList()).count?.english)
        assertEquals("None chosen yet", state(BuzzMode.ALL_EXCEPT_CHOSEN, chosen = emptyList()).count?.english)
        assertEquals("1 chosen", state().count?.english)
        assertEquals("2 won't buzz you", state(BuzzMode.ALL_EXCEPT_CHOSEN, chosen = listOf(ben, sam)).count?.english)
        // The count is of all, also while a search shows fewer.
        assertEquals("1 chosen", state(words = "Anna").count?.english)
    }

    @Test fun matches() {
        assertNull(state().matches)
        assertEquals("1 match", state(words = "ben").matches?.english)
        assertEquals("2 matches", state(words = "e", contacts = Contacts.Found(listOf(ben, sam))).matches?.english)
        assertNull(state(words = "ben", contacts = Contacts.Loading).matches)
        assertNull(state(words = "ben", contacts = Contacts.Unreadable).matches)
        assertNull(state(words = "zz", contacts = Contacts.Unreadable).matches)
    }

    @Test fun messages() {
        assertNull(state().message)
        assertEquals("Loading contacts…", state(contacts = Contacts.Loading, words = "x").message?.english)
        assertEquals("No contacts with a phone number.", state(contacts = Contacts.Found(emptyList()), chosen = emptyList(), words = "x").message?.english)
        state(words = "zz").run {
            assertEquals("No match for “zz”.", message?.english)
            assertEquals("0 matches", matches?.english)
            assertFalse(canRetry)
        }
        assertEquals("Couldn't read your contacts.", state(contacts = Contacts.Unreadable, words = "zz").message?.english)
    }

    @Test fun aTapAddsAndRemoves() {
        assertEquals(listOf(ben, anna), toggled(listOf(ben), anna))
        // The saved copy may be older than the contact: the key decides.
        assertEquals(listOf(anna), toggled(listOf(ben, anna), ben.copy(name = "Benjamin")))
    }
}
