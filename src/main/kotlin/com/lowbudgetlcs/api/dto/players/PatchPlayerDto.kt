package com.lowbudgetlcs.api.dto.players

import com.lowbudgetlcs.api.dto.UNSET_PATCH_FIELD
import kotlinx.serialization.Serializable

@Serializable
data class PatchPlayerDto(
    val name: String? = null,
    val discordId: String? = UNSET_PATCH_FIELD,
)
