package com.lowbudgetlcs.repositories.user

import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.storage.tables.references.USERS

class UserRepostitory(
    private val dsl: DSLContext,
) : IUserRepository {
    override fun getAll(): List<User> = selectUsers().fetch(::rowToUser)

    override fun getById(id: UserId): User? = selectUsers().where(USERS.ID.eq(id.value)).fetchOne(::rowToUser)

    override fun getByUsername(username: Username): User? =
        selectUsers().where(USERS.USERNAME.eq(username.value)).fetchOne(::rowToUser)

    override fun insert(newUser: NewUser): User? {
        val insertedId =
            dsl
                .insertInto(
                    USERS,
                ).set(USERS.USERNAME, newUser.username.value)
                .set(USERS.PASSWORD_HASH, newUser.passwordHash)
                .set(USERS.IS_ACTIVE, newUser.isActive)
                .set(USERS.ROLES, newUser.roles.map { it.name }.toTypedArray())
                .returning(USERS.ID)
                .fetchOne()
                ?.get(USERS.ID)
        return insertedId?.toUserId()?.let(::getById)
    }

    override fun update(
        id: UserId,
        roles: Set<Role>?,
        isActive: Boolean?,
    ): User? {
        val changes =
            buildMap<Field<*>, Any> {
                roles?.let { put(USERS.ROLES, it.map(Role::name).toTypedArray()) }
                isActive?.let { put(USERS.IS_ACTIVE, it) }
            }
        if (changes.isNotEmpty()) {
            dsl
                .update(USERS)
                .set(changes)
                .where(USERS.ID.eq(id.value))
                .execute()
        }
        return getById(id)
    }

    override fun updatePassword(
        id: UserId,
        passwordHash: String,
    ) {
        dsl
            .update(USERS)
            .set(USERS.PASSWORD_HASH, passwordHash)
            .where(USERS.ID.eq(id.value))
            .execute()
    }

    private fun selectUsers() =
        dsl
            .select(
                USERS.ID,
                USERS.USERNAME,
                USERS.PASSWORD_HASH,
                USERS.IS_ACTIVE,
                USERS.ROLES,
            ).from(USERS)

    fun rowToUser(row: Record): User? {
        val userId = row[USERS.ID]?.toUserId() ?: return null
        val username = row[USERS.USERNAME] ?: return null
        val password = row[USERS.PASSWORD_HASH] ?: return null
        val isActive = row[USERS.IS_ACTIVE] ?: return null
        val roles = row[USERS.ROLES]?.mapNotNull { it?.let(Role::valueOf) }?.toSet() ?: return null
        return User(
            id = userId,
            username = username.toUsername(),
            passwordHash = password,
            isActive = isActive,
            roles = roles,
        )
    }
}
