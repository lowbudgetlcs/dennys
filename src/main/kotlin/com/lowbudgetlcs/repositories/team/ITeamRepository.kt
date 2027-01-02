package com.lowbudgetlcs.repositories.team

import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.RosterStint
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName

interface ITeamRepository {
    fun insert(newTeam: NewTeam): Team?

    fun getAll(): List<Team>

    fun getById(id: TeamId): Team?

    fun getByEventId(id: EventId): List<Team>

    fun getByPlayerId(id: PlayerId): List<Team>

    fun getByName(name: TeamName): Team?

    /** The teams these accounts' players were rostered on in an event, including players who have since left. */
    fun getTeamIdsByPuuids(
        puuids: List<Puuid>,
        eventId: EventId,
    ): List<TeamId>

    fun update(
        team: Team,
        update: TeamUpdate,
    ): Team?

    fun isInEvent(
        teamId: TeamId,
        eventId: EventId,
    ): Boolean

    /** Does nothing if the team is already in the event. */
    fun addToEvent(
        teamId: TeamId,
        eventId: EventId,
    )

    /** @return false if the team wasn't in the event. */
    fun removeFromEvent(
        teamId: TeamId,
        eventId: EventId,
    ): Boolean

    /** Oldest first. */
    fun getStintsInSeason(
        playerId: PlayerId,
        eventId: EventId,
    ): List<RosterStint>

    fun insertPlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    )

    /** Ends the player's active stint, keeping it as history. @return false if they weren't on the roster. */
    fun endPlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ): Boolean

    fun getCaptainId(
        teamId: TeamId,
        eventId: EventId,
    ): PlayerId?

    fun setCaptain(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    )
}
