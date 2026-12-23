package com.lowbudgetlcs.api.dto.players

import kotlinx.serialization.Serializable

@Serializable
data class NewPlayerDto(
    val name: String,
    val discordId: String? = null,
)
