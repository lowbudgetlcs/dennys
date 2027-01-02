package routes

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.routes.v1.team.teamRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.ITeamService
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamWithPlayers
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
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

private val TEAM = TeamId(45)
private val EVENT = EventId(29)
private val ACCOUNT =
    Account(AccountId(5), Puuid("p".repeat(78)), PlayerId(7), GameName("Full Metal", "FLAME"), refreshedAt = null)
private val PLAYER = PlayerWithAccounts(PlayerId(7), PlayerName("ruuffian"), null, listOf(ACCOUNT))
private val ROSTER = TeamWithPlayers(TEAM, TeamName("Tree Gang"), null, EVENT, listOf(PLAYER), captainId = null)

private fun ApplicationTestBuilder.serve(
    service: ITeamService,
    principal: ApiPrincipal = ADMIN_PRINCIPAL,
) {
    install(Resources)
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        authenticatedRouting(principal) { teamRoutesV1(service, mockk()) }
    }
}

private suspend fun ApplicationTestBuilder.addPlayer(body: String) =
    client.post("/team/45/players") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

private suspend fun ApplicationTestBuilder.setCaptain(body: String) =
    client.patch("/team/45/captain") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

class TeamRosterRouteTest :
    StringSpec({
        "the roster endpoints pass the event through" {
            val service = mockk<ITeamService>()
            every { service.getTeamWithPlayers(TEAM, EVENT) } returns ROSTER
            every { service.addPlayerToTeam(PLAYER.id, TEAM, EVENT) } returns ROSTER
            every { service.removePlayerFromTeam(PLAYER.id, TEAM, EVENT) } returns ROSTER.copy(players = emptyList())

            testApplication {
                serve(service)
                val roster = client.get("/team/45/players?eventId=29").bodyAsText()
                roster shouldContain "\"eventId\":29"
                roster shouldContain "\"name\":\"Full Metal\""
                roster shouldContain "\"tag\":\"FLAME\""
                roster shouldContain "\"refreshedAt\":null"
                roster shouldContain "\"isCaptain\":false"
                roster shouldNotContain ACCOUNT.puuid.value
                addPlayer("""{"playerId":7,"eventId":29}""").status shouldBe HttpStatusCode.OK
                client.delete("/team/45/players/7?eventId=29").bodyAsText() shouldContain "\"players\":[]"
            }
            verify(exactly = 1) { service.addPlayerToTeam(PLAYER.id, TEAM, EVENT) }
        }

        "creating a team passes its logo and event through" {
            val service = mockk<ITeamService>()
            val newTeam = NewTeam(ROSTER.name, "logo.png", EVENT)
            every { service.createTeam(newTeam) } returns Team(TEAM, ROSTER.name, "logo.png")

            testApplication {
                serve(service)
                val response =
                    client.post("/team") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"name":"Tree Gang","logo":"logo.png","eventId":29}""")
                    }
                response.status shouldBe HttpStatusCode.Created
                response.bodyAsText() shouldContain "\"logo\":\"logo.png\""
            }
        }

        "setting the captain marks them on the returned roster" {
            val service = mockk<ITeamService>()
            every { service.setCaptain(PLAYER.id, TEAM, EVENT) } returns ROSTER.copy(captainId = PLAYER.id)
            every { service.setCaptain(PlayerId(8), TEAM, EVENT) } throws NoSuchElementException("Not on the roster")

            testApplication {
                serve(service)
                val response = setCaptain("""{"playerId":7,"eventId":29}""")
                response.status shouldBe HttpStatusCode.OK
                response.bodyAsText() shouldContain "\"isCaptain\":true"
                setCaptain("""{"playerId":8,"eventId":29}""").status shouldBe HttpStatusCode.NotFound
            }
        }

        "setting the captain needs teams:write" {
            testApplication {
                serve(mockk(), KeyPrincipal(1, "app", Scope.READS, 60, false))
                setCaptain("""{"playerId":7,"eventId":29}""").status shouldBe HttpStatusCode.Forbidden
            }
        }

        "removing the captain is a 409 with its reason" {
            val service = mockk<ITeamService>()
            every { service.removePlayerFromTeam(PLAYER.id, TEAM, EVENT) } throws
                ConflictException("Captain", "CAPTAIN_REQUIRES_REPLACEMENT")

            testApplication {
                serve(service)
                val response = client.delete("/team/45/players/7?eventId=29")
                response.status shouldBe HttpStatusCode.Conflict
                response.bodyAsText() shouldContain "\"reason\":\"CAPTAIN_REQUIRES_REPLACEMENT\""
            }
        }

        "the event is required" {
            testApplication {
                serve(mockk())
                client.get("/team/45/players").status shouldBe HttpStatusCode.BadRequest
                addPlayer("""{"playerId":7}""").status shouldBe HttpStatusCode.BadRequest
                setCaptain("""{"playerId":7}""").status shouldBe HttpStatusCode.BadRequest
                client.delete("/team/45/players/7").status shouldBe HttpStatusCode.BadRequest
            }
        }
    })
