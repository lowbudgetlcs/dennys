package com.lowbudgetlcs.domain.series.models

import com.lowbudgetlcs.domain.team.models.types.TeamId
import java.time.Instant

/** A series with its game score and last activity, enough to draw it on a schedule without its codes and games. */
data class SeriesSummary(
    val series: Series,
    val gamesWon: Map<TeamId, Int>,
    val lastCodeIssuedAt: Instant?,
    val lastGameAt: Instant?,
)
