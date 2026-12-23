package com.lowbudgetlcs.repositories.player

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.patch
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.storage.tables.references.PLAYERS
import org.jooq.storage.tables.references.PLAYERS_TO_TEAM

class PlayerRepository(
    private val dsl: DSLContext,
) : IPlayerRepository {
    override fun getAll(): List<Player> = selectPlayers().fetch().mapNotNull(::rowToPlayer)

    override fun getById(id: PlayerId): Player? = selectPlayers().where(PLAYERS.ID.eq(id.value)).fetchOne(::rowToPlayer)

    override fun getByName(playerName: PlayerName): Player? =
        selectPlayers().where(PLAYERS.NAME.eq(playerName.value)).fetchOne(::rowToPlayer)

    override fun getByDiscordId(discordId: DiscordId): Player? =
        selectPlayers().where(PLAYERS.DISCORD_ID.eq(discordId.value)).fetchOne(::rowToPlayer)

    override fun getRoster(
        teamId: TeamId,
        eventId: EventId,
    ): List<Player> =
        dsl
            .select(PLAYERS.ID, PLAYERS.NAME, PLAYERS.DISCORD_ID)
            .from(PLAYERS.innerJoin(PLAYERS_TO_TEAM).on(PLAYERS.ID.eq(PLAYERS_TO_TEAM.PLAYER_ID)))
            .where(PLAYERS_TO_TEAM.TEAM_ID.eq(teamId.value))
            .and(PLAYERS_TO_TEAM.EVENT_ID.eq(eventId.value))
            .and(PLAYERS_TO_TEAM.LEFT_AT.isNull)
            .fetch()
            .mapNotNull(::rowToPlayer)

    override fun insert(newPlayer: NewPlayer): Player? {
        val insertedId =
            dsl
                .insertInto(PLAYERS)
                .set(PLAYERS.NAME, newPlayer.name.value)
                .set(PLAYERS.DISCORD_ID, newPlayer.discordId?.value)
                .returning(PLAYERS.ID)
                .fetchOne()
                ?.get(PLAYERS.ID)

        return insertedId?.toPlayerId()?.let(::getById)
    }

    override fun update(
        player: Player,
        update: PlayerUpdate,
    ): Player? {
        val patched = player.patch(update)
        val updated =
            dsl
                .update(PLAYERS)
                .set(PLAYERS.NAME, patched.name.value)
                .set(PLAYERS.DISCORD_ID, patched.discordId?.value)
                .where(PLAYERS.ID.eq(player.id.value))
                .execute()

        return if (updated > 0) getById(player.id) else null
    }

    private fun selectPlayers() = dsl.select(PLAYERS.ID, PLAYERS.NAME, PLAYERS.DISCORD_ID).from(PLAYERS)

    private fun rowToPlayer(row: Record): Player? {
        val playerId = row[PLAYERS.ID]?.toPlayerId() ?: return null
        val name = row[PLAYERS.NAME]?.let { PlayerName(it) } ?: return null

        return Player(
            id = playerId,
            name = name,
            discordId = row[PLAYERS.DISCORD_ID]?.let { DiscordId(it) },
        )
    }
}
