package com.lowbudgetlcs.repositories.user

import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username

interface IUserRepository {
    fun getAll(): List<User>

    fun getById(id: UserId): User?

    fun getByUsername(username: Username): User?

    fun insert(newUser: NewUser): User?

    /** The user after the change, or null when there is no user with [id]. Null fields stay as they are. */
    fun update(
        id: UserId,
        roles: Set<Role>?,
        isActive: Boolean?,
    ): User?

    fun updatePassword(
        id: UserId,
        passwordHash: String,
    )
}
