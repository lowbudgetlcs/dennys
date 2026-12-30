package com.lowbudgetlcs.domain.team.models

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName

/** A team with its roster in one event. [captainId] is null until a first captain is assigned. */
data class TeamWithPlayers(
    val id: TeamId,
    val name: TeamName,
    val logo: String?,
    val eventId: EventId,
    val players: List<PlayerWithAccounts>,
    val captainId: PlayerId?,
)
