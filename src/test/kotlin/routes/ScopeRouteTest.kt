package routes

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.routes.apiRoutes
import com.lowbudgetlcs.api.routes.v1.series.seriesRoutesV1
import com.lowbudgetlcs.api.routes.v1.stats.statsRoutesV1
import com.lowbudgetlcs.api.setupRateLimits
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.account.IAccountService
import com.lowbudgetlcs.domain.auth.models.DEFAULT_KEY_RATE_LIMIT
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.IEventService
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.stats.IStatsService
import com.lowbudgetlcs.domain.team.ITeamService
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.auth.Authentication
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.resources.Resources
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.testing.testApplication
import io.mockk.mockk
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated

class ScopeRouteTest :
    StringSpec({
        "a route answers 401 without a principal, 403 without its scope and runs with it" {
            val readOnly = UserPrincipal(2, "reader", emptySet(), Scope.READS)

            suspend fun statusAs(principal: ApiPrincipal?): HttpStatusCode {
                var status = HttpStatusCode.OK
                testApplication {
                    install(Resources)
                    install(ContentNegotiation) { json() }
                    application {
                        setupStatusPages()
                        authenticatedRouting(principal) { seriesRoutesV1(mockk(relaxed = true)) }
                    }
                    status = client.patch("/series/3").status
                }
                return status
            }

            statusAs(null) shouldBe HttpStatusCode.Unauthorized
            statusAs(readOnly) shouldBe HttpStatusCode.Forbidden
            // Past the scope check the handler rejects the missing body, which proves it ran.
            statusAs(UserPrincipal(3, "organizer", setOf(Role.ORGANIZER))) shouldBe HttpStatusCode.UnsupportedMediaType
        }

        "a default App key reads but gets 403 on writes" {
            val defaultKey = KeyPrincipal(1, "app", Scope.READS, DEFAULT_KEY_RATE_LIMIT, false)
            testApplication {
                install(Resources)
                install(ContentNegotiation) { json() }
                application {
                    setupStatusPages()
                    authenticatedRouting(defaultKey) {
                        statsRoutesV1(mockk(relaxed = true))
                        seriesRoutesV1(mockk())
                    }
                }
                client.get("/stats/records").status shouldBe HttpStatusCode.OK
                client.patch("/series/3").status shouldBe HttpStatusCode.Forbidden
                client.post("/series/3/results").status shouldBe HttpStatusCode.Forbidden
            }
        }

        "every /api/v1 handler declares a scope" {
            testApplication {
                install(Resources)
                install(SSE)
                install(KoinIsolated) {
                    modules(
                        module {
                            single<IEventService> { mockk() }
                            single<ITeamService> { mockk() }
                            single<IPlayerService> { mockk() }
                            single<IHistoryService> { mockk() }
                            single<IAccountService> { mockk() }
                            single<ISeriesService> { mockk() }
                            single<IEventGroupService> { mockk() }
                            single<IStatsService> { mockk() }
                            single { LiveEvents() }
                        },
                    )
                }
                install(Authentication) {
                    provider("auth-session") { authenticate { } }
                    provider("auth-token") { authenticate { } }
                }
                var handlers = emptyList<String>()
                application {
                    setupRateLimits()
                    handlers = routing { apiRoutes() }.getAllRoutes().map { it.toString() }
                }
                startApplication()

                handlers.shouldNotBeEmpty()
                handlers.filterNot { "(scope " in it }.shouldBeEmpty()
            }
        }

        "an organizer has every read and write scope but not admin" {
            Role.ORGANIZER.scopes shouldBe Scope.READS + Scope.WRITES
            (Scope.ADMIN in Role.ORGANIZER.scopes) shouldBe false
            Role.ADMIN.scopes shouldBe Scope.entries.toSet()
        }
    })
