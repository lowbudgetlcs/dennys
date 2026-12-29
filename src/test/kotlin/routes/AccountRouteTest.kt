package routes

import com.lowbudgetlcs.api.routes.v1.account.accountRoutesV1
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.account.IAccountRepository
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

private fun ApplicationTestBuilder.serveAccounts(
    accounts: IAccountRepository,
    riot: IRiotAccountGateway,
) {
    install(Resources)
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        authenticatedRouting(ADMIN_PRINCIPAL) { accountRoutesV1(AccountService(accounts, riot)) }
    }
}

private suspend fun ApplicationTestBuilder.createAccount(body: String) =
    client.post("/account") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

class AccountRouteTest :
    StringSpec({
        "creation returns a flat account without the resolved PUUID and rejects duplicates" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Full Metal", "FLAME")
            coEvery { riot.getAccount(gameName) } returns RiotAccount(puuid)
            val account = Account(AccountId(1), puuid, null, gameName)
            every { accounts.getAccountByPuuid(puuid) } returns null andThen account
            every { accounts.insert(NewAccount("Full Metal", "FLAME"), puuid) } returns account

            testApplication {
                serveAccounts(accounts, riot)
                val body = """{"name":"Full Metal","tag":"FLAME"}"""
                val created = createAccount(body)
                created.status shouldBe HttpStatusCode.Created
                Json.parseToJsonElement(created.bodyAsText()) shouldBe
                    Json.parseToJsonElement("""{"id":1,"name":"Full Metal","tag":"FLAME","playerId":null}""")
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
