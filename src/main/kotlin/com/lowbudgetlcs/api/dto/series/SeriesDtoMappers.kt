package com.lowbudgetlcs.api.dto.series

import com.lowbudgetlcs.api.dto.games.toDto
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.toStage
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.SeriesQuery
import com.lowbudgetlcs.domain.series.models.SeriesSummary
import com.lowbudgetlcs.domain.series.models.SeriesWithGames
import com.lowbudgetlcs.domain.team.models.toTeamId

fun Series.toDto(): SeriesDto =
    SeriesDto(
        id = id.value,
        eventId = eventId.value,
        teamIds = participants.toList().map { it.value },
        totalGames = totalGames,
        eventStage = eventStage,
        status = status,
        winnerTeamId = result?.winningTeamId?.value,
        doubleLoss = doubleLoss,
        scheduledAt = scheduledAt,
    )

fun NewSeriesDto.toNewSeries(eventId: Int): NewSeries =
    NewSeries(
        eventId = eventId.toEventId(),
        totalGames = totalGames,
        participantIds = Pair(team1Id.toTeamId(), team2Id.toTeamId()),
        eventStage = stage.toStage(),
    )

fun SeriesFilterParams.toQuery(): SeriesQuery =
    SeriesQuery(
        teamIds = teamIds?.map { it.toTeamId() },
        eventStage = stage,
        status = status,
    )

fun SeriesWithGames.toDto(): SeriesWithGamesDto =
    SeriesWithGamesDto(
        id = id.value,
        eventId = eventId.value,
        teamIds = participants.toList().map { it.value },
        totalGames = totalGames,
        eventStage = eventStage,
        status = status,
        tournamentCodes = tournamentCodes.map { it.toDto() },
        games = games.map { it.toDto() },
        lastCodeIssuedAt = lastCodeIssuedAt,
        lastGameAt = lastGameAt,
        winnerTeamId = result?.winningTeamId?.value,
        doubleLoss = doubleLoss,
        scheduledAt = scheduledAt,
    )

fun SeriesSummary.toDto(): SeriesSummaryDto {
    val teams = series.participants.toList()
    return SeriesSummaryDto(
        id = series.id.value,
        eventId = series.eventId.value,
        teamIds = teams.map { it.value },
        gamesWon = teams.map { gamesWon[it] ?: 0 },
        totalGames = series.totalGames,
        eventStage = series.eventStage,
        status = series.status,
        winnerTeamId = series.result?.winningTeamId?.value,
        doubleLoss = series.doubleLoss,
        scheduledAt = series.scheduledAt,
        lastCodeIssuedAt = lastCodeIssuedAt,
        lastGameAt = lastGameAt,
    )
}
