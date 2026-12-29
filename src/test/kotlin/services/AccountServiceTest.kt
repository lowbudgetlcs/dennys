package services

import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class AccountServiceTest :
    StringSpec({
        "creating an account saves the game name returned by Riot" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Full Metal", "FLAME")
            every { accounts.getAccountByPuuid(puuid) } returns null
            coEvery { riot.getAccountByPuuid(puuid) } returns RiotAccount(puuid, gameName)
            every { accounts.insert(any()) } returns mockk()

            AccountService(accounts, mockk(), riot).createAccount(NewAccount(puuid))

            verify { accounts.insert(NewAccount(puuid, gameName = gameName)) }
        }

        "creating an account for an unknown player is not found, and never saved" {
            val accounts = mockk<IAccountRepository>()
            val players = mockk<IPlayerRepository>()
            val newAccount = NewAccount(Puuid("p".repeat(78)), PlayerId(404))
            every { accounts.getAccountByPuuid(newAccount.puuid) } returns null
            every { players.getById(PlayerId(404)) } returns null

            shouldThrow<NoSuchElementException> {
                AccountService(accounts, players, mockk()).createAccount(newAccount)
            }
            verify(exactly = 0) { accounts.insert(any()) }
        }
    })
