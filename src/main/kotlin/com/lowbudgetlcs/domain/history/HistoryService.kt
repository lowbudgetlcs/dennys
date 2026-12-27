package com.lowbudgetlcs.domain.history

import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.history.models.entriesFor
import com.lowbudgetlcs.domain.history.models.newestFirst
import com.lowbudgetlcs.domain.history.models.withUnrosteredPlayers
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.repositories.history.IHistoryRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository

class HistoryService(
    private val historyRepo: IHistoryRepository,
    private val teamRepo: ITeamRepository,
    private val playerRepo: IPlayerRepository,
) : IHistoryService {
    override fun getTeamHistory(id: TeamId): List<HistoryEntry> {
        val seasons = historyRepo.getByTeam(id)
        if (seasons.isEmpty()) teamRepo.getById(id) ?: throw NoSuchElementException("Team not found")
        return seasons.map { HistoryEntry(it.withUnrosteredPlayers()) }.newestFirst()
    }

    override fun getPlayerHistory(id: PlayerId): List<HistoryEntry> {
        val seasons = historyRepo.getByPlayer(id)
        if (seasons.isEmpty()) playerRepo.getById(id) ?: throw NoSuchElementException("Player not found")
        return seasons.flatMap { it.entriesFor(id) }.newestFirst()
    }
}
