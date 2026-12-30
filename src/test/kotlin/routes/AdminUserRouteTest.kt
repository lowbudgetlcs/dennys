package routes

import com.lowbudgetlcs.config.Masked
import com.lowbudgetlcs.domain.auth.models.Role
import com.lowbudgetlcs.domain.user.UserService
import com.lowbudgetlcs.domain.user.models.NewUser
import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.toUserId
import com.lowbudgetlcs.domain.user.models.toUsername
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

private val alice = User(5.toUserId(), "alice".toUsername(), "hash", true, setOf(Role.ORGANIZER))

private class UserFixture {
    val users = mockk<IUserRepository>(relaxed = true)
    val sessions = mockk<ISessionRepository>(relaxed = true)
    private val hasher = mockk<IHasher> { coEvery { hash(any()) } answers { "hash:${firstArg<String>()}" } }
    val service = UserService(users, sessions, hasher)

    init {
        every { users.getAll() } returns listOf(alice)
        every { users.getById(alice.id) } returns alice
        every { users.getByUsername(alice.username) } returns alice
        every { users.getByUsername("bob".toUsername()) } returns null
        every { users.getByUsername("root".toUsername()) } returns null
        every { users.insert(any()) } answers
            { firstArg<NewUser>().let { User(6.toUserId(), it.username, it.passwordHash, true, it.roles) } }
        every { users.update(alice.id, any(), any()) } answers
            { alice.copy(roles = secondArg() ?: alice.roles, isActive = thirdArg() ?: true) }
    }
}

class AdminUserRouteTest :
    StringSpec({
        "an Organizer gets 403 and an App key gets 401 on every user route" {
            adminTest(users = UserFixture().service) {
                val calls: List<suspend (HttpRequestBuilder.() -> Unit) -> HttpStatusCode> =
                    listOf(
                        { client.get("/admin/users", it).status },
                        {
                            client
                                .post("/admin/users") {
                                    it()
                                    jsonBody("{}")
                                }.status
                        },
                        {
                            client
                                .patch("/admin/users/5") {
                                    it()
                                    jsonBody("{}")
                                }.status
                        },
                        {
                            client
                                .post("/admin/users/5/password") {
                                    it()
                                    jsonBody("{}")
                                }.status
                        },
                    )
                calls.forEach { call ->
                    call { header("X-Test-Session", "organizer") } shouldBe HttpStatusCode.Forbidden
                    call { header("X-Test-Key", "dny_x") } shouldBe HttpStatusCode.Unauthorized
                }
            }
        }

        "an Admin lists and creates users, and the password hash never leaves" {
            val f = UserFixture()
            adminTest(users = f.service) {
                client.get("/admin/users") { asAdmin() }.bodyAsText() shouldBe
                    """[{"id":5,"username":"alice","roles":["ORGANIZER"],"isActive":true}]"""
                val created =
                    client.post("/admin/users") {
                        asAdmin()
                        jsonBody("""{"username":"bob","password":"temporary1","roles":["ADMIN"]}""")
                    }
                created.status shouldBe HttpStatusCode.Created
                created.bodyAsText() shouldNotContain "hash"
                verify {
                    f.users.insert(
                        match { it.passwordHash == "hash:temporary1" && it.roles == setOf(Role.ADMIN) },
                    )
                }
            }
        }

        "creating rejects a taken name, a bad password, an unknown role and no roles" {
            adminTest(users = UserFixture().service) {
                listOf(
                    """{"username":"alice","password":"temporary1","roles":["ORGANIZER"]}""" to HttpStatusCode.Conflict,
                    """{"username":"bob","password":"short","roles":["ORGANIZER"]}""" to HttpStatusCode.BadRequest,
                    """{"username":"bob","password":"temporary1","roles":["BOT"]}""" to HttpStatusCode.BadRequest,
                    """{"username":"bob","password":"temporary1","roles":[]}""" to HttpStatusCode.BadRequest,
                ).forEach { (body, status) ->
                    client
                        .post("/admin/users") {
                            asAdmin()
                            jsonBody(body)
                        }.status shouldBe status
                }
            }
        }

        "deactivating a user or resetting their password signs them out everywhere" {
            val f = UserFixture()
            adminTest(users = f.service) {
                client
                    .patch("/admin/users/5") {
                        asAdmin()
                        jsonBody("""{"roles":["ADMIN"]}""")
                    }.bodyAsText() shouldContain """"roles":["ADMIN"]"""
                verify(exactly = 0) { f.sessions.deleteForUser(any(), any()) }

                client
                    .patch("/admin/users/5") {
                        asAdmin()
                        jsonBody("""{"isActive":false}""")
                    }.bodyAsText() shouldContain """"isActive":false"""
                verify(exactly = 1) { f.sessions.deleteForUser(alice.id, null) }

                client
                    .post("/admin/users/5/password") {
                        asAdmin()
                        jsonBody("""{"password":"temporary2"}""")
                    }.status shouldBe HttpStatusCode.NoContent
                verify { f.users.updatePassword(alice.id, "hash:temporary2") }
                verify(exactly = 2) { f.sessions.deleteForUser(alice.id, null) }
            }
        }

        "an Admin can't demote or deactivate themselves" {
            adminTest(users = UserFixture().service) {
                for (body in listOf("""{"roles":["ORGANIZER"]}""", """{"isActive":false}""")) {
                    client
                        .patch("/admin/users/1") {
                            asAdmin()
                            jsonBody(body)
                        }.status shouldBe HttpStatusCode.BadRequest
                }
            }
        }

        "the seed creates an Admin only while none is active" {
            val f = UserFixture()
            f.service.seedAdmin("root".toUsername(), Masked("temporary1"))
            verify { f.users.insert(match { it.username.value == "root" && it.roles == setOf(Role.ADMIN) }) }

            val withAdmin = UserFixture()
            every { withAdmin.users.getAll() } returns listOf(alice.copy(roles = setOf(Role.ADMIN)))
            withAdmin.service.seedAdmin("root".toUsername(), Masked("temporary1"))
            verify(exactly = 0) { withAdmin.users.insert(any()) }
        }
    })
