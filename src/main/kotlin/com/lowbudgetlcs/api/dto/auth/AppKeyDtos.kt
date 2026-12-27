package com.lowbudgetlcs.api.dto.auth

import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.DEFAULT_KEY_RATE_LIMIT
import com.lowbudgetlcs.domain.auth.models.IssuedAppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.serializers.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class AppKeyDto(
    val id: Int,
    val name: String,
    val owner: String,
    val scopes: List<String>,
    val rateLimitPerMin: Int,
    val firstParty: Boolean,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant?,
)

/** Carries the plaintext key, which is never returned again. */
@Serializable
data class IssuedAppKeyDto(
    val key: String,
    val id: Int,
    val name: String,
    val owner: String,
    val scopes: List<String>,
    val rateLimitPerMin: Int,
    val firstParty: Boolean,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant?,
)

@Serializable
data class NewAppKeyDto(
    val name: String,
    val owner: String,
    val scopes: List<String>? = null,
    val rateLimitPerMin: Int = DEFAULT_KEY_RATE_LIMIT,
    val firstParty: Boolean = false,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant? = null,
)

@Serializable
data class AppKeyScopesPatchDto(
    val add: List<String> = emptyList(),
    val remove: List<String> = emptyList(),
)

fun Set<Scope>.toScopeValues(): List<String> = map { it.value }.sorted()

fun AppKey.toDto(): AppKeyDto =
    AppKeyDto(id, name, owner, scopes.toScopeValues(), rateLimitPerMin, firstParty, createdAt, expiresAt)

fun IssuedAppKey.toDto(): IssuedAppKeyDto =
    with(appKey) {
        IssuedAppKeyDto(key, id, name, owner, scopes.toScopeValues(), rateLimitPerMin, firstParty, createdAt, expiresAt)
    }

fun NewAppKeyDto.toNewAppKey(): NewAppKey =
    NewAppKey(
        name = name,
        owner = owner,
        scopes = scopes?.let(Scope::forAppKey) ?: Scope.READS,
        rateLimitPerMin = rateLimitPerMin,
        firstParty = firstParty,
        expiresAt = expiresAt,
    )
