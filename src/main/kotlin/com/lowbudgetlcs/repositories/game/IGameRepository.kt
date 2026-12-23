package com.lowbudgetlcs.repositories.game

import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.game.models.NewGame
import com.lowbudgetlcs.domain.series.game.models.types.GameId
import com.lowbudgetlcs.domain.series.models.types.SeriesId

interface IGameRepository {
    fun getById(id: GameId): Game?

    fun getBySeriesId(id: SeriesId): List<Game>

    /** Games with a Riot match id but no stored Riot match data or timeline, newest first. */
    fun getMissingRiotMatchData(limit: Int): List<Game>

    fun insert(newGame: NewGame): Game?
}
