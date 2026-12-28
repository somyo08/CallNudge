package io.github.somyo08.callnudge

/** Permissions that are asked for together. */
enum class AccessGroup(val access: Set<Access>) {
    BASIC(setOf(Access.PHONE, Access.NEARBY)),
    CALLERS(setOf(Access.CALL_LOG, Access.CONTACTS)),
}

/**
 * What is remembered about refusals of one group. [silent] counts the answers in a row after which
 * Android would not explain itself; [forGood] means Android no longer shows the question.
 */
data class Refusal(val silent: Int = 0, val forGood: Boolean = false)

/**
 * The record after a question was answered. Android does not say whether it showed the question; it
 * only says, before and after, whether the app should explain itself ([explainBefore], [explainAfter]).
 * No after yes means a second refusal. No after no is either a tap beside the question or no question
 * at all, so only the second in a row counts.
 */
fun permissionAnswer(before: Refusal, stillMissing: Boolean, explainBefore: Boolean, explainAfter: Boolean): Refusal = when {
    !stillMissing || explainAfter -> Refusal()
    else -> (before.silent + 1).let { Refusal(it, before.forGood || explainBefore || it >= 2) }
}
