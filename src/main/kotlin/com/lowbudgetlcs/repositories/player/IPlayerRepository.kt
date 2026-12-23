package com.lowbudgetlcs.repositories.player

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.models.types.TeamId

interface IPlayerRepository {
    fun getAll(): List<Player>

    fun getById(id: PlayerId): Player?

    fun getByName(playerName: PlayerName): Player?

    fun getByDiscordId(discordId: DiscordId): Player?

    fun getRoster(
        teamId: TeamId,
        eventId: EventId,
    ): List<Player>

    fun insert(newPlayer: NewPlayer): Player?

    fun update(
        player: Player,
        update: PlayerUpdate,
    ): Player?
}
