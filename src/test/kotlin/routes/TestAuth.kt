package routes

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.domain.auth.models.Role
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing

val ADMIN_PRINCIPAL = UserPrincipal(1, "admin", setOf(Role.ADMIN))

/** Routes [build] behind a provider that authenticates every call as [principal], or as nobody when it's null. */
fun Application.authenticatedRouting(
    principal: ApiPrincipal? = ADMIN_PRINCIPAL,
    build: Route.() -> Unit,
) {
    install(Authentication) {
        provider("test") { authenticate { context -> principal?.let(context::principal) } }
    }
    routing { authenticate("test", optional = true) { build() } }
}
