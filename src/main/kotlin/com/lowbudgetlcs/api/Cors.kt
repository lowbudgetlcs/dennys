package com.lowbudgetlcs.api

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.cors.routing.CORS

fun Application.setupCors() {
    install(CORS) {
        allowHost("dennys.lowbudgetlcs.com", schemes = listOf("https"))
        allowHost("lowbudgetlcs.com", schemes = listOf("https"), subDomains = listOf("www"))
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowCredentials = true
    }
}
