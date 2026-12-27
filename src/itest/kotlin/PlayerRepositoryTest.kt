import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.PlayerUpdate
import com.lowbudgetlcs.domain.player.models.toDiscordId
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.team.models.toTeamId
import com.lowbudgetlcs.repositories.player.PlayerRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.jooq.SQLDialect
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile

class PlayerRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds =
            install(JdbcDatabaseContainerSpecExtension(postgres)) {
                maximumPoolSize = 1
            }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = PlayerRepository(dsl)

        "getAll returns empty list." {
            repo.getAll().shouldHaveSize(0)
        }

        "getById returns null." {
            repo.getById((-1).toPlayerId()) shouldBe null
        }

        "getRoster returns empty list." {
            repo.getRoster((-1).toTeamId(), (-1).toEventId()).shouldHaveSize(0)
        }

        "insert succeeds and getById fetches the same player." {
            val newPlayer = NewPlayer("ruuffian".toPlayerName())
            val created = repo.insert(newPlayer)

            created.shouldNotBeNull()
            created.name shouldBe newPlayer.name

            val fetched = repo.getById(created.id)
            fetched shouldBe created
        }

        "rename player updates name" {
            val newPlayer = NewPlayer("zain".toPlayerName())
            val created = repo.insert(newPlayer)
            created.shouldNotBeNull()
            val renamed = repo.update(created, PlayerUpdate(name = "new Zain".toPlayerName()))

            renamed.shouldNotBeNull()
            renamed.id shouldBe created.id
            renamed.name shouldNotBe newPlayer.name
            renamed.name shouldBe "new Zain".toPlayerName()
        }

        "discord id round-trips, survives a rename and can be cleared" {
            val discordId = "1094302752802361584".toDiscordId()
            val created = repo.insert(NewPlayer("linked".toPlayerName(), discordId)).shouldNotBeNull()
            created.discordId shouldBe discordId
            repo.getByDiscordId(discordId) shouldBe created
            repo.getAll().single { it.id == created.id }.discordId shouldBe discordId

            val renamed = repo.update(created, PlayerUpdate(name = "relinked".toPlayerName())).shouldNotBeNull()
            renamed.discordId shouldBe discordId

            val cleared = repo.update(renamed, PlayerUpdate(discordId = PatchField.Value(null))).shouldNotBeNull()
            cleared.discordId shouldBe null
            cleared.name shouldBe "relinked".toPlayerName()
        }

        "two players cannot share a discord id, but many can have none" {
            val discordId = "42".toDiscordId()
            repo.insert(NewPlayer("first".toPlayerName(), discordId)).shouldNotBeNull()
            shouldThrow<DataAccessException> { repo.insert(NewPlayer("second".toPlayerName(), discordId)) }
            repo.insert(NewPlayer("third".toPlayerName())).shouldNotBeNull()
            repo.insert(NewPlayer("fourth".toPlayerName())).shouldNotBeNull()
        }
    })
