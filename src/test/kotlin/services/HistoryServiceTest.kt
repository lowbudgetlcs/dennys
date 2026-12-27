package services

import com.lowbudgetlcs.domain.history.HistoryService
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import com.lowbudgetlcs.repositories.history.IHistoryRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.mockk.every
import io.mockk.mockk

class HistoryServiceTest :
    StringSpec({
        "no history is empty for a known team or player, and an error for an unknown one" {
            val history = mockk<IHistoryRepository>()
            val teams = mockk<ITeamRepository>()
            val players = mockk<IPlayerRepository>()
            every { history.getByTeam(any()) } returns emptyList()
            every { history.getByPlayer(any()) } returns emptyList()
            every { teams.getById(TeamId(1)) } returns Team(TeamId(1), TeamName("New"), null)
            every { teams.getById(TeamId(2)) } returns null
            every { players.getById(PlayerId(1)) } returns Player(PlayerId(1), PlayerName("new"))
            every { players.getById(PlayerId(2)) } returns null
            val service = HistoryService(history, teams, players)

            service.getTeamHistory(TeamId(1)).shouldBeEmpty()
            service.getPlayerHistory(PlayerId(1)).shouldBeEmpty()
            shouldThrow<NoSuchElementException> { service.getTeamHistory(TeamId(2)) }
            shouldThrow<NoSuchElementException> { service.getPlayerHistory(PlayerId(2)) }
        }
    })
