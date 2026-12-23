package com.lowbudgetlcs.api.dto.teams

import kotlinx.serialization.Serializable

@Serializable
data class TeamPlayerLinkRequestDto(
    val playerId: Int,
    val eventId: Int,
)
