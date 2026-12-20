import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.repositories.appkeys.AppKeyRepository
import com.lowbudgetlcs.repositories.user.UserRepostitory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL
import org.jooq.storage.tables.references.APP_KEYS
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant

class AppKeyRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres)) { maximumPoolSize = 1 }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = AppKeyRepository(dsl)
        val admin by lazy { UserRepostitory(dsl).insert(NewUser("admin".toUsername(), "hash", setOf(Role.ADMIN)))!!.id }

        "a new key gets the defaults and is usable until it's revoked" {
            val key = repo.insert(NewAppKey("todd", "discord:todd"), "h-todd", admin)
            key.scopes shouldBe Scope.READS
            key.rateLimitPerMin shouldBe 60
            repo.findUsable("h-todd") shouldBe key

            repo.revoke(key.id) shouldBe true
            repo.findUsable("h-todd").shouldBeNull()
            repo.listUnrevoked().map { it.id }.contains(key.id) shouldBe false
            repo.revoke(Int.MAX_VALUE) shouldBe false
        }

        "an expired key is not usable but is still listed" {
            val key = repo.insert(NewAppKey("old", "o"), "h-old", admin)
            dsl
                .update(
                    APP_KEYS,
                ).set(APP_KEYS.EXPIRES_AT, Instant.now().minusSeconds(1))
                .where(APP_KEYS.ID.eq(key.id))
                .execute()
            repo.findUsable("h-old").shouldBeNull()
            repo.listUnrevoked().map { it.id }.contains(key.id) shouldBe true
        }

        "changing scopes is idempotent and reports the full list" {
            val key = repo.insert(NewAppKey("n", "o", scopes = setOf(Scope.SERIES_READ)), "h-scopes", admin)
            repeat(2) {
                repo
                    .changeScopes(key.id, setOf(Scope.RESULTS_WRITE, Scope.CODES_WRITE), setOf(Scope.SERIES_READ))
                    .shouldNotBeNull()
                    .shouldContainExactlyInAnyOrder(Scope.RESULTS_WRITE, Scope.CODES_WRITE)
            }
            repo.findUsable("h-scopes")!!.scopes shouldBe setOf(Scope.RESULTS_WRITE, Scope.CODES_WRITE)

            repo.revoke(key.id)
            repo.changeScopes(key.id, setOf(Scope.SERIES_READ), emptySet()).shouldBeNull()
        }

        "the database refuses the admin scope and a reused hash" {
            shouldThrow<DataAccessException> {
                repo.insert(
                    NewAppKey("n", "o", scopes = setOf(Scope.ADMIN)),
                    "h-admin",
                    admin,
                )
            }
            repo.insert(NewAppKey("n", "o"), "h-dup", admin)
            shouldThrow<DataAccessException> { repo.insert(NewAppKey("n", "o"), "h-dup", admin) }
        }
    })
