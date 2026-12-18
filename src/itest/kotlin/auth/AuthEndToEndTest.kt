package auth

import com.lowbudgetlcs.config.CookieConfig
import com.lowbudgetlcs.config.LoggingConfig
import com.lowbudgetlcs.config.RiotConfig
import com.lowbudgetlcs.config.modules.gatewayModule
import com.lowbudgetlcs.config.modules.httpClientModule
import com.lowbudgetlcs.config.modules.repositoryModule
import com.lowbudgetlcs.config.modules.serviceModule
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.hashing.Sha256Hasher
import com.lowbudgetlcs.repositories.user.UserRepostitory
import com.lowbudgetlcs.serve
import io.kotest.assertions.withClue
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.comparables.shouldBeBetween
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.application.pluginOrNull
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Duration
import java.time.OffsetDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

private const val PASSWORD = "itest-password-1"

/** The real server and services against a real database: sessions, scopes, App keys, limits and the docs. */
class AuthEndToEndTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        // Enough connections for the bulkhead's 15 permits to block on a lock while others still get through.
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres)) { maximumPoolSize = 30 }
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        // Argon2 calibrates for a second per app and per hash; PasswordHashingTest covers it, so a fast stand-in keeps
        // this suite inside the test timeout on CI runners.
        val passwords = Sha256Hasher()
        val passwordHash = runBlocking { passwords.hash(PASSWORD) }
        val names = AtomicInteger()

        fun newUser(role: Role): String {
            val name = "${role.name.lowercase()}${names.incrementAndGet()}"
            UserRepostitory(dsl).insert(NewUser(name.toUsername(), passwordHash, setOf(role)))
            return name
        }

        fun dennys(block: suspend ApplicationTestBuilder.(server: () -> Application) -> Unit) =
            testApplication {
                install(KoinIsolated) {
                    modules(
                        module {
                            single<DSLContext> { dsl }
                            single { RiotConfig(key = "stub", usestubs = true, providerid = 1) }
                            single { CookieConfig(secure = false) }
                            single { LoggingConfig(cid = "X-Request-Id") }
                            single<IHasher>(named("argon2")) { passwords }
                            single<IHasher>(named("sha256")) { Sha256Hasher() }
                        },
                        serviceModule,
                        repositoryModule,
                        gatewayModule,
                        httpClientModule,
                    )
                }
                lateinit var server: Application
                application {
                    serve()
                    server = this
                }
                startApplication()
                block { server }
            }

        suspend fun ApplicationTestBuilder.login(
            username: String,
            password: String = PASSWORD,
            ip: String = "10.0.0.${names.incrementAndGet() % 250}",
        ): HttpResponse =
            client.post("/auth/login") {
                header(HttpHeaders.XForwardedFor, "$ip, 172.68.0.1")
                contentType(ContentType.Application.Json)
                setBody("""{"username":"$username","password":"$password"}""")
            }

        suspend fun ApplicationTestBuilder.session(username: String): String =
            login(username)
                .headers
                .getAll(HttpHeaders.SetCookie)!!
                .single()
                .substringAfter("dennys_session=")
                .substringBefore(";")

        fun HttpRequestBuilder.withSession(token: String) = header(HttpHeaders.Cookie, "dennys_session=$token")

        fun HttpRequestBuilder.withKey(key: String) = header(HttpHeaders.Authorization, "Bearer $key")

        fun HttpRequestBuilder.json(body: String) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        suspend fun ApplicationTestBuilder.issueKey(
            admin: String,
            body: String = """{"name":"app","owner":"o"}""",
        ): Pair<Int, String> {
            val issued =
                Json
                    .parseToJsonElement(
                        client
                            .post("/admin/keys") {
                                withSession(admin)
                                json(body)
                            }.bodyAsText(),
                    ).jsonObject
            return issued["id"]!!.jsonPrimitive.content.toInt() to issued["key"]!!.jsonPrimitive.content
        }

        fun sessionExpiry(token: String): OffsetDateTime =
            dsl.fetchValue(
                "select expires_at from dennys.sessions where token_hash = encode(sha256(?::bytea), 'hex')",
                token,
            )
                as OffsetDateTime

        /** Every mounted handler under [prefix], with path parameters filled, as (method, path). */
        fun handlers(
            server: Application,
            prefix: String,
        ): List<Pair<HttpMethod, String>> =
            server
                .pluginOrNull(
                    RoutingRoot,
                )!!
                .getAllRoutes()
                .map { it.toString() }
                .filter { it.startsWith(prefix) }
                .map { route ->
                    val method = HttpMethod.parse(Regex("\\(method:(\\w+)\\)").find(route)!!.groupValues[1])
                    val path =
                        route
                            .split("/")
                            .filterNot { it.isEmpty() || it.startsWith("(") || it.startsWith("[") }
                            .joinToString("/", "/") { if (it.startsWith("{")) "1" else it }
                    method to path
                }

        "login, me, logout; an expired session is 401 and a used one slides to 7 days" {
            val name = newUser(Role.ORGANIZER)
            dennys {
                login(name, "wrong-password").status shouldBe HttpStatusCode.Unauthorized
                val token = session(name)
                client.get("/auth/me") { withSession(token) }.bodyAsText() shouldContain """"roles":["ORGANIZER"]"""

                dsl.execute(
                    "update dennys.sessions set expires_at = now() + interval '5 days' where token_hash = encode(sha256(?::bytea), 'hex')",
                    token,
                )
                client.get("/auth/me") { withSession(token) }.status shouldBe HttpStatusCode.OK
                Duration.between(OffsetDateTime.now(), sessionExpiry(token)).toHours().shouldBeBetween(167, 168)

                dsl.execute(
                    "update dennys.sessions set expires_at = now() - interval '1 second' where token_hash = encode(sha256(?::bytea), 'hex')",
                    token,
                )
                client.get("/auth/me") { withSession(token) }.status shouldBe HttpStatusCode.Unauthorized

                val other = session(name)
                client.post("/auth/logout") { withSession(other) }.status shouldBe HttpStatusCode.NoContent
                client.get("/auth/me") { withSession(other) }.status shouldBe HttpStatusCode.Unauthorized
            }
        }

        "a deactivated user's session is 401 and they can't log in" {
            val admin = newUser(Role.ADMIN)
            val name = newUser(Role.ORGANIZER)
            dennys {
                val token = session(name)
                val id =
                    Json
                        .parseToJsonElement(
                            client
                                .get("/auth/me") {
                                    withSession(token)
                                }.bodyAsText(),
                        ).jsonObject["id"]!!
                        .jsonPrimitive.content
                client
                    .patch("/admin/users/$id") {
                        withSession(session(admin))
                        json("""{"isActive":false}""")
                    }.status shouldBe
                    HttpStatusCode.OK
                client.get("/auth/me") { withSession(token) }.status shouldBe HttpStatusCode.Unauthorized
                login(name).status shouldBe HttpStatusCode.Unauthorized
            }
        }

        "after a password change the old password fails, this session works and other sessions are 401" {
            val name = newUser(Role.ORGANIZER)
            dennys {
                val current = session(name)
                val other = session(name)
                client
                    .post("/auth/password") {
                        withSession(current)
                        json("""{"currentPassword":"$PASSWORD","newPassword":"itest-password-2"}""")
                    }.status shouldBe HttpStatusCode.NoContent
                login(name).status shouldBe HttpStatusCode.Unauthorized
                client.get("/auth/me") { withSession(current) }.status shouldBe HttpStatusCode.OK
                client.get("/auth/me") { withSession(other) }.status shouldBe HttpStatusCode.Unauthorized
                login(name, "itest-password-2").status shouldBe HttpStatusCode.NoContent
            }
        }

        "every /api/v1 route is 401 without a credential, and every /admin route 403 for an Organizer" {
            val organizer = newUser(Role.ORGANIZER)
            dennys { server ->
                val api = handlers(server(), "/api/v1")
                api.size shouldBeGreaterThan 40
                api.forEach { (method, path) ->
                    withClue("$method $path") {
                        client
                            .request(path) {
                                this.method = method
                                header(
                                    HttpHeaders.XForwardedFor,
                                    "10.9.${api.indexOf(
                                        method to path,
                                    )}.1, 1.1.1.1",
                                )
                            }.status shouldBe HttpStatusCode.Unauthorized
                    }
                }
                val token = session(organizer)
                handlers(server(), "/admin").forEach { (method, path) ->
                    withClue("$method $path") {
                        client
                            .request(path) {
                                this.method = method
                                withSession(token)
                                json("{}")
                            }.status shouldBe
                            HttpStatusCode.Forbidden
                    }
                }
            }
        }

        "a default key reads and gets 403 on writes; scope changes apply on the next request" {
            val admin = newUser(Role.ADMIN)
            dennys {
                val adminSession = session(admin)
                val (id, key) = issueKey(adminSession)
                client.get("/api/v1/team") { withKey(key) }.status shouldBe HttpStatusCode.OK
                client
                    .post("/api/v1/team") {
                        withKey(key)
                        json("""{"name":"Itest"}""")
                    }.status shouldBe
                    HttpStatusCode.Forbidden

                client.patch("/admin/keys/$id/scopes") {
                    withSession(adminSession)
                    json("""{"add":["teams:write"]}""")
                }
                client
                    .post("/api/v1/team") {
                        withKey(key)
                        json("""{"name":"Itest"}""")
                    }.status shouldBe
                    HttpStatusCode.Created

                client.patch("/admin/keys/$id/scopes") {
                    withSession(adminSession)
                    json("""{"remove":["teams:write"]}""")
                }
                client
                    .post("/api/v1/team") {
                        withKey(key)
                        json("""{"name":"Itest 2"}""")
                    }.status shouldBe
                    HttpStatusCode.Forbidden

                client
                    .patch("/admin/keys/$id/scopes") {
                        withSession(adminSession)
                        json("""{"add":["admin"]}""")
                    }.status shouldBe
                    HttpStatusCode.BadRequest
            }
        }

        "revoked and expired keys are 401" {
            val admin = newUser(Role.ADMIN)
            dennys {
                val adminSession = session(admin)
                val (revokedId, revoked) = issueKey(adminSession)
                client.delete("/admin/keys/$revokedId") { withSession(adminSession) }.status shouldBe
                    HttpStatusCode.NoContent
                client.get("/api/v1/team") { withKey(revoked) }.status shouldBe HttpStatusCode.Unauthorized

                val (expiredId, expired) = issueKey(adminSession)
                dsl.execute(
                    "update dennys.app_keys set expires_at = now() - interval '1 second' where id = ?",
                    expiredId,
                )
                client.get("/api/v1/team") { withKey(expired) }.status shouldBe HttpStatusCode.Unauthorized
            }
        }

        "the 61st request in a minute from a default key and the 6th login from one IP are 429" {
            val admin = newUser(Role.ADMIN)
            val name = newUser(Role.ORGANIZER)
            dennys {
                val (_, key) = issueKey(session(admin))
                repeat(60) { client.get("/api/v1/team") { withKey(key) }.status shouldBe HttpStatusCode.OK }
                val limited = client.get("/api/v1/team") { withKey(key) }
                limited.status shouldBe HttpStatusCode.TooManyRequests
                limited.headers[HttpHeaders.RetryAfter].shouldNotBeNull()

                repeat(5) {
                    login(name, "wrong-password", ip = "203.0.113.9").status shouldBe
                        HttpStatusCode.Unauthorized
                }
                login(name, ip = "203.0.113.9").status shouldBe HttpStatusCode.TooManyRequests
            }
        }

        "with the bulkhead full an App request is 503 while an Organizer still reaches the database" {
            val admin = newUser(Role.ADMIN)
            val organizer = newUser(Role.ORGANIZER)
            dennys {
                val adminSession = session(admin)
                val organizerSession = session(organizer)
                val (_, key) = issueKey(adminSession, """{"name":"busy","owner":"o","rateLimitPerMin":1000}""")
                ds.connection.use { lock ->
                    lock.autoCommit = false
                    lock.createStatement().execute("lock table dennys.event_groups in access exclusive mode")
                    coroutineScope {
                        // Each of these holds a bulkhead permit while it waits on the lock.
                        val held = List(15) { async { client.get("/api/v1/eventGroup") { withKey(key) } } }
                        withTimeout(30.seconds) {
                            while (dsl.fetchCount(
                                    DSL.table("pg_stat_activity"),
                                    DSL.field("wait_event_type").eq("Lock"),
                                ) <
                                15
                            ) {
                                delay(50)
                            }
                        }

                        val busy = client.get("/api/v1/team") { withKey(key) }
                        busy.status shouldBe HttpStatusCode.ServiceUnavailable
                        busy.headers[HttpHeaders.RetryAfter] shouldBe "1"
                        client.get("/api/v1/team") { withSession(organizerSession) }.status shouldBe HttpStatusCode.OK

                        lock.rollback()
                        held.awaitAll().forEach { it.status shouldBe HttpStatusCode.OK }
                    }
                }
            }
        }

        "the docs show signed-out visitors only login, a default key no writes or /admin, and an Admin everything" {
            val admin = newUser(Role.ADMIN)
            dennys {
                fun ops(body: String) =
                    Json.parseToJsonElement(body).jsonObject["paths"]!!.jsonObject.flatMap { (path, item) ->
                        item.jsonObject.keys
                            .filter {
                                it in
                                    setOf(
                                        "get",
                                        "post",
                                        "patch",
                                        "put",
                                        "delete",
                                    )
                            }.map { "${it.uppercase()} $path" }
                    }

                ops(client.get("/openapi.yaml").bodyAsText()) shouldBe listOf("POST /auth/login")

                val adminSession = session(admin)
                val (_, key) = issueKey(adminSession)
                val keyOps = ops(client.get("/openapi.yaml") { withKey(key) }.bodyAsText())
                keyOps.filterNot { it.startsWith("GET /api/v1/") || it == "POST /auth/login" } shouldBe emptyList()

                val all = ops(client.get("/openapi.yaml") { withSession(adminSession) }.bodyAsText())
                val documented = checkNotNull(javaClass.getResource("/openapi/documentation.yaml")).readText()
                all.size shouldBe Regex("x-required-scope:").findAll(documented).count()
            }
        }
    })
