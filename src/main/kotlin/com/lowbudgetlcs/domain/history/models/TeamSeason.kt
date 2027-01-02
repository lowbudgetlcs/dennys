package com.lowbudgetlcs.domain.history.models

import com.lowbudgetlcs.domain.event.models.Event
import com.lowbudgetlcs.domain.eventgroup.models.EventGroup
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import com.lowbudgetlcs.domain.series.game.models.Game
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.team.models.Team

/** Everything recorded for a team in one event. [roster] is oldest stint first, with one member per stint. */
data class TeamSeason(
    val eventGroup: EventGroup?,
    val event: Event,
    val team: Team,
    val roster: List<RosterMember>,
    val series: List<PlayedSeries>,
)

/** [stint] is null for someone who played for the team without being rostered. */
data class RosterMember(
    val id: PlayerId,
    val name: PlayerName,
    val stint: Stint? = null,
    val captainStints: List<Stint> = emptyList(),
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
    val stint: Stint? = null,
)

fun List<HistoryEntry>.newestFirst(): List<HistoryEntry> =
    sortedWith(
        compareByDescending<HistoryEntry> { it.season.event.startDate }
            .thenByDescending { it.season.event.id.value }
            .thenByDescending { it.stint?.startedAt },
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
    val memberships = full.roster.filter { it.id == playerId }
    return memberships.map { member ->
        val played =
            series
                .map { s -> s.copy(games = s.games.filter { it.membershipOf(playerId, memberships) == member }) }
                .filter { it.games.isNotEmpty() }
        HistoryEntry(full.copy(series = played), member.stint)
    }
}

private fun PlayedGame.membershipOf(
    playerId: PlayerId,
    memberships: List<RosterMember>,
): RosterMember? {
    val latest = memberships.lastOrNull { it.stint != null && it.stint.startedAt <= game.createdAt }
    return when {
        players == null -> latest?.takeIf { it.stint?.endedAt == null || game.createdAt <= it.stint.endedAt }
        players.any { it.id == playerId } -> latest ?: memberships.first()
        else -> null
    }
}
