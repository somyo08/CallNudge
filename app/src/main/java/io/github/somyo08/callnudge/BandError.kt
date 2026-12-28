package io.github.somyo08.callnudge

/** What the band library's error codes mean to the app. */
object BandError {
    /** The link went away under a command. Routine: the band ends its link about every 31 s. */
    val DROPPED = setOf("GATT_CONNECT", "GATT_DISCONNECTED")

    private val NOT_SENT = setOf("BUSY", "AIR_NOT_FOUND", "AIR_NO_REPLY", "HANDSHAKE_TIMEOUT", "COMMAND_EXPIRED")

    /**
     * Whether a ring that failed with [code] is certain to have changed nothing on the band.
     * A ring whose secure session never began has sent nothing whatever its code.
     */
    fun nothingSent(code: String) = code in NOT_SENT || code.startsWith("INVALID_")
}
