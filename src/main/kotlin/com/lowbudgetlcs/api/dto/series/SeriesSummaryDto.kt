package com.lowbudgetlcs.api.dto.series

import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.serializers.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class SeriesSummaryDto(
    val id: Int,
    val eventId: Int,
    val teamIds: List<Int>,
    /** Games won by each team, in the same order as [teamIds]. */
    val gamesWon: List<Int>,
    val totalGames: Int,
    val eventStage: EventStage,
    val status: SeriesStatus,
    val winnerTeamId: Int? = null,
    val doubleLoss: Boolean = false,
    @Serializable(with = InstantSerializer::class)
    val scheduledAt: Instant? = null,
    @Serializable(with = InstantSerializer::class)
    val lastCodeIssuedAt: Instant? = null,
    @Serializable(with = InstantSerializer::class)
    val lastGameAt: Instant? = null,
)
