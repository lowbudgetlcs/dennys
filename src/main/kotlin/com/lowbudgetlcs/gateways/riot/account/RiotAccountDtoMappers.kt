package com.lowbudgetlcs.gateways.riot.account

import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.toPuuid
import com.lowbudgetlcs.domain.account.models.types.GameName

fun RiotAccountDto.toRiotAccount(): RiotAccount =
    RiotAccount(
        riotPuuid = puuid.toPuuid(),
        gameName = GameName.fromNullable(gameName, tagLine),
    )
