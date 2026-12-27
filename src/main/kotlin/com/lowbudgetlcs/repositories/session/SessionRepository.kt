package com.lowbudgetlcs.repositories.session

import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.types.UserId
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.jooq.storage.tables.records.SessionsRecord
import org.jooq.storage.tables.references.SESSIONS
import java.time.Instant

class SessionRepository(
    private val dsl: DSLContext,
) : ISessionRepository {
    override fun get(tokenHash: String): Session? =
        dsl.selectFrom(SESSIONS).where(SESSIONS.TOKEN_HASH.eq(tokenHash)).fetchOne(::rowToSession)

    override fun insert(session: Session) {
        dsl
            .insertInto(SESSIONS)
            .set(SESSIONS.TOKEN_HASH, session.tokenHash)
            .set(SESSIONS.USER_ID, session.userId.value)
            .set(SESSIONS.EXPIRES_AT, session.expiresAt)
            .execute()
    }

    override fun renew(
        tokenHash: String,
        expiresAt: Instant,
    ) {
        dsl
            .update(SESSIONS)
            .set(SESSIONS.EXPIRES_AT, expiresAt)
            .where(SESSIONS.TOKEN_HASH.eq(tokenHash))
            .execute()
    }

    override fun delete(tokenHash: String) {
        dsl.deleteFrom(SESSIONS).where(SESSIONS.TOKEN_HASH.eq(tokenHash)).execute()
    }

    override fun deleteForUser(
        userId: UserId,
        keepTokenHash: String?,
    ) {
        val keep = keepTokenHash?.let(SESSIONS.TOKEN_HASH::ne) ?: DSL.noCondition()
        dsl
            .deleteFrom(SESSIONS)
            .where(SESSIONS.USER_ID.eq(userId.value))
            .and(keep)
            .execute()
    }

    override fun deleteExpired() {
        dsl.deleteFrom(SESSIONS).where(SESSIONS.EXPIRES_AT.lt(Instant.now())).execute()
    }

    private fun rowToSession(row: SessionsRecord): Session =
        Session(checkNotNull(row.tokenHash), checkNotNull(row.userId).toUserId(), checkNotNull(row.expiresAt))
}
