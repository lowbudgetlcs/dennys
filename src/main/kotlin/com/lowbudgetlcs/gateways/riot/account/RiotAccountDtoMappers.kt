package com.lowbudgetlcs.gateways.riot.account

import com.lowbudgetlcs.domain.account.models.RiotAccount
import com.lowbudgetlcs.domain.account.models.toPuuid
import com.lowbudgetlcs.domain.account.models.types.GameName

fun RiotAccountDto.toRiotAccount(): RiotAccount {
    require(!gameName.isNullOrBlank() && !tagLine.isNullOrBlank()) { "Riot account requires a name and tag." }
    return RiotAccount(
        riotPuuid = puuid.toPuuid(),
        gameName = GameName(gameName, tagLine),
    )
}
