package com.lowbudgetlcs.domain.account

import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.gateways.GatewayException
import com.lowbudgetlcs.gateways.riot.account.IRiotAccountGateway
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.account.IAccountRepository
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class AccountService(
    private val accountRepository: IAccountRepository,
    private val riotAccountGateway: IRiotAccountGateway,
) : IAccountService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    override fun getAllAccounts(): List<Account> {
        logger.debug("Fetching all accounts...")
        return accountRepository.getAll()
    }

    override fun getAccount(accountId: AccountId): Account {
        logger.debug("Fetching account '$accountId'...")
        return accountRepository.getById(accountId) ?: throw NoSuchElementException("Account not found")
    }

    override suspend fun createAccount(newAccount: NewAccount): Account {
        require(newAccount.name.isNotBlank() && newAccount.tag.isNotBlank()) { "Riot name and tag must not be blank" }
        val puuid = riotAccountGateway.getAccount(GameName(newAccount.name, newAccount.tag)).riotPuuid
        check(accountRepository.getAccountByPuuid(puuid) == null) { "Account already exists." }
        return accountRepository.insert(newAccount, puuid) ?: throw DatabaseException("Failed to create account.")
    }

    override suspend fun refreshAccount(accountId: AccountId): Account {
        val account = getAccount(accountId)
        val gameName =
            riotAccountGateway.getAccount(account.puuid.value).gameName
                ?: throw GatewayException("Failed to retrieve the account's game name.")
        if (account.gameName == gameName) return account

        return accountRepository.updateGameName(accountId, gameName)
            ?: throw DatabaseException("Failed to refresh account.")
    }
}
