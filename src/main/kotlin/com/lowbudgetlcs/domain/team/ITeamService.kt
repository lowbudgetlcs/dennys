package com.lowbudgetlcs.domain.team

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamQuery
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.TeamWithPlayers
import com.lowbudgetlcs.domain.team.models.types.TeamId

interface ITeamService {
    fun getAllTeams(query: TeamQuery? = null): List<Team>

    fun getTeam(id: TeamId): Team

    fun createTeam(team: NewTeam): Team

    fun patchTeam(
        teamId: TeamId,
        patch: TeamUpdate,
    ): Team

    /** The team with its roster in one event. */
    fun getTeamWithPlayers(
        id: TeamId,
        eventId: EventId,
    ): TeamWithPlayers

    fun addPlayerToTeam(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers

    /** @throws ConflictException with reason `CAPTAIN_REQUIRES_REPLACEMENT` if the player is the captain. */
    fun removePlayerFromTeam(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers

    /** Assigns the team's captain in one event, replacing any current one. The player must be on that roster. */
    fun setCaptain(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers
}
