package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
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
 * The caller's principal, checked the way the providers check it: a valid session cookie first, then a valid
 * `dny_` key. Null when neither authenticates. Streams call it again to notice a credential that has died.
 */
suspend fun currentPrincipal(
    call: ApplicationCall,
    authService: IAuthService,
    appKeyService: IAppKeyService,
): ApiPrincipal? =
    // Each checked on its own, so a dead cookie doesn't hide a valid key, as in the providers.
    nullIfUnauthorized { call.sessions.get<String>()?.let { authService.validateSession(it).toPrincipal() } }
        ?: nullIfUnauthorized { call.bearerToken()?.let { appKeyService.authenticate(it).toPrincipal() } }

private inline fun <T> nullIfUnauthorized(block: () -> T?): T? =
    try {
        block()
    } catch (_: UnauthorizedException) {
        null
    }

private fun ApplicationCall.bearerToken(): String? =
    (request.parseAuthorizationHeader() as? HttpAuthHeader.Single)?.blob
