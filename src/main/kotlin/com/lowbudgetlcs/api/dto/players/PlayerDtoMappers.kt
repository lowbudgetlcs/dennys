package com.lowbudgetlcs.api.dto.players

import com.lowbudgetlcs.api.dto.UNSET_PATCH_FIELD
import com.lowbudgetlcs.api.dto.accounts.toDto
import com.lowbudgetlcs.api.dto.teams.toDto
import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.PlayerWithTeams
import com.lowbudgetlcs.domain.player.models.toDiscordId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PlayerName

fun NewPlayerDto.toNewPlayer(): NewPlayer =
    NewPlayer(
        name = PlayerName(name),
        discordId = discordId?.toDiscordId(),
    )

fun PatchPlayerDto.toPlayerUpdate(): PlayerUpdate =
    PlayerUpdate(
        name = name?.toPlayerName(),
        discordId =
            when (discordId) {
                UNSET_PATCH_FIELD -> PatchField.Unset
                else -> PatchField.Value(discordId?.toDiscordId())
            },
    )

// Reports no accounts because it has no way to know them. Correct for a freshly created player, but
// it is also how players embedded in team responses are rendered, where accounts are silently
// dropped — see the follow-up issue referenced in the PR.
fun Player.toDto(): PlayerDto =
    PlayerDto(
        id = id.value,
        name = name.value,
        discordId = discordId?.value?.toString(),
        accounts = listOf(),
    )

fun PlayerWithAccounts.toDto(): PlayerDto =
    PlayerDto(
        id = id.value,
        name = name.value,
        discordId = discordId?.value?.toString(),
        accounts = accounts.map { it.toDto() },
    )

fun PlayerWithTeams.toDto(): PlayerWithTeamsDto =
    PlayerWithTeamsDto(
        id = id.value,
        name = name.value,
        discordId = discordId?.value?.toString(),
        accounts = accounts.map { it.toDto() },
        teams = teams.map { it.toDto() },
    )
