package com.lowbudgetlcs.api.routes

import com.lowbudgetlcs.api.appBulkhead
import com.lowbudgetlcs.api.callerRateLimit
import com.lowbudgetlcs.api.currentPrincipal
import com.lowbudgetlcs.api.routes.v1.account.accountRoutesV1
import com.lowbudgetlcs.api.routes.v1.event.eventRoutesV1
import com.lowbudgetlcs.api.routes.v1.event.group.eventGroupRoutesV1
import com.lowbudgetlcs.api.routes.v1.game.gameRoutesV1
import com.lowbudgetlcs.api.routes.v1.player.playerRoutesV1
import com.lowbudgetlcs.api.routes.v1.series.seriesRoutesV1
import com.lowbudgetlcs.api.routes.v1.stats.statsRoutesV1
import com.lowbudgetlcs.api.routes.v1.stream.streamRoutesV1
import com.lowbudgetlcs.api.routes.v1.team.teamRoutesV1
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.account.IAccountService
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.event.IEventService
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.stats.IStatsService
import com.lowbudgetlcs.domain.team.ITeamService
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

fun Route.apiRoutes() {
    val eventService by inject<IEventService>()
    val teamService by inject<ITeamService>()
    val playerService by inject<IPlayerService>()
    val historyService by inject<IHistoryService>()
    val accountService by inject<IAccountService>()
    val seriesService by inject<ISeriesService>()
    val eventGroupService by inject<IEventGroupService>()
    val statsService by inject<IStatsService>()
    val liveEvents by inject<LiveEvents>()
    val authService by inject<IAuthService>()
    val appKeyService by inject<IAppKeyService>()

    route("/api/v1") {
        authenticate("auth-session", "auth-token") {
            callerRateLimit {
                appBulkhead {
                    eventRoutesV1(eventService = eventService, seriesService = seriesService)
                    teamRoutesV1(teamService, historyService)
                    playerRoutesV1(playerService, historyService)
                    accountRoutesV1(accountService = accountService)
                    seriesRoutesV1(
                        seriesService = seriesService,
                    )
                    eventGroupRoutesV1(eventGroupService)
                    gameRoutesV1(statsService)
                    statsRoutesV1(statsService)
                }
                streamRoutesV1(liveEvents) { call -> currentPrincipal(call, authService, appKeyService) }
            }
        }
    }
}
