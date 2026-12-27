package com.lowbudgetlcs.api.routes.v1.player

import com.lowbudgetlcs.api.dto.history.toDto
import com.lowbudgetlcs.api.dto.players.AccountLinkRequestDto
import com.lowbudgetlcs.api.dto.players.NewPlayerDto
import com.lowbudgetlcs.api.dto.players.PatchPlayerDto
import com.lowbudgetlcs.api.dto.players.toDto
import com.lowbudgetlcs.api.dto.players.toNewPlayer
import com.lowbudgetlcs.api.dto.players.toPlayerUpdate
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.account.models.toAccountId
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.player.models.toPlayerId
import com.lowbudgetlcs.domain.player.models.toPlayerWithAccounts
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

fun Route.playerRoutesV1(
    playerService: IPlayerService,
    historyService: IHistoryService,
) {
    route("/player") {
        requireScope(Scope.PLAYERS_READ) {
            get<PlayerResources> { route ->
                val players = playerService.getAllPlayersWithAccounts(route.name)
                call.respond(players.map { it.toDto() })
            }

            get<PlayerResources.ById> { route ->
                val player = playerService.getPlayerWithAccounts(route.playerId.toPlayerId())
                call.respond(player.toDto())
            }

            get<PlayerResources.ByIdTeams> { route ->
                val player = playerService.getPlayerWithTeams(route.playerId.toPlayerId())
                call.respond(player.toDto())
            }

            get<PlayerResources.ByIdHistory> { route ->
                call.respond(historyService.getPlayerHistory(route.playerId.toPlayerId()).map { it.toDto() })
            }
        }
        requireScope(Scope.PLAYERS_WRITE) {
            post<PlayerResources> {
                val dto = call.receive<NewPlayerDto>()
                logger.debug(dto.toString())
                val created = playerService.createPlayer(dto.toNewPlayer())
                call.respond(HttpStatusCode.Created, created.toPlayerWithAccounts(emptyList()).toDto())
            }
            patch<PlayerResources.ById> { route ->
                val dto = call.receive<PatchPlayerDto>()
                logger.debug(dto.toString())
                val updated = playerService.patchPlayer(route.playerId.toPlayerId(), dto.toPlayerUpdate())
                call.respond(playerService.getPlayerWithAccounts(updated.id).toDto())
            }

            post<PlayerResources.Accounts> { route ->
                val dto = call.receive<AccountLinkRequestDto>()
                logger.debug(dto.toString())
                val updated =
                    playerService.linkAccountToPlayer(
                        route.playerId.toPlayerId(),
                        dto.accountId.toAccountId(),
                    )
                call.respond(playerService.getPlayerWithAccounts(updated.id).toDto())
            }

            delete<PlayerResources.AccountById> { route ->
                val updated =
                    playerService.unlinkAccountFromPlayer(
                        route.playerId.toPlayerId(),
                        route.accountId.toAccountId(),
                    )
                call.respond(playerService.getPlayerWithAccounts(updated.id).toDto())
            }
        }
    }
}
