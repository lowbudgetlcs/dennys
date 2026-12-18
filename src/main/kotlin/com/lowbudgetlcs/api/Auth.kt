package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.toPrincipal
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.bearer
import io.ktor.server.auth.session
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
