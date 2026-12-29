package com.lowbudgetlcs.gateways.riot.account

import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.toPuuid
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.gateways.riot.RiotApiException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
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

    override suspend fun getAccount(puuid: String): RiotAccount {
        val url = URLBuilder(accountsUrl).appendPathSegments("by-puuid", puuid.toPuuid().value).build()
        val response = fetchAccount(url)
        val account = response.readAccount()
        val gameName = account.gameName
        if (account.riotPuuid.value != puuid || gameName == null || gameName.name.isBlank() || gameName.tag.isBlank()) {
            throw RiotApiException("Riot did not return a valid name and tag for this account.", response.status.value)
        }
        return account
    }

    override suspend fun getAccount(gameName: GameName): RiotAccount {
        val url =
            URLBuilder(accountsUrl)
                .appendPathSegments("by-riot-id", gameName.name, gameName.tag, encodeSlash = true)
                .build()
        val response = fetchAccount(url)
        if (response.status == HttpStatusCode.BadRequest) {
            throw IllegalArgumentException("Invalid Riot account identifier")
        }
        return response.readAccount()
    }

    private suspend fun fetchAccount(url: Url): HttpResponse =
        client.get(url) {
            headers {
                append("X-Riot-Token", apiKey)
            }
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
