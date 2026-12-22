package routes

import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.routes.v1.series.seriesRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.delete
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.resources.Resources
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant

private val AT: Instant = Instant.parse("2026-10-14T00:00:00Z")

private fun series(scheduledAt: Instant?) =
    Series(
        id = SeriesId(3),
        eventId = EventId(1),
        eventStage = EventStage.REGULAR_SEASON,
        totalGames = 3,
        participants = TeamId(1) to TeamId(2),
        result = null,
        status = SeriesStatus.NOT_STARTED,
        scheduledAt = scheduledAt,
    )

private fun ApplicationTestBuilder.serve(
    service: ISeriesService,
    principal: UserPrincipal = ADMIN_PRINCIPAL,
) {
    install(Resources)
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        authenticatedRouting(principal) { seriesRoutesV1(service) }
    }
}

class SeriesScheduleRouteTest :
    StringSpec({
        "PUT /series/{id}/schedule passes the instant and returns it in UTC" {
            val service = mockk<ISeriesService>()
            every { service.schedule(SeriesId(3), AT) } returns series(AT)

            testApplication {
                serve(service)
                // An offset is converted to the same instant.
                val response =
                    client.put("/series/3/schedule") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"scheduledAt":"2026-10-13T20:00:00-04:00"}""")
                    }
                response.status shouldBe HttpStatusCode.OK
                response.bodyAsText() shouldContain "\"scheduledAt\":\"2026-10-14T00:00:00Z\""
            }
        }

        "DELETE /series/{id}/schedule clears the time" {
            val service = mockk<ISeriesService>()
            every { service.schedule(SeriesId(3), null) } returns series(null)

            testApplication {
                serve(service)
                val response = client.delete("/series/3/schedule")
                response.status shouldBe HttpStatusCode.OK
                response.bodyAsText() shouldNotContain "\"scheduledAt\":\""
            }
            verify { service.schedule(SeriesId(3), null) }
        }

        "a missing or zoneless scheduledAt is a 400 and never reaches the service" {
            val service = mockk<ISeriesService>()

            testApplication {
                serve(service)
                listOf("{}", """{"scheduledAt":"2026-10-14T00:00:00"}""", """{"scheduledAt":"tuesday"}""").forEach {
                    client
                        .put("/series/3/schedule") {
                            contentType(ContentType.Application.Json)
                            setBody(it)
                        }.status shouldBe HttpStatusCode.BadRequest
                }
            }
            verify(exactly = 0) { service.schedule(any(), any()) }
        }

        "a read-only principal can't schedule" {
            val service = mockk<ISeriesService>()
            val reader = UserPrincipal(2, "reader", emptySet(), Scope.READS)

            testApplication {
                serve(service, reader)
                client
                    .put("/series/3/schedule") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"scheduledAt":"2026-10-14T00:00:00Z"}""")
                    }.status shouldBe HttpStatusCode.Forbidden
                client.delete("/series/3/schedule").status shouldBe HttpStatusCode.Forbidden
            }
        }
    })
