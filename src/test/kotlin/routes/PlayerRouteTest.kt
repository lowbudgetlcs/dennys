package routes

import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.routes.v1.player.playerRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.toDiscordId
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.toPlayerWithAccounts
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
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

private const val SNOWFLAKE = "1094302752802361584"
private val PLAYER = Player(7.toPlayerId(), "ruuffian".toPlayerName(), SNOWFLAKE.toDiscordId())

private fun ApplicationTestBuilder.serve(
    service: IPlayerService,
    principal: UserPrincipal = ADMIN_PRINCIPAL,
) {
    install(Resources)
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        authenticatedRouting(principal) { playerRoutesV1(service, mockk()) }
    }
}

private suspend fun ApplicationTestBuilder.patchPlayer(body: String) =
    client.patch("/player/7") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

private suspend fun ApplicationTestBuilder.createPlayer(body: String) =
    client.post("/player") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

class PlayerRouteTest :
    StringSpec({
        "POST /player takes and returns the Discord id as a string" {
            val service = mockk<IPlayerService>()
            every { service.createPlayer(NewPlayer(PLAYER.name, PLAYER.discordId)) } returns PLAYER

            testApplication {
                serve(service)
                val response = createPlayer("""{"name":"ruuffian","discordId":"$SNOWFLAKE"}""")
                response.status shouldBe HttpStatusCode.Created
                response.bodyAsText() shouldContain "\"discordId\":\"$SNOWFLAKE\""
            }
        }

        "POST /player without a Discord id creates an unlinked player" {
            val service = mockk<IPlayerService>()
            every { service.createPlayer(NewPlayer(PLAYER.name)) } returns PLAYER.copy(discordId = null)

            testApplication {
                serve(service)
                val response = createPlayer("""{"name":"ruuffian"}""")
                response.status shouldBe HttpStatusCode.Created
                response.bodyAsText() shouldContain "\"discordId\":null"
            }
        }

        "POST /player with a malformed Discord id is a 422" {
            val service = mockk<IPlayerService>()
            testApplication {
                serve(service)
                createPlayer("""{"name":"ruuffian","discordId":"abc"}""").status shouldBe
                    HttpStatusCode.UnprocessableEntity
            }
        }

        "GET /player passes the name filter, or none" {
            val service = mockk<IPlayerService>()
            every { service.getAllPlayersWithAccounts("full metal") } returns emptyList()
            every { service.getAllPlayersWithAccounts(null) } returns listOf(PLAYER.toPlayerWithAccounts(emptyList()))

            testApplication {
                serve(service)
                client.get("/player?name=full%20metal").bodyAsText() shouldBe "[]"
                client.get("/player").bodyAsText() shouldContain "ruuffian"
            }
        }

        "PATCH /player/{id} keeps an omitted Discord id, clears a null one and sets a given one" {
            val service = mockk<IPlayerService>()
            every { service.patchPlayer(PLAYER.id, any()) } returns PLAYER
            every { service.getPlayerWithAccounts(PLAYER.id) } returns PLAYER.toPlayerWithAccounts(emptyList())

            testApplication {
                serve(service)
                patchPlayer("""{"name":"renamed"}""").status shouldBe HttpStatusCode.OK
                patchPlayer("""{"discordId":null}""").status shouldBe HttpStatusCode.OK
                patchPlayer("""{"discordId":"$SNOWFLAKE"}""").bodyAsText() shouldContain
                    "\"discordId\":\"$SNOWFLAKE\""
            }
            verify { service.patchPlayer(PLAYER.id, PlayerUpdate(name = "renamed".toPlayerName())) }
            verify { service.patchPlayer(PLAYER.id, PlayerUpdate(discordId = PatchField.Value(null))) }
            verify { service.patchPlayer(PLAYER.id, PlayerUpdate(discordId = PatchField.Value(PLAYER.discordId))) }
        }
    })
