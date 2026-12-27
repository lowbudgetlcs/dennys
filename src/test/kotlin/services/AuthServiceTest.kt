package services

import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.AuthService
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.auth.models.toMasked
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.hashing.Sha256Hasher
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeBetween
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

private val sha = Sha256Hasher()

// Nothing here may use runBlocking, including `coEvery` and `coVerify`: it runs other tests on this thread
// while it waits, and they corrupt MockK's per-thread state.
private suspend fun hashOf(token: String) = sha.hash(token)

private val user = User(7.toUserId(), "organizer".toUsername(), "hash:right", true, setOf(Role.ORGANIZER))

private class FakeHasher : IHasher {
    val verified = CopyOnWriteArrayList<String>()

    override suspend fun hash(input: String) = "hash:$input"

    override suspend fun verify(
        input: String,
        expectedHash: String,
    ): Boolean {
        verified += input
        return hash(input) == expectedHash
    }
}

private class AuthFixture(
    storedUser: User = user,
    storedSession: Session? = null,
) {
    val sessions = mockk<ISessionRepository>(relaxed = true)
    val users = mockk<IUserRepository>(relaxed = true)
    val passwords = FakeHasher()
    val service = AuthService(sessions, users, passwords, sha)

    init {
        every { users.getByUsername(storedUser.username) } returns storedUser
        every { users.getById(storedUser.id) } returns storedUser
        every { sessions.get(any()) } returns storedSession
    }
}

private suspend fun sessionExpiringIn(
    token: String,
    duration: Duration,
) = Session(hashOf(token), user.id, Instant.now() + duration)

class AuthServiceTest :
    StringSpec({
        "login stores only the token's hash, expiring in 7 days, and sweeps expired sessions" {
            val f = AuthFixture()
            val stored = slot<Session>()
            every { f.sessions.insert(capture(stored)) } just runs

            val token = f.service.login(user.username, "right".toMasked())

            token shouldMatch Regex("[A-Za-z0-9_-]{43}")
            stored.captured.tokenHash shouldBe hashOf(token)
            Duration.between(Instant.now(), stored.captured.expiresAt).toHours().shouldBeBetween(167, 168)
            verify { f.sessions.deleteExpired() }
        }

        "login rejects a wrong password and an inactive user" {
            shouldThrow<UnauthorizedException> { AuthFixture().service.login(user.username, "wrong".toMasked()) }
            val inactive = AuthFixture(user.copy(isActive = false))
            shouldThrow<UnauthorizedException> { inactive.service.login(user.username, "right".toMasked()) }
            verify(exactly = 0) { inactive.sessions.insert(any()) }
        }

        "an unknown username pays for one verify and fails like a wrong password; so does an inactive user" {
            val f = AuthFixture()
            every { f.users.getByUsername("ghost".toUsername()) } returns null
            val unknown =
                shouldThrow<UnauthorizedException> { f.service.login("ghost".toUsername(), "right".toMasked()) }
            f.passwords.verified shouldContainExactly listOf("right")

            val inactive = AuthFixture(user.copy(isActive = false))
            val deactivated =
                shouldThrow<UnauthorizedException> { inactive.service.login(user.username, "right".toMasked()) }
            val wrong =
                shouldThrow<UnauthorizedException> { AuthFixture().service.login(user.username, "wrong".toMasked()) }
            listOf(unknown.message, deactivated.message) shouldBe listOf(wrong.message, wrong.message)
        }

        "a password over 128 characters is rejected without hashing it" {
            val f = AuthFixture()
            shouldThrow<UnauthorizedException> { f.service.login(user.username, "x".repeat(129).toMasked()) }
            f.passwords.verified.shouldBeEmpty()
        }

        "an unknown or expired session is rejected" {
            shouldThrow<UnauthorizedException> { AuthFixture(storedSession = null).service.validateSession("t") }
            val expired = AuthFixture(storedSession = sessionExpiringIn("t", Duration.ofSeconds(-1)))
            shouldThrow<UnauthorizedException> { expired.service.validateSession("t") }
        }

        "a deactivated user's session is rejected" {
            val f = AuthFixture(user.copy(isActive = false), sessionExpiringIn("t", Duration.ofDays(7)))
            shouldThrow<UnauthorizedException> { f.service.validateSession("t") }
        }

        "a session slides to 7 days, writing at most once an hour" {
            val fresh = AuthFixture(storedSession = sessionExpiringIn("t", Duration.ofDays(7).minusMinutes(59)))
            fresh.service.validateSession("t") shouldBe user
            verify(exactly = 0) { fresh.sessions.renew(any(), any()) }

            val stale = AuthFixture(storedSession = sessionExpiringIn("t", Duration.ofDays(6)))
            val renewedTo = slot<Instant>()
            val tokenHash = hashOf("t")
            every { stale.sessions.renew(tokenHash, capture(renewedTo)) } just runs
            stale.service.validateSession("t") shouldBe user
            Duration.between(Instant.now(), renewedTo.captured).toHours().shouldBeBetween(167, 168)
        }

        "a password change checks the current password and keeps only the calling session" {
            val f = AuthFixture()
            shouldThrow<UnauthorizedException> {
                f.service.changePassword(user.id, "t", "wrong".toMasked(), "new-password".toMasked())
            }
            shouldThrow<InvalidRequestException> {
                f.service.changePassword(user.id, "t", "right".toMasked(), "short".toMasked())
            }
            verify(exactly = 0) { f.users.updatePassword(any(), any()) }

            f.service.changePassword(user.id, "t", "right".toMasked(), "new-password".toMasked())
            verify { f.users.updatePassword(user.id, "hash:new-password") }
            val tokenHash = hashOf("t")
            verify { f.sessions.deleteForUser(user.id, tokenHash) }
        }
    })
