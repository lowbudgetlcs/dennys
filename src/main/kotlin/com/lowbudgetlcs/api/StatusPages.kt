package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.Error
import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.ForbiddenException
import com.lowbudgetlcs.domain.auth.UnauthorizedException
import com.lowbudgetlcs.gateways.GatewayException
import com.lowbudgetlcs.gateways.riot.RiotApiException
import com.lowbudgetlcs.repositories.DatabaseException
import io.ktor.http.*
import io.ktor.serialization.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*

fun Application.setupStatusPages() {
    val authFailures = AuthFailureLimiter()
    install(StatusPages) {
        exception<BadRequestException> { call, cause ->
            logger.warn("⚠️ Bad request: ${cause.message}")
            val code = HttpStatusCode.BadRequest
            val e = Error(code = code.value, message = "Malformed request body")
            call.respond(code, e)
        }
        exception<JsonConvertException> { call, cause ->
            logger.warn("⚠️ JSON deserialization failed", cause)
            val code = HttpStatusCode.BadRequest
            val e = Error(code = code.value, message = "Invalid JSON format: ${cause.message}")
            call.respond(code, e)
        }
        exception<InvalidRequestException> { call, cause ->
            logger.warn("⚠️ Invalid request: ${cause.message}")
            val code = HttpStatusCode.BadRequest
            val e = Error(code = code.value, message = cause.message ?: "Invalid request")
            call.respond(code, e)
        }
        exception<IllegalArgumentException> { call, cause ->
            logger.warn("⚠️ Invalid input: ${cause.message}")
            val code = HttpStatusCode.UnprocessableEntity
            val e = Error(code = code.value, message = cause.message ?: "Invalid input")
            call.respond(code, e)
        }
        exception<IllegalStateException> { call, cause ->
            logger.warn("⚠️ Conflict: ${cause.message}")
            val code = HttpStatusCode.Conflict
            val e =
                Error(
                    code = code.value,
                    message = cause.message ?: "Conflict occurred",
                    reason = (cause as? ConflictException)?.reason,
                )
            call.respond(code, e)
        }
        exception<NoSuchElementException> { call, cause ->
            logger.warn("⚠️ Not found: ${cause.message}")
            val code = HttpStatusCode.NotFound
            val e = Error(code = code.value, message = cause.message ?: "Not found")
            call.respond(code, e)
        }
        exception<DatabaseException> { call, cause ->
            logger.error("⚠️ Database Exception: $call", cause)
            val code = HttpStatusCode.InternalServerError
            val e = Error(code = code.value, message = cause.message ?: "Internal server error")
            call.respond(code, e)
        }
        exception<RiotApiException> { call, cause ->
            val code =
                if (cause.retryable) HttpStatusCode.ServiceUnavailable else HttpStatusCode.BadGateway
            logger.error("⚠️ Riot API Exception (status ${cause.status}, retryable=${cause.retryable})", cause)
            val e = Error(code = code.value, message = cause.message ?: "Riot API request failed")
            call.respond(code, e)
        }
        exception<GatewayException> { call, cause ->
            logger.error("⚠️ Gateway Exception: $call", cause)
            val code = HttpStatusCode.InternalServerError
            val e = Error(code = code.value, message = cause.message ?: "Internal server error")
            call.respond(code, e)
        }
        exception<UnauthorizedException> { call, cause ->
            logger.warn("⚠️ Unauthorized: ${cause.message}")
            val wait = authFailures.recordFailure(call.clientIp())
            if (wait !=
                null
            ) {
                return@exception call.respondTooMany(wait, "Too many failed credentials from this address.")
            }
            val code = HttpStatusCode.Unauthorized
            val e = Error(code = code.value, message = cause.message ?: "Not authorized.")
            call.respond(code, e)
        }
        exception<TooManyRequestsException> { call, cause ->
            call.respondTooMany(cause.retryAfterSeconds, cause.message ?: "Too many requests.")
        }
        exception<ServerBusyException> { call, cause ->
            val code = HttpStatusCode.ServiceUnavailable
            call.response.header(HttpHeaders.RetryAfter, 1)
            call.respond(code, Error(code = code.value, message = cause.message ?: "Busy."))
        }
        exception<ForbiddenException> { call, cause ->
            logger.warn("⚠️ Forbidden: ${cause.message}")
            val code = HttpStatusCode.Forbidden
            val e = Error(code = code.value, message = cause.message ?: "Forbidden.")
            call.respond(code, e)
        }
        exception<Throwable> { call, cause ->
            logger.error("⚠️ Internal server error: $call", cause)
            val code = HttpStatusCode.InternalServerError
            val e = Error(code = code.value)
            call.respond(code, e)
        }
    }
}

private suspend fun ApplicationCall.respondTooMany(
    retryAfterSeconds: Long,
    message: String,
) {
    logger.warn("⚠️ Too many requests: $message")
    val code = HttpStatusCode.TooManyRequests
    response.header(HttpHeaders.RetryAfter, retryAfterSeconds)
    respond(code, Error(code = code.value, message = message))
}
