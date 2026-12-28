package dev.airpulse.fitbit_air

import android.os.SystemClock
import com.fitbit.goldengate.bindings.coap.CoapEndpointHandlerConfiguration
import com.fitbit.goldengate.bindings.coap.CoapGroupRequestFilterMode
import com.fitbit.goldengate.bindings.coap.Endpoint
import com.fitbit.goldengate.bindings.coap.data.IncomingRequest
import com.fitbit.goldengate.bindings.coap.data.IncomingResponse
import com.fitbit.goldengate.bindings.coap.data.OutgoingResponse
import com.fitbit.goldengate.bindings.coap.data.OutgoingResponseBuilder
import com.fitbit.goldengate.bindings.coap.data.ResponseCode
import com.fitbit.goldengate.bindings.coap.handler.BaseResourceHandler
import com.fitbit.goldengate.bindings.stack.Stack
import io.reactivex.Single
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.disposables.Disposable
import io.reactivex.disposables.Disposables

/**
 * Sizes, timing and codes seen inside a ring's secure session, for a debug
 * recorder. Never payloads. Does nothing until [sink] is set.
 */
object AirSessionTrace {
    /** Called on any thread, including the native loop: it must not block. */
    fun interface Sink { fun event(kind: String, detail: String, atMillis: Long) }

    @Volatile var sink: Sink? = null

    /** The phone-side routes Google Health registers. An unlisted route still shows as a tracker packet. */
    internal val ROUTES = listOf("events", "eventsSecure", "sync/request", "md/3d02", "md/1802", "sb/reply", "sb/delete-records")

    /**
     * Observes one session. The result must go into that session's disposables,
     * which are cleared before the endpoint is queued for closing: disposing
     * removes every handler, and nothing here touches the endpoint afterwards.
     */
    internal fun watch(
        endpoint: Endpoint, stack: Stack?, session: CompositeDisposable,
        now: () -> Long = SystemClock::elapsedRealtime,
    ) {
        val to = sink ?: return
        to.event("session", "open", now())
        stack?.let {
            session.add(it.stackEventObservable.skip(1).subscribe({ e -> to.event("stack", e.javaClass.simpleName, now()) }, { }))
            session.add(it.dtlsEventObservable.skip(1).subscribe({ e -> to.event("dtls", "${e.state} error=${e.lastError}", now()) }, { }))
        }
        for (path in ROUTES) session.add(observeRoute(endpoint, path, to, now))
    }

    private fun observeRoute(endpoint: Endpoint, path: String, to: Sink, now: () -> Long): Disposable {
        var added = false
        val handler = Route(path) { detail -> to.event("req", detail, now()) }
        endpoint.addResourceHandler(path, handler, CoapEndpointHandlerConfiguration(CoapGroupRequestFilterMode.GROUP_1))
            .subscribe({ added = true }, { to.event("route", "path=$path failed", now()) })
        return Disposables.fromAction {
            handler.live = false
            if (added) endpoint.removeResourceHandler(path).subscribe({ }, { })
        }
    }

    /** Times a strength write. Adds no request of its own and is cancelled with the original. */
    internal fun timed(reply: Single<IncomingResponse>, now: () -> Long = SystemClock::elapsedRealtime): Single<IncomingResponse> {
        val to = sink ?: return reply
        return Single.defer {
            val sentAt = now()
            reply.flatMap { response ->
                response.body.asData().map { body ->
                    val code = response.responseCode
                    to.event("rep", "code=${code.responseClass}.${code.detail} n=${body.size} ms=${now() - sentAt}", now())
                    response
                }
            }.doOnError { to.event("rep", "code=none why=${it.javaClass.simpleName} ms=${now() - sentAt}", now()) }
        }
    }

    /** Answers 4.04, which is what the Air gets from a ring without this observer. */
    internal class Route(private val path: String, private val seen: (String) -> Unit) : BaseResourceHandler() {
        @Volatile var live = true

        private fun answer(request: IncomingRequest, builder: OutgoingResponseBuilder): Single<OutgoingResponse> {
            if (live) runCatching {
                val body = request.body.asData().blockingGet()
                val ids = if (!path.startsWith("events")) "" else " ids=" + runCatching {
                    AirProtocolEventDecoder.decode(body).joinToString(",") { id ->
                        AirProtocolEventDecoder.name(id).let { if (it == "UNKNOWN") id.toString() else it }
                    }
                }.getOrDefault("unreadable")
                seen("path=$path$ids m=${request.method.name} n=${body.size}")
            }
            return Single.just(builder.responseCode(ResponseCode.notFound).build())
        }

        override fun onGet(request: IncomingRequest, responseBuilder: OutgoingResponseBuilder) = answer(request, responseBuilder)
        override fun onPost(request: IncomingRequest, responseBuilder: OutgoingResponseBuilder) = answer(request, responseBuilder)
        override fun onPut(request: IncomingRequest, responseBuilder: OutgoingResponseBuilder) = answer(request, responseBuilder)
        override fun onDelete(request: IncomingRequest, responseBuilder: OutgoingResponseBuilder) = answer(request, responseBuilder)
    }
}
