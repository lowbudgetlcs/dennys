package com.lowbudgetlcs.domain.series.models

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import java.time.Instant

data class Series(
    val id: SeriesId,
    val eventId: EventId,
    val eventStage: EventStage,
    val totalGames: Int,
    val participants: Pair<TeamId, TeamId>,
    val result: SeriesResult?,
    val status: SeriesStatus,
    val doubleLoss: Boolean = false,
    val scheduledAt: Instant? = null,
) {
    init {
        require(result == null || !doubleLoss) { "A double-loss series cannot have a winner." }
    }
}
