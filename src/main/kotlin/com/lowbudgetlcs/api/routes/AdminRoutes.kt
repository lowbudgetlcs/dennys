package com.lowbudgetlcs.api.routes

import com.lowbudgetlcs.api.callerRateLimit
import com.lowbudgetlcs.api.dto.auth.AppKeyScopesPatchDto
import com.lowbudgetlcs.api.dto.auth.NewAppKeyDto
import com.lowbudgetlcs.api.dto.auth.NewUserDto
import com.lowbudgetlcs.api.dto.auth.PatchUserDto
import com.lowbudgetlcs.api.dto.auth.SetPasswordDto
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.dto.auth.toDto
import com.lowbudgetlcs.api.dto.auth.toNewAppKey
import com.lowbudgetlcs.api.dto.auth.toScopeValues
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.auth.models.toMasked
import com.lowbudgetlcs.domain.user.IUserService
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

/** Admin-only management. Sessions only: an App key can never reach these routes. */
fun Route.adminRoutes() {
    val appKeyService by inject<IAppKeyService>()
    val userService by inject<IUserService>()
    route("/admin") {
        authenticate("auth-session") {
            callerRateLimit {
                requireScope(Scope.ADMIN) {
                    route("/keys") {
                        get { call.respond(appKeyService.list().map { it.toDto() }) }
                        post {
                            val dto = call.receive<NewAppKeyDto>()
                            val adminId = call.principal<UserPrincipal>()!!.userId.toUserId()
                            call.respond(
                                HttpStatusCode.Created,
                                appKeyService.issue(dto.toNewAppKey(), adminId).toDto(),
                            )
                        }
                        patch("/{id}/scopes") {
                            val dto = call.receive<AppKeyScopesPatchDto>()
                            val scopes =
                                appKeyService.changeScopes(
                                    call.idParam(),
                                    Scope.forAppKey(dto.add),
                                    Scope.forAppKey(dto.remove),
                                )
                            call.respond(scopes.toScopeValues())
                        }
                        delete("/{id}") {
                            appKeyService.revoke(call.idParam())
                            call.respond(HttpStatusCode.NoContent)
                        }
                    }
                    route("/users") {
                        get { call.respond(userService.list().map { it.toDto() }) }
                        post {
                            val dto = call.receive<NewUserDto>()
                            val user = userService.create(dto.username.toUsername(), dto.password.toMasked(), dto.roles)
                            call.respond(HttpStatusCode.Created, user.toDto())
                        }
                        patch("/{id}") {
                            val dto = call.receive<PatchUserDto>()
                            val adminId = call.principal<UserPrincipal>()!!.userId.toUserId()
                            call.respond(
                                userService.update(adminId, call.idParam().toUserId(), dto.roles, dto.isActive).toDto(),
                            )
                        }
                        post("/{id}/password") {
                            userService.resetPassword(
                                call.idParam().toUserId(),
                                call.receive<SetPasswordDto>().password.toMasked(),
                            )
                            call.respond(HttpStatusCode.NoContent)
                        }
                    }
                }
            }
        }
    }
}

private fun RoutingCall.idParam(): Int =
    parameters["id"]?.toIntOrNull() ?: throw InvalidRequestException("The id must be a number.")
