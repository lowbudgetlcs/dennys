package com.lowbudgetlcs.api.dto.accounts

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class AccountDto(
    val id: Int,
    val name: String?,
    val tag: String?,
    val playerId: Int?,
    @Contextual
    val refreshedAt: Instant?,
)
