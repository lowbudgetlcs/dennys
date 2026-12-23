package com.lowbudgetlcs.domain.player.models

import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerName

data class NewPlayer(
    val name: PlayerName,
    val discordId: DiscordId? = null,
)
