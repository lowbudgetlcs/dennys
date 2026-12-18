package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.domain.auth.ForbiddenException
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import com.lowbudgetlcs.domain.auth.models.Scope
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.principal
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext

private class RequireScopeConfig {
    lateinit var scope: Scope
}

private val RequireScope =
    createRouteScopedPlugin("RequireScope", ::RequireScopeConfig) {
        val scope = pluginConfig.scope
        on(AuthenticationChecked) { call ->
            val principal = call.principal<ApiPrincipal>() ?: throw UnauthorizedException("Missing credentials.")
            if (scope !in principal.scopes) throw ForbiddenException("Requires scope '${scope.value}'.")
        }
    }

/** Marks its routes in the routing tree, so a test can prove every handler declares a scope. */
class ScopeSelector(
    val scope: Scope,
) : RouteSelector() {
    override suspend fun evaluate(
        context: RoutingResolveContext,
        segmentIndex: Int,
    ): RouteSelectorEvaluation = RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(scope ${scope.value})"
}

/** Routes in [build] answer 401 without a principal and 403 when the principal lacks [scope]. */
fun Route.requireScope(
    scope: Scope,
    build: Route.() -> Unit,
): Route =
    createChild(ScopeSelector(scope)).apply {
        install(RequireScope) { this.scope = scope }
        build()
    }
