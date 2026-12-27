package com.lowbudgetlcs.api.routes.v1.stream

import com.lowbudgetlcs.api.StreamLimits
import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.auth.models.Scope
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Route
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Under the 60 s idle timeout of nginx and most proxies. */
private val HEARTBEAT = 25.seconds

/**
 * [recheck] re-validates the stream's credential every [recheckEvery]. Once it fails or loses `series:read`, the
 * stream closes, and the client's reconnect meets the normal 401 or 403.
 */
fun Route.streamRoutesV1(
    liveEvents: LiveEvents,
    recheckEvery: Duration = HEARTBEAT,
    recheck: suspend (ApplicationCall) -> ApiPrincipal?,
) {
    requireScope(Scope.SERIES_READ) {
        install(StreamLimits)
        sse("/stream") {
            heartbeat { period = HEARTBEAT }
            relayWhileAllowed(liveEvents.events, recheckEvery, {
                recheck(call)?.scopes?.contains(Scope.SERIES_READ) ==
                    true
            }) {
                send(ServerSentEvent(it.data.toString(), event = it.name))
            }
        }
    }
}

/**
 * Forwards [events] through [send] until [stillAllowed], asked every [recheckEvery], says no or a send fails on a
 * closed connection. Both jobs are children of the caller, so its cancellation ends them too.
 */
internal suspend fun <T> relayWhileAllowed(
    events: Flow<T>,
    recheckEvery: Duration,
    stillAllowed: suspend () -> Boolean,
    send: suspend (T) -> Unit,
) = coroutineScope {
    val relay = launch { events.collect { send(it) } }
    val watchdog =
        launch {
            do {
                delay(recheckEvery)
            } while (stillAllowed())
            relay.cancel()
        }
    relay.invokeOnCompletion { watchdog.cancel() }
}
