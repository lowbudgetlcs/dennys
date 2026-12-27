package models

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.team.models.RosterStint
import com.lowbudgetlcs.domain.team.models.checkCanJoin
import com.lowbudgetlcs.domain.team.models.types.TeamId
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

private val A = TeamId(1)
private val B = TeamId(2)
private val DIVISION = EventId(10)
private val OTHER_DIVISION = EventId(11)

private fun refusal(
    stints: List<RosterStint>,
    teamId: TeamId,
) = shouldThrow<ConflictException> { stints.checkCanJoin(teamId, DIVISION) }.reason

class RosterStintTest :
    StringSpec({
        "a player with no stints this season can join" {
            shouldNotThrowAny { emptyList<RosterStint>().checkCanJoin(A, DIVISION) }
        }

        "a player on an active roster can't join another team, in any division" {
            refusal(listOf(RosterStint(A, DIVISION, active = true)), B) shouldBe "ALREADY_ROSTERED"
            refusal(listOf(RosterStint(A, OTHER_DIVISION, active = true)), B) shouldBe "ALREADY_ROSTERED"
        }

        "a player can't be added to the same roster twice" {
            refusal(listOf(RosterStint(A, DIVISION, active = true)), A) shouldBe "ALREADY_ROSTERED"
        }

        "a player can be on their own team's roster in another event of the season" {
            shouldNotThrowAny { listOf(RosterStint(A, OTHER_DIVISION, active = true)).checkCanJoin(A, DIVISION) }
        }

        "a player who left can move to another team, or come back if they never joined one" {
            val leftA = listOf(RosterStint(A, DIVISION, active = false))
            shouldNotThrowAny { leftA.checkCanJoin(B, DIVISION) }
            shouldNotThrowAny { leftA.checkCanJoin(A, DIVISION) }
        }

        "a player can't return to A after joining B, but can return to B" {
            val moved = listOf(RosterStint(A, DIVISION, active = false), RosterStint(B, DIVISION, active = false))
            refusal(moved, A) shouldBe "RETURNING_PLAYER"
            shouldNotThrowAny { moved.checkCanJoin(B, DIVISION) }
        }
    })
