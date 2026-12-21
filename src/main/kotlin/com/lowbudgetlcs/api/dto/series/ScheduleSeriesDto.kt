package com.lowbudgetlcs.api.dto.series

import com.lowbudgetlcs.serializers.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class ScheduleSeriesDto(
    @Serializable(with = InstantSerializer::class) val scheduledAt: Instant,
)
