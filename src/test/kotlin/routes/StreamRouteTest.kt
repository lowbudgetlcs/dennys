package routes

import com.lowbudgetlcs.api.routes.v1.stream.relayWhileAllowed
import com.lowbudgetlcs.api.routes.v1.stream.streamRoutesV1
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.plugins.sse.sse
import io.ktor.server.sse.SSE
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import io.ktor.client.plugins.sse.SSE as ClientSSE

private val series =
    Series(
        SeriesId(9),
        EventId(4),
        EventStage.PLAYOFFS,
        3,
        TeamId(1) to TeamId(2),
        null,
        SeriesStatus.COMPLETE,
    )

// testApplication blocks its thread, and among concurrent specs on a small runner this endless stream can starve.
@Isolate
class StreamRouteTest :
    StringSpec({
        "the stream relays live events as named server-sent events" {
            val live = LiveEvents()
            testApplication {
                install(SSE)
                application { authenticatedRouting { streamRoutesV1(live) { ADMIN_PRINCIPAL } } }
                val client = createClient { install(ClientSSE) }
                coroutineScope {
                    // A shared flow only reaches subscribers already listening, so keep emitting until one is.
                    val emitter =
                        launch {
                            while (isActive) {
                                live.seriesUpdated(series)
                                delay(20)
                            }
                        }
                    client.sse("/stream") {
                        val event = incoming.first { it.event == "series.updated" }
                        event.data shouldBe """{"seriesId":9,"eventId":4,"status":"COMPLETE"}"""
                    }
                    emitter.cancel()
                }
            }
        }
    })

class StreamRevocationTest :
    StringSpec({
        "the relay stops within one recheck once the credential is no longer allowed" {
            runTest {
                val events = MutableSharedFlow<Int>(extraBufferCapacity = 8)
                val allowed = AtomicBoolean(true)
                val sent = mutableListOf<Int>()
                val stream = launch { relayWhileAllowed(events, 25.seconds, { allowed.get() }) { sent += it } }
                runCurrent()

                events.emit(1)
                advanceTimeBy(30.seconds)
                runCurrent()
                stream.isActive shouldBe true

                allowed.set(false)
                advanceTimeBy(25.seconds)
                runCurrent()
                stream.isCompleted shouldBe true

                events.emit(2)
                runCurrent()
                sent shouldBe listOf(1)
            }
        }

        "the stream ends at once when a send fails on a closed connection" {
            runTest {
                val events = MutableSharedFlow<Int>(extraBufferCapacity = 8)
                val stream =
                    launch { relayWhileAllowed(events, 25.seconds, { true }) { throw CancellationException("closed") } }
                runCurrent()
                events.emit(1)
                runCurrent()
                stream.isCompleted shouldBe true
            }
        }
    })
