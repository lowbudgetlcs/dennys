package com.lowbudgetlcs.repositories.team

import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.team.models.NewTeam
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

    fun getBySeriesId(seriesId: SeriesId): List<Team>

    fun getByName(name: TeamName): Team?

    fun getTeamIdsByPuuids(puuids: List<Puuid>): List<TeamId>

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

    fun insertPlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    )

    /** @return false if the player wasn't on the roster. */
    fun deletePlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ): Boolean
}
