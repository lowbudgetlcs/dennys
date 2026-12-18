package com.lowbudgetlcs.repositories.session

import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.user.models.types.UserId
import java.time.Instant

interface ISessionRepository {
    fun get(tokenHash: String): Session?

    fun insert(session: Session)

    fun renew(
        tokenHash: String,
        expiresAt: Instant,
    )

    fun delete(tokenHash: String)

    /** Deletes every session of [userId] except [keepTokenHash], when given. */
    fun deleteForUser(
        userId: UserId,
        keepTokenHash: String? = null,
    )

    fun deleteExpired()
}
