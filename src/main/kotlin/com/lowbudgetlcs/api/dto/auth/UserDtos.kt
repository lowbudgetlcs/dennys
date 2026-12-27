package com.lowbudgetlcs.api.dto.auth

import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.User
import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    val id: Int,
    val username: String,
    val roles: List<Role>,
    val isActive: Boolean,
)

@Serializable
data class NewUserDto(
    val username: String,
    val password: String,
    val roles: Set<Role>,
) {
    override fun toString(): String = "NewUserDto(username=$username, roles=$roles)"
}

@Serializable
data class PatchUserDto(
    val roles: Set<Role>? = null,
    val isActive: Boolean? = null,
)

@Serializable
data class SetPasswordDto(
    val password: String,
) {
    override fun toString(): String = "SetPasswordDto"
}

fun User.toDto(): UserDto = UserDto(id.value, username.value, roles.sorted(), isActive)
