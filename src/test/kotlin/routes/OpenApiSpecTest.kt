package routes

import com.lowbudgetlcs.api.OpenApiSpec
import com.lowbudgetlcs.api.REQUIRED_SCOPE
import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.routes.adminRoutes
import com.lowbudgetlcs.api.routes.apiRoutes
import com.lowbudgetlcs.api.routes.authRoutes
import com.lowbudgetlcs.api.setupRateLimits
import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.account.IAccountService
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.event.IEventService
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.stats.IStatsService
import com.lowbudgetlcs.domain.team.ITeamService
import com.lowbudgetlcs.domain.user.IUserService
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.resources.Resources
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.testing.testApplication
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated

/** Every handler the server mounts under /api, /auth and /admin, as the routing tree prints it. */
suspend fun mountedRoutes(): List<String> {
    var handlers = emptyList<String>()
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
                    single<IAuthService> { mockk() }
                    single<IAppKeyService> { mockk() }
                    single<IUserService> { mockk() }
                    single { LiveEvents() }
                },
            )
        }
        application {
            install(Authentication) {
                provider("auth-session") { authenticate { } }
                provider("auth-token") { authenticate { } }
            }
            setupRateLimits()
            handlers =
                routing {
                    apiRoutes()
                    authRoutes()
                    adminRoutes()
                }.getAllRoutes().map { it.toString() }
        }
        startApplication()
    }
    return handlers
}

private val specYaml = checkNotNull(OpenApiSpecTest::class.java.getResource("/openapi/documentation.yaml")).readText()

/** "METHOD /path" with path parameters blanked, so names like {id} and {userId} compare equal. */
private fun opKey(
    method: String,
    path: String,
) = method.uppercase() + " " + path.replace(Regex("\\{[^}]+}"), "{}")

private fun specOperations(json: String): Map<String, Map<String, String?>> =
    (Json.parseToJsonElement(json).jsonObject["paths"]!!.jsonObject)
        .flatMap { (path, item) ->
            item.jsonObject.filterKeys { it in setOf("get", "post", "patch", "put", "delete") }.map { (method, op) ->
                opKey(method, path) to op.jsonObject.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull }
            }
        }.toMap()

private fun viewOps(viewer: ApiPrincipal?): Set<String> = specOperations(OpenApiSpec(specYaml).forViewer(viewer)).keys

private val everyOp by lazy { viewOps(UserPrincipal(1, "admin", setOf(Role.ADMIN))) }

class OpenApiSpecTest :
    StringSpec({
        "every operation declares x-required-scope, says so first in its description, and matches its route" {
            val declared = specOperations(OpenApiSpec(specYaml).forViewer(UserPrincipal(1, "admin", setOf(Role.ADMIN))))
            val known = Scope.entries.map { it.value }.toSet() + "public" + "session"
            declared.forEach { (op, fields) ->
                withClue(op) {
                    (fields[REQUIRED_SCOPE] in known) shouldBe true
                    fields["description"].orEmpty() shouldStartWith "Requires:"
                }
            }

            val mounted =
                mountedRoutes().associate { route ->
                    val method = Regex("\\(method:(\\w+)\\)").find(route)!!.groupValues[1]
                    val path =
                        route
                            .split("/")
                            .filterNot {
                                it.startsWith("(") || it.startsWith("[") || it.isEmpty()
                            }.joinToString("/", "/")
                    val required =
                        Regex("\\(scope ([^)]+)\\)").find(route)?.groupValues?.get(1)
                            ?: if ("(authenticate" in route) "session" else "public"
                    opKey(method, path) to required
                }
            declared.mapValues { it.value[REQUIRED_SCOPE] } shouldBe mounted
        }

        "a signed-out visitor sees only login, under the Auth tag, and the access guide" {
            val view = Json.parseToJsonElement(OpenApiSpec(specYaml).forViewer(null)).jsonObject
            specOperations(view.toString()).keys shouldBe setOf("POST /auth/login")
            view["tags"].toString() shouldContain "\"Auth\""
            view["tags"].toString() shouldNotContain "Teams"
            view["info"]!!.jsonObject["description"].toString() shouldContain "Getting access"
        }

        "a default App key sees every API GET and public login, but no writes, session routes or /admin" {
            val ops = viewOps(KeyPrincipal(1, "app", Scope.READS, 60, false))
            ops shouldBe everyOp.filter { it.startsWith("GET /api/") }.toSet() + "POST /auth/login"
        }

        "an Organizer sees resource reads and writes plus /auth, and an Admin sees everything" {
            val ops = viewOps(UserPrincipal(2, "organizer", setOf(Role.ORGANIZER)))
            ops shouldBe everyOp.filterNot { it.contains(" /admin/") }.toSet()
            everyOp.any { it.contains(" /admin/") } shouldBe true
        }

        "an operation without x-required-scope is shown to Admins only" {
            val yaml =
                """
                openapi: 3.0.3
                tags: [{name: Misc}]
                paths:
                  /x:
                    get:
                      tags: [Misc]
                """.trimIndent()
            specOperations(
                OpenApiSpec(yaml).forViewer(UserPrincipal(2, "organizer", setOf(Role.ORGANIZER))),
            ).shouldBeEmpty()
            specOperations(OpenApiSpec(yaml).forViewer(UserPrincipal(1, "admin", setOf(Role.ADMIN)))).keys shouldBe
                setOf("GET /x")
        }
    })
