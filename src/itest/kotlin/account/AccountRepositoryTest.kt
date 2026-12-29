package account

import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.repositories.account.AccountRepository
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.storage.tables.references.RIOT_ACCOUNTS
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile

class AccountRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres))
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = AccountRepository(dsl)
        val testPuuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC791")

        "getAll returns an empty list" {
            repo.getAll().shouldHaveSize(0)
        }

        "getById returns null for nonexistant account." {
            repo.getById(AccountId(-1)).shouldBeNull()
        }

        "insert and getById preserve the Riot name and tag on an unlinked account" {
            val inserted = repo.insert(NewAccount("Full Metal", "FLAME"), testPuuid)

            inserted.shouldNotBeNull()
            inserted.puuid shouldBe testPuuid
            inserted.gameName shouldBe GameName("Full Metal", "FLAME")
            inserted.refreshedAt.shouldNotBeNull()
            inserted.playerId shouldBe null

            val fetched = repo.getById(inserted.id)
            fetched shouldBe inserted
        }

        "a duplicate PUUID with a different game name leaves the original account unchanged" {
            repo.insert(NewAccount("Renamed", "NA1"), testPuuid).shouldBeNull()
            repo.getAccountByPuuid(testPuuid)?.gameName shouldBe GameName("Full Metal", "FLAME")
        }

        "getAll includes accounts without a name or tag before backfill" {
            val puuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC792")
            dsl.insertInto(RIOT_ACCOUNTS).set(RIOT_ACCOUNTS.RIOT_PUUID, puuid.value).execute()
            val all = repo.getAll()
            all.shouldHaveSize(2)
            val unfilled = all.single { it.puuid == puuid }
            unfilled.gameName.shouldBeNull()
            unfilled.refreshedAt.shouldBeNull()
        }

        "getAccountByPuuid returns correct account" {
            val fetched = repo.getAccountByPuuid(testPuuid)

            fetched.shouldNotBeNull()
            fetched.puuid shouldBe testPuuid
            fetched.gameName shouldBe GameName("Full Metal", "FLAME")
        }
    })
