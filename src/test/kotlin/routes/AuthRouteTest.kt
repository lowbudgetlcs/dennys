package routes

import com.lowbudgetlcs.api.routes.authRoutes
import com.lowbudgetlcs.api.setupAuth
import com.lowbudgetlcs.api.setupForwardedHeaders
import com.lowbudgetlcs.api.setupRateLimits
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
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated
import java.security.MessageDigest

private val organizer = User(7.toUserId(), "organizer".toUsername(), "hash", true, setOf(Role.ORGANIZER))

/** Accepts exactly `dny_key`, so a test can send a valid key next to a stale cookie. */
private fun knownKey() =
    InMemoryAppKeys().apply {
        val hash = MessageDigest.getInstance("SHA-256").digest("dny_key".toByteArray()).toHexString()
        insert(NewAppKey("app", "o"), hash, 1.toUserId())
    }

private fun authTest(
    auth: IAuthService,
    block: suspend ApplicationTestBuilder.() -> Unit,
) = testApplication {
    install(KoinIsolated) {
        modules(
            module {
                single { auth }
                single { CookieConfig(secure = true) }
                single<IAppKeyService> { AppKeyService(knownKey(), Sha256Hasher()) }
            },
        )
    }
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        setupAuth()
        setupForwardedHeaders()
        setupSessions()
        setupRateLimits()
        routing {
            authRoutes()
            authenticate("auth-session", "auth-token") { get("/probe") { call.respond("ok") } }
        }
    }
    block()
}

private fun HttpRequestBuilder.overHttps() = header(HttpHeaders.XForwardedProto, "https")

private fun HttpRequestBuilder.withSession(token: String = "tok") {
    overHttps()
    header(HttpHeaders.Cookie, "dennys_session=$token")
}

private fun HttpRequestBuilder.json(body: String) {
    overHttps()
    contentType(ContentType.Application.Json)
    setBody(body)
}

private val HttpResponse.sessionCookie get() = headers.getAll(HttpHeaders.SetCookie).orEmpty().single()

/** MockK can't stub suspend functions taking value classes such as [Username], so a hand-rolled fake stands in. */
private class FakeAuth(
    private val loginSucceeds: Boolean = true,
) : IAuthService {
    val calls = mutableListOf<String>()

    override suspend fun login(
        username: Username,
        password: Masked,
    ): String = if (loginSucceeds) "tok" else throw UnauthorizedException("Invalid credentials.")

    override suspend fun validateSession(token: String): User =
        if (token == "tok") organizer else throw UnauthorizedException("Invalid session.")

    override suspend fun logout(token: String) {
        calls += "logout $token"
    }

    override suspend fun changePassword(
        userId: UserId,
        sessionToken: String,
        currentPassword: Masked,
        newPassword: Masked,
    ) {
        calls += "password ${userId.value} $sessionToken"
    }
}

class AuthRouteTest :
    StringSpec({
        "login answers 204 with a hardened cookie that holds only the token" {
            authTest(FakeAuth()) {
                val response = client.post("/auth/login") { json("""{"username":"organizer","password":"pw"}""") }
                response.status shouldBe HttpStatusCode.NoContent
                val cookie = response.sessionCookie
                cookie shouldStartWith "dennys_session=tok;"
                listOf("HttpOnly", "Secure", "SameSite=Strict", "Path=/").forEach { cookie shouldContain it }
                cookie shouldNotContain "Max-Age"
            }
        }

        "a failed login is a 401 and sets no cookie" {
            authTest(FakeAuth(loginSucceeds = false)) {
                val response = client.post("/auth/login") { json("""{"username":"stranger","password":"pw"}""") }
                response.status shouldBe HttpStatusCode.Unauthorized
                response.headers[HttpHeaders.SetCookie] shouldBe null
            }
        }

        "me returns the caller's roles and expanded scopes" {
            authTest(FakeAuth()) {
                val body = client.get("/auth/me") { withSession() }.bodyAsText()
                body shouldContain """"id":7"""
                body shouldContain """"roles":["ORGANIZER"]"""
                body shouldContain """"events:write""""
                body shouldNotContain """"admin""""
            }
        }

        "auth routes accept only a valid session, never a bearer key" {
            authTest(FakeAuth()) {
                client.get("/auth/me") { overHttps() }.status shouldBe HttpStatusCode.Unauthorized
                client.get("/auth/me") { withSession("stale") }.status shouldBe HttpStatusCode.Unauthorized
                client
                    .get("/auth/me") {
                        overHttps()
                        header(HttpHeaders.Authorization, "Bearer dny_key")
                    }.status shouldBe HttpStatusCode.Unauthorized
            }
        }

        "a stale session cookie doesn't hide a valid key sent with it" {
            authTest(FakeAuth()) {
                client
                    .get("/probe") {
                        withSession("stale")
                        header(HttpHeaders.Authorization, "Bearer dny_key")
                    }.status shouldBe HttpStatusCode.OK
                client.get("/probe") { withSession("stale") }.status shouldBe HttpStatusCode.Unauthorized
            }
        }

        "logout deletes the session and clears the cookie" {
            val auth = FakeAuth()
            authTest(auth) {
                val response = client.post("/auth/logout") { withSession() }
                response.status shouldBe HttpStatusCode.NoContent
                auth.calls shouldBe listOf("logout tok")
                response.sessionCookie shouldContain "Expires="
            }
        }

        "a password change keeps the calling session" {
            val auth = FakeAuth()
            authTest(auth) {
                client
                    .post("/auth/password") {
                        withSession()
                        contentType(ContentType.Application.Json)
                        setBody("""{"currentPassword":"old-pass","newPassword":"new-password"}""")
                    }.status shouldBe HttpStatusCode.NoContent
                auth.calls shouldBe listOf("password 7 tok")
            }
        }
    })
