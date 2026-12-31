package support

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.extensions.MountableExtension
import io.kotest.core.extensions.SpecExtension
import io.kotest.core.spec.Spec
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

internal val postgres =
    PostgreSQLContainer("postgres:15-alpine").apply {
        withDatabaseName("dennys_template")
        withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
    }

private val databaseIds = AtomicInteger()

internal class TestDatabase(
    private val migrated: Boolean = true,
) : MountableExtension<HikariConfig, DataSource>,
    SpecExtension {
    private val pool = HikariDataSource()

    override fun mount(configure: HikariConfig.() -> Unit): DataSource = pool.apply(configure)

    override suspend fun intercept(
        spec: Spec,
        execute: suspend (Spec) -> Unit,
    ) {
        val database = "spec_${databaseIds.incrementAndGet()}"
        val template = if (migrated) postgres.databaseName else "template0"
        executeAdmin("CREATE DATABASE $database TEMPLATE $template")
        try {
            pool.use {
                it.jdbcUrl = jdbcUrl(database)
                it.username = postgres.username
                it.password = postgres.password
                it.minimumIdle = 0
                execute(spec)
            }
        } finally {
            executeAdmin("DROP DATABASE $database")
        }
    }

    private fun jdbcUrl(database: String) = "jdbc:postgresql://${postgres.host}:${postgres.firstMappedPort}/$database"

    // PostgreSQL cannot clone a template while a client is connected to it.
    private fun executeAdmin(sql: String) {
        DriverManager.getConnection(jdbcUrl("postgres"), postgres.username, postgres.password).use { connection ->
            connection.createStatement().use { it.execute(sql) }
        }
    }
}
