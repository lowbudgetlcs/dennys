package com.lowbudgetlcs.domain.series.models

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import java.time.Instant

/** Filters for an event group's series. [from] is inclusive and [to] exclusive; either one means scheduled only. */
data class SeriesScheduleQuery(
    val from: Instant? = null,
    val to: Instant? = null,
    val scheduled: Boolean? = null,
    val status: SeriesStatus? = null,
    val eventIds: List<EventId>? = null,
    val anyTeamIds: List<TeamId>? = null,
)
