package com.lowbudgetlcs.api.routes.v1.event.group

import com.lowbudgetlcs.api.dto.events.groups.CreateEventGroupDto
import com.lowbudgetlcs.api.dto.events.groups.EventGroupAddEventDto
import com.lowbudgetlcs.api.dto.events.groups.PatchEventGroupDto
import com.lowbudgetlcs.api.dto.events.groups.toDto
import com.lowbudgetlcs.api.dto.events.groups.toEventGroupUpdate
import com.lowbudgetlcs.api.dto.events.groups.toNewEventGroup
import com.lowbudgetlcs.api.dto.series.toDto
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.eventgroup.models.toEventGroupId
import com.lowbudgetlcs.domain.series.models.SeriesScheduleQuery
import com.lowbudgetlcs.domain.team.models.toTeamId
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.resources.delete
import io.ktor.server.resources.get
import io.ktor.server.resources.patch
import io.ktor.server.resources.post
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import org.slf4j.Logger
import org.slf4j.LoggerFactory

private val logger: Logger = LoggerFactory.getLogger(Application::class.java)

fun Route.eventGroupRoutesV1(eventGroupService: IEventGroupService) {
    route("/eventGroup") {
        requireScope(Scope.EVENTS_READ) {
            get<EventGroupResources> {
                val groups = eventGroupService.getAllEventGroups()
                call.respond(groups.map { it.toDto() })
            }
            get<EventGroupResources.ById> { route ->
                val event = eventGroupService.getEventGroup(route.eventGroupId.toEventGroupId())
                call.respond(event.toDto())
            }
            get<EventGroupResources.ByIdEvents> { route ->
                val groups = eventGroupService.getEventGroupWithEvents(route.eventGroupId.toEventGroupId())
                call.respond(groups.toDto())
            }
        }
        requireScope(Scope.SERIES_READ) {
            get<EventGroupResources.ByIdSeries> { route ->
                val query =
                    SeriesScheduleQuery(
                        from = route.from,
                        to = route.to,
                        scheduled = route.scheduled,
                        status = route.status,
                        eventIds = route.eventIds?.map { it.toEventId() },
                        anyTeamIds = route.anyTeamIds?.map { it.toTeamId() },
                    )
                val series = eventGroupService.getSeries(route.eventGroupId.toEventGroupId(), query)
                call.respond(series.map { it.toDto() })
            }
        }
        requireScope(Scope.EVENTS_WRITE) {
            post<EventGroupResources> {
                val dto = call.receive<CreateEventGroupDto>()
                logger.debug(dto.toString())
                val created = eventGroupService.createEventGroup(dto.toNewEventGroup())
                call.respond(HttpStatusCode.Created, created.toDto())
            }
            patch<EventGroupResources.ById> { route ->
                val dto = call.receive<PatchEventGroupDto>()
                logger.debug("\uD83C\uDF81 Body: {}", dto)
                val updated =
                    eventGroupService.patchEventGroup(route.eventGroupId.toEventGroupId(), dto.toEventGroupUpdate())
                call.respond(updated.toDto())
            }
            post<EventGroupResources.ByIdEvents> { route ->
                val dto = call.receive<EventGroupAddEventDto>()
                logger.debug(dto.toString())
                val event = eventGroupService.addEvent(route.eventGroupId.toEventGroupId(), dto.eventId.toEventId())
                call.respond(event.toDto())
            }
            delete<EventGroupResources.ByIdEventId> { route ->
                val event =
                    eventGroupService.removeEvent(route.eventGroupId.toEventGroupId(), route.eventId.toEventId())
                call.respond(event.toDto())
            }
        }
    }
}
