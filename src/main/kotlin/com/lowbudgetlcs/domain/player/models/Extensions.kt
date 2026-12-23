package com.lowbudgetlcs.domain.player.models

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.models.Team

// Type Extensions
fun Int.toPlayerId(): PlayerId = PlayerId(this)

fun String.toPlayerName(): PlayerName = PlayerName(this)

fun String.toDiscordId(): DiscordId {
    val id = takeIf { it.all { c -> c in '0'..'9' } }?.toLongOrNull()
    return DiscordId(requireNotNull(id) { "Discord id must be a numeric Discord user id." })
}

// Class Extensions
fun NewPlayer.toPlayer(id: PlayerId): Player =
    Player(
        id = id,
        name = name,
        discordId = discordId,
    )

fun Player.patch(update: PlayerUpdate): Player =
    copy(
        name = update.name ?: name,
        discordId =
            when (update.discordId) {
                PatchField.Unset -> discordId
                is PatchField.Value -> update.discordId.value
            },
    )

fun Player.toPlayerWithTeams(
    accounts: List<Account>,
    teams: List<Team>,
): PlayerWithTeams =
    PlayerWithTeams(
        id = id,
        name = name,
        discordId = discordId,
        accounts = accounts,
        teams = teams,
    )

fun Player.toPlayerWithAccounts(accounts: List<Account>): PlayerWithAccounts =
    PlayerWithAccounts(
        id = id,
        name = name,
        discordId = discordId,
        accounts = accounts,
    )
