package com.lowbudgetlcs.api.dto.history

import com.lowbudgetlcs.api.dto.events.groups.toDto
import com.lowbudgetlcs.api.dto.events.toDto
import com.lowbudgetlcs.api.dto.games.toDto
import com.lowbudgetlcs.api.dto.teams.toDto
import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.history.models.PlayedSeries
import com.lowbudgetlcs.domain.history.models.RosterMember
import com.lowbudgetlcs.domain.history.models.Stint

fun HistoryEntry.toDto(): HistoryEntryDto =
    HistoryEntryDto(
        eventGroup = season.eventGroup?.toDto(),
        event = season.event.toDto(),
        team = season.team.toDto(),
        joinedAt = stint?.startedAt,
        leftAt = stint?.endedAt,
        roster = season.roster.map { it.toDto() },
        series = season.series.map { it.toDto() },
    )

fun RosterMember.toDto(): RosterMemberDto =
    RosterMemberDto(
        id = id.value,
        name = name.value,
        joinedAt = stint?.startedAt,
        leftAt = stint?.endedAt,
        captainStints = captainStints.map { it.toDto() },
    )

fun Stint.toDto(): StintDto = StintDto(startedAt, endedAt)

fun PlayedSeries.toDto(): HistorySeriesDto =
    HistorySeriesDto(
        id = series.id.value,
        teamIds = series.participants.toList().map { it.value },
        totalGames = series.totalGames,
        eventStage = series.eventStage,
        status = series.status,
        winnerTeamId = series.result?.winningTeamId?.value,
        doubleLoss = series.doubleLoss,
        scheduledAt = series.scheduledAt,
        games = games.map { it.game.toDto() },
    )
