package com.lowbudgetlcs.domain.history.models

import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.eventgroup.models.EventGroup
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.team.models.Team
import java.time.Instant

/** Everything recorded for a team in one event. [roster] is oldest stint first, with one member per stint. */
data class TeamSeason(
    val eventGroup: EventGroup?,
    val event: Event,
    val team: Team,
    val roster: List<RosterMember>,
    val series: List<PlayedSeries>,
)

/** [joinedAt] is null for someone who played for the team without being rostered. */
data class RosterMember(
    val id: PlayerId,
    val name: PlayerName,
    val joinedAt: Instant? = null,
    val leftAt: Instant? = null,
    val captainStints: List<CaptainStint> = emptyList(),
)

/** One spell as captain. [endedAt] is null while it is active. */
data class CaptainStint(
    val startedAt: Instant,
    val endedAt: Instant?,
)

data class PlayedSeries(
    val series: Series,
    val games: List<PlayedGame>,
)

/** [players] are the team's known players in the game, or null when Riot match data isn't stored. */
data class PlayedGame(
    val game: Game,
    val players: List<RosterMember>?,
)

/** A team's season, or one player's stint in it. */
data class HistoryEntry(
    val season: TeamSeason,
    val joinedAt: Instant? = null,
    val leftAt: Instant? = null,
)

fun List<HistoryEntry>.newestFirst(): List<HistoryEntry> =
    sortedWith(
        compareByDescending<HistoryEntry> { it.season.event.startDate }
            .thenByDescending { it.season.event.id.value }
            .thenByDescending { it.joinedAt },
    )

/** Adds the players who played without being rostered. */
fun TeamSeason.withUnrosteredPlayers(): TeamSeason {
    val rostered = roster.map { it.id }.toSet()
    val unrostered =
        series
            .flatMap { it.games }
            .flatMap { it.players.orEmpty() }
            .distinctBy { it.id }
            .filter { it.id !in rostered }
    return copy(roster = roster + unrostered)
}

/** One entry per stint of the player, each with only the games they played in it. */
fun TeamSeason.entriesFor(playerId: PlayerId): List<HistoryEntry> {
    val full = withUnrosteredPlayers()
    val stints = full.roster.filter { it.id == playerId }
    return stints.map { stint ->
        val played =
            series
                .map { s -> s.copy(games = s.games.filter { it.stintOf(playerId, stints) == stint }) }
                .filter { it.games.isNotEmpty() }
        HistoryEntry(full.copy(series = played), stint.joinedAt, stint.leftAt)
    }
}

private fun PlayedGame.stintOf(
    playerId: PlayerId,
    stints: List<RosterMember>,
): RosterMember? {
    val latest = stints.lastOrNull { it.joinedAt != null && it.joinedAt <= game.createdAt }
    return when {
        players == null -> latest?.takeIf { it.leftAt == null || game.createdAt <= it.leftAt }
        players.any { it.id == playerId } -> latest ?: stints.first()
        else -> null
    }
}
