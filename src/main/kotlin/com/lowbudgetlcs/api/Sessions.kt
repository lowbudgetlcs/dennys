package com.lowbudgetlcs.api

import com.lowbudgetlcs.config.CookieConfig
import io.ktor.http.CookieEncoding
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.sessions.SessionSerializer
import io.ktor.server.sessions.Sessions
import io.ktor.server.sessions.cookie
import io.ktor.server.sessions.sameSite
import org.koin.ktor.ext.inject

const val SESSION_COOKIE = "dennys_session"

/** The cookie carries the raw session token and nothing else. */
private object TokenSerializer : SessionSerializer<String> {
    override fun serialize(session: String): String = session

    override fun deserialize(text: String): String = text
}

fun Application.setupSessions() {
    val cookieConfig by inject<CookieConfig>()
    // TLS ends at the proxy; Ktor only sets a Secure cookie once X-Forwarded-Proto says the client used https.
    install(XForwardedHeaders)
    install(Sessions) {
        cookie<String>(SESSION_COOKIE) {
            serializer = TokenSerializer
            cookie.path = "/"
            // A browser-session cookie: expiry lives on the server, where it slides with use.
            cookie.maxAgeInSeconds = null
            cookie.encoding = CookieEncoding.RAW
            cookie.httpOnly = true
            cookie.sameSite = "Strict"
            cookie.secure = cookieConfig.secure
        }
    }
}
