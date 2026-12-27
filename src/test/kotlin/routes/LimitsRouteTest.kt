package routes

import com.lowbudgetlcs.api.AppBulkhead
import com.lowbudgetlcs.api.AuthFailureLimiter
import com.lowbudgetlcs.api.StreamLimits
import com.lowbudgetlcs.api.callerRateLimit
import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.loginRateLimit
import com.lowbudgetlcs.api.requireScope
import com.lowbudgetlcs.api.setupForwardedHeaders
import com.lowbudgetlcs.api.setupRateLimits
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import java.time.Instant

private val callers: Map<String, ApiPrincipal> =
    mapOf(
        "app" to KeyPrincipal(1, "app", Scope.READS, 60, firstParty = false),
        "app2" to KeyPrincipal(2, "app2", Scope.READS, 60, firstParty = false),
        "todd" to KeyPrincipal(3, "todd", Scope.READS, 60, firstParty = true),
        "organizer" to UserPrincipal(4, "organizer", setOf(Role.ORGANIZER)),
    )

/** Callers pick their principal with `X-As`; a missing or unknown one is unauthenticated. */
private fun limitsTest(
    routes: Route.() -> Unit,
    block: suspend ApplicationTestBuilder.() -> Unit,
) = testApplication {
    install(ContentNegotiation) { json() }
    application {
        setupForwardedHeaders()
        setupStatusPages()
        setupRateLimits()
        install(Authentication) {
            provider("test") {
                authenticate { context -> callers[context.call.request.headers["X-As"]]?.let(context::principal) }
            }
        }
        routing { authenticate("test", optional = true) { routes() } }
    }
    block()
}

private suspend fun ApplicationTestBuilder.getAs(
    caller: String?,
    path: String = "/x",
): HttpResponse = client.get(path) { caller?.let { header("X-As", it) } }

class LimitsRouteTest :
    StringSpec({
        "the 61st request in a minute from a default key is a 429 with Retry-After; a human gets 300" {
            limitsTest({ callerRateLimit { get("/x") { call.respond("ok") } } }) {
                repeat(60) { getAs("app").status shouldBe HttpStatusCode.OK }
                val limited = getAs("app")
                limited.status shouldBe HttpStatusCode.TooManyRequests
                limited.headers[HttpHeaders.RetryAfter].shouldNotBeNull()

                getAs("app2").status shouldBe HttpStatusCode.OK
                repeat(61) { getAs("organizer").status shouldBe HttpStatusCode.OK }
            }
        }

        "the 6th login in a minute from one client IP is a 429, read from behind the proxies" {
            limitsTest({ loginRateLimit { post("/auth/login") { call.respond("ok") } } }) {
                suspend fun loginFrom(ip: String) =
                    client.post("/auth/login") { header(HttpHeaders.XForwardedFor, "6.6.6.6, $ip, 172.68.0.1") }.status
                repeat(5) { loginFrom("1.2.3.4") shouldBe HttpStatusCode.OK }
                loginFrom("1.2.3.4") shouldBe HttpStatusCode.TooManyRequests
                loginFrom("5.6.7.8") shouldBe HttpStatusCode.OK
            }
        }

        "the 31st rejected credential in a minute from one IP is a 429" {
            limitsTest({ requireScope(Scope.SERIES_READ) { get("/x") { call.respond("ok") } } }) {
                repeat(30) { getAs(null).status shouldBe HttpStatusCode.Unauthorized }
                val limited = getAs(null)
                limited.status shouldBe HttpStatusCode.TooManyRequests
                limited.headers[HttpHeaders.RetryAfter].shouldNotBeNull()
                getAs("organizer").status shouldBe HttpStatusCode.OK
            }
        }

        "with the bulkhead full an App gets 503 while an Organizer and a first-party key get 200" {
            val holding = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            limitsTest({
                install(AppBulkhead) { permits = 1 }
                get("/hold") {
                    holding.complete(Unit)
                    release.await()
                    call.respond("held")
                }
                get("/x") { call.respond("ok") }
            }) {
                coroutineScope {
                    val holder = async { getAs("app", "/hold") }
                    holding.await()
                    val busy = getAs("app2")
                    busy.status shouldBe HttpStatusCode.ServiceUnavailable
                    busy.headers[HttpHeaders.RetryAfter] shouldBe "1"
                    getAs("organizer").status shouldBe HttpStatusCode.OK
                    getAs("todd").status shouldBe HttpStatusCode.OK

                    release.complete(Unit)
                    holder.await().status shouldBe HttpStatusCode.OK
                    getAs("app2").status shouldBe HttpStatusCode.OK
                }
            }
        }

        "a key may hold two open streams; the third is a 429 and closing one frees a slot" {
            val opened = Channel<Unit>(Channel.UNLIMITED)
            val release = CompletableDeferred<Unit>()
            limitsTest({
                install(StreamLimits)
                get("/x") {
                    opened.send(Unit)
                    release.await()
                    call.respond("closed")
                }
            }) {
                coroutineScope {
                    val open = List(2) { async { getAs("app") } }
                    repeat(2) { opened.receive() }
                    getAs("app").status shouldBe HttpStatusCode.TooManyRequests
                    release.complete(Unit)
                    open.awaitAll().forEach { it.status shouldBe HttpStatusCode.OK }
                    getAs("app").status shouldBe HttpStatusCode.OK
                }
            }
        }

        "failure windows are per IP and reset each minute" {
            var now = Instant.parse("2026-12-17T10:00:05Z")
            val limiter = AuthFailureLimiter(limit = 2) { now }
            limiter.recordFailure("a").shouldBeNull()
            limiter.recordFailure("a").shouldBeNull()
            limiter.recordFailure("a") shouldBe 55
            limiter.recordFailure("b").shouldBeNull()
            now = now.plusSeconds(60)
            limiter.recordFailure("a").shouldBeNull()
        }
    })
