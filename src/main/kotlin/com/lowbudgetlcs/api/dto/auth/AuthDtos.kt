package com.lowbudgetlcs.api.dto.auth

import kotlinx.serialization.Serializable

@Serializable
data class LoginDto(
    val username: String,
    val password: String,
) {
    override fun toString(): String = "LoginDto(username=$username)"
}

@Serializable
data class ChangePasswordDto(
    val currentPassword: String,
    val newPassword: String,
) {
    override fun toString(): String = "ChangePasswordDto"
}

@Serializable
data class MeDto(
    val id: Int,
    val username: String,
    val roles: List<String>,
    val scopes: List<String>,
)

fun UserPrincipal.toMeDto(): MeDto = MeDto(userId, username, roles.map { it.name }, scopes.map { it.value })
