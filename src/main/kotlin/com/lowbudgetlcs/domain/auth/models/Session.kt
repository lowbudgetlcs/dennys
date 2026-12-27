package com.lowbudgetlcs.domain.auth.models

import com.lowbudgetlcs.domain.user.models.types.UserId
import java.time.Instant

data class Session(
    val tokenHash: String,
    val userId: UserId,
    val expiresAt: Instant,
)
