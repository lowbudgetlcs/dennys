package com.lowbudgetlcs.domain.auth.models

import com.lowbudgetlcs.domain.InvalidRequestException

enum class Scope(
    val value: String,
) {
    EVENTS_READ("events:read"),
    EVENTS_WRITE("events:write"),
    TEAMS_READ("teams:read"),
    TEAMS_WRITE("teams:write"),
    PLAYERS_READ("players:read"),
    PLAYERS_WRITE("players:write"),
    SERIES_READ("series:read"),
    SERIES_WRITE("series:write"),
    STATS_READ("stats:read"),
    CODES_WRITE("codes:write"),
    RESULTS_WRITE("results:write"),
    ADMIN("admin"),
    ;

    companion object {
        val READS: Set<Scope> = entries.filter { it.value.endsWith(":read") }.toSet()
        val WRITES: Set<Scope> = entries.filter { it.value.endsWith(":write") }.toSet()

        fun fromValue(value: String): Scope? = entries.firstOrNull { it.value == value }

        /** Scopes an App key may hold: unknown names and `admin` are rejected. */
        fun forAppKey(values: Collection<String>): Set<Scope> =
            values.mapTo(mutableSetOf()) { value ->
                fromValue(value)?.takeIf { it != ADMIN }
                    ?: throw InvalidRequestException("'$value' is not a scope an App key can hold.")
            }
    }
}

/** Fixed scope bundles for human users. App keys carry their own scopes instead. */
enum class Role(
    val scopes: Set<Scope>,
) {
    ADMIN(Scope.entries.toSet()),
    ORGANIZER(Scope.READS + Scope.WRITES),
}

fun Set<Role>.scopes(): Set<Scope> = flatMapTo(mutableSetOf()) { it.scopes }
