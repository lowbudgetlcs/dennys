package com.lowbudgetlcs.api.dto.history

import com.lowbudgetlcs.api.dto.events.EventDto
import com.lowbudgetlcs.api.dto.events.groups.EventGroupDto
import com.lowbudgetlcs.api.dto.games.GameDto
import com.lowbudgetlcs.api.dto.teams.TeamDto
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.serializers.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class HistoryEntryDto(
    val eventGroup: EventGroupDto?,
    val event: EventDto,
    val team: TeamDto,
    @Serializable(with = InstantSerializer::class)
    val joinedAt: Instant?,
    @Serializable(with = InstantSerializer::class)
    val leftAt: Instant?,
    val roster: List<RosterMemberDto>,
    val series: List<HistorySeriesDto>,
)

@Serializable
data class RosterMemberDto(
    val id: Int,
    val name: String,
    @Serializable(with = InstantSerializer::class)
    val joinedAt: Instant?,
    @Serializable(with = InstantSerializer::class)
    val leftAt: Instant?,
    val captainStints: List<CaptainStintDto>,
)

@Serializable
data class CaptainStintDto(
    @Serializable(with = InstantSerializer::class)
    val startedAt: Instant,
    @Serializable(with = InstantSerializer::class)
    val endedAt: Instant?,
)

@Serializable
data class HistorySeriesDto(
    val id: Int,
    val teamIds: List<Int>,
    val totalGames: Int,
    val eventStage: EventStage,
    val status: SeriesStatus,
    val winnerTeamId: Int?,
    val doubleLoss: Boolean,
    @Serializable(with = InstantSerializer::class)
    val scheduledAt: Instant?,
    val games: List<GameDto>,
)
