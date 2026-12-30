package com.lowbudgetlcs.domain.user

import com.lowbudgetlcs.config.Masked
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username

/** Admin management of human accounts. Self-service lives in the auth service. */
interface IUserService {
    fun list(): List<User>

    suspend fun create(
        username: Username,
        password: Masked,
        roles: Set<Role>,
    ): User

    /** Changes roles or active status for [id] on behalf of [actingAdmin]. Deactivating signs the user out. */
    fun update(
        actingAdmin: UserId,
        id: UserId,
        roles: Set<Role>?,
        isActive: Boolean?,
    ): User

    /** Sets a temporary password and signs the user out everywhere. */
    suspend fun resetPassword(
        id: UserId,
        password: Masked,
    )

    /** Creates [username] as an Admin when no active Admin exists, so a fresh database can be administered. */
    suspend fun seedAdmin(
        username: Username,
        password: Masked,
    )
}
