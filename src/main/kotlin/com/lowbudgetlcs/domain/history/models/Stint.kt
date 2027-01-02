package com.lowbudgetlcs.domain.history.models

import java.time.Instant

data class Stint(
    val startedAt: Instant,
    val endedAt: Instant? = null,
)
