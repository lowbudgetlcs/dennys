package config

import com.lowbudgetlcs.config.AppConfig
import com.lowbudgetlcs.config.EnvMap
import com.lowbudgetlcs.config.Masked
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private val requiredEnv =
    mapOf(
        "DATABASE_URL" to "jdbc:postgresql://host:5432/test",
        "DATABASE_PASSWORD" to "pw",
        "RIOT_PROVIDER_ID" to "1",
    )

class AppConfigTest :
    StringSpec({
        "fails fast when a required env var is missing" {
            for (key in requiredEnv.keys) {
                shouldThrow<IllegalArgumentException> {
                    AppConfig.fromEnv(EnvMap(requiredEnv - key))
                }.message shouldContain key
            }
        }

        "fails fast when RIOT_USE_STUBS is false and RIOT_API_KEY is missing or blank" {
            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + ("RIOT_USE_STUBS" to "false")))
            }.message shouldContain "RIOT_API_KEY"

            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + mapOf("RIOT_USE_STUBS" to "false", "RIOT_API_KEY" to "   ")))
            }.message shouldContain "RIOT_API_KEY"
        }

        "fails fast when only one of ADMIN_USERNAME or ADMIN_PASSWORD is set" {
            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + ("ADMIN_USERNAME" to "root")))
            }.message shouldContain "ADMIN_USERNAME"

            val err =
                shouldThrow<IllegalArgumentException> {
                    AppConfig.fromEnv(EnvMap(requiredEnv + ("ADMIN_PASSWORD" to "super-secret-pw")))
                }
            err.message shouldContain "ADMIN_PASSWORD"
            err.message shouldNotContain "super-secret-pw"
        }

        "fails fast on invalid integer or boolean values" {
            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + ("RIOT_PROVIDER_ID" to "not-a-number")))
            }.message shouldContain "RIOT_PROVIDER_ID"

            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + ("COOKIE_SECURE" to "maybe")))
            }.message shouldContain "COOKIE_SECURE"

            shouldThrow<IllegalArgumentException> {
                AppConfig.fromEnv(EnvMap(requiredEnv + ("RIOT_USE_STUBS" to "yes")))
            }.message shouldContain "RIOT_USE_STUBS"
        }

        "Masked.toString() hides the underlying secret" {
            val secret = Masked("top-secret-token")
            secret.toString() shouldBe "*****"
            "$secret" shouldNotContain "top-secret-token"

            val config =
                AppConfig.fromEnv(
                    EnvMap(
                        requiredEnv +
                            mapOf(
                                "DATABASE_PASSWORD" to "db-secret",
                                "RIOT_API_KEY" to "riot-secret",
                                "ADMIN_USERNAME" to "admin",
                                "ADMIN_PASSWORD" to "admin-secret",
                            ),
                    ),
                )
            val rendered = config.toString()
            rendered shouldNotContain "db-secret"
            rendered shouldNotContain "riot-secret"
            rendered shouldNotContain "admin-secret"
        }
    })
