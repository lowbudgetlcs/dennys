package com.lowbudgetlcs.api.dto.teams

import com.lowbudgetlcs.api.dto.accounts.AccountDto
import kotlinx.serialization.Serializable

@Serializable
data class TeamWithPlayersDto(
    val id: Int,
    val name: String,
    val logo: String?,
    val eventId: Int,
    val players: List<RosterPlayerDto>,
)

@Serializable
data class RosterPlayerDto(
    val id: Int,
    val name: String,
    val discordId: String?,
    val accounts: List<AccountDto>,
    val isCaptain: Boolean,
)
