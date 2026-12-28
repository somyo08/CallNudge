package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicencesTest {
    private val file = File("src/main/assets/licences.txt").readText()
    private val parts = licenceParts(file)

    /** Without the marks of headings and comments. */
    private fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() && !it.matches(Regex("={2,3}|\\*|/\\*|\\*/")) }

    @Test fun everyWordIsStillThere() = assertEquals(words(file), words(parts.joinToString("\n") { it.words }))

    @Test fun headingsAreTold() {
        assertEquals("fitbit-air (android/core), modified", parts.first { it.heading }.words)
        assertTrue(parts.any { it.heading && it.words == "For the LwIP library" })
        assertTrue(parts.none { "==" in it.words })
    }

    @Test fun wrappedLinesBecomeOne() {
        assertTrue(parts.any { it.words.startsWith("Permission is hereby granted") && '\n' !in it.words })
        assertTrue(parts.any { it.words.startsWith("\"Contribution\" shall mean") && '\n' !in it.words })
    }

    @Test fun breaksThatWereMeantStay() {
        assertTrue(parts.any { it.words == "https://github.com/ThoreKoritzius/fitbit-air\nMIT License" })
        assertTrue(parts.any { it.words == "Apache License\nVersion 2.0, January 2004\nhttp://www.apache.org/licenses/" })
        // Any other line that ends in a small letter would be a sentence torn apart.
        val torn = parts.flatMap { it.words.lines().dropLast(1) }.filter { it.last().isLowerCase() }
        assertEquals(emptyList<String>(), torn.filterNot { it.startsWith("http") || it.startsWith("See ") || "Corporation" in it || it == "Apache License" })
    }
}
