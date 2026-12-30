package com.lowbudgetlcs.api.routes.v1.team

import com.lowbudgetlcs.api.dto.history.toDto
import com.lowbudgetlcs.api.dto.teams.NewTeamDto
import com.lowbudgetlcs.api.dto.teams.PatchTeamDto
import com.lowbudgetlcs.api.dto.teams.TeamFilterParams
import com.lowbudgetlcs.api.dto.teams.TeamPlayerLinkRequestDto
import com.lowbudgetlcs.api.dto.teams.toDto
import com.lowbudgetlcs.api.dto.teams.toNewTeam
import com.lowbudgetlcs.api.dto.teams.toQuery
import com.lowbudgetlcs.api.dto.teams.toTeamUpdate
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.models.toEventId
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.team.ITeamService
import com.lowbudgetlcs.domain.team.models.toTeamId
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.resources.delete
import io.ktor.server.resources.get
import io.ktor.server.resources.patch
import io.ktor.server.resources.post
import io.ktor.server.resources.put
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import org.slf4j.Logger
import org.slf4j.LoggerFactory

private val logger: Logger = LoggerFactory.getLogger(Application::class.java)

fun Route.teamRoutesV1(
    teamService: ITeamService,
    historyService: IHistoryService,
) {
    route("/team") {
        requireScope(Scope.TEAMS_READ) {
            get<TeamResources> { route ->
                val filter =
                    TeamFilterParams(
                        name = route.name,
                    )
                val teams = teamService.getAllTeams(filter.toQuery())
                call.respond(teams.map { it.toDto() })
            }
            get<TeamResources.ById> { route ->
                val team = teamService.getTeam(route.teamId.toTeamId())
                call.respond(team.toDto())
            }
            get<TeamResources.ByIdPlayers> { route ->
                val team = teamService.getTeamWithPlayers(route.teamId.toTeamId(), requireEventId(route.eventId))
                call.respond(team.toDto())
            }
            get<TeamResources.ByIdHistory> { route ->
                call.respond(historyService.getTeamHistory(route.teamId.toTeamId()).map { it.toDto() })
            }
        }
        requireScope(Scope.TEAMS_WRITE) {
            post<TeamResources> {
                val dto = call.receive<NewTeamDto>()
                logger.debug(dto.toString())
                val created = teamService.createTeam(dto.toNewTeam())
                call.respond(HttpStatusCode.Created, created.toDto())
            }
            patch<TeamResources.ById> { route ->
                val dto = call.receive<PatchTeamDto>()
                val updated = teamService.patchTeam(route.teamId.toTeamId(), dto.toTeamUpdate())
                call.respond(updated.toDto())
            }
            post<TeamResources.ByIdPlayers> { route ->
                val dto = call.receive<TeamPlayerLinkRequestDto>()
                logger.debug(dto.toString())
                val teamId = route.teamId.toTeamId()
                val team = teamService.addPlayerToTeam(dto.playerId.toPlayerId(), teamId, dto.eventId.toEventId())
                call.respond(team.toDto())
            }
            put<TeamResources.ByIdCaptain> { route ->
                val dto = call.receive<TeamPlayerLinkRequestDto>()
                logger.debug(dto.toString())
                val teamId = route.teamId.toTeamId()
                val team = teamService.setCaptain(dto.playerId.toPlayerId(), teamId, dto.eventId.toEventId())
                call.respond(team.toDto())
            }
            delete<TeamResources.ByIdPlayersById> { route ->
                val teamId = route.teamId.toTeamId()
                val playerId = route.playerId.toPlayerId()
                val team = teamService.removePlayerFromTeam(playerId, teamId, requireEventId(route.eventId))
                call.respond(team.toDto())
            }
        }
    }
}

// Optional in the resource, because Ktor answers 404 when a required query parameter is missing.
private fun requireEventId(eventId: Int?): EventId =
    eventId?.toEventId() ?: throw InvalidRequestException("`eventId` is required.")
