package com.lowbudgetlcs.repositories.account

import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.player.models.types.PlayerId

interface IAccountRepository {
    fun getAll(): List<Account>

    fun getById(accountId: AccountId): Account?

    fun getAccountByPuuid(puuid: Puuid): Account?

    /** Every account linked to [playerId], empty when the player has none. */
    fun getByPlayerId(playerId: PlayerId): List<Account>

    /** Every account linked to any of [playerIds], in one query. */
    fun getByPlayerIds(playerIds: List<PlayerId>): List<Account>

    /** Returns null if the PUUID already exists. */
    fun insert(
        newAccount: NewAccount,
        puuid: Puuid,
    ): Account?

    fun updateGameName(
        accountId: AccountId,
        gameName: GameName,
    ): Account?

    fun updatePlayerId(
        accountId: AccountId,
        playerId: PlayerId?,
    ): Account?
}
