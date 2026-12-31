package team

import com.lowbudgetlcs.domain.PatchField
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.repositories.team.TeamRepository
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import support.TestDatabase

class TeamRepositoryTest :
    StringSpec({
        val ds = install(TestDatabase()) { maximumPoolSize = 1 }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val repo = TeamRepository(dsl)

        val newTeam =
            NewTeam(
                name = "Golden Guardians".toTeamName(),
                null,
            )

        "getAll returns 0 teams" {
            val teams = repo.getAll()
            teams.shouldHaveSize(0)
        }

        "insert and fetch team by id" {
            val created = repo.insert(newTeam)
            created.shouldNotBeNull()
            created.name shouldBe newTeam.name

            val fetched = repo.getById(created.id)
            fetched shouldBe created
        }

        "update team name" {
            val created = repo.insert(NewTeam("Old Name".toTeamName()))!!
            val updated = repo.update(created, TeamUpdate(name = "New Name".toTeamName()))

            updated.shouldNotBeNull()
            updated.id shouldBe created.id
            updated.name.value shouldBe "New Name"
        }

        "update logo" {
            val created = repo.insert(NewTeam("Testing".toTeamName()))!!
            val updated = repo.update(created, TeamUpdate(logo = PatchField.Value("New Name")))

            updated.shouldNotBeNull()
            updated.id shouldBe created.id
            updated.logo shouldBe "New Name"
        }

        "getAll returns 3 teams" {
            val teams = repo.getAll()
            teams.shouldHaveSize(3)
        }
    })
