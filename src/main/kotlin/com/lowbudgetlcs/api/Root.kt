package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.routes.adminRoutes
import com.lowbudgetlcs.api.routes.apiRoutes
import com.lowbudgetlcs.api.routes.authRoutes
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.http.content.singlePageApplication
import io.ktor.server.http.content.vue
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.resources.Resources
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import org.jooq.DSLContext
import org.koin.ktor.ext.inject
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.File

val logger: Logger = LoggerFactory.getLogger(Application::class.java)

fun Application.routes() {
    val dsl by inject<DSLContext>()

    routing {
        setupLogging()
        setupStatusPages()
        setupAuth()
        setupCors()
        setupForwardedHeaders()
        setupSessions()
        setupRateLimits()
        install(Resources)
        install(AutoHeadResponse)
        install(SSE)
        frontend(File("/frontend"))
        openApiRoutes()
        route("/health") {
            get {
                try {
                    dsl.selectOne().execute()
                    call.respondText("OK")
                } catch (e: Throwable) {
                    logger.error("Health check could not reach the database: ${e.message}")
                    call.respondText("DATABASE UNREACHABLE", status = HttpStatusCode.ServiceUnavailable)
                }
            }
        }
        authRoutes()
        adminRoutes()
        apiRoutes()
    }
}

internal fun Route.frontend(directory: File) {
    if (directory.resolve("index.html").isFile) {
        route("/") {
            singlePageApplication {
                vue(directory.path)
            }
        }
    } else {
        get("/") { call.respondRedirect("/swagger/index.html") }
    }
}
