package io.github.somyo08.callnudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAnswerTest {
    private fun answer(before: Refusal, explainBefore: Boolean, explainAfter: Boolean, stillMissing: Boolean = true) =
        permissionAnswer(before, stillMissing, explainBefore, explainAfter)

    @Test fun aFirstRefusalCanBeAskedAgain() = assertEquals(Refusal(), answer(Refusal(), explainBefore = false, explainAfter = true))

    @Test fun refusingAfterAnExplanationIsForGood() = assertTrue(answer(Refusal(), explainBefore = true, explainAfter = false).forGood)

    @Test fun oneTapBesideTheQuestionIsNotButTwoAre() {
        val once = answer(Refusal(), explainBefore = false, explainAfter = false)
        assertFalse(once.forGood)
        assertTrue(answer(once, explainBefore = false, explainAfter = false).forGood)
    }

    @Test fun aRefusalInBetweenStartsTheCountAgain() {
        val once = answer(Refusal(), explainBefore = false, explainAfter = false)
        val between = answer(once, explainBefore = false, explainAfter = true)
        assertFalse(answer(between, explainBefore = false, explainAfter = false).forGood)
    }

    @Test fun staysForGoodUntilAllowedOrAskedAgain() {
        val forGood = Refusal(1, forGood = true)
        assertTrue(answer(forGood, explainBefore = false, explainAfter = false).forGood)
        assertEquals(Refusal(), answer(forGood, explainBefore = false, explainAfter = false, stillMissing = false))
        assertEquals(Refusal(), answer(forGood, explainBefore = false, explainAfter = true))
    }
}
