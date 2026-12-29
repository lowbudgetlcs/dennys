package routes

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.routes.v1.account.accountRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.gateways.riot.RiotApiException
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.serializers.InstantSerializer
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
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
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import java.time.Instant

private fun ApplicationTestBuilder.serveAccounts(
    accounts: IAccountRepository,
    riot: IRiotAccountGateway,
    principal: ApiPrincipal = ADMIN_PRINCIPAL,
) {
    install(Resources)
    install(ContentNegotiation) {
        json(Json { serializersModule = SerializersModule { contextual(Instant::class, InstantSerializer) } })
    }
    application {
        setupStatusPages()
        authenticatedRouting(principal) { accountRoutesV1(AccountService(accounts, riot)) }
    }
}

private suspend fun ApplicationTestBuilder.createAccount(body: String) =
    client.post("/account") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

class AccountRouteTest :
    StringSpec({
        "refresh uses the stored PUUID and returns only public account fields" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val account = Account(AccountId(5), Puuid("p".repeat(78)), PlayerId(7), GameName("Before", "OLD"), null)
            val gameName = GameName("After", "NEW")
            val updated = account.copy(gameName = gameName, refreshedAt = Instant.parse("2026-12-28T19:00:00Z"))
            every { accounts.getById(account.id) } returns account andThen updated
            coEvery { riot.getAccount(account.puuid.value) } returns RiotAccount(account.puuid, gameName)
            every { accounts.updateGameName(account.id, gameName) } returns updated

            testApplication {
                serveAccounts(accounts, riot)
                val response = client.post("/account/5/refresh")
                response.status shouldBe HttpStatusCode.OK
                Json.parseToJsonElement(response.bodyAsText()) shouldBe
                    Json.parseToJsonElement(
                        """{"id":5,"name":"After","tag":"NEW","playerId":7,"refreshedAt":"2026-12-28T19:00:00Z"}""",
                    )
                client.post("/account/5/refresh").status shouldBe HttpStatusCode.OK
            }
        }

        "refresh distinguishes missing accounts, incomplete Riot data and temporary failures" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val account = Account(AccountId(5), Puuid("p".repeat(78)), null, null, null)
            every { accounts.getById(account.id) } returns account
            every { accounts.getById(AccountId(6)) } returns null
            coEvery { riot.getAccount(account.puuid.value) } throws NoSuchElementException("Riot account not found")

            testApplication {
                serveAccounts(accounts, riot)
                client.post("/account/6/refresh").status shouldBe HttpStatusCode.NotFound
                client.post("/account/5/refresh").status shouldBe HttpStatusCode.NotFound
                coEvery { riot.getAccount(account.puuid.value) } throws RiotApiException("Incomplete Riot account", 200)
                client.post("/account/5/refresh").status shouldBe HttpStatusCode.BadGateway
                coEvery { riot.getAccount(account.puuid.value) } throws RiotApiException("Unavailable", 503)
                client.post("/account/5/refresh").status shouldBe HttpStatusCode.ServiceUnavailable
            }
        }

        "a read-only key cannot refresh an account" {
            testApplication {
                serveAccounts(mockk(), mockk(), KeyPrincipal(1, "app", Scope.READS, 60, false))
                client.post("/account/5/refresh").status shouldBe HttpStatusCode.Forbidden
            }
        }

        "creation returns a flat account without the resolved PUUID and rejects duplicates" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Full Metal", "FLAME")
            coEvery { riot.getAccount(gameName) } returns RiotAccount(puuid)
            val account = Account(AccountId(1), puuid, null, gameName, refreshedAt = null)
            every { accounts.getAccountByPuuid(puuid) } returns null andThen account
            every { accounts.insert(NewAccount("Full Metal", "FLAME"), puuid) } returns account

            testApplication {
                serveAccounts(accounts, riot)
                val body = """{"name":"Full Metal","tag":"FLAME"}"""
                val created = createAccount(body)
                created.status shouldBe HttpStatusCode.Created
                Json.parseToJsonElement(created.bodyAsText()) shouldBe
                    Json.parseToJsonElement(
                        """{"id":1,"name":"Full Metal","tag":"FLAME","playerId":null,"refreshedAt":null}""",
                    )
                createAccount(body).status shouldBe HttpStatusCode.Conflict
            }
        }

        "creation rejects legacy, incomplete and blank inputs" {
            testApplication {
                serveAccounts(mockk(), mockk())
                createAccount("""{"riotPuuid":"${"p".repeat(78)}"}""").status shouldBe HttpStatusCode.BadRequest
                createAccount("""{"name":"Full Metal"}""").status shouldBe HttpStatusCode.BadRequest
                createAccount("""{"tag":"FLAME"}""").status shouldBe HttpStatusCode.BadRequest
                createAccount("""{"name":null,"tag":"FLAME"}""").status shouldBe HttpStatusCode.BadRequest
                createAccount("""{"name":"Full Metal","tag":null}""").status shouldBe HttpStatusCode.BadRequest
                createAccount("""{"name":" ","tag":"FLAME"}""").status shouldBe HttpStatusCode.UnprocessableEntity
                createAccount("""{"name":"Full Metal","tag":""}""").status shouldBe HttpStatusCode.UnprocessableEntity
            }
        }
    })
