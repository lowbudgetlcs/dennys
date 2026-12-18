package services

import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.AppKeyService
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.hashing.Sha256Hasher
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.appkeys.IAppKeyRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.mockk.every
import io.mockk.mockk
import routes.InMemoryAppKeys
import java.time.Instant

class AppKeyServiceTest :
    StringSpec({
        val sha = Sha256Hasher()

        "an issued key is dny_ plus 32 random bytes, stored only as its hash, and authenticates" {
            val repo = InMemoryAppKeys()
            val service = AppKeyService(repo, sha)

            val issued = service.issue(NewAppKey("todd", "discord:todd"), 1.toUserId())

            issued.key shouldMatch Regex("dny_[A-Za-z0-9_-]{43}")
            repo.rows.keys shouldBe setOf(sha.hash(issued.key))
            service.authenticate(issued.key) shouldBe issued.appKey
            shouldThrow<UnauthorizedException> { service.authenticate("dny_unknown") }
        }

        "a key the database didn't store is an error, not a key" {
            val failing =
                mockk<IAppKeyRepository> {
                    every { insert(any(), any(), any()) } throws
                        DatabaseException("down")
                }
            shouldThrow<DatabaseException> { AppKeyService(failing, sha).issue(NewAppKey("n", "o"), 1.toUserId()) }
        }

        "issuing rejects blank names, a non-positive limit and a past expiry" {
            val service = AppKeyService(InMemoryAppKeys(), sha)
            listOf(
                NewAppKey(" ", "o"),
                NewAppKey("n", "o", rateLimitPerMin = 0),
                NewAppKey("n", "o", expiresAt = Instant.now().minusSeconds(1)),
            ).forEach { shouldThrow<InvalidRequestException> { service.issue(it, 1.toUserId()) } }
        }
    })
