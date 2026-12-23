package com.lowbudgetlcs.domain.team.models

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.team.models.types.TeamName

data class TeamUpdate(
    val name: TeamName? = null,
    val logo: PatchField<String?> = PatchField.Unset,
)
