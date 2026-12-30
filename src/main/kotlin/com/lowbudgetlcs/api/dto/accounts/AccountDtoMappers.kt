package com.lowbudgetlcs.api.dto.accounts

import com.lowbudgetlcs.domain.account.models.Account
import com.lowbudgetlcs.domain.account.models.NewAccount

fun NewAccountDto.toNewAccount() =
    NewAccount(
        name = name,
        tag = tag,
    )

fun Account.toDto() =
    AccountDto(
        id = id.value,
        name = gameName?.name,
        tag = gameName?.tag,
        playerId = playerId?.value,
        refreshedAt = refreshedAt,
    )
