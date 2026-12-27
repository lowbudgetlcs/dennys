package routes

import com.lowbudgetlcs.api.routes.v1.event.group.eventGroupRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesScheduleQuery
import com.lowbudgetlcs.domain.series.models.SeriesSummary
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.resources.Resources
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Instant

private fun ApplicationTestBuilder.serve(service: IEventGroupService) {
    install(Resources)
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        authenticatedRouting { eventGroupRoutesV1(service) }
    }
}

class EventGroupScheduleRouteTest :
    StringSpec({
        "query params reach the service, with repeated eventIds and anyTeamIds" {
            val service = mockk<IEventGroupService>()
            val query = slot<SeriesScheduleQuery>()
            every { service.getSeries(EventGroupId(5), capture(query)) } returns emptyList()

            testApplication {
                serve(service)
                client
                    .get(
                        "/eventGroup/5/series?from=2026-10-14T04:00:00Z&to=2026-10-21T04:00:00Z&status=NOT_STARTED" +
                            "&eventIds=27&eventIds=28&anyTeamIds=355&anyTeamIds=363",
                    ).status shouldBe HttpStatusCode.OK
            }

            query.captured shouldBe
                SeriesScheduleQuery(
                    from = Instant.parse("2026-10-14T04:00:00Z"),
                    to = Instant.parse("2026-10-21T04:00:00Z"),
                    status = SeriesStatus.NOT_STARTED,
                    eventIds = listOf(EventId(27), EventId(28)),
                    anyTeamIds = listOf(TeamId(355), TeamId(363)),
                )
        }

        "a malformed instant is a 400 that never reaches the service" {
            val service = mockk<IEventGroupService>()

            testApplication {
                serve(service)
                listOf("from=tuesday", "to=2026-10-21T04:00:00").forEach {
                    client.get("/eventGroup/5/series?$it").status shouldBe HttpStatusCode.BadRequest
                }
            }
            verify(exactly = 0) { service.getSeries(any(), any()) }
        }

        "the response carries the game score in teamIds order and the schedule" {
            val service = mockk<IEventGroupService>()
            val series =
                Series(
                    id = SeriesId(1348),
                    eventId = EventId(27),
                    eventStage = EventStage.REGULAR_SEASON,
                    totalGames = 3,
                    participants = TeamId(355) to TeamId(363),
                    result = null,
                    status = SeriesStatus.IN_PROGRESS,
                    scheduledAt = Instant.parse("2026-10-14T00:00:00Z"),
                )
            every { service.getSeries(EventGroupId(5), any()) } returns
                listOf(
                    SeriesSummary(
                        series = series,
                        gamesWon = mapOf(TeamId(363) to 1),
                        lastCodeIssuedAt = Instant.parse("2026-10-14T00:45:00Z"),
                        lastGameAt = Instant.parse("2026-10-14T00:40:00Z"),
                    ),
                )

            testApplication {
                serve(service)
                val body = client.get("/eventGroup/5/series").bodyAsText()
                body shouldContain "\"teamIds\":[355,363]"
                body shouldContain "\"gamesWon\":[0,1]"
                body shouldContain "\"scheduledAt\":\"2026-10-14T00:00:00Z\""
                body shouldContain "\"lastCodeIssuedAt\":\"2026-10-14T00:45:00Z\""
            }
        }
    })
