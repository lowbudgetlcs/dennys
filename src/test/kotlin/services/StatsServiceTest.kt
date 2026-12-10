package services

import com.lowbudgetlcs.domain.series.game.models.toGameId
import com.lowbudgetlcs.domain.stats.StatsService
import com.lowbudgetlcs.domain.stats.models.GameStats
import com.lowbudgetlcs.domain.stats.models.TeamGameStats
import com.lowbudgetlcs.repositories.riotmatchdata.IRiotMatchDataRepository
import com.lowbudgetlcs.repositories.stats.IStatsRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

private val GAME = 1.toGameId()
private val MATCH = buildJsonObject { put("matchId", JsonPrimitive("NA1_1")) }
private val TIMELINE = buildJsonObject { put("frameInterval", JsonPrimitive(60_000)) }

private class StatsFixture {
    val dataRepo = mockk<IRiotMatchDataRepository>()
    val statsRepo = mockk<IStatsRepository>()
    val service = StatsService(dataRepo, statsRepo)
}

class StatsServiceTest :
    StringSpec({
        "returns the stored match and timeline" {
            val f = StatsFixture()
            every { f.dataRepo.getMatch(GAME) } returns MATCH
            every { f.dataRepo.getTimeline(GAME) } returns TIMELINE

            f.service.getMatch(GAME) shouldBe MATCH
            f.service.getTimeline(GAME) shouldBe TIMELINE
        }

        "a game without match data is not found on every endpoint" {
            val f = StatsFixture()
            every { f.dataRepo.getMatch(GAME) } returns null
            every { f.dataRepo.getTimeline(GAME) } returns null
            every { f.statsRepo.getGameStats(GAME) } returns GameStats(emptyList(), emptyList())

            shouldThrow<NoSuchElementException> { f.service.getMatch(GAME) }
            shouldThrow<NoSuchElementException> { f.service.getTimeline(GAME) }
            shouldThrow<NoSuchElementException> { f.service.getGameStats(GAME) }
        }

        "a match stored without a timeline serves the match but not the timeline" {
            val f = StatsFixture()
            every { f.dataRepo.getMatch(GAME) } returns MATCH
            every { f.dataRepo.getTimeline(GAME) } returns null

            f.service.getMatch(GAME) shouldBe MATCH
            shouldThrow<NoSuchElementException> { f.service.getTimeline(GAME) }
        }

        "returns the stats rows for an ingested game" {
            val f = StatsFixture()
            val stats = GameStats(emptyList(), listOf(mockkClass(TeamGameStats::class)))
            every { f.statsRepo.getGameStats(GAME) } returns stats

            f.service.getGameStats(GAME) shouldBe stats
        }
    })
