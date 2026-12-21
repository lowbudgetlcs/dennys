package com.lowbudgetlcs.api.routes.v1.event.group

import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.serializers.InstantSerializer
import io.ktor.resources.Resource
import kotlinx.serialization.Serializable
import java.time.Instant

@Resource("/")
class EventGroupResources {
    @Resource("{eventGroupId}")
    data class ById(
        val parent: EventGroupResources = EventGroupResources(),
        val eventGroupId: Int,
    )

    @Resource("{eventGroupId}/events")
    data class ByIdEvents(
        val parent: EventGroupResources = EventGroupResources(),
        val eventGroupId: Int,
    )

    @Resource("{eventGroupId}/series")
    data class ByIdSeries(
        val parent: EventGroupResources = EventGroupResources(),
        val eventGroupId: Int,
        @Serializable(with = InstantSerializer::class) val from: Instant? = null,
        @Serializable(with = InstantSerializer::class) val to: Instant? = null,
        val scheduled: Boolean? = null,
        val status: SeriesStatus? = null,
        val eventIds: List<Int>? = null,
        val anyTeamIds: List<Int>? = null,
    )

    @Resource("{eventGroupId}/events/{eventId}")
    data class ByIdEventId(
        val parent: EventGroupResources = EventGroupResources(),
        val eventGroupId: Int,
        val eventId: Int,
    )
}
