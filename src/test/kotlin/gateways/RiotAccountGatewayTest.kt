package gateways

import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.gateways.riot.RiotApiException
import com.lowbudgetlcs.gateways.riot.account.RiotAccountGateway
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** The account from the production report that returned 422 for a PUUID Riot itself accepts. */
private const val FULL_METAL_PUUID = "wtATP4ScufpCsr8o7FaDd2wQu5u3dZjPWLiU-W0dJ41EVO_JuSrDDBV680ygdBARc7H7GARUTtJjeA"

private val ACCOUNT_PAYLOAD =
    """
    {
      "puuid": "$FULL_METAL_PUUID",
      "gameName": "Full Metal",
      "tagLine": "FLAME"
    }
    """.trimIndent()

private fun gatewayOf(engine: MockEngine) =
    RiotAccountGateway(
        client =
            HttpClient(engine) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            },
        apiKey = "test-key",
    )

/** Records the single request the gateway makes so its URL can be asserted on. */
private class Recorder {
    var request: HttpRequestData? = null

    fun ok(payload: String = ACCOUNT_PAYLOAD) =
        MockEngine { req ->
            request = req
            respond(
                payload,
                HttpStatusCode.OK,
                headersOf("Content-Type", ContentType.Application.Json.toString()),
            )
        }

    val url: String get() = request?.url?.toString() ?: error("no request was made")
}

class RiotAccountGatewayTest :
    StringSpec({
        "a Riot ID lookup encodes name and tag as separate path segments" {
            val recorder = Recorder()
            val account = gatewayOf(recorder.ok()).getByGameName(GameName("Full Metal", "A/B"))

            recorder.url shouldBe
                "https://americas.api.riotgames.com/riot/account/v1/accounts/by-riot-id/Full%20Metal/A%2FB"
            account.riotPuuid shouldBe Puuid(FULL_METAL_PUUID)
        }

        "a PUUID lookup sends the bare value to the by-puuid endpoint" {
            val recorder = Recorder()

            gatewayOf(recorder.ok()).getByPuuid(Puuid(FULL_METAL_PUUID))

            recorder.url shouldBe
                "https://americas.api.riotgames.com/riot/account/v1/accounts/by-puuid/$FULL_METAL_PUUID"
        }

        "a malformed PUUID from Riot is an upstream error" {
            val gateway = gatewayOf(Recorder().ok(ACCOUNT_PAYLOAD.replace(FULL_METAL_PUUID, "invalid")))
            val error = shouldThrow<RiotApiException> { gateway.getByGameName(GameName("Full Metal", "FLAME")) }
            error.status shouldBe 200
        }

        "the API key is sent as X-Riot-Token" {
            val recorder = Recorder()

            gatewayOf(recorder.ok()).getByPuuid(Puuid(FULL_METAL_PUUID))

            recorder.request?.headers?.get("X-Riot-Token") shouldBe "test-key"
        }

        "a 200 maps the payload onto the domain account" {
            val gateway = gatewayOf(Recorder().ok())

            val account = gateway.getByPuuid(Puuid(FULL_METAL_PUUID))
            account.riotPuuid shouldBe Puuid(FULL_METAL_PUUID)
            account.gameName shouldBe GameName("Full Metal", "FLAME")
        }

        "both account lookups reject incomplete names and tags even when Riot responds with 200" {
            val payloads =
                listOf(
                    """{"puuid":"$FULL_METAL_PUUID","tagLine":"NA1"}""",
                    """{"puuid":"$FULL_METAL_PUUID","gameName":"After"}""",
                    ACCOUNT_PAYLOAD.replace("Full Metal", " "),
                    ACCOUNT_PAYLOAD.replace("FLAME", ""),
                )
            for (payload in payloads) {
                val gateway = gatewayOf(Recorder().ok(payload))
                val error = shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }
                error.status shouldBe 200
                error.retryable shouldBe false
                shouldThrow<RiotApiException> { gateway.getByGameName(GameName("Full Metal", "FLAME")) }
            }
        }

        "a PUUID lookup rejects a mismatched account" {
            val gateway = gatewayOf(Recorder().ok(ACCOUNT_PAYLOAD.replace(FULL_METAL_PUUID, "p".repeat(78))))
            val error = shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }
            error.status shouldBe 200
            error.retryable shouldBe false
        }

        "a 400 for a stored PUUID is a non-retryable upstream failure" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.BadRequest) })

            val error = shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }
            error.status shouldBe 400
            error.retryable shouldBe false
        }

        "a 400 for a submitted game name is an invalid account identifier" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.BadRequest) })

            val ex = shouldThrow<IllegalArgumentException> { gateway.getByGameName(GameName("Full Metal", "FLAME")) }

            ex.message.toString() shouldContain "Invalid Riot account identifier"
        }

        "a 404 is a missing account, distinct from a malformed one" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.NotFound) })

            shouldThrow<NoSuchElementException> { gateway.getByGameName(GameName("Full Metal", "FLAME")) }
        }

        "a 403 is a Riot API failure, not the caller's fault" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.Forbidden) })

            val ex = shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }

            ex.status shouldBe 403
            ex.retryable shouldBe false
        }

        "a 429 is reported as retryable" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.TooManyRequests) })

            shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }.retryable shouldBe true
        }

        "a 500 is reported as retryable" {
            val gateway = gatewayOf(MockEngine { respondError(HttpStatusCode.InternalServerError) })

            shouldThrow<RiotApiException> { gateway.getByPuuid(Puuid(FULL_METAL_PUUID)) }.retryable shouldBe true
        }
    })
