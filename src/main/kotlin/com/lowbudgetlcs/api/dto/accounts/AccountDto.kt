package com.lowbudgetlcs.api.dto.accounts

import kotlinx.serialization.Serializable

@Serializable
data class AccountDto(
    val id: Int,
    val name: String?,
    val tag: String?,
    val playerId: Int?,
)
