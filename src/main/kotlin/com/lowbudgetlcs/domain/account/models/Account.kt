package com.lowbudgetlcs.domain.account.models

import com.lowbudgetlcs.domain.account.models.types.AccountId
import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import java.time.Instant

data class Account(
    val id: AccountId,
    val puuid: Puuid,
    val playerId: PlayerId?,
    val gameName: GameName?,
    val refreshedAt: Instant?,
)
