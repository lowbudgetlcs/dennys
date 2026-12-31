package routes

import com.lowbudgetlcs.api.frontend
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.io.File

class FrontendRouteTest :
    StringSpec({
        "without a frontend only the root redirects to Swagger UI" {
            testApplication {
                application { routing { frontend(File("src/main/resources/openapi")) } }
                val browser = createClient { followRedirects = false }
                val root = browser.get("/")
                root.status shouldBe HttpStatusCode.Found
                root.headers[HttpHeaders.Location] shouldBe "/swagger/index.html"
                browser.get("/unknown").status shouldBe HttpStatusCode.NotFound
            }
        }

        "an installed frontend serves its index for root and client-side routes" {
            val assets = File("src/main/resources/swagger")
            testApplication {
                application { routing { frontend(assets) } }
                val index = assets.resolve("index.html").readText()
                client.get("/").bodyAsText() shouldBe index
                client.get("/teams/42").bodyAsText() shouldBe index
            }
        }
    })
