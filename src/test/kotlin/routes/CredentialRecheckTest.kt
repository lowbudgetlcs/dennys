package routes

import com.lowbudgetlcs.api.currentPrincipal
import com.lowbudgetlcs.api.openApiRoutes
import com.lowbudgetlcs.api.setupAuth
import com.lowbudgetlcs.api.setupSessions
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.config.CookieConfig
import com.lowbudgetlcs.config.Masked
import com.lowbudgetlcs.domain.auth.AppKeyService
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username
import com.lowbudgetlcs.hashing.Sha256Hasher
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated

/** Sessions that live in a set, so a test can log one out or deactivate its user. */
private class Sessions : IAuthService {
    val live = mutableSetOf("tok")
    var userActive = true
    private val user = User(3.toUserId(), "organizer".toUsername(), "hash", true, setOf(Role.ORGANIZER))

    override suspend fun login(
        username: Username,
        password: Masked,
    ) = "tok"

    override suspend fun validateSession(token: String): User =
        user.takeIf { token in live && userActive } ?: throw UnauthorizedException("Invalid session.")

    override suspend fun logout(token: String) {
        live -= token
    }

    override suspend fun changePassword(
        userId: UserId,
        sessionToken: String,
        currentPassword: Masked,
        newPassword: Masked,
    ) = Unit
}

class CredentialRecheckTest :
    StringSpec({
        "a recheck fails once the session is logged out, its user deactivated or the key revoked; reconnects get 401" {
            val sessions = Sessions()
            val keys = AppKeyService(InMemoryAppKeys(), Sha256Hasher())
            val key = keys.issue(NewAppKey("app", "o"), 1.toUserId())
            testApplication {
                install(KoinIsolated) {
                    modules(
                        module {
                            single<IAuthService> { sessions }
                            single<IAppKeyService> { keys }
                            single { CookieConfig(secure = false) }
                        },
                    )
                }
                install(ContentNegotiation) { json() }
                application {
                    setupStatusPages()
                    setupAuth()
                    setupSessions()
                    routing {
                        openApiRoutes()
                        authenticate("auth-session", "auth-token") {
                            // The provider has already accepted the call; the credential dies before the recheck.
                            get("/recheck") {
                                when (call.request.queryParameters["kill"]) {
                                    "logout" -> sessions.logout("tok")
                                    "deactivate" -> sessions.userActive = false
                                    "revoke" -> keys.revoke(key.appKey.id)
                                }
                                call.respond((currentPrincipal(call, sessions, keys) != null).toString())
                            }
                        }
                    }
                }

                suspend fun asSession(kill: String = "") =
                    client.get("/recheck?kill=$kill") { header(HttpHeaders.Cookie, "dennys_session=tok") }

                suspend fun asKey(kill: String = "") =
                    client.get("/recheck?kill=$kill") { header(HttpHeaders.Authorization, "Bearer ${key.key}") }

                asSession().bodyAsText() shouldBe "true"
                asSession("deactivate").bodyAsText() shouldBe "false"
                asSession().status shouldBe HttpStatusCode.Unauthorized
                sessions.userActive = true

                asSession("logout").bodyAsText() shouldBe "false"
                asSession().status shouldBe HttpStatusCode.Unauthorized

                asKey().bodyAsText() shouldBe "true"
                val staleCookieWithKey =
                    client.get("/recheck") {
                        header(HttpHeaders.Cookie, "dennys_session=stale")
                        header(HttpHeaders.Authorization, "Bearer ${key.key}")
                    }
                staleCookieWithKey.bodyAsText() shouldBe "true"
                val docs =
                    client.get("/openapi.yaml") {
                        header(HttpHeaders.Cookie, "dennys_session=stale")
                        header(HttpHeaders.Authorization, "Bearer ${key.key}")
                    }
                docs.bodyAsText() shouldContain "/api/v1/team"
                asKey("revoke").bodyAsText() shouldBe "false"
                asKey().status shouldBe HttpStatusCode.Unauthorized
            }
        }
    })
