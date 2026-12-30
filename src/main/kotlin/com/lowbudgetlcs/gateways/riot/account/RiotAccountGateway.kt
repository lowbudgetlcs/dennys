package com.lowbudgetlcs.gateways.riot.account

import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.gateways.riot.RiotApiException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class RiotAccountGateway(
    private val client: HttpClient,
    private val apiKey: String,
    baseUrl: String = "https://americas.api.riotgames.com",
) : IRiotAccountGateway {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)
    private val accountsUrl = URLBuilder(baseUrl).appendPathSegments("riot", "account", "v1", "accounts").build()

    override suspend fun getByPuuid(puuid: Puuid): RiotAccount {
        val response = fetchAccount("by-puuid", puuid.value)
        val account = response.readAccount()
        if (account.riotPuuid != puuid) {
            throw RiotApiException("Riot returned a different PUUID.", response.status.value)
        }
        return account
    }

    override suspend fun getByGameName(gameName: GameName): RiotAccount {
        val response = fetchAccount("by-riot-id", gameName.name, gameName.tag)
        if (response.status == HttpStatusCode.BadRequest) {
            throw IllegalArgumentException("Invalid Riot account identifier")
        }
        return response.readAccount()
    }

    private suspend fun fetchAccount(vararg path: String): HttpResponse {
        val url = URLBuilder(accountsUrl).appendPathSegments(*path, encodeSlash = true).build()
        return client.get(url) { header("X-Riot-Token", apiKey) }
    }

    private suspend fun HttpResponse.readAccount(): RiotAccount =
        when (status) {
            HttpStatusCode.OK ->
                try {
                    body<RiotAccountDto>().toRiotAccount()
                } catch (e: IllegalArgumentException) {
                    throw RiotApiException("Invalid Riot account response.", status.value, e)
                }
            HttpStatusCode.NotFound -> throw NoSuchElementException("Riot account not found")
            else -> {
                logger.warn("Failed to fetch Riot account: $status")
                throw RiotApiException("Unexpected Riot API error: $status", status.value)
            }
        }
}
