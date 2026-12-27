package com.lowbudgetlcs.api.routes

import com.lowbudgetlcs.api.callerRateLimit
import com.lowbudgetlcs.api.dto.auth.ChangePasswordDto
import com.lowbudgetlcs.api.dto.auth.LoginDto
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.dto.auth.toMeDto
import com.lowbudgetlcs.api.loginRateLimit
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.models.toMasked
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.sessions.clear
import io.ktor.server.sessions.get
import io.ktor.server.sessions.sessions
import io.ktor.server.sessions.set
import org.koin.ktor.ext.inject

/** Self-service routes for the signed-in human. They accept sessions only, never App keys. */
fun Route.authRoutes() {
    val authService by inject<IAuthService>()
    route("/auth") {
        loginRateLimit {
            post("/login") {
                val dto = call.receive<LoginDto>()
                call.sessions.set(authService.login(dto.username.toUsername(), dto.password.toMasked()))
                call.respond(HttpStatusCode.NoContent)
            }
        }
        authenticate("auth-session") {
            loginRateLimit {
                post("/password") {
                    val dto = call.receive<ChangePasswordDto>()
                    authService.changePassword(
                        call.principal<UserPrincipal>()!!.userId.toUserId(),
                        call.sessionToken(),
                        dto.currentPassword.toMasked(),
                        dto.newPassword.toMasked(),
                    )
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            callerRateLimit {
                post("/logout") {
                    authService.logout(call.sessionToken())
                    call.sessions.clear<String>()
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/me") {
                    call.respond(call.principal<UserPrincipal>()!!.toMeDto())
                }
            }
        }
    }
}

// Only reached behind the session provider, which already rejected calls without the cookie.
private fun RoutingCall.sessionToken(): String = sessions.get<String>()!!
