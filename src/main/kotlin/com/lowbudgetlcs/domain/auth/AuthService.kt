package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.tokens.IAccessTokenRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import com.sksamuel.hoplite.Masked
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.Instant
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaDuration

private val SESSION_TTL = 7.days.toJavaDuration()

/** Sliding renewal writes at most this often per session. */
private val RENEW_EVERY = 1.hours.toJavaDuration()

class AuthService(
    private val sessionRepo: ISessionRepository,
    private val userRepo: IUserRepository,
    private val tokenRepo: IAccessTokenRepository,
    private val passwordHasher: IHasher,
    private val tokenHasher: IHasher,
) : IAuthService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    override suspend fun login(
        username: Username,
        password: Masked,
    ): String {
        val user = userRepo.getByUsername(username) ?: throw UnauthorizedException("Invalid credentials.")
        requirePassword(user, password)
        if (!user.isActive) throw UnauthorizedException("Inactive user.")
        sessionRepo.deleteExpired()
        val token = newSecret()
        sessionRepo.insert(Session(tokenHasher.hash(token), user.id, Instant.now() + SESSION_TTL))
        logger.debug("Started a session for '{}'.", user.username)
        return token
    }

    override suspend fun authenticate(token: String): User {
        val pat = tokenRepo.getByTokenHash(tokenHasher.hash(token)) ?: throw UnauthorizedException("Invalid token.")
        if (pat.expiresAt.isBefore(Instant.now())) throw UnauthorizedException("Token has expired.")
        return userRepo.getById(pat.userId) ?: throw UnauthorizedException("Invalid token.")
    }

    override suspend fun validateSession(token: String): User {
        val session = sessionRepo.get(tokenHasher.hash(token)) ?: throw UnauthorizedException("Invalid session.")
        val now = Instant.now()
        if (session.expiresAt.isBefore(now)) throw UnauthorizedException("Session has expired.")
        val user =
            userRepo.getById(session.userId)?.takeIf { it.isActive } ?: throw UnauthorizedException("Inactive user.")
        if (session.expiresAt.isBefore(now + SESSION_TTL - RENEW_EVERY)) {
            sessionRepo.renew(session.tokenHash, now + SESSION_TTL)
        }
        return user
    }

    override suspend fun logout(token: String) {
        sessionRepo.delete(tokenHasher.hash(token))
    }

    override suspend fun changePassword(
        userId: UserId,
        sessionToken: String,
        currentPassword: Masked,
        newPassword: Masked,
    ) {
        val user = userRepo.getById(userId) ?: throw UnauthorizedException("Invalid session.")
        requirePassword(user, currentPassword)
        requireValidPassword(newPassword.value)
        userRepo.updatePassword(userId, passwordHasher.hash(newPassword.value))
        sessionRepo.deleteForUser(userId, keepTokenHash = tokenHasher.hash(sessionToken))
    }

    private suspend fun requirePassword(
        user: User,
        password: Masked,
    ) {
        if (!passwordHasher.verify(
                password.value,
                user.passwordHash,
            )
        ) {
            throw UnauthorizedException("Invalid credentials.")
        }
    }
}
