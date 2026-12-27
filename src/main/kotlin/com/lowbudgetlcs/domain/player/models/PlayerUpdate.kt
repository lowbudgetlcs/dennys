package com.lowbudgetlcs.domain.player.models

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerName

data class PlayerUpdate(
    val name: PlayerName? = null,
    val discordId: PatchField<DiscordId?> = PatchField.Unset,
)
