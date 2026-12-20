package com.lowbudgetlcs.api

import com.lowbudgetlcs.api.dto.auth.ApiPrincipal
import com.lowbudgetlcs.api.dto.auth.KeyPrincipal
import com.lowbudgetlcs.api.dto.auth.UserPrincipal
import com.lowbudgetlcs.config.DB_POOL_SIZE
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.Hook
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.auth.principal
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.RateLimiter
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext
import kotlinx.coroutines.sync.Semaphore
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.minutes

const val USER_RATE_LIMIT = 300
const val LOGIN_RATE_LIMIT = 5
const val AUTH_FAILURE_LIMIT = 30
const val MAX_STREAMS_PER_KEY = 2
const val MAX_STREAMS = 200

/** Third-party App requests share half the DB pool, so Todd and the organizers always find a connection. */
const val APP_BULKHEAD_PERMITS = DB_POOL_SIZE / 2

private val API_LIMIT = RateLimitName("api")
private val LOGIN_LIMIT = RateLimitName("login")
private const val SECONDS_PER_MINUTE = 60L

/** A 429 the StatusPages handler answers with `Retry-After`. */
class TooManyRequestsException(
    val retryAfterSeconds: Long,
    message: String,
) : RuntimeException(message)

/** A 503 with `Retry-After: 1`: the App bulkhead is full. */
class ServerBusyException : RuntimeException("Too many App requests are in flight; retry shortly.")

fun ApplicationCall.clientIp(): String = request.origin.remoteHost

/**
 * TLS ends at nginx, so the client's scheme and address come from forwarded headers: Ktor sets a Secure cookie
 * only once X-Forwarded-Proto says https. Cloudflare appends the client's address to X-Forwarded-For and nginx
 * appends Cloudflare's, so the client is second to last; anything earlier is the client's own claim.
 */
fun Application.setupForwardedHeaders() {
    install(XForwardedHeaders) { skipLastProxies(1) }
}

fun Application.setupRateLimits() {
    install(RateLimit) {
        register(API_LIMIT) {
            requestKey { call ->
                when (val principal = call.principal<ApiPrincipal>()) {
                    is KeyPrincipal -> "key:${principal.keyId}"
                    is UserPrincipal -> "user:${principal.userId}"
                    null -> "ip:${call.clientIp()}"
                }
            }
            rateLimiter { call, _ ->
                val principal = call.principal<ApiPrincipal>()
                val limit = if (principal is KeyPrincipal) principal.rateLimitPerMin else USER_RATE_LIMIT
                RateLimiter.default(limit = limit, refillPeriod = 1.minutes)
            }
        }
        register(LOGIN_LIMIT) {
            requestKey { call -> call.clientIp() }
            rateLimiter(limit = LOGIN_RATE_LIMIT, refillPeriod = 1.minutes)
        }
    }
}

/** Per-caller limits: an App key's own limit, or [USER_RATE_LIMIT] for a human. Place inside `authenticate`. */
fun Route.callerRateLimit(build: Route.() -> Unit): Route = rateLimit(API_LIMIT, build)

/** [LOGIN_RATE_LIMIT] per client IP for routes that check a password. */
fun Route.loginRateLimit(build: Route.() -> Unit): Route = rateLimit(LOGIN_LIMIT, build)

/**
 * Counts rejected credentials per client IP in one-minute windows. Only failures count, so a busy office behind
 * one IP is never throttled for its successful calls.
 */
class AuthFailureLimiter(
    private val limit: Int = AUTH_FAILURE_LIMIT,
    private val clock: () -> Instant = Instant::now,
) {
    private class Window(
        val minute: Long,
        val count: AtomicInteger = AtomicInteger(),
    )

    private val windows = ConcurrentHashMap<String, Window>()

    /** Records a failure from [ip] and returns the seconds to wait when it's over the limit, or null. */
    fun recordFailure(ip: String): Long? {
        val now = clock().epochSecond
        val minute = now / SECONDS_PER_MINUTE
        if (windows.size > MAX_TRACKED_IPS) windows.values.removeIf { it.minute < minute }
        val window = windows.compute(ip) { _, w -> w?.takeIf { it.minute == minute } ?: Window(minute) }!!
        return if (window.count.incrementAndGet() > limit) (minute + 1) * SECONDS_PER_MINUTE - now else null
    }

    private companion object {
        const val MAX_TRACKED_IPS = 10_000
    }
}

/** Runs a route's handler inside [around], which must call `proceed` exactly once to continue the call. */
private object AroundCall : Hook<suspend (ApplicationCall, suspend () -> Unit) -> Unit> {
    override fun install(
        pipeline: ApplicationCallPipeline,
        handler: suspend (ApplicationCall, suspend () -> Unit) -> Unit,
    ) {
        pipeline.intercept(ApplicationCallPipeline.Call) { handler(context) { proceed() } }
    }
}

class BulkheadConfig {
    var permits: Int = APP_BULKHEAD_PERMITS
}

private class MarkerSelector(
    private val label: String,
) : RouteSelector() {
    override suspend fun evaluate(
        context: RoutingResolveContext,
        segmentIndex: Int,
    ): RouteSelectorEvaluation = RouteSelectorEvaluation.Transparent

    override fun toString(): String = "($label)"
}

/** Routes in [build] share the App bulkhead. */
fun Route.appBulkhead(build: Route.() -> Unit): Route =
    createChild(MarkerSelector("bulkhead")).apply {
        install(AppBulkhead)
        build()
    }

/** Holds a permit for each in-flight third-party App request; humans and first-party keys skip it. */
val AppBulkhead =
    createRouteScopedPlugin("AppBulkhead", ::BulkheadConfig) {
        val semaphore = Semaphore(pluginConfig.permits)
        on(AroundCall) { call, proceed ->
            val principal = call.principal<ApiPrincipal>()
            if (principal !is KeyPrincipal || principal.firstParty) return@on proceed()
            if (!semaphore.tryAcquire()) throw ServerBusyException()
            try {
                proceed()
            } finally {
                semaphore.release()
            }
        }
    }

/** Caps open streams per App key and overall. Streams sit outside the bulkhead: they hold no DB connection. */
val StreamLimits =
    createRouteScopedPlugin("StreamLimits") {
        val open = AtomicInteger()
        val perKey = ConcurrentHashMap<Int, AtomicInteger>()
        on(AroundCall) { call, proceed ->
            val keyId = (call.principal<ApiPrincipal>() as? KeyPrincipal)?.keyId
            val keyCount = keyId?.let { perKey.computeIfAbsent(it) { AtomicInteger() } }
            val keyOpen = keyCount?.incrementAndGet() ?: 0
            val allOpen = open.incrementAndGet()
            try {
                if (keyOpen > MAX_STREAMS_PER_KEY) {
                    throw TooManyRequestsException(
                        SECONDS_PER_MINUTE,
                        "An App key may hold $MAX_STREAMS_PER_KEY open streams.",
                    )
                }
                if (allOpen > MAX_STREAMS) throw ServerBusyException()
                proceed()
            } finally {
                open.decrementAndGet()
                keyCount?.decrementAndGet()
            }
        }
    }
