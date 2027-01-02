package services

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.TeamService
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.RosterStint
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.event.IEventRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class TeamServiceTest :
    StringSpec({

        val teamRepo = mockk<ITeamRepository>(relaxed = false)
        val playerRepo = mockk<IPlayerRepository>(relaxed = false)
        val accountRepo = mockk<IAccountRepository>(relaxed = false)
        val eventRepo = mockk<IEventRepository>(relaxed = false)
        val service = TeamService(teamRepo, playerRepo, accountRepo, eventRepo)

        beforeTest { clearMocks(teamRepo, playerRepo, accountRepo, eventRepo) }

        "createTeam succeeds for valid input" {
            val newTeam = NewTeam(TeamName("Golden Guardians"), null)
            val created =
                Team(
                    id = TeamId(1),
                    name = TeamName("Golden Guardians"),
                    logo = null,
                )

            every { teamRepo.getByName(newTeam.name) } returns null
            every { teamRepo.insert(newTeam) } returns created

            service.createTeam(newTeam) shouldBe created

            verify(exactly = 1) { teamRepo.insert(newTeam) }
        }

        "createTeam refuses an unknown event, and creates nothing" {
            val newTeam = NewTeam(TeamName("Golden Guardians"), eventId = EventId(404))
            every { teamRepo.getByName(newTeam.name) } returns null
            every { eventRepo.getById(EventId(404)) } returns null

            shouldThrow<NoSuchElementException> { service.createTeam(newTeam) }
            verify(exactly = 0) { teamRepo.insert(any()) }
        }

        "createTeam fails for blank name" {
            shouldThrow<IllegalArgumentException> {
                service.createTeam(NewTeam(TeamName(""), null))
            }
            // teamRepo.insert should never be called
            verify(exactly = 0) { teamRepo.insert(any()) }
        }

        "createTeam fails for too-long name" {
            shouldThrow<IllegalArgumentException> {
                service.createTeam(NewTeam(TeamName("x".repeat(81)), null))
            }
            verify(exactly = 0) { teamRepo.insert(any()) }
        }

        "getAllTeams returns teamRepo data" {
            val t1 = Team(TeamId(1), TeamName("abcd"), null)
            val t2 = Team(TeamId(2), TeamName("cdas"), "b.png")

            every { teamRepo.getAll() } returns listOf(t1, t2)

            val result = service.getAllTeams()
            result.map { it.id } shouldContainExactly listOf(t1.id, t2.id)

            verify(exactly = 1) { teamRepo.getAll() }
        }

        "getTeam throws for unknown id" {
            val id = TeamId(999)
            every { teamRepo.getById(id) } returns null

            val ex = shouldThrow<NoSuchElementException> { service.getTeam(id) }
            ex.message shouldBe "Team not found"

            verify(exactly = 1) { teamRepo.getById(id) }
        }

        "update() correctly updates name" {
            val id = 5.toTeamId()
            val newName = "New".toTeamName()
            val original = Team(id, "Original".toTeamName(), null)
            val updated = original.copy(name = newName)

            every { teamRepo.getById(id) } returns original
            every { teamRepo.getByName(newName) } returns null
            every { teamRepo.update(any(), any()) } returns updated

            service.patchTeam(id, TeamUpdate(name = "New".toTeamName())) shouldBe updated

            verify(exactly = 1) { teamRepo.update(any(), any()) }
        }

        "update() correctly sets logo name" {
            val id = TeamId(7)
            val original = Team(id, "Original".toTeamName(), null)
            val updated = original.copy(logo = "Logo")

            every { teamRepo.getById(id) } returns original
            every { teamRepo.update(any(), any()) } returns updated

            service.patchTeam(id, TeamUpdate(logo = PatchField.Value("logo.png"))) shouldBe updated

            verify(exactly = 1) { teamRepo.update(any(), any()) }
        }

        "a team name can only belong to one team, but a team may keep its own" {
            val lurkers = Team(TeamId(1), "Lurkers".toTeamName(), null)
            val other = Team(TeamId(2), "Others".toTeamName(), null)
            every { teamRepo.getByName("lurkers".toTeamName()) } returns lurkers
            every { teamRepo.getById(lurkers.id) } returns lurkers
            every { teamRepo.getById(other.id) } returns other
            every { teamRepo.update(lurkers, any()) } returns lurkers.copy(name = "lurkers".toTeamName())

            shouldThrow<IllegalStateException> { service.createTeam(NewTeam("lurkers".toTeamName())) }
            shouldThrow<IllegalStateException> { service.patchTeam(other.id, TeamUpdate("lurkers".toTeamName())) }
            service.patchTeam(lurkers.id, TeamUpdate("lurkers".toTeamName())).name.value shouldBe "lurkers"
            verify(exactly = 0) { teamRepo.insert(any()) }
        }

        "a roster carries each player's own accounts, read in one query" {
            val team = Team(TeamId(1), "Lurkers".toTeamName(), null)
            val eventId = EventId(9)
            val linked = Player(PlayerId(1), PlayerName("linked"))
            val unlinked = Player(PlayerId(2), PlayerName("unlinked"))
            val account = Account(AccountId(5), Puuid("p".repeat(78)), linked.id, gameName = null, refreshedAt = null)
            every { teamRepo.getById(team.id) } returns team
            every { teamRepo.isInEvent(team.id, eventId) } returns true
            every { playerRepo.getRoster(team.id, eventId) } returns listOf(linked, unlinked)
            every { accountRepo.getByPlayerIds(listOf(linked.id, unlinked.id)) } returns listOf(account)
            every { teamRepo.getCaptainId(team.id, eventId) } returns null

            service.getTeamWithPlayers(team.id, eventId).players.map { it.id to it.accounts } shouldContainExactly
                listOf(linked.id to listOf(account), unlinked.id to emptyList())
            verify(exactly = 1) { accountRepo.getByPlayerIds(any()) }
        }

        "the roster of a team that is not in the event is not found" {
            val team = Team(TeamId(1), "Lurkers".toTeamName(), null)
            val eventId = EventId(9)
            every { teamRepo.getById(team.id) } returns team
            every { teamRepo.isInEvent(team.id, eventId) } returns false

            shouldThrow<NoSuchElementException> { service.getTeamWithPlayers(team.id, eventId) }
            shouldThrow<NoSuchElementException> { service.addPlayerToTeam(PlayerId(1), team.id, eventId) }
            shouldThrow<NoSuchElementException> { service.removePlayerFromTeam(PlayerId(1), team.id, eventId) }
            shouldThrow<NoSuchElementException> { service.setCaptain(PlayerId(1), team.id, eventId) }
        }

        "removing a player who is not on the roster is not found" {
            val team = Team(TeamId(1), "Lurkers".toTeamName(), null)
            val player = Player(PlayerId(3), PlayerName("ruuffian"))
            val eventId = EventId(9)
            every { teamRepo.getById(team.id) } returns team
            every { teamRepo.isInEvent(team.id, eventId) } returns true
            every { playerRepo.getById(player.id) } returns player
            every { teamRepo.getCaptainId(team.id, eventId) } returns null
            every { teamRepo.endPlayerTeamLink(team.id, eventId, player.id) } returns false

            shouldThrow<NoSuchElementException> { service.removePlayerFromTeam(player.id, team.id, eventId) }
        }

        "a refused roster change writes nothing" {
            val team = Team(TeamId(1), "Lurkers".toTeamName(), null)
            val captain = Player(PlayerId(3), PlayerName("ruuffian"))
            val outsider = Player(PlayerId(4), PlayerName("outsider"))
            val eventId = EventId(9)
            every { teamRepo.getById(team.id) } returns team
            every { teamRepo.isInEvent(team.id, eventId) } returns true
            every { playerRepo.getById(captain.id) } returns captain
            every { playerRepo.getById(outsider.id) } returns outsider
            every { playerRepo.getRoster(team.id, eventId) } returns listOf(captain)
            every { accountRepo.getByPlayerIds(any()) } returns emptyList()
            every { teamRepo.getCaptainId(team.id, eventId) } returns captain.id
            every { teamRepo.getStintsInSeason(outsider.id, eventId) } returns
                listOf(RosterStint(TeamId(2), eventId, active = true))

            shouldThrow<ConflictException> { service.addPlayerToTeam(outsider.id, team.id, eventId) }.reason shouldBe
                "ALREADY_ROSTERED"
            shouldThrow<ConflictException> { service.removePlayerFromTeam(captain.id, team.id, eventId) }
                .reason shouldBe "CAPTAIN_REQUIRES_REPLACEMENT"
            shouldThrow<NoSuchElementException> { service.setCaptain(outsider.id, team.id, eventId) }
            service.setCaptain(captain.id, team.id, eventId).captainId shouldBe captain.id

            verify(exactly = 0) {
                teamRepo.insertPlayerTeamLink(any(), any(), any())
                teamRepo.endPlayerTeamLink(any(), any(), any())
                teamRepo.setCaptain(any(), any(), any())
            }
        }
    })
