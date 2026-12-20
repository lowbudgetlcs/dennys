import io.gitlab.arturbosch.detekt.Detekt
import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask
import org.jlleitschuh.gradle.ktlint.tasks.KtLintFormatTask
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
}

group = "com.lowbudgetlcs"
version = "1.5.0"

application {
    mainClass.set("io.ktor.server.netty.EngineMain")
}

repositories {
    mavenCentral()
    google()
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("$rootDir/detekt.yml"))
}

ktlint {
    android.set(false)
    outputToConsole.set(true)
    ignoreFailures.set(false)
    filter {
        exclude("**/org/jooq/**")
        exclude("src/main/kotlin/org/jooq/**")
    }
}

tasks.register<Test>("generateJooq") {
    group = "codegen"
    description = "Generates Jooq data classes from Dennys database schema"
    testClassesDirs = sourceSets["jooq"].output.classesDirs
    classpath = sourceSets["jooq"].runtimeClasspath
}

tasks.register<Test>("itest") {
    group = "test"
    description = "Run integration source set"
    testClassesDirs = sourceSets["itest"].output.classesDirs
    classpath = sourceSets["itest"].runtimeClasspath
    shouldRunAfter("test")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Kotest runs specs and tests concurrently, and mockk's inline agent instruments classes on
    // those threads. The default 512k thread stack overflows during transformation once enough
    // specs mock concurrently, surfacing as StackOverflowError in unrelated specs.
    jvmArgs("-Xss4m")
}

tasks.withType<Detekt>().configureEach {
    exclude("**/org/jooq/**")
}

tasks.matching { it.name.startsWith("ktlintJooqSourceSet") }.configureEach {
    enabled = false
}

tasks.matching { it.name.startsWith("runKtlintFormatOverJooqSourceSet") }.configureEach {
    enabled = false
}

tasks.withType<KtLintCheckTask>().configureEach {
    exclude("**/org/jooq/**")
    exclude("src/main/kotlin/org/jooq/**")
}

tasks.withType<KtLintFormatTask>().configureEach {
    exclude("**/org/jooq/**")
    exclude("src/main/kotlin/org/jooq/**")
}

tasks.register("installGitHooks") {
    group = "build setup"
    description = "Install pre-commit Git hook"
    doLast {
        val src = file("scripts/pre-commit").toPath()
        val destinationDirectory = file(".git/hooks").toPath()
        Files.createDirectories(destinationDirectory)
        val destination = destinationDirectory.resolve("pre-commit")
        Files.copy(src, destination, StandardCopyOption.REPLACE_EXISTING)
        destination.toFile().setExecutable(true)
        println("✓ Installed Git hook: $destination")
    }
}

sourceSets {
    val migrationsDir = "src/migrations"
    main {}
    test {}
    create("jooq") {
        resources.srcDir(migrationsDir)
    }
    create("itest") {
        kotlin.srcDir("src/itest/kotlin")
        resources.srcDir(migrationsDir)
        compileClasspath += sourceSets["main"].output
        runtimeClasspath += output + compileClasspath
    }
}

dependencies {
    implementation(libs.bundles.ktor.server)
    implementation(libs.bundles.ktor.server.plugins)
    implementation(libs.bundles.ktor.client)
    implementation(libs.bundles.ktor.client.plugins)
    implementation(libs.koin.ktor)
    implementation(libs.koin.logger.slf4j)
    implementation(libs.bundles.database)
    implementation(libs.bundles.server.logging)
    implementation(libs.hikari.core)
    implementation(libs.hoplite.core)
    implementation(libs.argon2.nolibs)
    implementation(libs.snakeyaml.engine)

    // Jooq Code Generation
    "jooqImplementation"(libs.bundles.jooq.codegen)
    "jooqImplementation"(libs.bundles.kotest.integration)
    "jooqImplementation"(libs.postgresql.core)
    "jooqImplementation"(libs.logback.core)

    // Integration Testing
    "itestImplementation"(libs.bundles.kotest.integration)
    "itestImplementation"(libs.bundles.ktor.client)
    "itestImplementation"(libs.bundles.ktor.client.plugins)
    "itestImplementation"(libs.ktor.serialization.json)
    "itestImplementation"(libs.bundles.database)
    "itestImplementation"(libs.logback.core)
    "itestImplementation"(libs.hoplite.core)
    "itestImplementation"(libs.argon2.impl)

    // Unit Testing
    testImplementation(libs.bundles.kotest.unit)
    testImplementation(libs.reflect.core)
    testImplementation(libs.argon2.impl)
    testImplementation(libs.bundles.ktor.client)
    testImplementation(libs.bundles.ktor.client.plugins)
    testImplementation(libs.ktor.serialization.json)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.bundles.ktor.server.plugins)
}
