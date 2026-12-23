package com.lowbudgetlcs.repositories.team

import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.patch
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.storage.tables.references.PLAYERS_TO_TEAM
import org.jooq.storage.tables.references.RIOT_ACCOUNTS
import org.jooq.storage.tables.references.TEAMS
import org.jooq.storage.tables.references.TEAM_EVENTS
import org.jooq.storage.tables.references.TEAM_TO_SERIES

class TeamRepository(
    private val dsl: DSLContext,
) : ITeamRepository {
    override fun getAll(): List<Team> = selectTeams().fetch().mapNotNull(::rowToTeam)

    override fun getById(id: TeamId): Team? = selectTeams().where(TEAMS.ID.eq(id.value)).fetchOne(::rowToTeam)

    override fun getByEventId(id: EventId): List<Team> =
        selectTeams()
            .join(TEAM_EVENTS)
            .on(TEAM_EVENTS.TEAM_ID.eq(TEAMS.ID))
            .where(TEAM_EVENTS.EVENT_ID.eq(id.value))
            .fetch()
            .mapNotNull(::rowToTeam)

    override fun getByPlayerId(id: PlayerId): List<Team> =
        selectTeams()
            .where(
                TEAMS.ID.`in`(
                    dsl
                        .select(PLAYERS_TO_TEAM.TEAM_ID)
                        .from(PLAYERS_TO_TEAM)
                        .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(id.value)),
                ),
            ).fetch()
            .mapNotNull(::rowToTeam)

    override fun getBySeriesId(seriesId: SeriesId): List<Team> =
        dsl
            .select(TEAMS.ID, TEAMS.NAME, TEAMS.LOGO)
            .from(TEAMS.innerJoin(TEAM_TO_SERIES).on(TEAMS.ID.eq(TEAM_TO_SERIES.TEAM_ID)))
            .where(TEAM_TO_SERIES.SERIES_ID.eq(seriesId.value))
            .fetch()
            .mapNotNull(::rowToTeam)

    override fun getTeamIdsByPuuids(puuids: List<Puuid>): List<TeamId> {
        if (puuids.isEmpty()) return emptyList()
        return dsl
            .select(PLAYERS_TO_TEAM.TEAM_ID)
            .from(RIOT_ACCOUNTS)
            .innerJoin(PLAYERS_TO_TEAM)
            .on(RIOT_ACCOUNTS.PLAYER_ID.eq(PLAYERS_TO_TEAM.PLAYER_ID))
            .where(RIOT_ACCOUNTS.RIOT_PUUID.`in`(puuids.map { it.value }))
            .fetch()
            .mapNotNull { it[PLAYERS_TO_TEAM.TEAM_ID]?.toTeamId() }
    }

    override fun getByName(name: TeamName): Team? =
        selectTeams().where(DSL.lower(TEAMS.NAME).eq(DSL.lower(name.value))).fetchOne(::rowToTeam)

    override fun insert(newTeam: NewTeam): Team? {
        val insertedId =
            dsl
                .insertInto(TEAMS)
                .set(TEAMS.NAME, newTeam.name.value)
                .returning(TEAMS.ID)
                .fetchOne()
                ?.get(TEAMS.ID)

        return insertedId?.toTeamId()?.let(::getById)
    }

    override fun update(
        team: Team,
        update: TeamUpdate,
    ): Team? {
        val patch = team.patch(update)
        val updatedId =
            dsl
                .update(TEAMS)
                .set(TEAMS.NAME, patch.name.value)
                .set(TEAMS.LOGO, patch.logo)
                .where(TEAMS.ID.eq(team.id.value))
                .returning(TEAMS.ID)
                .fetchOne()
                ?.get(TEAMS.ID)
        return updatedId?.toTeamId()?.let(::getById)
    }

    override fun isInEvent(
        teamId: TeamId,
        eventId: EventId,
    ): Boolean =
        dsl.fetchExists(
            TEAM_EVENTS,
            TEAM_EVENTS.TEAM_ID.eq(teamId.value),
            TEAM_EVENTS.EVENT_ID.eq(eventId.value),
        )

    override fun addToEvent(
        teamId: TeamId,
        eventId: EventId,
    ) {
        dsl
            .insertInto(TEAM_EVENTS)
            .set(TEAM_EVENTS.TEAM_ID, teamId.value)
            .set(TEAM_EVENTS.EVENT_ID, eventId.value)
            .onConflictDoNothing()
            .execute()
    }

    override fun removeFromEvent(
        teamId: TeamId,
        eventId: EventId,
    ): Boolean =
        dsl
            .deleteFrom(TEAM_EVENTS)
            .where(TEAM_EVENTS.TEAM_ID.eq(teamId.value))
            .and(TEAM_EVENTS.EVENT_ID.eq(eventId.value))
            .execute() > 0

    override fun insertPlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ) {
        dsl
            .insertInto(PLAYERS_TO_TEAM)
            .set(PLAYERS_TO_TEAM.PLAYER_ID, playerId.value)
            .set(PLAYERS_TO_TEAM.TEAM_ID, teamId.value)
            .set(PLAYERS_TO_TEAM.EVENT_ID, eventId.value)
            .execute()
    }

    override fun deletePlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ): Boolean =
        dsl
            .deleteFrom(PLAYERS_TO_TEAM)
            .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(playerId.value))
            .and(PLAYERS_TO_TEAM.TEAM_ID.eq(teamId.value))
            .and(PLAYERS_TO_TEAM.EVENT_ID.eq(eventId.value))
            .execute() > 0

    // Helper functions

    private fun selectTeams() = dsl.select(TEAMS.ID, TEAMS.NAME, TEAMS.LOGO).from(TEAMS)

    private fun rowToTeam(row: Record): Team? {
        val teamId = row[TEAMS.ID]?.toTeamId() ?: return null
        val name = row[TEAMS.NAME]?.toTeamName() ?: return null
        val logo = row[TEAMS.LOGO]

        return Team(
            id = teamId,
            name = name,
            logo = logo,
        )
    }
}
