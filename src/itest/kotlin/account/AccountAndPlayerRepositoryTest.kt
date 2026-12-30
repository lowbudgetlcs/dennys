package account

import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.repositories.account.AccountRepository
import com.lowbudgetlcs.repositories.player.PlayerRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.equality.shouldBeEqualToIgnoringFields
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.exception.IntegrityConstraintViolationException
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile

class AccountAndPlayerRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres))
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val accountRepo = AccountRepository(dsl)
        val playerRepo = PlayerRepository(dsl)
        lateinit var account: Account
        lateinit var player: Player
        lateinit var player2: Player

        beforeSpec {
            player = playerRepo.insert(
                NewPlayer(
                    name = "ruuffian".toPlayerName(),
                ),
            ) ?: throw Exception("Failed to insert initial player.")
            player2 = playerRepo.insert(
                NewPlayer(
                    name = "zain".toPlayerName(),
                ),
            ) ?: throw Exception("Failed to insert initial player2.")
            account =
                accountRepo.insert(
                    NewAccount("ruuffian", "NA1"),
                    Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC794"),
                )
                    ?: throw Exception("Failed to insert initial account.")
        }

        "Updating an account with a valid playerId succeeds." {
            val a = accountRepo.updatePlayerId(account.id, player.id)
            a.shouldNotBeNull()
            a.shouldBeEqualToIgnoringFields(account, Account::playerId)
            a.playerId.shouldNotBeNull()
            a.playerId shouldBe player.id
        }

        "Updating an account with an invalid playerId fails." {
            shouldThrow<IntegrityConstraintViolationException> {
                accountRepo.updatePlayerId(account.id, (-1).toPlayerId())
            }
        }

        "A newly inserted account can be linked to a player." {
            val puuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC791")
            val inserted = accountRepo.insert(NewAccount("zain", "EUW"), puuid).shouldNotBeNull()
            accountRepo.updatePlayerId(inserted.id, player2.id)?.playerId shouldBe player2.id
        }

        // Runs on the state the cases above leave behind: account (…794) belongs to player, and
        // (…791) to player2.
        "getByPlayerId returns only that player's accounts." {
            val forPlayer = accountRepo.getByPlayerId(player.id)

            forPlayer.shouldHaveSize(1)
            val fetched = forPlayer.single()
            fetched.id shouldBe account.id
            fetched.playerId shouldBe player.id
            fetched.gameName shouldBe GameName("ruuffian", "NA1")
        }

        "getByPlayerId does not return another player's accounts." {
            accountRepo.getByPlayerId(player2.id).map { it.id } shouldNotContain account.id
        }

        "getByPlayerId returns empty for a player with no accounts." {
            accountRepo.getByPlayerId((-1).toPlayerId()).shouldBeEmpty()
        }

        "getByPlayerIds returns the accounts of every given player, and none for no players." {
            val accounts = accountRepo.getByPlayerIds(listOf(player.id, player2.id))
            accounts.map { it.playerId }.toSet() shouldBe setOf(player.id, player2.id)
            val fetched = accounts.single { it.playerId == player2.id }
            fetched.gameName shouldBe GameName("zain", "EUW")
            accountRepo.getByPlayerIds(emptyList()).shouldBeEmpty()
        }

        "refreshing a game name preserves the account identity and player link" {
            val puuid = Puuid("r".repeat(78))
            val owner = playerRepo.insert(NewPlayer("owner".toPlayerName())).shouldNotBeNull()
            val inserted = accountRepo.insert(NewAccount("Before", "OLD"), puuid).shouldNotBeNull()
            val linked = accountRepo.updatePlayerId(inserted.id, owner.id).shouldNotBeNull()
            val gameName = GameName("After", "NEW")

            val refreshed = accountRepo.updateGameName(linked.id, gameName).shouldNotBeNull()

            linked.refreshedAt shouldBe inserted.refreshedAt
            val refreshedAt = refreshed.refreshedAt.shouldNotBeNull()
            refreshed shouldBe linked.copy(gameName = gameName, refreshedAt = refreshedAt)
            accountRepo.getAccountByPuuid(puuid) shouldBe refreshed

            val unchanged = accountRepo.updateGameName(linked.id, gameName).shouldNotBeNull()
            unchanged.refreshedAt.shouldNotBeNull().isAfter(refreshedAt) shouldBe true
            accountRepo.updatePlayerId(linked.id, null)?.refreshedAt shouldBe unchanged.refreshedAt
        }
    })
