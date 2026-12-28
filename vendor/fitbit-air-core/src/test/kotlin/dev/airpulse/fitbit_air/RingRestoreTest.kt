package dev.airpulse.fitbit_air

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/** The ring changes made for Air Call Buzz: putting a named strength back, and reporting what was sent. */
class RingRestoreTest {
    private val low = 2
    private val high = 3

    @Test fun `a strong ring writes the wearer's Low back`() {
        assertTrue(FitbitAirClient.mustWriteToRestore(target = high, leave = low, named = false, accepted = 9))
        assertTrue(FitbitAirClient.mustWriteToRestore(target = high, leave = low, named = true, accepted = 0))
    }

    @Test fun `a ring at the strength the Air reported writes nothing`() {
        assertFalse(FitbitAirClient.mustWriteToRestore(target = high, leave = high, named = false, accepted = 0))
        assertFalse(FitbitAirClient.mustWriteToRestore(target = low, leave = low, named = false, accepted = 4))
    }

    @Test fun `a named strength is written unless a pulse already left it`() {
        assertFalse(FitbitAirClient.mustWriteToRestore(target = low, leave = low, named = true, accepted = 3))
        assertTrue(FitbitAirClient.mustWriteToRestore(target = low, leave = low, named = true, accepted = 0))
    }

    @Test fun `a ring stopped before it starts has put nothing back`() {
        val plain = FitbitAirClient.Operation.Ring(high, 250, 1_000, null)
        val owing = plain.copy(restoreTo = low)
        assertEquals(true, FitbitAirClient.stoppedBeforeStart(plain)["restored"])
        assertEquals(false, FitbitAirClient.stoppedBeforeStart(owing)["restored"])
        assertEquals(0, FitbitAirClient.stoppedBeforeStart(owing)["sent"])
    }

    @Test fun `a waiting ring that owes a strength reports it as not restored when stopped`() {
        val deferred = AirDeferredStart<FitbitAirClient.Operation>({ _, _ -> }, { })
        var answer: Any? = null
        val reply = object : AirReply {
            override fun success(value: Any?) { answer = value }
            override fun error(code: String, message: String) { answer = code }
        }
        deferred.defer(FitbitAirClient.Operation.Ring(high, 250, 1_000, null, restoreTo = low), 5_000, reply) { }
        assertTrue(FitbitAirClient.stopWaitingRing(deferred))
        assertEquals(false, (answer as Map<*, *>)["restored"])
    }

    @Test fun `results say how many pulses were sent`() {
        assertEquals(5, AirParse.ring(mapOf("pulses" to 5, "restored" to true)).sent)
        assertEquals(7, AirParse.ring(mapOf("pulses" to 5, "restored" to false, "sent" to 7)).sent)
        assertEquals(0, AirParse.ring(FitbitAirClient.STOPPED_BEFORE_START).sent)
    }
}
