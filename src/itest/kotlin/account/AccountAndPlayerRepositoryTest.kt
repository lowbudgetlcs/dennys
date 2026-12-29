package account

import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PlayerId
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
                    NewAccount(
                        puuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC794"),
                        name = "ruuffian",
                        tag = "NA1",
                    ),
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

        "Inserting an account with a valid playerId succeeds." {
            val puuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC791")
            val a =
                accountRepo.insert(
                    NewAccount(
                        puuid = puuid,
                        playerId = player2.id,
                        name = "zain",
                        tag = "EUW",
                    ),
                )
            a.shouldNotBeNull()
            a.playerId.shouldNotBeNull()
            a.playerId shouldBe player2.id
        }

        "Inserting an account with an invalid playerId fails." {
            val puuid = Puuid("mCLCPW2XhEy2NpOk3yoDHWPN-Fu-tWnZ-klQ1lBMNgH38k-0JTN27aBh0xT9_F2aD4SvkLj1CpC792")
            val id = PlayerId(-1)
            shouldThrow<IntegrityConstraintViolationException> {
                accountRepo.insert(NewAccount(puuid, id))
            }
        }

        // Runs on the state the cases above leave behind: account (…794) belongs to player, and
        // (…791) to player2.
        "getByPlayerId returns only that player's accounts." {
            val forPlayer = accountRepo.getByPlayerId(player.id)

            forPlayer.shouldHaveSize(1)
            val fetched = forPlayer.single()
            fetched.id shouldBe account.id
            fetched.playerId shouldBe player.id
            fetched.name shouldBe "ruuffian"
            fetched.tag shouldBe "NA1"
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
            fetched.name shouldBe "zain"
            fetched.tag shouldBe "EUW"
            accountRepo.getByPlayerIds(emptyList()).shouldBeEmpty()
        }
    })
