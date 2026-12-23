package com.lowbudgetlcs.repositories.history

import com.lowbudgetlcs.domain.history.models.TeamSeason
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.types.TeamId

interface IHistoryRepository {
    /** Every event the team entered, in one query. */
    fun getByTeam(id: TeamId): List<TeamSeason>

    /** Every team and event the player was rostered in or played for, in one query. */
    fun getByPlayer(id: PlayerId): List<TeamSeason>
}
