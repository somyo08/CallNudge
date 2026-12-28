package io.github.somyo08.callnudge

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.view.animation.AnimationUtils

/** The four curves with their times, and one place to start and stop animators. */
object Motion {
    enum class Curve(private val shape: Int, private val time: Int) {
        /** Move, resize, corners. */
        SPATIAL(R.interpolator.spatial, R.integer.spatial),
        /** The result mark only. */
        LIVELY(R.interpolator.lively, R.integer.lively),
        /** Colour and fades on touch. */
        EFFECT_FAST(R.interpolator.effect_fast, R.integer.effect_fast),
        /** Text and row fades. */
        EFFECT(R.interpolator.effect, R.integer.effect);

        fun of(c: Context): TimeInterpolator = AnimationUtils.loadInterpolator(c, shape)
        fun millis(c: Context) = c.resources.getInteger(time).toLong()
    }

    private val running = mutableSetOf<Animator>()

    /** False with "Remove animations": then everything takes its final state at once. */
    val allowed get() = ValueAnimator.areAnimatorsEnabled()

    /** Starts [animator], or goes straight to its last value if animations are off. */
    fun play(animator: ValueAnimator) {
        if (!allowed) return animator.end()
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { running -= animation }
        })
        running += animator
        animator.start()
    }

    /** From every onPause: nothing may move, or wake the phone, behind another screen. */
    fun finishAll() = running.toList().forEach { it.end() }
}
