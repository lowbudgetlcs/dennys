package com.lowbudgetlcs.api.dto.auth

import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.auth.models.scopes
import com.lowbudgetlcs.domain.user.models.User

sealed interface ApiPrincipal {
    val scopes: Set<Scope>
}

data class UserPrincipal(
    val userId: Int,
    val username: String,
    val roles: Set<Role>,
    override val scopes: Set<Scope> = roles.scopes(),
) : ApiPrincipal

data class KeyPrincipal(
    val keyId: Int,
    val name: String,
    override val scopes: Set<Scope>,
    val rateLimitPerMin: Int,
    val firstParty: Boolean,
) : ApiPrincipal

fun User.toPrincipal(): UserPrincipal = UserPrincipal(id.value, username.value, roles)

fun AppKey.toPrincipal(): KeyPrincipal = KeyPrincipal(id, name, scopes, rateLimitPerMin, firstParty)
