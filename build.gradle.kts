import io.gitlab.arturbosch.detekt.Detekt
import java.util.Properties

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

tasks.named<JavaExec>("run") {
    providers.gradleProperty("configFile").orNull?.let { path ->
        val config = Properties()
        file(path).reader().use(config::load)
        config.stringPropertyNames().forEach { key ->
            environment.putIfAbsent(key, config.getProperty(key))
        }
    }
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
        exclude("org/jooq/storage/**")
    }
}

val migrationsDir = layout.projectDirectory.dir("src/migrations")
val generatedJooq = layout.buildDirectory.dir("generated/jooq")
val jooq by sourceSets.creating {
    resources.srcDir(migrationsDir)
}

val generateJooq by tasks.registering(JavaExec::class) {
    group = "codegen"
    description = "Generate Kotlin sources from migrations using disposable PostgreSQL"
    classpath = jooq.runtimeClasspath
    mainClass.set("JooqGeneratorKt")
    inputs.dir(migrationsDir)
    outputs.dir(generatedJooq)
    args(generatedJooq.get().asFile)
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(generatedJooq)
}

tasks.named("compileKotlin") {
    dependsOn(generateJooq)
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
    jvmArgs("-Xss4m")
}

tasks.withType<Detekt>().configureEach {
    exclude("**/org/jooq/**")
}

sourceSets {
    create("itest") {
        kotlin.srcDir("src/itest/kotlin")
        resources.srcDir(migrationsDir)
        compileClasspath += sourceSets["main"].output
        runtimeClasspath += output + compileClasspath
    }
}

// The auth itests run the real server against a real database.
configurations["itestImplementation"].extendsFrom(configurations.implementation.get())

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
    implementation(libs.argon2.nolibs)
    implementation(libs.snakeyaml.engine)

    // Jooq Code Generation
    "jooqImplementation"(libs.bundles.jooq.codegen)
    "jooqImplementation"(libs.testcontainers.postgres)
    "jooqImplementation"(libs.postgresql.core)
    "jooqImplementation"(libs.logback.core)

    // Integration Testing
    "itestImplementation"(libs.bundles.kotest.integration)
    "itestImplementation"(libs.argon2.impl)
    "itestImplementation"(libs.ktor.server.test.host)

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
