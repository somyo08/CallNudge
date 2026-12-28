package io.github.somyo08.callnudge

/** The pulses of a strength in the first 1.2 seconds, for its tile. */
object Pulses {
    const val STRIP_MILLIS = 1_200L
    /** Light waits for the band's reply after each pulse, which comes to about this. */
    private const val UNPACED_MILLIS = 300L

    /** When each pulse starts, in milliseconds. */
    fun starts(style: BuzzStyle): List<Long> = (0 until STRIP_MILLIS step (style.beatMillis ?: UNPACED_MILLIS)).toList()
}
