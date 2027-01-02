package com.lowbudgetlcs.api.dto.teams

import com.lowbudgetlcs.api.dto.UNSET_PATCH_FIELD
import com.lowbudgetlcs.api.dto.accounts.toDto
import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamQuery
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.TeamWithPlayers
import com.lowbudgetlcs.domain.team.models.toTeamName

fun NewTeamDto.toNewTeam(): NewTeam =
    NewTeam(
        name = name.toTeamName(),
        logo = logo,
        eventId = eventId?.toEventId(),
    )

fun TeamFilterParams.toQuery(): TeamQuery =
    TeamQuery(
        name = name,
    )

fun Team.toDto(): TeamDto =
    TeamDto(
        id = id.value,
        name = name.value,
        logo = logo,
    )

fun TeamWithPlayers.toDto(): TeamWithPlayersDto =
    TeamWithPlayersDto(
        id = id.value,
        name = name.value,
        logo = logo,
        eventId = eventId.value,
        players = players.map { it.toRosterPlayerDto(isCaptain = it.id == captainId) },
    )

private fun PlayerWithAccounts.toRosterPlayerDto(isCaptain: Boolean): RosterPlayerDto =
    RosterPlayerDto(
        id = id.value,
        name = name.value,
        discordId = discordId?.value?.toString(),
        accounts = accounts.map { it.toDto() },
        isCaptain = isCaptain,
    )

fun PatchTeamDto.toTeamUpdate(): TeamUpdate =
    TeamUpdate(
        name = name?.toTeamName(),
        logo =
            when (logo) {
                UNSET_PATCH_FIELD -> {
                    PatchField.Unset
                }

                else -> PatchField.Value(logo)
            },
    )
