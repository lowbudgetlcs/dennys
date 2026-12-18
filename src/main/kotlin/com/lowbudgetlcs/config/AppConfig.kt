package com.lowbudgetlcs.config

import com.sksamuel.hoplite.Masked

data class AppConfig(
    val riot: RiotConfig,
    val database: DatabaseConfig,
    val cookie: CookieConfig,
    val logging: LoggingConfig,
    val admin: AdminSeedConfig? = null,
)

/** Set ADMIN__USERNAME and ADMIN__PASSWORD to create the first Admin on a database that has none. */
data class AdminSeedConfig(
    val username: String,
    val password: Masked,
)

data class CookieConfig(
    val secure: Boolean,
)

data class RiotConfig(
    val key: String,
    val usestubs: Boolean,
    val providerid: Int,
)

data class DatabaseConfig(
    val url: Masked,
    val password: Masked,
)

data class LoggingConfig(
    val cid: String,
)
