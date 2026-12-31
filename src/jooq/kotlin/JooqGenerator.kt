import org.jooq.codegen.GenerationTool
import org.jooq.meta.jaxb.Configuration
import org.jooq.meta.jaxb.Database
import org.jooq.meta.jaxb.ForcedType
import org.jooq.meta.jaxb.Generator
import org.jooq.meta.jaxb.Jdbc
import org.jooq.meta.jaxb.Target
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile

fun main(args: Array<String>) {
    val output = args.single()
    PostgreSQLContainer("postgres:15-alpine").use { postgres ->
        postgres.withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
        postgres.start()
        val jdbc =
            Jdbc()
                .withDriver("org.postgresql.Driver")
                .withUrl(postgres.jdbcUrl)
                .withUser(postgres.username)
                .withPassword(postgres.password)
        GenerationTool.generate(Configuration().withJdbc(jdbc).withGenerator(generator(output)))
    }
}

private fun generator(output: String): Generator =
    Generator()
        .withName("org.jooq.codegen.KotlinGenerator")
        .withDatabase(
            Database()
                .withName("org.jooq.meta.postgres.PostgresDatabase")
                .withInputSchema("dennys")
                .withForcedTypes(ForcedType().withName("INSTANT").withIncludeTypes("TIMESTAMPTZ")),
        ).withTarget(
            Target()
                .withPackageName("org.jooq.storage")
                .withDirectory(output)
                .withClean(true),
        )
