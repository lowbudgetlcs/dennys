package com.lowbudgetlcs.domain.history

import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId

interface IHistoryService {
    /**
     * Every event a team entered, newest first.
     *
     * @throws NoSuchElementException if the team doesn't exist
     */
    fun getTeamHistory(id: TeamId): List<HistoryEntry>

    /**
     * Every stint of a player, newest first, with the games they played in it.
     *
     * @throws NoSuchElementException if the player doesn't exist
     */
    fun getPlayerHistory(id: PlayerId): List<HistoryEntry>
}
