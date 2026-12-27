package com.lowbudgetlcs.domain.player

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.PlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.PlayerWithTeams
import com.lowbudgetlcs.domain.player.models.toPlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.toPlayerWithTeams
import com.lowbudgetlcs.domain.player.models.types.DiscordId
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class PlayerService(
    private val playerRepository: IPlayerRepository,
    private val accountRepository: IAccountRepository,
    private val teamRepository: ITeamRepository,
) : IPlayerService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    override fun getAllPlayers(): List<Player> {
        logger.info("Fetching all players...")
        val players = playerRepository.getAll()
        logger.debug("Fetched ${players.size} players.")
        logger.debug(players.toString())
        return players
    }

    override fun getPlayer(id: PlayerId): Player {
        logger.info("Fetching player '$id'...")
        val player = playerRepository.getById(id) ?: throw NoSuchElementException("Player not found")
        logger.debug("Fetched: {}.", player)
        return player
    }

    override fun getAllPlayersWithAccounts(name: String?): List<PlayerWithAccounts> {
        logger.info("Fetching all players with accounts...")
        val players = playerRepository.getAll().filter { it.name.value.contains(name.orEmpty(), ignoreCase = true) }
        // One query for every account rather than one per player: this endpoint is unpaginated, so
        // a per-player lookup would grow with the roster.
        val accountsByPlayer = accountRepository.getAll().groupBy { it.playerId }
        logger.debug("Fetched ${players.size} players.")
        return players.map { it.toPlayerWithAccounts(accountsByPlayer[it.id].orEmpty()) }
    }

    override fun getPlayerWithAccounts(id: PlayerId): PlayerWithAccounts {
        logger.info("Fetching player '$id' with accounts...")
        val player = getPlayer(id)
        val accounts = accountRepository.getByPlayerId(player.id)
        logger.debug("Fetched ${accounts.size} accounts.")
        return player.toPlayerWithAccounts(accounts)
    }

    override fun getPlayerWithTeams(id: PlayerId): PlayerWithTeams {
        logger.info("Fetching player '$id' with teams...")
        val player = getPlayer(id)
        val teams = teamRepository.getByPlayerId(player.id)
        val accounts = accountRepository.getByPlayerId(player.id)
        logger.debug("Fetched ${teams.size} teams and ${accounts.size} accounts.")
        logger.debug(teams.toString())
        return player.toPlayerWithTeams(accounts, teams)
    }

    override fun createPlayer(player: NewPlayer): Player {
        logger.info("Creating new player...")
        logger.debug(player.toString())
        require(player.name.value.isNotBlank()) { "Player name cannot be blank" }
        check(!isNameTaken(player.name)) { "Player name already exists" }
        player.discordId?.let { checkDiscordIdIsFree(it) }
        val player = playerRepository.insert(player) ?: throw DatabaseException("Failed to create player")
        logger.debug("Created: {}", player)
        return player
    }

    override fun patchPlayer(
        playerId: PlayerId,
        update: PlayerUpdate,
    ): Player {
        logger.info("Patching player '$playerId'...")
        val player = getPlayer(playerId)
        update.name?.let { name ->
            val owner = playerRepository.getByName(name)
            check(owner == null || owner.id == playerId) { "Player named ${name.value} already exists" }
        }
        (update.discordId as? PatchField.Value)?.value?.let { checkDiscordIdIsFree(it, playerId) }
        val updated = playerRepository.update(player, update) ?: throw DatabaseException("Failed to patch player")
        logger.debug("Patched: {}", updated)
        return updated
    }

    // TODO: Extract some of this logic into separate functions
    override fun linkAccountToPlayer(
        playerId: PlayerId,
        accountId: AccountId,
    ): Player {
        logger.info("Linking account '$accountId' to player '$playerId'...")
        this.getPlayer(playerId) // throws if not found
        val account = accountRepository.getById(accountId) ?: throw NoSuchElementException("Account does not exist")
        // Free to claim, or already this player's — re-linking an account to its current owner is a
        // no-op rather than a conflict, so a retried link does not fail. Only another player's
        // account is refused, which is what the spec documents for this 409.
        val owner = account.playerId
        check(owner == null || owner == playerId) { "Account already owned by player ${owner?.value}." }
        accountRepository.updatePlayerId(accountId, playerId)
            ?: throw DatabaseException("Failed to link account to player.")
        val player = playerRepository.getById(playerId) ?: throw NoSuchElementException("Player not found.")
        logger.debug("Linked: {}", player)
        return player
    }

    override fun unlinkAccountFromPlayer(
        playerId: PlayerId,
        accountId: AccountId,
    ): Player {
        logger.info("Removing account '$accountId' from player '$playerId'...")
        val player = this.getPlayer(playerId) // throws if not found
        val account = accountRepository.getById(accountId) ?: throw NoSuchElementException("Account not found.")
        logger.debug("Account: {}", account)
        check(account.playerId == player.id) { "Account belongs to different player." }
        accountRepository.updatePlayerId(accountId, null) ?: throw DatabaseException("Failed to remove account.")
        return playerRepository.getById(playerId) ?: throw NoSuchElementException("Player not found.")
    }

    private fun checkDiscordIdIsFree(
        discordId: DiscordId,
        playerId: PlayerId? = null,
    ) {
        val owner = playerRepository.getByDiscordId(discordId)
        check(owner == null || owner.id == playerId) { "Discord id already belongs to player ${owner?.id?.value}." }
    }

    /**
     * @param name The PlayerName to check.
     * @return True if the name is taken, false otherwise.
     */
    fun isNameTaken(name: PlayerName): Boolean {
        logger.debug("Checking if name '$name' is taken...")
        return playerRepository.getByName(name) != null
    }
}
