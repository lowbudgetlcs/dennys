package com.lowbudgetlcs.repositories.appkeys

import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.repositories.DatabaseException
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.jooq.storage.tables.records.AppKeysRecord
import org.jooq.storage.tables.references.APP_KEYS
import java.time.Instant

class AppKeyRepository(
    private val dsl: DSLContext,
) : IAppKeyRepository {
    override fun findUsable(keyHash: String): AppKey? =
        dsl
            .selectFrom(APP_KEYS)
            .where(APP_KEYS.KEY_HASH.eq(keyHash))
            .and(APP_KEYS.REVOKED_AT.isNull)
            .and(APP_KEYS.EXPIRES_AT.isNull.or(APP_KEYS.EXPIRES_AT.gt(Instant.now())))
            .fetchOne(::rowToAppKey)

    override fun listUnrevoked(): List<AppKey> =
        dsl
            .selectFrom(APP_KEYS)
            .where(APP_KEYS.REVOKED_AT.isNull)
            .orderBy(APP_KEYS.ID)
            .fetch(::rowToAppKey)

    override fun insert(
        newKey: NewAppKey,
        keyHash: String,
        issuedBy: UserId,
    ): AppKey =
        dsl
            .insertInto(APP_KEYS)
            .set(APP_KEYS.KEY_HASH, keyHash)
            .set(APP_KEYS.NAME, newKey.name)
            .set(APP_KEYS.OWNER, newKey.owner)
            .set(APP_KEYS.SCOPES, newKey.scopes.toColumn())
            .set(APP_KEYS.RATE_LIMIT_PER_MIN, newKey.rateLimitPerMin)
            .set(APP_KEYS.FIRST_PARTY, newKey.firstParty)
            .set(APP_KEYS.EXPIRES_AT, newKey.expiresAt)
            .set(APP_KEYS.USER_ID, issuedBy.value)
            .returning()
            .fetchOne(::rowToAppKey) ?: throw DatabaseException("The App key was not stored.")

    override fun changeScopes(
        id: Int,
        add: Set<Scope>,
        remove: Set<Scope>,
    ): Set<Scope>? {
        // One statement, so concurrent changes can't lose each other's scopes, and repeating it changes nothing.
        val merged =
            DSL.field(
                "array(select distinct s from unnest({0} || {1}) s where s <> all({2}) order by s)",
                APP_KEYS.SCOPES.dataType,
                APP_KEYS.SCOPES,
                DSL.`val`(add.toColumn(), APP_KEYS.SCOPES.dataType),
                DSL.`val`(remove.toColumn(), APP_KEYS.SCOPES.dataType),
            )
        return dsl
            .update(APP_KEYS)
            .set(APP_KEYS.SCOPES, merged)
            .where(APP_KEYS.ID.eq(id))
            .and(APP_KEYS.REVOKED_AT.isNull)
            .returning(APP_KEYS.SCOPES)
            .fetchOne()
            ?.get(APP_KEYS.SCOPES)
            ?.toScopes()
    }

    override fun revoke(id: Int): Boolean =
        dsl
            .update(APP_KEYS)
            .set(APP_KEYS.REVOKED_AT, DSL.coalesce(APP_KEYS.REVOKED_AT, DSL.`val`(Instant.now())))
            .where(APP_KEYS.ID.eq(id))
            .execute() > 0

    private fun Set<Scope>.toColumn(): Array<String?> = map { it.value }.toTypedArray()

    private fun Array<String?>.toScopes(): Set<Scope> = mapNotNull { it?.let(Scope::fromValue) }.toSet()

    private fun rowToAppKey(row: AppKeysRecord): AppKey =
        AppKey(
            id = checkNotNull(row.id),
            name = checkNotNull(row.name),
            owner = checkNotNull(row.owner),
            scopes = checkNotNull(row.scopes).toScopes(),
            rateLimitPerMin = checkNotNull(row.rateLimitPerMin),
            firstParty = checkNotNull(row.firstParty),
            createdAt = checkNotNull(row.createdAt),
            expiresAt = row.expiresAt,
        )
}
