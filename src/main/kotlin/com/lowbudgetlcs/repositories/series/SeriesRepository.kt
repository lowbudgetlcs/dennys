package com.lowbudgetlcs.repositories.series

import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesResult
import com.lowbudgetlcs.domain.series.models.SeriesScheduleQuery
import com.lowbudgetlcs.domain.series.models.SeriesSummary
import com.lowbudgetlcs.domain.series.models.toSeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.domain.team.models.types.TeamId
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.SelectField
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.exists
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.max
import org.jooq.impl.DSL.multiset
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.selectOne
import org.jooq.storage.tables.references.EVENTS
import org.jooq.storage.tables.references.GAMES
import org.jooq.storage.tables.references.GAME_RESULTS
import org.jooq.storage.tables.references.SERIES
import org.jooq.storage.tables.references.SERIES_RESULTS
import org.jooq.storage.tables.references.TEAM_TO_SERIES
import org.jooq.storage.tables.references.TOURNAMENT_CODES
import java.time.Instant

class SeriesRepository(
    private val dsl: DSLContext,
) : ISeriesRepository {
    override fun getById(id: SeriesId): Series? =
        selectSeries().where(SERIES.ID.eq(id.value)).fetchOne()?.let(::rowToSeries)

    override fun getAllByEventId(id: EventId): List<Series> =
        selectSeries()
            .where(SERIES.EVENT_ID.eq(id.value))
            .orderBy(SERIES.ID)
            .fetch()
            .mapNotNull(::rowToSeries)

    override fun insert(newSeries: NewSeries): Series? {
        val id =
            dsl.transactionResult { t ->
                val tx = t.dsl()
                val insertedId =
                    tx
                        .insertInto(
                            SERIES,
                        ).set(SERIES.EVENT_ID, newSeries.eventId.value)
                        .set(SERIES.TOTAL_GAMES, newSeries.totalGames)
                        .set(SERIES.STAGE, newSeries.eventStage.name)
                        .returning(SERIES.ID)
                        .fetchOne()
                        ?.get(SERIES.ID)

                val insertChild = { id: TeamId ->
                    tx
                        .insertInto(TEAM_TO_SERIES)
                        .set(TEAM_TO_SERIES.SERIES_ID, insertedId)
                        .set(TEAM_TO_SERIES.TEAM_ID, id.value)
                        .execute()
                }
                insertChild(newSeries.participantIds.first)
                insertChild(newSeries.participantIds.second)
                insertedId
            }
        return id?.toSeriesId()?.let(::getById)
    }

    // TEAM_TO_SERIES are defined with delete on cascade
    override fun delete(id: SeriesId) {
        dsl.delete(SERIES).where(SERIES.ID.eq(id.value)).execute()
    }

    override fun setStatus(
        id: SeriesId,
        status: SeriesStatus,
        result: SeriesResult?,
        doubleLoss: Boolean,
    ): Series? {
        dsl.transaction { t ->
            val tx = t.dsl()
            tx
                .update(SERIES)
                .set(SERIES.STATUS, status.name)
                .where(SERIES.ID.eq(id.value))
                .execute()
            when {
                status != SeriesStatus.COMPLETE ->
                    tx.deleteFrom(SERIES_RESULTS).where(SERIES_RESULTS.SERIES_ID.eq(id.value)).execute()

                result != null || doubleLoss -> {
                    // A row with no winner and no loser is a double loss.
                    val winner = result?.winningTeamId?.value
                    val loser = result?.losingTeamId?.value
                    tx
                        .insertInto(SERIES_RESULTS)
                        .set(SERIES_RESULTS.SERIES_ID, id.value)
                        .set(SERIES_RESULTS.WINNER_TEAM_ID, winner)
                        .set(SERIES_RESULTS.LOSER_TEAM_ID, loser)
                        .onConflict(SERIES_RESULTS.SERIES_ID)
                        .doUpdate()
                        .set(SERIES_RESULTS.WINNER_TEAM_ID, winner)
                        .set(SERIES_RESULTS.LOSER_TEAM_ID, loser)
                        .execute()
                }
            }
        }
        return getById(id)
    }

    override fun markInProgress(id: SeriesId) {
        dsl
            .update(SERIES)
            .set(SERIES.STATUS, SeriesStatus.IN_PROGRESS.name)
            .where(SERIES.ID.eq(id.value))
            .and(SERIES.STATUS.eq(SeriesStatus.NOT_STARTED.name))
            .execute()
    }

    override fun setSchedule(
        id: SeriesId,
        scheduledAt: Instant?,
    ): Series? {
        dsl
            .update(SERIES)
            .set(SERIES.SCHEDULED_AT, scheduledAt)
            .where(SERIES.ID.eq(id.value))
            .execute()
        return getById(id)
    }

    override fun getByEventGroup(
        id: EventGroupId,
        query: SeriesScheduleQuery,
    ): List<SeriesSummary> {
        val lastCode =
            field(
                select(
                    max(TOURNAMENT_CODES.CREATED_AT),
                ).from(TOURNAMENT_CODES).where(TOURNAMENT_CODES.SERIES_ID.eq(SERIES.ID)),
            )
        val lastGame = field(select(max(GAMES.CREATED_AT)).from(GAMES).where(GAMES.SERIES_ID.eq(SERIES.ID)))
        val wins =
            multiset(
                select(GAME_RESULTS.WINNER_TEAM_ID, count())
                    .from(GAMES)
                    .join(GAME_RESULTS)
                    .on(GAME_RESULTS.GAME_ID.eq(GAMES.ID))
                    .where(GAMES.SERIES_ID.eq(SERIES.ID))
                    .and(GAME_RESULTS.WINNER_TEAM_ID.isNotNull)
                    .groupBy(GAME_RESULTS.WINNER_TEAM_ID),
            ).`as`("wins")
        return selectSeries(lastCode, lastGame, wins)
            .join(EVENTS)
            .on(EVENTS.ID.eq(SERIES.EVENT_ID))
            .where(scheduleConditions(id, query))
            .orderBy(SERIES.SCHEDULED_AT.asc().nullsLast(), SERIES.ID)
            .fetch()
            .mapNotNull { row ->
                rowToSeries(row)?.let { series ->
                    SeriesSummary(
                        series = series,
                        gamesWon = row[wins].associate { it.value1()!!.toTeamId() to it.value2() },
                        lastCodeIssuedAt = row[lastCode],
                        lastGameAt = row[lastGame],
                    )
                }
            }
    }

    private fun scheduleConditions(
        id: EventGroupId,
        query: SeriesScheduleQuery,
    ): List<Condition> =
        buildList {
            add(EVENTS.EVENT_GROUP_ID.eq(id.value))
            // A comparison with NULL is never true, so a window already excludes unscheduled series.
            query.from?.let { add(SERIES.SCHEDULED_AT.ge(it)) }
            query.to?.let { add(SERIES.SCHEDULED_AT.lt(it)) }
            query.scheduled?.let { add(if (it) SERIES.SCHEDULED_AT.isNotNull else SERIES.SCHEDULED_AT.isNull) }
            query.status?.let { add(SERIES.STATUS.eq(it.name)) }
            query.eventIds?.let { ids -> add(SERIES.EVENT_ID.`in`(ids.map { it.value })) }
            query.anyTeamIds?.let { ids ->
                add(
                    exists(
                        selectOne()
                            .from(TEAM_TO_SERIES)
                            .where(TEAM_TO_SERIES.SERIES_ID.eq(SERIES.ID))
                            .and(TEAM_TO_SERIES.TEAM_ID.`in`(ids.map { it.value })),
                    ),
                )
            }
        }

    // Typed multiset to select all teams associated with a series.
    val participants by lazy {
        multiset(
            select(TEAM_TO_SERIES.TEAM_ID).from(TEAM_TO_SERIES).where(TEAM_TO_SERIES.SERIES_ID.eq(SERIES.ID)),
        ).`as`("participants")
    }

    private fun selectSeries(vararg extra: SelectField<*>) =
        dsl
            .select(
                *extra,
                SERIES.ID,
                SERIES.TOTAL_GAMES,
                SERIES.EVENT_ID,
                SERIES.STAGE,
                SERIES.STATUS,
                SERIES.SCHEDULED_AT,
                participants,
                SERIES_RESULTS.SERIES_ID,
                SERIES_RESULTS.WINNER_TEAM_ID,
                SERIES_RESULTS.LOSER_TEAM_ID,
            ).from(SERIES)
            .leftJoin(SERIES_RESULTS)
            .on(SERIES.ID.eq(SERIES_RESULTS.SERIES_ID))

    private fun rowToSeries(row: Record): Series? {
        // NOT NULL data
        val seriesId = row[SERIES.ID]?.toSeriesId() ?: return null
        val eventId = row[SERIES.EVENT_ID]?.toEventId() ?: return null
        val eventStage = row[SERIES.STAGE]?.let { EventStage.valueOf(it) } ?: return null
        val totalGames = row[SERIES.TOTAL_GAMES] ?: return null
        val status = row[SERIES.STATUS]?.let { SeriesStatus.valueOf(it) } ?: return null
        val p = row[participants].mapNotNull { it.value1()?.toTeamId() }
        val participants = Pair(p[0], p[1])
        // potentially null data
        val winner = row[SERIES_RESULTS.WINNER_TEAM_ID]?.toTeamId()
        val loser = row[SERIES_RESULTS.LOSER_TEAM_ID]?.toTeamId()

        val s =
            Series(
                id = seriesId,
                eventId = eventId,
                eventStage = eventStage,
                totalGames = totalGames,
                participants = participants,
                result = if (winner != null && loser != null) SeriesResult(winner, loser) else null,
                status = status,
                doubleLoss = row[SERIES_RESULTS.SERIES_ID] != null && winner == null,
                scheduledAt = row[SERIES.SCHEDULED_AT],
            )
        return s
    }
}
