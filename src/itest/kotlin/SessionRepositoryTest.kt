import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Session
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.repositories.session.SessionRepository
import com.lowbudgetlcs.repositories.user.UserRepostitory
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant
import java.time.temporal.ChronoUnit

class SessionRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres)) { maximumPoolSize = 1 }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = SessionRepository(dsl)
        val users = UserRepostitory(dsl)

        fun newUser(name: String) = users.insert(NewUser(name.toUsername(), "hash", setOf(Role.ORGANIZER)))!!.id

        val later = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MICROS)

        "a password change sweep deletes the user's other sessions and keeps the current one" {
            val alice = newUser("alice")
            val bob = newUser("bob")
            listOf("a1", "a2", "a3").forEach { repo.insert(Session(it, alice, later)) }
            repo.insert(Session("b1", bob, later))

            repo.deleteForUser(alice, keepTokenHash = "a2")

            repo.get("a1").shouldBeNull()
            repo.get("a3").shouldBeNull()
            repo.get("a2").shouldNotBeNull()
            repo.get("b1").shouldNotBeNull()

            repo.deleteForUser(alice)
            repo.get("a2").shouldBeNull()
        }

        "deleteExpired removes only expired sessions, and renew moves the expiry" {
            val carol = newUser("carol")
            repo.insert(Session("old", carol, Instant.now().minusSeconds(60)))
            repo.insert(Session("live", carol, later))

            repo.deleteExpired()
            repo.get("old").shouldBeNull()

            val renewed = later.plus(6, ChronoUnit.DAYS)
            repo.renew("live", renewed)
            repo.get("live")!!.expiresAt shouldBe renewed
        }
    })
