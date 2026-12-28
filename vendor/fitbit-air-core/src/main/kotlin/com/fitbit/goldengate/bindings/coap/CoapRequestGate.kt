package com.fitbit.goldengate.bindings.coap

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Keeps requests off a closed [CoapEndpoint]. Added for Air Call Buzz.
 *
 * A request made or cancelled after the native endpoint is destroyed crashes
 * the process (seen as SIGSEGV in `GG_CoapEndpoint_CancelRequest`). Timers on
 * other threads can do either while a session is being closed, so making,
 * cancelling and closing all pass through here, and nothing passes once
 * closing has begun. A request still open at that point is left to the native
 * destroy, which was seen to survive one.
 */
internal class CoapRequestGate(private val soonMillis: Long = 100) {
    private val lock = ReentrantLock()
    private var open = true

    /** Runs [action] unless closed, waiting for a close in progress. Returns whether it ran. */
    fun ifOpen(action: () -> Unit): Boolean {
        lock.lock()
        return try { if (open) action(); open } finally { lock.unlock() }
    }

    /**
     * As [ifOpen], but gives up after a moment rather than wait for a close.
     * For callers that the close itself might be waiting on.
     */
    fun ifOpenSoon(action: () -> Unit): Boolean {
        val held = try { lock.tryLock(soonMillis, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { false }
        if (!held) return false
        return try { if (open) action(); open } finally { lock.unlock() }
    }

    /** Shuts the gate, then runs [action] with nothing else inside. */
    fun close(action: () -> Unit) {
        lock.lock()
        try { open = false; action() } finally { lock.unlock() }
    }
}
