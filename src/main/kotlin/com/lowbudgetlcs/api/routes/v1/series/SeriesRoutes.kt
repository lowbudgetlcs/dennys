package com.lowbudgetlcs.api.routes.v1.series

import com.lowbudgetlcs.api.dto.games.CreateGameDto
import com.lowbudgetlcs.api.dto.games.ReportResultDto
import com.lowbudgetlcs.api.dto.games.toDto
import com.lowbudgetlcs.api.dto.games.toNewTournamentCode
import com.lowbudgetlcs.api.dto.games.toReportedResult
import com.lowbudgetlcs.api.dto.series.PatchSeriesDto
import com.lowbudgetlcs.api.dto.series.RefreshSeriesDto
import com.lowbudgetlcs.api.dto.series.ScheduleSeriesDto
import com.lowbudgetlcs.api.dto.series.toDto
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.models.toShortcode
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.series.game.models.toTournamentCodeId
import com.lowbudgetlcs.domain.series.models.RefreshOutcome
import com.lowbudgetlcs.domain.series.models.toSeriesId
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

fun Route.seriesRoutesV1(seriesService: ISeriesService) {
    route("/series") {
        requireScope(Scope.CODES_WRITE) {
            post<SeriesResources.TournamentCode> { route ->
                val dto = call.receive<CreateGameDto>()
                logger.debug(dto.toString())
                val outcome = seriesService.createGame(dto.toNewTournamentCode(route.seriesId), dto.newCode)
                call.respond(if (outcome.issued) HttpStatusCode.Created else HttpStatusCode.OK, outcome.code.toDto())
            }
        }
        requireScope(Scope.SERIES_READ) {
            get<SeriesResources.ById> { route ->
                val series = seriesService.getSeriesWithGames(route.seriesId.toSeriesId())
                call.respond(series.toDto())
            }
        }
        requireScope(Scope.SERIES_WRITE) {
            patch<SeriesResources.ById> { route ->
                val dto = call.receive<PatchSeriesDto>()
                logger.debug(dto.toString())
                val series =
                    seriesService.patchSeries(
                        route.seriesId.toSeriesId(),
                        dto.status,
                        dto.winnerTeamId?.toTeamId(),
                        dto.doubleLoss,
                    )
                call.respond(HttpStatusCode.OK, series.toDto())
            }
            put<SeriesResources.Schedule> { route ->
                val dto = call.receive<ScheduleSeriesDto>()
                call.respond(seriesService.schedule(route.seriesId.toSeriesId(), dto.scheduledAt).toDto())
            }
            delete<SeriesResources.Schedule> { route ->
                call.respond(seriesService.schedule(route.seriesId.toSeriesId(), null).toDto())
            }
            post<SeriesResources.Refresh> { route ->
                val dto = call.receive<RefreshSeriesDto>()
                logger.debug(dto.toString())
                val seriesId = route.seriesId.toSeriesId()
                val outcome =
                    seriesService.refreshFromCode(
                        seriesId,
                        dto.tournamentCodeId?.toTournamentCodeId(),
                        dto.shortcode?.toShortcode(),
                    )
                // The status carries the outcome so a caller can tell "Riot had nothing" (don't retry)
                // from "Riot was unreachable" (do), without a wrapper type. Body is always the series.
                val status =
                    when (outcome) {
                        RefreshOutcome.ATTRIBUTED -> HttpStatusCode.Created
                        RefreshOutcome.ANSWERED_EMPTY -> HttpStatusCode.OK
                        RefreshOutcome.UNREACHABLE -> HttpStatusCode.ServiceUnavailable
                    }
                call.respond(status, seriesService.getSeriesWithGames(seriesId).toDto())
            }
        }
        requireScope(Scope.RESULTS_WRITE) {
            post<SeriesResources.Results> { route ->
                val dto = call.receive<ReportResultDto>()
                logger.debug(dto.toString())
                val outcome = seriesService.reportResult(route.seriesId.toSeriesId(), dto.toReportedResult())
                call.respond(
                    if (outcome.recorded) HttpStatusCode.Created else HttpStatusCode.OK,
                    outcome.game.toDto(),
                )
            }
        }
    }
}
