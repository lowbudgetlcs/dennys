package com.lowbudgetlcs.domain.team.models

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName

// Type Extensions
fun Int.toTeamId(): TeamId = TeamId(this)

fun String.toTeamName(): TeamName = TeamName(this)

// Class Extensions
fun Team.toTeamWithPlayers(
    eventId: EventId,
    players: List<PlayerWithAccounts>,
    captainId: PlayerId?,
): TeamWithPlayers =
    TeamWithPlayers(
        id = this.id,
        name = this.name,
        logo = this.logo,
        eventId = eventId,
        players = players,
        captainId = captainId,
    )

fun Team.patch(update: TeamUpdate): Team =
    copy(
        name = update.name ?: this.name,
        logo =
            when (update.logo) {
                PatchField.Unset -> this.logo
                is PatchField.Value -> update.logo.value
            },
    )

fun NewTeam.toTeam(id: TeamId): Team =
    Team(
        id = id,
        name = name,
        logo = logo,
    )

// Filters
fun List<Team>.filterByString(query: TeamQuery?): List<Team> =
    this.filter { if (query?.name == null) true else it.name.contains(query.name) }
