package com.lowbudgetlcs.domain.team.models

import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.team.models.types.TeamName

data class NewTeam(
    val name: TeamName,
    val logo: String? = null,
    val eventId: EventId? = null,
)
