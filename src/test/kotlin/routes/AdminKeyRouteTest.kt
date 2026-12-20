package routes

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.api.routes.adminRoutes
import com.lowbudgetlcs.api.setupRateLimits
import com.lowbudgetlcs.api.setupStatusPages
import com.lowbudgetlcs.domain.auth.AppKeyService
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.IUserService
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.hashing.Sha256Hasher
import com.lowbudgetlcs.repositories.appkeys.IAppKeyRepository
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated
import java.time.Instant

/** Just enough of app_keys in memory to drive the real [AppKeyService]. */
class InMemoryAppKeys : IAppKeyRepository {
    val rows = mutableMapOf<String, AppKey>()
    val revoked = mutableSetOf<Int>()

    override fun findUsable(keyHash: String) = rows[keyHash]?.takeIf { it.id !in revoked }

    override fun listUnrevoked() = rows.values.filter { it.id !in revoked }

    override fun insert(
        newKey: NewAppKey,
        keyHash: String,
        issuedBy: UserId,
    ): AppKey {
        val key =
            with(
                newKey,
            ) { AppKey(rows.size + 1, name, owner, scopes, rateLimitPerMin, firstParty, Instant.EPOCH, expiresAt) }
        rows[keyHash] = key
        return key
    }

    override fun changeScopes(
        id: Int,
        add: Set<Scope>,
        remove: Set<Scope>,
    ): Set<Scope>? {
        val (hash, key) = rows.entries.firstOrNull { it.value.id == id && id !in revoked }?.toPair() ?: return null
        rows[hash] = key.copy(scopes = key.scopes + add - remove)
        return rows.getValue(hash).scopes
    }

    override fun revoke(id: Int) = rows.values.any { it.id == id }.also { if (it) revoked += id }
}

private val admin = UserPrincipal(1, "admin", setOf(Role.ADMIN))
private val organizer = UserPrincipal(2, "organizer", setOf(Role.ORGANIZER))
private val appKey = KeyPrincipal(9, "app", Scope.READS, 60, false)

/** Sessions and keys come from test headers, so a call can present either credential. */
fun adminTest(
    keys: IAppKeyService = AppKeyService(InMemoryAppKeys(), Sha256Hasher()),
    users: IUserService = mockk(),
    block: suspend ApplicationTestBuilder.() -> Unit,
) = testApplication {
    install(KoinIsolated) {
        modules(
            module {
                single { keys }
                single { users }
            },
        )
    }
    install(ContentNegotiation) { json() }
    application {
        setupStatusPages()
        setupRateLimits()
        install(Authentication) {
            provider("auth-session") {
                authenticate { context ->
                    val principal: ApiPrincipal? =
                        when (context.call.request.headers["X-Test-Session"]) {
                            "admin" -> admin
                            "organizer" -> organizer
                            else -> null
                        }
                    principal?.let(context::principal)
                }
            }
            provider("auth-token") {
                authenticate { context ->
                    if (context.call.request.headers["X-Test-Key"] !=
                        null
                    ) {
                        context.principal(appKey)
                    }
                }
            }
        }
        routing { adminRoutes() }
    }
    block()
}

fun HttpRequestBuilder.asAdmin() = header("X-Test-Session", "admin")

fun HttpRequestBuilder.jsonBody(body: String) {
    contentType(ContentType.Application.Json)
    setBody(body)
}

class AdminKeyRouteTest :
    StringSpec({
        "an Organizer gets 403 and an App key gets 401 on every key route" {
            adminTest {
                val calls: List<suspend (HttpRequestBuilder.() -> Unit) -> HttpStatusCode> =
                    listOf(
                        { client.get("/admin/keys", it).status },
                        {
                            client
                                .post("/admin/keys") {
                                    it()
                                    jsonBody("""{"name":"n","owner":"o"}""")
                                }.status
                        },
                        {
                            client
                                .patch("/admin/keys/1/scopes") {
                                    it()
                                    jsonBody("{}")
                                }.status
                        },
                        { client.delete("/admin/keys/1", it).status },
                    )
                calls.forEach { call ->
                    call { header("X-Test-Session", "organizer") } shouldBe HttpStatusCode.Forbidden
                    call { header("X-Test-Key", "dny_x") } shouldBe HttpStatusCode.Unauthorized
                }
            }
        }

        "issuing defaults to every read scope and 60/min, and shows the key once" {
            adminTest {
                val issued =
                    client.post("/admin/keys") {
                        asAdmin()
                        jsonBody("""{"name":"todd","owner":"discord:todd"}""")
                    }
                issued.status shouldBe HttpStatusCode.Created
                val body = Json.parseToJsonElement(issued.bodyAsText()).jsonObject
                body["key"]!!.jsonPrimitive.content shouldStartWith "dny_"
                body["rateLimitPerMin"]!!.jsonPrimitive.int shouldBe 60
                body["scopes"].toString() shouldBe
                    Scope.READS
                        .map { "\"${it.value}\"" }
                        .sorted()
                        .joinToString(",", "[", "]")

                val listed = client.get("/admin/keys") { asAdmin() }.bodyAsText()
                listed shouldContain "\"name\":\"todd\""
                listed shouldNotContain "dny_"
                listed shouldNotContain "\"key\""
            }
        }

        "unknown scopes and admin are a 400, on issue and on rescope" {
            adminTest {
                for (scopes in listOf("""["admin"]""", """["teams:delete"]""")) {
                    client
                        .post("/admin/keys") {
                            asAdmin()
                            jsonBody("""{"name":"n","owner":"o","scopes":$scopes}""")
                        }.status shouldBe HttpStatusCode.BadRequest
                }
                client.post("/admin/keys") {
                    asAdmin()
                    jsonBody("""{"name":"n","owner":"o"}""")
                }
                client
                    .patch("/admin/keys/1/scopes") {
                        asAdmin()
                        jsonBody("""{"add":["admin"]}""")
                    }.status shouldBe HttpStatusCode.BadRequest
            }
        }

        "rescoping returns the full list and revoking hides the key" {
            adminTest {
                client.post("/admin/keys") {
                    asAdmin()
                    jsonBody("""{"name":"n","owner":"o","scopes":["series:read"]}""")
                }
                val patched =
                    client.patch("/admin/keys/1/scopes") {
                        asAdmin()
                        jsonBody("""{"add":["results:write"],"remove":["series:read"]}""")
                    }
                patched.bodyAsText() shouldBe """["results:write"]"""

                client.delete("/admin/keys/1") { asAdmin() }.status shouldBe HttpStatusCode.NoContent
                client.get("/admin/keys") { asAdmin() }.bodyAsText() shouldBe "[]"
                client.delete("/admin/keys/42") { asAdmin() }.status shouldBe HttpStatusCode.NotFound
                client
                    .patch("/admin/keys/1/scopes") {
                        asAdmin()
                        jsonBody("{}")
                    }.status shouldBe HttpStatusCode.NotFound
            }
        }
    })
