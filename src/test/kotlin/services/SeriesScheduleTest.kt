package services

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.series.SeriesService
import com.lowbudgetlcs.domain.series.models.Series
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.series.models.types.SeriesStatus
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.repositories.series.ISeriesRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.time.Instant

private val AT: Instant = Instant.parse("2026-10-14T00:00:00Z")

private fun series(
    status: SeriesStatus,
    scheduledAt: Instant? = null,
) = Series(
    id = SeriesId(3),
    eventId = EventId(1),
    eventStage = EventStage.REGULAR_SEASON,
    totalGames = 3,
    participants = TeamId(1) to TeamId(2),
    result = null,
    status = status,
    scheduledAt = scheduledAt,
)

class SeriesScheduleTest :
    StringSpec({
        fun serviceWith(
            repo: ISeriesRepository,
            live: LiveEvents = LiveEvents(),
        ) = SeriesService(mockk(), repo, mockk(), mockk(), mockk(), mockk(), liveEvents = live)

        "scheduling an open series stores the time and emits series.updated" {
            val repo = mockk<ISeriesRepository>()
            every { repo.getById(SeriesId(3)) } returns series(SeriesStatus.NOT_STARTED)
            every { repo.setSchedule(SeriesId(3), AT) } returns series(SeriesStatus.NOT_STARTED, AT)
            val live = LiveEvents()

            coroutineScope {
                val event = async(start = CoroutineStart.UNDISPATCHED) { live.events.first() }
                serviceWith(repo, live).schedule(SeriesId(3), AT).scheduledAt shouldBe AT
                event.await().name shouldBe "series.updated"
            }
        }

        "clearing passes null through" {
            val repo = mockk<ISeriesRepository>()
            every { repo.getById(SeriesId(3)) } returns series(SeriesStatus.IN_PROGRESS, AT)
            every { repo.setSchedule(SeriesId(3), null) } returns series(SeriesStatus.IN_PROGRESS)

            serviceWith(repo).schedule(SeriesId(3), null).scheduledAt shouldBe null
        }

        "a finished series can't be scheduled or cleared" {
            listOf(SeriesStatus.COMPLETE, SeriesStatus.CANCELLED).forEach { status ->
                val repo = mockk<ISeriesRepository>()
                every { repo.getById(SeriesId(3)) } returns series(status)

                listOf(AT, null).forEach { at ->
                    shouldThrow<ConflictException> { serviceWith(repo).schedule(SeriesId(3), at) }
                        .reason shouldBe "SERIES_CLOSED"
                }
                verify(exactly = 0) { repo.setSchedule(any(), any()) }
            }
        }

        "an unknown series is not found" {
            val repo = mockk<ISeriesRepository>()
            every { repo.getById(SeriesId(3)) } returns null

            shouldThrow<NoSuchElementException> { serviceWith(repo).schedule(SeriesId(3), AT) }
        }
    })
