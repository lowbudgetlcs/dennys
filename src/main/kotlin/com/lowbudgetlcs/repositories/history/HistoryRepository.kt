package com.lowbudgetlcs.repositories.history

import com.lowbudgetlcs.domain.history.models.CaptainStint
import com.lowbudgetlcs.domain.history.models.PlayedGame
import com.lowbudgetlcs.domain.history.models.PlayedSeries
import com.lowbudgetlcs.domain.history.models.RosterMember
import com.lowbudgetlcs.domain.history.models.TeamSeason
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.repositories.event.EVENT_FIELDS
import com.lowbudgetlcs.repositories.event.rowToEvent
import com.lowbudgetlcs.repositories.eventgroup.rowToEventGroup
import com.lowbudgetlcs.repositories.game.GAME_FIELDS
import com.lowbudgetlcs.repositories.game.rowToGame
import com.lowbudgetlcs.repositories.series.SERIES_FIELDS
import com.lowbudgetlcs.repositories.series.rowToSeries
import com.lowbudgetlcs.repositories.team.TEAM_FIELDS
import com.lowbudgetlcs.repositories.team.rowToTeam
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.Record2
import org.jooq.Select
import org.jooq.impl.DSL.condition
import org.jooq.impl.DSL.exists
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.lateral
import org.jooq.impl.DSL.multiset
import org.jooq.impl.DSL.row
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.selectOne
import org.jooq.storage.tables.references.CAPTAIN_STINTS
import org.jooq.storage.tables.references.EVENTS
import org.jooq.storage.tables.references.EVENT_GROUPS
import org.jooq.storage.tables.references.GAMES
import org.jooq.storage.tables.references.GAME_RESULTS
import org.jooq.storage.tables.references.PLAYERS
import org.jooq.storage.tables.references.PLAYERS_TO_TEAM
import org.jooq.storage.tables.references.PLAYER_GAME_STATS_V1
import org.jooq.storage.tables.references.RIOT_ACCOUNTS
import org.jooq.storage.tables.references.RIOT_MATCH_DATA
import org.jooq.storage.tables.references.SERIES
import org.jooq.storage.tables.references.SERIES_RESULTS
import org.jooq.storage.tables.references.TEAMS
import org.jooq.storage.tables.references.TEAM_EVENTS
import org.jooq.storage.tables.references.TEAM_TO_SERIES

class HistoryRepository(
    private val dsl: DSLContext,
) : IHistoryRepository {
    override fun getByTeam(id: TeamId): List<TeamSeason> =
        getSeasons(
            select(TEAM_EVENTS.TEAM_ID, TEAM_EVENTS.EVENT_ID)
                .from(TEAM_EVENTS)
                .where(TEAM_EVENTS.TEAM_ID.eq(id.value)),
        )

    override fun getByPlayer(id: PlayerId): List<TeamSeason> =
        getSeasons(
            select(PLAYERS_TO_TEAM.TEAM_ID, PLAYERS_TO_TEAM.EVENT_ID)
                .from(PLAYERS_TO_TEAM)
                .where(PLAYERS_TO_TEAM.PLAYER_ID.eq(id.value))
                .union(
                    selectTeamsPlayedFor(id),
                ),
        )

    /**
     * Finds the player's games through the index on each match's participants, then opens only those matches. The
     * lateral `OFFSET 0` keeps Postgres from flattening the view and parsing every stored match instead.
     */
    private fun selectTeamsPlayedFor(id: PlayerId): Select<Record2<Int?, Int?>> {
        val inMatch =
            condition(
                "{0}->'metadata'->'participants' @> jsonb_build_array({1})",
                RIOT_MATCH_DATA.MATCH,
                RIOT_ACCOUNTS.RIOT_PUUID,
            )
        val played =
            select(PLAYER_GAME_STATS_V1.TEAM_ID, PLAYER_GAME_STATS_V1.EVENT_ID)
                .from(PLAYER_GAME_STATS_V1)
                .where(PLAYER_GAME_STATS_V1.GAME_ID.eq(RIOT_MATCH_DATA.GAME_ID))
                .and(PLAYER_GAME_STATS_V1.PLAYER_ID.eq(id.value))
                .offset(0)
                .asTable("played")
        return select(played.field(PLAYER_GAME_STATS_V1.TEAM_ID)!!, played.field(PLAYER_GAME_STATS_V1.EVENT_ID)!!)
            .from(RIOT_ACCOUNTS)
            .join(RIOT_MATCH_DATA)
            .on(inMatch)
            .crossJoin(lateral(played))
            .where(RIOT_ACCOUNTS.PLAYER_ID.eq(id.value))
    }

    private fun getSeasons(teamsInEvents: Select<Record2<Int?, Int?>>): List<TeamSeason> =
        dsl
            .select(EVENT_FIELDS + TEAM_FIELDS + EVENT_GROUPS.ID + EVENT_GROUPS.NAME + roster + series)
            .from(EVENTS)
            .join(TEAMS)
            .on(row(TEAMS.ID, EVENTS.ID).`in`(teamsInEvents))
            .leftJoin(EVENT_GROUPS)
            .on(EVENT_GROUPS.ID.eq(EVENTS.EVENT_GROUP_ID))
            .fetch()
            .mapNotNull { row ->
                TeamSeason(
                    eventGroup = rowToEventGroup(row),
                    event = rowToEvent(row) ?: return@mapNotNull null,
                    team = rowToTeam(row) ?: return@mapNotNull null,
                    roster = row[roster],
                    series = row[series],
                )
            }

    // The fields below are correlated with the TEAMS and EVENTS rows of getSeasons.

    /** Correlated with the PLAYERS_TO_TEAM row of [roster]: the captaincies that started during that stint. */
    private val captainStints =
        multiset(
            select(CAPTAIN_STINTS.STARTED_AT, CAPTAIN_STINTS.ENDED_AT)
                .from(CAPTAIN_STINTS)
                .where(CAPTAIN_STINTS.PLAYER_ID.eq(PLAYERS_TO_TEAM.PLAYER_ID))
                .and(CAPTAIN_STINTS.TEAM_ID.eq(PLAYERS_TO_TEAM.TEAM_ID))
                .and(CAPTAIN_STINTS.EVENT_ID.eq(PLAYERS_TO_TEAM.EVENT_ID))
                .and(CAPTAIN_STINTS.STARTED_AT.ge(PLAYERS_TO_TEAM.JOINED_AT))
                .and(PLAYERS_TO_TEAM.LEFT_AT.isNull.or(CAPTAIN_STINTS.STARTED_AT.le(PLAYERS_TO_TEAM.LEFT_AT)))
                .orderBy(CAPTAIN_STINTS.ID),
        ).`as`("captain_stints").convertFrom { rows -> rows.map { CaptainStint(it.value1()!!, it.value2()) } }

    private val roster =
        multiset(
            select(PLAYERS.ID, PLAYERS.NAME, PLAYERS_TO_TEAM.JOINED_AT, PLAYERS_TO_TEAM.LEFT_AT, captainStints)
                .from(PLAYERS_TO_TEAM)
                .join(PLAYERS)
                .on(PLAYERS.ID.eq(PLAYERS_TO_TEAM.PLAYER_ID))
                .where(PLAYERS_TO_TEAM.TEAM_ID.eq(TEAMS.ID))
                .and(PLAYERS_TO_TEAM.EVENT_ID.eq(EVENTS.ID))
                .orderBy(PLAYERS_TO_TEAM.ID),
        ).`as`("roster").convertFrom { rows ->
            rows.map { rowToMember(it).copy(joinedAt = it.value3(), leftAt = it.value4(), captainStints = it.value5()) }
        }

    private val players =
        multiset(
            select(PLAYERS.ID, PLAYERS.NAME)
                .from(PLAYER_GAME_STATS_V1)
                .join(PLAYERS)
                .on(PLAYERS.ID.eq(PLAYER_GAME_STATS_V1.PLAYER_ID))
                .where(PLAYER_GAME_STATS_V1.GAME_ID.eq(GAMES.ID))
                .and(PLAYER_GAME_STATS_V1.TEAM_ID.eq(TEAMS.ID)),
        ).`as`("players").convertFrom { rows -> rows.map(::rowToMember) }

    private val hasMatchData =
        field(exists(selectOne().from(RIOT_MATCH_DATA).where(RIOT_MATCH_DATA.GAME_ID.eq(GAMES.ID))))
            .`as`("has_match_data")

    private val games =
        multiset(
            select(GAME_FIELDS + players + hasMatchData)
                .from(GAMES)
                .leftJoin(GAME_RESULTS)
                .on(GAME_RESULTS.GAME_ID.eq(GAMES.ID))
                .where(GAMES.SERIES_ID.eq(SERIES.ID))
                .orderBy(GAMES.NUMBER),
        ).`as`("games").convertFrom { rows ->
            rows.mapNotNull { row ->
                rowToGame(row)?.let { PlayedGame(it, row[players].takeIf { row[hasMatchData] }) }
            }
        }

    private val series =
        multiset(
            select(SERIES_FIELDS + games)
                .from(SERIES)
                .join(TEAM_TO_SERIES)
                .on(TEAM_TO_SERIES.SERIES_ID.eq(SERIES.ID))
                .leftJoin(SERIES_RESULTS)
                .on(SERIES_RESULTS.SERIES_ID.eq(SERIES.ID))
                .where(TEAM_TO_SERIES.TEAM_ID.eq(TEAMS.ID))
                .and(SERIES.EVENT_ID.eq(EVENTS.ID))
                .orderBy(SERIES.ID),
        ).`as`("series").convertFrom { rows ->
            rows.mapNotNull { row -> rowToSeries(row)?.let { PlayedSeries(it, row[games]) } }
        }

    private fun rowToMember(row: Record) =
        RosterMember(row[PLAYERS.ID]!!.toPlayerId(), row[PLAYERS.NAME]!!.toPlayerName())
}
