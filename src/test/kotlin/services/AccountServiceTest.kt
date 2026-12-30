package services

import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.gateways.riot.RiotApiException
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.account.IAccountRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant

class AccountServiceTest :
    StringSpec({
        "refresh fills a legacy account using its stored PUUID" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val account = Account(AccountId(1), Puuid("p".repeat(78)), null, null, null)
            val gameName = GameName("Full Metal", "FLAME")
            every { accounts.getById(account.id) } returns account
            coEvery { riot.getByPuuid(account.puuid) } returns RiotAccount(account.puuid, gameName)
            every { accounts.updateGameName(account.id, gameName) } returns account.copy(gameName = gameName)

            AccountService(accounts, riot).refreshAccount(account.id) shouldBe account.copy(gameName = gameName)
        }

        "refresh records a new timestamp even when the game name is unchanged" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val gameName = GameName("Full Metal", "FLAME")
            val account = Account(AccountId(1), Puuid("p".repeat(78)), null, gameName, Instant.EPOCH)
            val refreshed = account.copy(refreshedAt = Instant.parse("2026-12-28T19:00:00Z"))
            every { accounts.getById(account.id) } returns account
            coEvery { riot.getByPuuid(account.puuid) } returns RiotAccount(account.puuid, gameName)
            every { accounts.updateGameName(account.id, gameName) } returns refreshed

            AccountService(accounts, riot).refreshAccount(account.id) shouldBe refreshed
        }

        "refresh propagates gateway failures without writing to the account" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val account = Account(AccountId(1), Puuid("p".repeat(78)), null, GameName("Before", "OLD"), Instant.EPOCH)
            every { accounts.getById(account.id) } returns account
            val service = AccountService(accounts, riot)

            val failure = RiotApiException("Incomplete Riot account", 200)
            coEvery { riot.getByPuuid(account.puuid) } throws failure
            shouldThrow<RiotApiException> { service.refreshAccount(account.id) } shouldBe failure
            verify(exactly = 0) { accounts.updateGameName(account.id, any()) }
        }

        "creating an account saves the canonical name, tag and PUUID returned by Riot" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Full Metal", "FLAME")
            val requested = NewAccount("full metal", "flame")
            coEvery { riot.getByGameName(GameName("full metal", "flame")) } returns RiotAccount(puuid, gameName)
            every { accounts.getAccountByPuuid(puuid) } returns null
            every { accounts.insert(any(), puuid) } returns mockk()

            AccountService(accounts, riot).createAccount(requested)

            verify { accounts.insert(NewAccount("Full Metal", "FLAME"), puuid) }
        }

        "an existing PUUID is rejected before attempting an insert" {
            val accounts = mockk<IAccountRepository>()
            val riot = mockk<IRiotAccountGateway>()
            val puuid = Puuid("p".repeat(78))
            val gameName = GameName("Renamed", "NA1")
            coEvery { riot.getByGameName(gameName) } returns RiotAccount(puuid, gameName)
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
            val gameName = GameName("Full Metal", "FLAME")
            coEvery { riot.getByGameName(gameName) } returns RiotAccount(puuid, gameName)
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
            coEvery { riot.getByGameName(gameName) } throws NoSuchElementException()

            shouldThrow<NoSuchElementException> {
                AccountService(accounts, riot).createAccount(NewAccount("Unknown", "NA1"))
            }
            verify { accounts wasNot Called }
        }
    })
