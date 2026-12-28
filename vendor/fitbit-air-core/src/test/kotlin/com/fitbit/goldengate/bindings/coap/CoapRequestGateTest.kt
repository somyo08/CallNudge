package com.fitbit.goldengate.bindings.coap

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CoapRequestGateTest {
    @Test fun `requests and cancels pass while open`() {
        val gate = CoapRequestGate()
        var ran = 0
        assertTrue(gate.ifOpen { ran++ }); assertTrue(gate.ifOpenSoon { ran++ })
        assertEquals(2, ran)
    }

    @Test fun `nothing reaches the endpoint once it is closed`() {
        val gate = CoapRequestGate()
        var ran = 0
        gate.close { }
        assertFalse(gate.ifOpen { ran++ }); assertFalse(gate.ifOpenSoon { ran++ })
        assertEquals(0, ran)
    }

    @Test fun `a request started during a close waits and is then refused`() {
        val gate = CoapRequestGate()
        val closing = CountDownLatch(1); val release = CountDownLatch(1)
        var made = false; var passed = true
        val closer = thread { gate.close { closing.countDown(); release.await() } }
        closing.await()
        val maker = thread { passed = gate.ifOpen { made = true } }
        maker.join(200); assertTrue(maker.isAlive) // held back while the close runs
        release.countDown(); closer.join(); maker.join()
        assertFalse(passed); assertFalse(made)
    }

    @Test fun `a cancel from a thread the close waits for gives up instead of deadlocking`() {
        val gate = CoapRequestGate(soonMillis = 20)
        val closing = CountDownLatch(1); val cancelled = CountDownLatch(1)
        var ran = false
        var stillClosing = false
        val closer = thread { gate.close { closing.countDown(); stillClosing = cancelled.await(5, TimeUnit.SECONDS) } }
        closing.await()
        assertFalse(gate.ifOpenSoon { ran = true })
        cancelled.countDown(); closer.join()
        assertFalse(ran)
        assertTrue(stillClosing) // it returned while the close was still running, not after it
    }
}
