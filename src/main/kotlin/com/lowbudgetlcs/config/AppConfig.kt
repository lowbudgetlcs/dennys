package com.lowbudgetlcs.config

data class AppConfig(
    val riot: RiotConfig,
    val database: DatabaseConfig,
    val cookie: CookieConfig,
    val admin: AdminSeedConfig? = null,
) {
    companion object {
        fun fromEnv(env: EnvMap = EnvMap()): AppConfig {
            val databaseUrl = env.requireString("DATABASE_URL").let(::Masked)
            val databasePassword = env.requireString("DATABASE_PASSWORD").let(::Masked)

            val useStubs = env.lookupBoolean("RIOT_USE_STUBS") ?: true
            val riotApiKey =
                if (useStubs) {
                    Masked(env.lookup("RIOT_API_KEY") ?: "")
                } else {
                    env.requireString("RIOT_API_KEY").let(::Masked)
                }
            val providerId = env.requireInt("RIOT_PROVIDER_ID")

            val cookieSecure = env.lookupBoolean("COOKIE_SECURE") ?: true

            val adminUsername = env.lookup("ADMIN_USERNAME")
            val adminPassword = env.lookup("ADMIN_PASSWORD")?.let(::Masked)
            require((adminUsername == null) == (adminPassword == null)) {
                "ADMIN_USERNAME and ADMIN_PASSWORD must both be set together."
            }

            val admin =
                if (adminUsername != null && adminPassword != null) {
                    AdminSeedConfig(username = adminUsername, password = adminPassword)
                } else {
                    null
                }

            return AppConfig(
                riot = RiotConfig(key = riotApiKey, useStubs = useStubs, providerId = providerId),
                database = DatabaseConfig(url = databaseUrl, password = databasePassword),
                cookie = CookieConfig(secure = cookieSecure),
                admin = admin,
            )
        }
    }
}

class EnvMap(
    values: Map<String, String> = System.getenv(),
) : Map<String, String> by values {
    fun lookup(key: String): String? = this[key]?.takeIf(String::isNotBlank)

    fun lookupBoolean(key: String): Boolean? {
        val raw = lookup(key) ?: return null
        return when (raw.trim().lowercase()) {
            "true" -> true
            "false" -> false
            else -> throw IllegalArgumentException(
                "Invalid boolean value for $key: '$raw' (expected 'true' or 'false').",
            )
        }
    }

    fun requireString(key: String): String =
        requireNotNull(lookup(key)) {
            "$key must be set."
        }

    fun requireInt(key: String): Int {
        val raw = requireString(key)
        return raw.trim().toIntOrNull()
            ?: throw IllegalArgumentException(
                "Invalid integer value for $key: '$raw'.",
            )
    }
}

/** Set ADMIN_USERNAME and ADMIN_PASSWORD to create the first Admin on a database that has none. */
data class AdminSeedConfig(
    val username: String,
    val password: Masked,
)

data class CookieConfig(
    val secure: Boolean,
)

data class RiotConfig(
    val key: Masked,
    val useStubs: Boolean,
    val providerId: Int,
)

data class DatabaseConfig(
    val url: Masked,
    val password: Masked,
)
