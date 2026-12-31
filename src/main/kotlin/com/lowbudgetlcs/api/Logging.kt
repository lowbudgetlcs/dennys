package com.lowbudgetlcs.api

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import java.util.UUID

private const val MDC_CORRELATION_ID = "CID"

fun Application.setupLogging() {
    install(CallId) {
        header("X-Request-Id")
        generate { UUID.randomUUID().toString() }
    }
    install(CallLogging) {
        callIdMdc(MDC_CORRELATION_ID)
    }
}
