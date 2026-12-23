package com.lowbudgetlcs.domain.player.models.types

@JvmInline
value class DiscordId(
    val value: Long,
) {
    init {
        require(value > 0) { "Discord id must be a positive number." }
    }
}
