package com.lowbudgetlcs.domain.team.models

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.team.models.types.TeamId

/** One spell of a player on a team's roster in one event. */
data class RosterStint(
    val teamId: TeamId,
    val eventId: EventId,
    val active: Boolean,
)

/**
 * Rulebook checks for joining [teamId] in [eventId], given the player's stints in that season, oldest first.
 *
 * @throws ConflictException with reason `ALREADY_ROSTERED` (§3.2.3) or `RETURNING_PLAYER` (§3.2.1)
 */
fun List<RosterStint>.checkCanJoin(
    teamId: TeamId,
    eventId: EventId,
) {
    // The same team may hold the player in another event of the season, such as separate playoffs.
    find { it.active && (it.teamId != teamId || it.eventId == eventId) }?.let {
        throw ConflictException(
            "Player is already on team ${it.teamId.value}'s roster in event ${it.eventId.value}. Remove them first.",
            reason = "ALREADY_ROSTERED",
        )
    }
    if (dropWhile { it.teamId != teamId }.any { it.teamId != teamId }) {
        throw ConflictException(
            "Player left team ${teamId.value} for another team this season and can't return to it.",
            reason = "RETURNING_PLAYER",
        )
    }
}
