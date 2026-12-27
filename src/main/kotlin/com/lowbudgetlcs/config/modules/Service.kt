package com.lowbudgetlcs.config.modules

import com.lowbudgetlcs.domain.LiveEvents
import com.lowbudgetlcs.domain.account.AccountService
import com.lowbudgetlcs.domain.account.IAccountService
import com.lowbudgetlcs.domain.auth.AppKeyService
import com.lowbudgetlcs.domain.auth.AuthService
import com.lowbudgetlcs.domain.auth.IAppKeyService
import com.lowbudgetlcs.domain.auth.IAuthService
import com.lowbudgetlcs.domain.event.EventService
import com.lowbudgetlcs.domain.event.IEventService
import com.lowbudgetlcs.domain.eventgroup.EventGroupService
import com.lowbudgetlcs.domain.eventgroup.IEventGroupService
import com.lowbudgetlcs.domain.history.HistoryService
import com.lowbudgetlcs.domain.history.IHistoryService
import com.lowbudgetlcs.domain.player.IPlayerService
import com.lowbudgetlcs.domain.player.PlayerService
import com.lowbudgetlcs.domain.series.ISeriesService
import com.lowbudgetlcs.domain.series.SeriesService
import com.lowbudgetlcs.domain.series.game.IRiotMatchIngestService
import com.lowbudgetlcs.domain.series.game.RiotMatchIngestService
import com.lowbudgetlcs.domain.stats.IStatsService
import com.lowbudgetlcs.domain.stats.StatsService
import com.lowbudgetlcs.domain.team.ITeamService
import com.lowbudgetlcs.domain.team.TeamService
import com.lowbudgetlcs.domain.user.IUserService
import com.lowbudgetlcs.domain.user.UserService
import org.koin.core.qualifier.named
import org.koin.dsl.module

val serviceModule =
    module {
        single<ITeamService> { TeamService(get(), get(), get(), get()) }
        single<IEventService> { EventService(get(), get(), get(), get()) }
        single<IEventGroupService> { EventGroupService(get(), get(), get()) }
        single<IPlayerService> { PlayerService(get(), get(), get()) }
        single<IHistoryService> { HistoryService(get(), get(), get()) }
        single { LiveEvents() }
        single<ISeriesService> { SeriesService(get(), get(), get(), get(), get(), get(), liveEvents = get()) }
        single<IRiotMatchIngestService> { RiotMatchIngestService(get(), get(), get(), get()) }
        single<IStatsService> { StatsService(get(), get(), get()) }
        single<IAccountService> { AccountService(get(), get(), get()) }
        single<IAuthService> {
            AuthService(
                get(),
                get(),
                passwordHasher = get(named("argon2")),
                tokenHasher = get(named("sha256")),
            )
        }
        single<IAppKeyService> { AppKeyService(get(), keyHasher = get(named("sha256"))) }
        single<IUserService> { UserService(get(), get(), passwordHasher = get(named("argon2"))) }
    }
