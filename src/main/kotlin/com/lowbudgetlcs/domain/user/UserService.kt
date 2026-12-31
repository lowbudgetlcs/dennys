package com.lowbudgetlcs.domain.user

import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.requireValidPassword
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import com.sksamuel.hoplite.Masked
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class UserService(
    private val repo: IUserRepository,
    private val sessionRepo: ISessionRepository,
    private val passwordHasher: IHasher,
) : IUserService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    override fun list(): List<User> = repo.getAll()

    override suspend fun create(
        username: Username,
        password: Masked,
        roles: Set<Role>,
    ): User {
        requireRoles(roles)
        requireValidPassword(password.value)
        check(repo.getByUsername(username) == null) { "Username '${username.value}' is taken." }
        return repo.insert(NewUser(username, passwordHasher.hash(password.value), roles))
            ?: throw DatabaseException("The user was not stored.")
    }

    override fun update(
        actingAdmin: UserId,
        id: UserId,
        roles: Set<Role>?,
        isActive: Boolean?,
    ): User {
        roles?.let(::requireRoles)
        // Guards against an Admin locking the last Admin out by demoting or deactivating themselves.
        if (id == actingAdmin && (roles != null || isActive == false)) {
            throw InvalidRequestException("Admins can't change their own roles or deactivate themselves.")
        }
        val user =
            repo.update(id, roles, isActive) ?: throw NoSuchElementException("User with id '${id.value}' not found.")
        if (!user.isActive) sessionRepo.deleteForUser(id)
        return user
    }

    override suspend fun resetPassword(
        id: UserId,
        password: Masked,
    ) {
        requireValidPassword(password.value)
        repo.getById(id) ?: throw NoSuchElementException("User with id '${id.value}' not found.")
        repo.updatePassword(id, passwordHasher.hash(password.value))
        sessionRepo.deleteForUser(id)
    }

    override suspend fun seedAdmin(
        username: Username,
        password: Masked,
    ) {
        if (repo.getAll().any { it.isActive && Role.ADMIN in it.roles }) return
        if (repo.getByUsername(username) != null) {
            logger.warn("No active Admin exists, but '{}' is taken by a non-Admin; not seeding.", username.value)
            return
        }
        logger.info("No active Admin exists; seeding '{}'.", username.value)
        create(username, password, setOf(Role.ADMIN))
        logger.info("Admin account '{}' is ready.", username.value)
    }

    private fun requireRoles(roles: Set<Role>) {
        if (roles.isEmpty()) throw InvalidRequestException("A user needs at least one role.")
    }
}
