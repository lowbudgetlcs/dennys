package services

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.player.PlayerService
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.toDiscordId
import com.lowbudgetlcs.domain.player.models.toPlayer
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

private val DISCORD_ID = "1094302752802361584".toDiscordId()

class PlayerServiceTest :
    StringSpec({

        val playerRepo = mockk<IPlayerRepository>()
        val accountRepo = mockk<IAccountRepository>()
        val teamRepo = mockk<ITeamRepository>()
        val service = PlayerService(playerRepo, accountRepo, teamRepo)

        beforeEach { clearMocks(playerRepo, accountRepo, teamRepo) }

        "getAllPlayers() should return empty list when no players exist" {
            every { playerRepo.getAll() } returns listOf()
            val players = service.getAllPlayers()
            players.shouldBeEmpty()
        }

        "getAllPlayers returns created players" {
            val newPlayer1 = NewPlayer("player#123".toPlayerName())
            val newPlayer2 = NewPlayer("pla#125".toPlayerName())
            val expectedPlayers =
                listOf(
                    newPlayer1.toPlayer(0.toPlayerId()),
                    newPlayer2.toPlayer(1.toPlayerId()),
                )
            every { playerRepo.getAll() } returns expectedPlayers

            val all = service.getAllPlayers()
            all shouldContainExactly expectedPlayers
        }

        "Successfully create player" {
            val newPlayer = NewPlayer("player#123".toPlayerName())
            val expectedPlayer = newPlayer.toPlayer(0.toPlayerId())

            every { playerRepo.getByName(newPlayer.name) } returns null
            every { playerRepo.insert(newPlayer) } returns expectedPlayer
            val created = service.createPlayer(newPlayer)

            created.shouldNotBeNull()
            created shouldBe expectedPlayer
        }

        "Creating duplicate player names fails" {
            val newPlayer = NewPlayer("player#123".toPlayerName())
            val duplicatePlayer = newPlayer.toPlayer(0.toPlayerId())
            every { playerRepo.getByName(duplicatePlayer.name) } returns duplicatePlayer
            val exception =
                shouldThrow<IllegalStateException> {
                    service.createPlayer(newPlayer)
                }
            exception.message shouldBe "Player name already exists"
        }

        "isNameTaken returns true for existing names" {
            val newPlayer = NewPlayer("player#123".toPlayerName())
            every { playerRepo.getByName(newPlayer.name) } returns null
            service.isNameTaken(newPlayer.name) shouldBe false
            every { playerRepo.getByName(newPlayer.name) } returns newPlayer.toPlayer(0.toPlayerId())
            service.isNameTaken(newPlayer.name) shouldBe true
        }

        "getPlayer throws for unknown ID" {
            val unknownPlayer = 0.toPlayerId()
            every { playerRepo.getById(unknownPlayer) } throws NoSuchElementException("Player not found")
            val exception =
                shouldThrow<NoSuchElementException> {
                    service.getPlayer(unknownPlayer)
                }
            exception.message shouldBe "Player not found"
        }

        "createPlayer throws if the Discord id belongs to another player" {
            val newPlayer = NewPlayer("player".toPlayerName(), DISCORD_ID)
            every { playerRepo.getByName(newPlayer.name) } returns null
            every { playerRepo.getByDiscordId(DISCORD_ID) } returns newPlayer.toPlayer(1.toPlayerId())

            shouldThrow<IllegalStateException> { service.createPlayer(newPlayer) }
            verify(exactly = 0) { playerRepo.insert(any()) }
        }

        "patchPlayer renames and sets the Discord id" {
            val player = Player(0.toPlayerId(), "player".toPlayerName())
            val update = PlayerUpdate("new".toPlayerName(), PatchField.Value(DISCORD_ID))
            val patched = player.copy(name = "new".toPlayerName(), discordId = DISCORD_ID)
            every { playerRepo.getById(player.id) } returns player
            every { playerRepo.getByName("new".toPlayerName()) } returns null
            every { playerRepo.getByDiscordId(DISCORD_ID) } returns null
            every { playerRepo.update(player, update) } returns patched

            service.patchPlayer(player.id, update) shouldBe patched
        }

        "patchPlayer accepts the player's own name and Discord id" {
            val player = Player(0.toPlayerId(), "player".toPlayerName(), DISCORD_ID)
            val update = PlayerUpdate(player.name, PatchField.Value(DISCORD_ID))
            every { playerRepo.getById(player.id) } returns player
            every { playerRepo.getByName(player.name) } returns player
            every { playerRepo.getByDiscordId(DISCORD_ID) } returns player
            every { playerRepo.update(player, update) } returns player

            service.patchPlayer(player.id, update) shouldBe player
        }

        "patchPlayer throws if another player has the name or Discord id" {
            val player = Player(0.toPlayerId(), "player".toPlayerName())
            val other = Player(1.toPlayerId(), "other".toPlayerName(), DISCORD_ID)
            every { playerRepo.getById(player.id) } returns player
            every { playerRepo.getByName(other.name) } returns other
            every { playerRepo.getByDiscordId(DISCORD_ID) } returns other

            shouldThrow<IllegalStateException> { service.patchPlayer(player.id, PlayerUpdate(name = other.name)) }
            shouldThrow<IllegalStateException> {
                service.patchPlayer(player.id, PlayerUpdate(discordId = PatchField.Value(DISCORD_ID)))
            }
            verify(exactly = 0) { playerRepo.update(any(), any()) }
        }

        "patchPlayer throws for nonexistent player ID" {
            every { playerRepo.getById(any()) } returns null
            shouldThrow<NoSuchElementException> {
                service.patchPlayer(9999.toPlayerId(), PlayerUpdate("irrelevant".toPlayerName()))
            }
        }
    })
