package dev.airpulse.fitbit_air

import com.fitbit.goldengate.bindings.coap.CoapEndpointHandlerConfiguration
import com.fitbit.goldengate.bindings.coap.Endpoint
import com.fitbit.goldengate.bindings.coap.data.IncomingBody
import com.fitbit.goldengate.bindings.coap.data.IncomingRequest
import com.fitbit.goldengate.bindings.coap.data.IncomingResponse
import com.fitbit.goldengate.bindings.coap.data.Method
import com.fitbit.goldengate.bindings.coap.data.OutgoingRequest
import com.fitbit.goldengate.bindings.coap.data.OutgoingResponseBuilder
import com.fitbit.goldengate.bindings.coap.data.ResponseCode
import com.fitbit.goldengate.bindings.coap.handler.ResourceHandler
import io.reactivex.Completable
import io.reactivex.Single
import io.reactivex.disposables.CompositeDisposable
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class AirSessionTraceTest {
    /** Fails the test if anything uses it after [closed], as the native endpoint would crash. */
    private class FakeEndpoint : Endpoint {
        val handlers = mutableMapOf<String, ResourceHandler>()
        var closed = false
        override fun responseFor(request: OutgoingRequest): Single<IncomingResponse> = error("the trace must not send")
        override fun addResourceHandler(path: String, handler: ResourceHandler, configuration: CoapEndpointHandlerConfiguration) =
            Completable.fromAction { check(!closed); handlers[path] = handler }
        override fun removeResourceHandler(path: String) = Completable.fromAction { check(!closed); handlers.remove(path) }
    }

    private val seen = mutableListOf<String>()
    private val endpoint = FakeEndpoint()
    private val session = CompositeDisposable()

    private fun record() { AirSessionTrace.sink = AirSessionTrace.Sink { kind, detail, _ -> seen += "$kind $detail" } }

    private fun request(vararg bytes: Int): IncomingRequest {
        val body = object : IncomingBody { override fun asData() = Single.just(ByteArray(bytes.size) { bytes[it].toByte() }) }
        return mock(IncomingRequest::class.java).also {
            `when`(it.body).thenReturn(body)
            `when`(it.method).thenReturn(Method.POST)
        }
    }

    @AfterEach fun reset() { AirSessionTrace.sink = null }

    @Test fun `without a sink the session is untouched`() {
        AirSessionTrace.watch(endpoint, null, session) { 0 }
        assertTrue(endpoint.handlers.isEmpty()); assertEquals(0, session.size())
        val reply = Single.never<IncomingResponse>()
        assertTrue(AirSessionTrace.timed(reply) { 0 } === reply)
    }

    @Test fun `closing the session removes every handler before the endpoint goes`() {
        record()
        AirSessionTrace.watch(endpoint, null, session) { 0 }
        assertEquals(AirSessionTrace.ROUTES.toSet(), endpoint.handlers.keys)
        val late = endpoint.handlers.getValue("events")
        session.clear()
        assertTrue(endpoint.handlers.isEmpty())
        endpoint.closed = true
        session.clear()
        seen.clear()
        late.onPost(request(), OutgoingResponseBuilder()).blockingGet()
        assertTrue(seen.isEmpty())
    }

    @Test fun `a request is logged by route, code and size and still refused`() {
        record()
        AirSessionTrace.watch(endpoint, null, session) { 0 }
        val answer = endpoint.handlers.getValue("events").onPost(request(8, 5), OutgoingResponseBuilder()).blockingGet()
        assertEquals(ResponseCode.notFound, answer.responseCode)
        assertEquals("req path=events ids=5 m=POST n=2", seen.last())
    }

    @Test fun `a write cancelled with its session is cancelled at once and not logged`() {
        record()
        var cancelled = 0
        session.add(AirSessionTrace.timed(Single.never<IncomingResponse>().doOnDispose { cancelled++ }) { 0 }.subscribe())
        session.clear()
        assertEquals(1, cancelled); assertTrue(seen.isEmpty())
    }
}
