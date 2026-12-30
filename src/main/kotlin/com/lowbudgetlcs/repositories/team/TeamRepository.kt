package com.lowbudgetlcs.repositories.team

import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.RosterStint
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
import org.jooq.storage.tables.references.CAPTAIN_STINTS
import org.jooq.storage.tables.references.EVENTS
import org.jooq.storage.tables.references.PLAYERS
import org.jooq.storage.tables.references.PLAYERS_TO_TEAM
import org.jooq.storage.tables.references.RIOT_ACCOUNTS
import org.jooq.storage.tables.references.TEAMS
import org.jooq.storage.tables.references.TEAM_EVENTS

internal val TEAM_FIELDS = listOf(TEAMS.ID, TEAMS.NAME, TEAMS.LOGO)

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
                        .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(id.value))
                        .and(PLAYERS_TO_TEAM.LEFT_AT.isNull),
                ),
            ).fetch()
            .mapNotNull(::rowToTeam)

    override fun getTeamIdsByPuuids(
        puuids: List<Puuid>,
        eventId: EventId,
    ): List<TeamId> {
        if (puuids.isEmpty()) return emptyList()
        return dsl
            .selectDistinct(PLAYERS_TO_TEAM.PLAYER_ID, PLAYERS_TO_TEAM.TEAM_ID)
            .from(RIOT_ACCOUNTS)
            .innerJoin(PLAYERS_TO_TEAM)
            .on(RIOT_ACCOUNTS.PLAYER_ID.eq(PLAYERS_TO_TEAM.PLAYER_ID))
            .where(RIOT_ACCOUNTS.RIOT_PUUID.`in`(puuids.map { it.value }))
            .and(PLAYERS_TO_TEAM.EVENT_ID.eq(eventId.value))
            .fetch()
            .mapNotNull { it[PLAYERS_TO_TEAM.TEAM_ID]?.toTeamId() }
    }

    override fun getByName(name: TeamName): Team? =
        selectTeams().where(DSL.lower(TEAMS.NAME).eq(DSL.lower(name.value))).fetchOne(::rowToTeam)

    override fun insert(newTeam: NewTeam): Team? {
        val insertedId =
            dsl.transactionResult { t ->
                val tx = t.dsl()
                val id =
                    tx
                        .insertInto(TEAMS)
                        .set(TEAMS.NAME, newTeam.name.value)
                        .set(TEAMS.LOGO, newTeam.logo)
                        .returning(TEAMS.ID)
                        .fetchOne()
                        ?.get(TEAMS.ID)
                        ?.toTeamId()
                if (id != null && newTeam.eventId != null) insertTeamEvent(tx, id, newTeam.eventId)
                id
            }
        return insertedId?.let(::getById)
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
    ) = insertTeamEvent(dsl, teamId, eventId)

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
        check: (List<RosterStint>) -> Unit,
    ) {
        dsl.transaction { t ->
            val tx = t.dsl()
            tx
                .select(PLAYERS.ID)
                .from(PLAYERS)
                .where(PLAYERS.ID.eq(playerId.value))
                .forUpdate()
                .fetch()
            check(tx.selectStintsInSeason(playerId, eventId))
            tx
                .insertInto(PLAYERS_TO_TEAM)
                .set(PLAYERS_TO_TEAM.PLAYER_ID, playerId.value)
                .set(PLAYERS_TO_TEAM.TEAM_ID, teamId.value)
                .set(PLAYERS_TO_TEAM.EVENT_ID, eventId.value)
                .execute()
        }
    }

    override fun endPlayerTeamLink(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
        check: (captainId: PlayerId?) -> Unit,
    ): Boolean =
        dsl.transactionResult { t ->
            val tx = t.dsl()
            tx.lockTeamEvent(teamId, eventId)
            check(tx.selectCaptainId(teamId, eventId))
            tx
                .update(PLAYERS_TO_TEAM)
                .set(PLAYERS_TO_TEAM.LEFT_AT, clockTimestamp)
                .where(isOnRoster(teamId, eventId, playerId))
                .execute() > 0
        }

    override fun getCaptainId(
        teamId: TeamId,
        eventId: EventId,
    ): PlayerId? = dsl.selectCaptainId(teamId, eventId)

    override fun setCaptain(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ): Boolean =
        dsl.transactionResult { t ->
            val tx = t.dsl()
            tx.lockTeamEvent(teamId, eventId)
            if (!tx.fetchExists(PLAYERS_TO_TEAM, isOnRoster(teamId, eventId, playerId))) {
                return@transactionResult false
            }
            if (tx.selectCaptainId(teamId, eventId) != playerId) {
                tx
                    .update(CAPTAIN_STINTS)
                    .set(CAPTAIN_STINTS.ENDED_AT, clockTimestamp)
                    .where(isActiveCaptaincy(teamId, eventId))
                    .execute()
                tx
                    .insertInto(CAPTAIN_STINTS)
                    .set(CAPTAIN_STINTS.PLAYER_ID, playerId.value)
                    .set(CAPTAIN_STINTS.TEAM_ID, teamId.value)
                    .set(CAPTAIN_STINTS.EVENT_ID, eventId.value)
                    .execute()
            }
            true
        }

    // Helper functions

    // CURRENT_TIMESTAMP is the transaction's start, which can predate a change this transaction waited for.
    private val clockTimestamp = DSL.field("clock_timestamp()", PLAYERS_TO_TEAM.LEFT_AT.dataType)

    /** Serializes captain changes and roster removals, so the captain is always on the roster. */
    private fun DSLContext.lockTeamEvent(
        teamId: TeamId,
        eventId: EventId,
    ) {
        select(TEAM_EVENTS.TEAM_ID)
            .from(TEAM_EVENTS)
            .where(TEAM_EVENTS.TEAM_ID.eq(teamId.value))
            .and(TEAM_EVENTS.EVENT_ID.eq(eventId.value))
            .forNoKeyUpdate()
            .fetch()
    }

    private fun DSLContext.selectCaptainId(
        teamId: TeamId,
        eventId: EventId,
    ): PlayerId? =
        select(CAPTAIN_STINTS.PLAYER_ID)
            .from(CAPTAIN_STINTS)
            .where(isActiveCaptaincy(teamId, eventId))
            .fetchOne { it.value1()?.toPlayerId() }

    private fun isActiveCaptaincy(
        teamId: TeamId,
        eventId: EventId,
    ) = CAPTAIN_STINTS.TEAM_ID
        .eq(teamId.value)
        .and(CAPTAIN_STINTS.EVENT_ID.eq(eventId.value))
        .and(CAPTAIN_STINTS.ENDED_AT.isNull)

    private fun isOnRoster(
        teamId: TeamId,
        eventId: EventId,
        playerId: PlayerId,
    ) = PLAYERS_TO_TEAM.PLAYER_ID
        .eq(playerId.value)
        .and(PLAYERS_TO_TEAM.TEAM_ID.eq(teamId.value))
        .and(PLAYERS_TO_TEAM.EVENT_ID.eq(eventId.value))
        .and(PLAYERS_TO_TEAM.LEFT_AT.isNull)

    private fun insertTeamEvent(
        ctx: DSLContext,
        teamId: TeamId,
        eventId: EventId,
    ) {
        ctx
            .insertInto(TEAM_EVENTS)
            .set(TEAM_EVENTS.TEAM_ID, teamId.value)
            .set(TEAM_EVENTS.EVENT_ID, eventId.value)
            .onConflictDoNothing()
            .execute()
    }

    /** A season is an event group; an event without one is a season of its own. */
    private fun DSLContext.selectStintsInSeason(
        playerId: PlayerId,
        eventId: EventId,
    ): List<RosterStint> {
        val joined = EVENTS.`as`("joined")
        return select(PLAYERS_TO_TEAM.TEAM_ID, PLAYERS_TO_TEAM.EVENT_ID, PLAYERS_TO_TEAM.LEFT_AT)
            .from(PLAYERS_TO_TEAM)
            .join(EVENTS)
            .on(EVENTS.ID.eq(PLAYERS_TO_TEAM.EVENT_ID))
            .join(joined)
            .on(joined.ID.eq(eventId.value))
            .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(playerId.value))
            .and(EVENTS.ID.eq(joined.ID).or(EVENTS.EVENT_GROUP_ID.eq(joined.EVENT_GROUP_ID)))
            .orderBy(PLAYERS_TO_TEAM.ID)
            .fetch { RosterStint(TeamId(it.value1()!!), EventId(it.value2()!!), active = it.value3() == null) }
    }

    private fun selectTeams() = dsl.select(TEAM_FIELDS).from(TEAMS)
}

internal fun rowToTeam(row: Record): Team? {
    val teamId = row[TEAMS.ID]?.toTeamId() ?: return null
    val name = row[TEAMS.NAME]?.toTeamName() ?: return null
    val logo = row[TEAMS.LOGO]

    return Team(
        id = teamId,
        name = name,
        logo = logo,
    )
}
