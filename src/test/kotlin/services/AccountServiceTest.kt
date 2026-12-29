package services

import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.account.IAccountRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class AccountServiceTest :
    StringSpec({
        "creating an account preserves the submitted name and tag and uses only Riot's PUUID" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Full Metal", "FLAME")
            val requested = NewAccount("full metal", "flame")
            coEvery { riot.getAccount(GameName("full metal", "flame")) } returns RiotAccount(puuid, gameName)
            every { accounts.getAccountByPuuid(puuid) } returns null
            every { accounts.insert(any(), puuid) } returns mockk()

            AccountService(accounts, riot).createAccount(requested)

            verify { accounts.insert(requested, puuid) }
        }

        "an existing PUUID is rejected before attempting an insert" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            coEvery { riot.getAccount(GameName("Renamed", "NA1")) } returns RiotAccount(puuid)
            every { accounts.getAccountByPuuid(puuid) } returns mockk()

            shouldThrow<IllegalStateException> {
                AccountService(accounts, riot).createAccount(NewAccount("Renamed", "NA1"))
            }
            verify(exactly = 0) { accounts.insert(any(), puuid) }
        }

        "an insert that returns no account raises a database error" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val requested = NewAccount("Full Metal", "FLAME")
            coEvery { riot.getAccount(GameName("Full Metal", "FLAME")) } returns RiotAccount(puuid)
            every { accounts.getAccountByPuuid(puuid) } returns null
            every { accounts.insert(requested, puuid) } returns null

            shouldThrow<DatabaseException> {
                AccountService(accounts, riot).createAccount(requested)
            }
        }

        "an unknown Riot ID is not saved" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val gameName = GameName("Unknown", "NA1")
            coEvery { riot.getAccount(gameName) } throws NoSuchElementException()

            shouldThrow<NoSuchElementException> {
                AccountService(accounts, riot).createAccount(NewAccount("Unknown", "NA1"))
            }
            verify { accounts wasNot Called }
        }
    })
