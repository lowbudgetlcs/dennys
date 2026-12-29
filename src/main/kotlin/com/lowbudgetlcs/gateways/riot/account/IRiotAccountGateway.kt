package com.lowbudgetlcs.gateways.riot.account

import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.gateways.riot.RiotApiException

interface IRiotAccountGateway {
    /**
     * Returns the Riot account for the given PUUID.
     *
     * @throws IllegalArgumentException if the PUUID is malformed or Riot rejects it (400)
     * @throws NoSuchElementException if Riot has no account for the PUUID (404)
     * @throws RiotApiException for other Riot API failures
     */
    suspend fun getAccount(puuid: String): RiotAccount

    /**
     * Returns the Riot account for the given game name and tag.
     *
     * @throws IllegalArgumentException if Riot rejects the game name or tag (400)
     * @throws NoSuchElementException if Riot has no account for the game name and tag (404)
     * @throws RiotApiException for other Riot API failures
     */
    suspend fun getAccount(gameName: GameName): RiotAccount
}
