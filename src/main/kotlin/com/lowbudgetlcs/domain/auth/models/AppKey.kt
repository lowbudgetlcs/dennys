package com.lowbudgetlcs.domain.auth.models

import java.time.Instant

const val DEFAULT_KEY_RATE_LIMIT = 60

data class AppKey(
    val id: Int,
    val name: String,
    val owner: String,
    val scopes: Set<Scope>,
    val rateLimitPerMin: Int,
    val firstParty: Boolean,
    val createdAt: Instant,
    val expiresAt: Instant?,
)

data class NewAppKey(
    val name: String,
    val owner: String,
    val scopes: Set<Scope> = Scope.READS,
    val rateLimitPerMin: Int = DEFAULT_KEY_RATE_LIMIT,
    val firstParty: Boolean = false,
    val expiresAt: Instant? = null,
)

/** The only time the key's plaintext exists: it's shown to the Admin once and stored as a hash. */
data class IssuedAppKey(
    val key: String,
    val appKey: AppKey,
)
