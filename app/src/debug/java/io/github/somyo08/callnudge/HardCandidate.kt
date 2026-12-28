package io.github.somyo08.callnudge

import android.content.Context

/** Beats to compare on the wrist for [BuzzStyle.HARD]. All use High strength and last four seconds. */
enum class HardCandidate(private val beatMillis: Long) {
    A(120), B(80), C(160);

    fun play(context: Context, done: (Int, String?) -> Unit) = SharedAir.play(context, BuzzShape(high = true, beatMillis), done = done)
}
