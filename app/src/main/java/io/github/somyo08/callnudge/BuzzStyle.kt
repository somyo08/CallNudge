package io.github.somyo08.callnudge

/**
 * How the pulses of one buzz follow each other. The band has one short pulse, so the only choices
 * are its strength and how tightly pulses follow. [high] false keeps the wearer's own strength;
 * [beatMillis] null waits for each reply and then [gapMillis] before the next pulse.
 */
class BuzzShape(val high: Boolean, val beatMillis: Long?, val gapMillis: Long = 250)

/** How hard a call buzzes. */
enum class BuzzStyle(val label: String, val high: Boolean, val beatMillis: Long?) {
    LIGHT("Light", false, null),
    MEDIUM("Medium", true, 300),
    /** The fastest beat measured with every pulse accepted. A faster one risks replacing pulses before they play. */
    HARD("Hard", true, 120);

    val shape get() = BuzzShape(high, beatMillis)

    companion object {
        /** The style for a saved name, including the names used before there were three styles. */
        fun fromSaved(name: String?): BuzzStyle = when (name) {
            "LIGHT" -> LIGHT
            "MEDIUM", "STRONG" -> MEDIUM
            else -> HARD
        }
    }
}
