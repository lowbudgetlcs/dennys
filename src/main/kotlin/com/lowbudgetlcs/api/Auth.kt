package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.dto.auth.toPrincipal
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.bearer
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.auth.principal
import io.ktor.server.auth.session
import io.ktor.server.sessions.get
import io.ktor.server.sessions.sessions
import org.koin.ktor.ext.inject

fun Application.setupAuth() {
    val authService by inject<IAuthService>()
    val appKeyService by inject<IAppKeyService>()
    install(Authentication) {
        session<String>("auth-session") {
            validate { token ->
                // Null instead of a 401, so a dead cookie doesn't hide a valid key sent alongside it.
                try {
                    authService.validateSession(token).toPrincipal()
                } catch (_: UnauthorizedException) {
                    null
                }
            }
            challenge { throw UnauthorizedException("Invalid session.") }
        }
        bearer("auth-token") {
            realm = "/"
            authenticate { bearer -> appKeyService.authenticate(bearer.token).toPrincipal() }
        }
    }
}

/**
 * Re-runs [call]'s credential through the same checks the providers use, for calls that outlive their first check.
 * Null once the session or key no longer authenticates.
 */
suspend fun recheckCredential(
    call: ApplicationCall,
    authService: IAuthService,
    appKeyService: IAppKeyService,
): ApiPrincipal? =
    try {
        when (call.principal<ApiPrincipal>()) {
            is UserPrincipal -> call.sessions.get<String>()?.let { authService.validateSession(it).toPrincipal() }
            is KeyPrincipal -> call.bearerToken()?.let { appKeyService.authenticate(it).toPrincipal() }
            null -> null
        }
    } catch (_: UnauthorizedException) {
        null
    }

private fun ApplicationCall.bearerToken(): String? =
    (request.parseAuthorizationHeader() as? HttpAuthHeader.Single)?.blob
