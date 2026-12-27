package com.lowbudgetlcs.domain.user.models

import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.types.Username

data class NewUser(
    val username: Username,
    val passwordHash: String,
    val roles: Set<Role>,
    val isActive: Boolean = true,
)
