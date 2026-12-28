package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Test

class OutsideCornersTest {
    /** Each tile's round corners: top left, top right, bottom right, bottom left. */
    private fun corners(stacked: Boolean, rightToLeft: Boolean) =
        (0..2).map { i -> outsideCorners(i, 3, stacked, rightToLeft).joinToString("") { if (it) "O" else "." } }

    @Test fun sideBySide() = assertEquals(listOf("O..O", "....", ".OO."), corners(stacked = false, rightToLeft = false))
    @Test fun sideBySideFromTheRight() = assertEquals(listOf(".OO.", "....", "O..O"), corners(stacked = false, rightToLeft = true))
    @Test fun stacked() {
        val expected = listOf("OO..", "....", "..OO")
        assertEquals(expected, corners(stacked = true, rightToLeft = false))
        assertEquals(expected, corners(stacked = true, rightToLeft = true))
    }
}
