package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.config.CookieConfig
import com.lowbudgetlcs.domain.auth.models.FreshAccessToken
import com.lowbudgetlcs.domain.auth.models.NewAccessToken
import com.lowbudgetlcs.domain.auth.models.NewSession
import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.Username
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.tokens.IAccessTokenRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import com.sksamuel.hoplite.Masked
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID

class AuthService(
    private val sessionRepo: ISessionRepository,
    private val userRepo: IUserRepository,
    private val tokenRepo: IAccessTokenRepository,
    private val passwordHasher: IHasher,
    private val tokenHasher: IHasher,
    private val cookieConfig: CookieConfig,
) : IAuthService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    override suspend fun authenticate(
        username: Username,
        password: Masked,
    ): User {
        logger.debug("Authenticating $username...")
        val user = userRepo.getByUsername(username) ?: throw UnauthorizedException("Invalid credentials.")
        logger.debug("Found user {}.", user)
        if (passwordHasher.verify(
                password.value,
                user.passwordHash,
            )
        ) {
            logger.debug("Checking if user is active...")
            if (user.isActive) {
                return user
            } else {
                throw UnauthorizedException("Inactive user.")
            }
        } else {
            throw UnauthorizedException("Invalid credentials.")
        }
    }

    override suspend fun authenticate(token: String): User {
        val tokenHash = tokenHasher.hash(token)
        logger.debug("Authenticating $tokenHash...")
        val pat = tokenRepo.getByTokenHash(tokenHash) ?: throw UnauthorizedException("Invalid token.")
        if (tokenHasher.verify(token, pat.tokenHash)) {
            logger.debug("Checking if token is expired...")
            if (pat.expiresAt.isAfter(Instant.now())) {
                val user = userRepo.getById(pat.userId) ?: throw UnauthorizedException("Invalid token.")
                return user
            } else {
                throw UnauthorizedException("Token has expired.")
            }
        } else {
            throw UnauthorizedException("Invalid token.")
        }
    }

    // TODO: Pass in the actual session created by KTOR instead of creating it ourself...
    override fun createSession(user: User): Session {
        logger.debug("Starting session for '${user.username}'...")
        val newSession = NewSession(user, Instant.now().plusSeconds(cookieConfig.expiration))
        if (user.isActive) return sessionRepo.insert(newSession) ?: throw DatabaseException("An unkown error occured.")
        throw UnauthorizedException("This user is locked.")
    }

    override fun clearSession(session: Session) {
        sessionRepo.delete(session.id)
    }

    override fun validateSession(session: Session): User {
        logger.debug("Validating session {}...", session.id)
        val saved = sessionRepo.getById(session.id) ?: throw UnauthorizedException("Session not found.")
        if (saved.expiresAt.isBefore(Instant.now())) {
            clearSession(session)
            throw UnauthorizedException("Session has expired.")
        } else if (saved.userId != session.userId) {
            throw UnauthorizedException("Invalid session.")
        }
        return userRepo.getById(saved.userId)?.takeIf { it.isActive } ?: throw UnauthorizedException("Inactive user.")
    }

    override suspend fun createAccessToken(newToken: NewAccessToken): FreshAccessToken {
        val token = UUID.randomUUID().toString()
        val tokenHash = tokenHasher.hash(token)
        tokenRepo.insert(newToken, tokenHash) ?: DatabaseException("An unknown error occured.")
        return FreshAccessToken(token)
    }

    override fun cleanupExpiredSessions() {
        logger.debug("Cleaning up expired sessions...")
        val expiredSessions = sessionRepo.getAll().filter { it.expiresAt < Instant.now() }
        logger.debug("Found ${expiredSessions.size} expired sessions...")
        for (expiredSession in expiredSessions) {
            clearSession(expiredSession)
        }
        logger.debug("Session cleanup complete!")
    }
}
