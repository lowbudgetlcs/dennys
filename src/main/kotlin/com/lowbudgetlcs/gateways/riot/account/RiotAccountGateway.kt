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
        return fetchAccount(url)
    }

    override suspend fun getAccount(gameName: GameName): RiotAccount {
        val url =
            URLBuilder(accountsUrl)
                .appendPathSegments("by-riot-id", gameName.name, gameName.tag, encodeSlash = true)
                .build()
        return fetchAccount(url)
    }

    private suspend fun fetchAccount(url: Url): RiotAccount {
        val response: HttpResponse =
            client.get(url) {
                headers {
                    append("X-Riot-Token", apiKey)
                }
            }

        return when (response.status) {
            HttpStatusCode.OK -> {
                logger.debug("Successfully fetched account.")
                response.body<RiotAccountDto>().toRiotAccount()
            }

            HttpStatusCode.BadRequest -> throw IllegalArgumentException("Invalid Riot account identifier")
            HttpStatusCode.NotFound -> throw NoSuchElementException("Riot account not found")
            else -> {
                logger.warn("Failed to fetch account from '$url': ${response.status}")
                throw RiotApiException("Unexpected Riot API error: ${response.status}", response.status.value)
            }
        }
    }
}
