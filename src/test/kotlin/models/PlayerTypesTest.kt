package models

import com.lowbudgetlcs.domain.player.models.toDiscordId
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PLAYER_NAME_MAX_LENGTH
import com.lowbudgetlcs.domain.player.models.types.PLAYER_NAME_MIN_LENGTH
import com.lowbudgetlcs.domain.player.models.types.PlayerName
import io.kotest.assertions.throwables.shouldNotThrow
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class PlayerTypesTest :
    StringSpec({
        "PlayerName cannot be empty" {
            shouldThrow<IllegalArgumentException> {
                "".toPlayerName()
            }
        }

        "PlayerName cannot exceed $PLAYER_NAME_MAX_LENGTH characters" {
            shouldThrow<IllegalArgumentException> {
                "1".repeat(PLAYER_NAME_MAX_LENGTH + 1).toPlayerName()
            }
        }

        "PlayerName must be at least $PLAYER_NAME_MIN_LENGTH characters" {
            shouldThrow<IllegalArgumentException> {
                "1".repeat(PLAYER_NAME_MIN_LENGTH - 1).toPlayerName()
            }
        }

        "Valid PlayerName does not throw" {
            shouldNotThrow<IllegalArgumentException> {
                "1".repeat(PLAYER_NAME_MIN_LENGTH).toPlayerName()
                "1".repeat(PLAYER_NAME_MAX_LENGTH).toPlayerName()
                "ruuffian#FUNZ".toPlayerName()
            }
            val name = PlayerName("ruuffian#FUNZ")
            name.value shouldBe "ruuffian#FUNZ"
        }

        "DiscordId keeps every digit" {
            "1094302752802361584".toDiscordId().value shouldBe 1094302752802361584L
        }

        "DiscordId rejects anything but a positive number that fits a Long" {
            listOf("", "0", "-1", "+1", "abc", "12 3", "<@109430275280236158>", "99999999999999999999").forEach {
                shouldThrow<IllegalArgumentException> { it.toDiscordId() }
            }
        }
    })
