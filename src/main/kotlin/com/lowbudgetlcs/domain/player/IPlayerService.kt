package com.lowbudgetlcs.domain.player

import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.PlayerWithTeams
import com.lowbudgetlcs.domain.player.models.types.PlayerId

interface IPlayerService {
    fun getAllPlayers(): List<Player>

    fun getPlayer(id: PlayerId): Player

    /** Every player with their linked accounts attached, or only those whose name contains [name], ignoring case. */
    fun getAllPlayersWithAccounts(name: String? = null): List<PlayerWithAccounts>

    /** A single player with their linked accounts attached. */
    fun getPlayerWithAccounts(id: PlayerId): PlayerWithAccounts

    fun getPlayerWithTeams(id: PlayerId): PlayerWithTeams

    fun createPlayer(player: NewPlayer): Player

    fun patchPlayer(
        playerId: PlayerId,
        update: PlayerUpdate,
    ): Player

    fun linkAccountToPlayer(
        playerId: PlayerId,
        accountId: AccountId,
    ): Player

    fun unlinkAccountFromPlayer(
        playerId: PlayerId,
        accountId: AccountId,
    ): Player
}
