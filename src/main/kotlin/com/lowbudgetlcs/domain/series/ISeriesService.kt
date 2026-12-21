package com.lowbudgetlcs.domain.series

import com.lowbudgetlcs.domain.event.models.Shortcode
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.series.game.models.NewTournamentCode
import com.lowbudgetlcs.domain.series.game.models.types.TournamentCodeId
import com.lowbudgetlcs.domain.series.models.IssueOutcome
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.RefreshOutcome
import com.lowbudgetlcs.domain.series.models.ReportOutcome
import com.lowbudgetlcs.domain.series.models.ReportedResult
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesWithGames
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import java.time.Instant

interface ISeriesService {
    /**
     * Create an event from a NewSeries.
     *
     * @param series new series details.
     * @return the newly created Series.
     *
     * @throws IllegalArgumentException if the series cannot be created.
     * @throws com.lowbudgetlcs.repositories.DatabaseException if the underlying repositories fail.
     */
    fun createSeries(series: NewSeries): Series

    /** Fetches all series from an event. */
    fun getAllSeriesFromEvent(id: EventId): List<Series>

    /**
     * Fetch a series by id.
     *
     * @param id the id of the series.
     * @return the specified series.
     *
     * @throws NoSuchElementException when the series is not found.
     * @throws com.lowbudgetlcs.repositories.DatabaseException when the underlying repository fails.
     */
    fun getSeries(id: SeriesId): Series

    /**
     * Re-evaluate whether a series is finished and close it if so. Run on every
     * result write, whichever source it came from. No-op unless the series is
     * NOT_STARTED or IN_PROGRESS; a NOT_STARTED series moves to IN_PROGRESS.
     */
    fun evaluateCompletion(id: SeriesId): Series

    suspend fun refreshFromRiot(id: SeriesId): RefreshOutcome

    /**
     * Ask Riot about every open tournament code, recording and closing whatever it finds. Codes
     * older than six hours are skipped unless [includeStale] is set, so a caller can poll them
     * less often. A failure on one code is logged and does not stop the rest.
     */
    suspend fun pollRiot(includeStale: Boolean)

    /**
     * Re-check Riot for a single tournament code and record a game if one is found.
     *
     * Exactly one of [tournamentCodeId] or [shortcode] must be supplied — unlike
     * [reportResult], neither is not allowed, because this operation is defined by the code it
     * targets. A code that already has a game recorded is left untouched and reports
     * [RefreshOutcome.ANSWERED_EMPTY].
     *
     * @throws IllegalArgumentException if both or neither identifier is supplied.
     * @throws NoSuchElementException if the series or code does not exist, or the code belongs to
     *   another series.
     */
    suspend fun refreshFromCode(
        id: SeriesId,
        tournamentCodeId: TournamentCodeId?,
        shortcode: Shortcode?,
    ): RefreshOutcome

    /**
     * Record the winner a captain reported, without asking Riot. A report naming a code is
     * idempotent: a code that already has a result returns that game with `recorded = false`.
     * A report on a series that is not NOT_STARTED or IN_PROGRESS records the game but does not
     * change the series' status or result.
     *
     * @throws IllegalArgumentException if no winner is given, the winner is not a participant, or
     *   both a tournamentCodeId and a shortcode are given.
     * @throws NoSuchElementException if the series or code does not exist, or the code belongs to
     *   another series.
     */
    suspend fun reportResult(
        id: SeriesId,
        report: ReportedResult,
    ): ReportOutcome

    /**
     * Set a series' status by hand. A winner records a COMPLETE result (a forfeit when no games
     * were played); [doubleLoss] records a loss for both teams with no winner.
     *
     * @throws IllegalArgumentException if a winner and [doubleLoss] are both given, either is given
     *   with a status other than COMPLETE, or the winner is not a participant.
     * @throws NoSuchElementException if the series does not exist.
     */
    fun patchSeries(
        id: SeriesId,
        status: SeriesStatus,
        winningTeamId: TeamId?,
        doubleLoss: Boolean,
    ): Series

    /**
     * Set when a series is scheduled to be played, or clear it with null. Past times are allowed so staff can correct
     * them.
     *
     * @throws com.lowbudgetlcs.domain.ConflictException with reason `SERIES_CLOSED` if the series is complete or
     *   cancelled.
     * @throws NoSuchElementException if the series does not exist.
     */
    fun schedule(
        id: SeriesId,
        at: Instant?,
    ): Series

    fun getSeriesWithGames(id: SeriesId): SeriesWithGames

    /**
     * Remove a series belonging to an event.
     *
     * @param eventId the event the series must belong to.
     * @param id the target series.
     *
     * @throws NoSuchElementException if the series doesn't exist or isn't part of the event
     * @throws IllegalStateException if the series has codes or games recorded against it
     * @throws com.lowbudgetlcs.repositories.DatabaseException if the delete operation fails
     */
    fun removeSeries(
        eventId: EventId,
        id: SeriesId,
    )

    /**
     * Issue a tournament code for the series' current game. Without [forceNew], a code already
     * issued since the last recorded game is returned instead, with `issued = false`, so a repeated
     * or concurrent request does not spend a second Riot code.
     *
     * @throws com.lowbudgetlcs.domain.ConflictException with reason `CODE_LIMIT` when a new
     *   code would exceed the per-game allowance.
     */
    suspend fun createGame(
        newCode: NewTournamentCode,
        forceNew: Boolean = false,
    ): IssueOutcome
}
