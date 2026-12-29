package com.lowbudgetlcs.domain.account.models

import com.lowbudgetlcs.domain.account.models.types.GameName
import com.lowbudgetlcs.domain.account.models.types.Puuid

data class RiotAccount(
    val riotPuuid: Puuid,
    val gameName: GameName? = null,
)
