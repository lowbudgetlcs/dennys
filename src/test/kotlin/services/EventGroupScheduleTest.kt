package services

import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.eventgroup.EventGroupService
import com.lowbudgetlcs.domain.eventgroup.models.EventGroup
import com.lowbudgetlcs.domain.eventgroup.models.toEventGroupName
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.series.models.SeriesScheduleQuery
import com.lowbudgetlcs.repositories.eventgroup.IEventGroupRepository
import com.lowbudgetlcs.repositories.series.ISeriesRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant

private val MONDAY: Instant = Instant.parse("2026-10-12T04:00:00Z")
private val WEDNESDAY: Instant = Instant.parse("2026-10-14T04:00:00Z")

class EventGroupScheduleTest :
    StringSpec({
        val group = EventGroup(EventGroupId(5), "Season 17".toEventGroupName())

        fun service(seriesRepo: ISeriesRepository = mockk()): EventGroupService {
            val groups = mockk<IEventGroupRepository>()
            every { groups.getById(EventGroupId(5)) } returns group
            every { groups.getById(EventGroupId(9)) } returns null
            return EventGroupService(groups, mockk(), seriesRepo)
        }

        "a valid query reaches the repository" {
            val seriesRepo = mockk<ISeriesRepository>()
            val query = SeriesScheduleQuery(from = MONDAY, to = WEDNESDAY)
            every { seriesRepo.getByEventGroup(EventGroupId(5), query) } returns emptyList()

            service(seriesRepo).getSeries(EventGroupId(5), query) shouldBe emptyList()
        }

        "an unknown group is not found" {
            shouldThrow<NoSuchElementException> { service().getSeries(EventGroupId(9), SeriesScheduleQuery()) }
        }

        "from must be before to" {
            val seriesRepo = mockk<ISeriesRepository>()
            listOf(WEDNESDAY to MONDAY, MONDAY to MONDAY).forEach { (from, to) ->
                shouldThrow<InvalidRequestException> {
                    service(seriesRepo).getSeries(EventGroupId(5), SeriesScheduleQuery(from = from, to = to))
                }
            }
            verify(exactly = 0) { seriesRepo.getByEventGroup(any(), any()) }
        }

        "scheduled=false can't be combined with a window" {
            listOf(
                SeriesScheduleQuery(scheduled = false, from = MONDAY),
                SeriesScheduleQuery(scheduled = false, to = MONDAY),
            ).forEach { query ->
                shouldThrow<InvalidRequestException> { service().getSeries(EventGroupId(5), query) }
            }
        }
    })
