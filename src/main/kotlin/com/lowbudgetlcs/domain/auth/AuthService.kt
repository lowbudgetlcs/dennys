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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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

    // A missing user still pays for one verify, so response time doesn't reveal which usernames exist.
    private val absentUserHash =
        CoroutineScope(Dispatchers.IO).async(start = CoroutineStart.LAZY) { passwordHasher.hash(newSecret()) }

    override suspend fun login(
        username: Username,
        password: Masked,
    ): String {
        val user = userRepo.getByUsername(username)
        val matches = passwordMatches(password, user?.passwordHash ?: absentUserHash.await())
        if (user == null || !matches || !user.isActive) throw UnauthorizedException("Invalid credentials.")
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
        if (!passwordMatches(currentPassword, user.passwordHash)) throw UnauthorizedException("Invalid credentials.")
        requireValidPassword(newPassword.value)
        userRepo.updatePassword(userId, passwordHasher.hash(newPassword.value))
        sessionRepo.deleteForUser(userId, keepTokenHash = tokenHasher.hash(sessionToken))
    }

    // No stored password is this long, and Argon2's cost grows with input, so don't hash it at all.
    private suspend fun passwordMatches(
        password: Masked,
        hash: String,
    ): Boolean = password.value.length <= MAX_PASSWORD_LENGTH && passwordHasher.verify(password.value, hash)
}
