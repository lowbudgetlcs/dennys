package com.lowbudgetlcs.config.modules

import com.lowbudgetlcs.repositories.account.AccountRepository
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.appkeys.AppKeyRepository
import com.lowbudgetlcs.repositories.appkeys.IAppKeyRepository
import com.lowbudgetlcs.repositories.event.EventRepository
import com.lowbudgetlcs.repositories.event.IEventRepository
import com.lowbudgetlcs.repositories.eventgroup.EventGroupRepository
import com.lowbudgetlcs.repositories.eventgroup.IEventGroupRepository
import com.lowbudgetlcs.repositories.game.GameRepository
import com.lowbudgetlcs.repositories.game.IGameRepository
import com.lowbudgetlcs.repositories.history.HistoryRepository
import com.lowbudgetlcs.repositories.history.IHistoryRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.player.PlayerRepository
import com.lowbudgetlcs.repositories.riotmatchdata.IRiotMatchDataRepository
import com.lowbudgetlcs.repositories.riotmatchdata.RiotMatchDataRepository
import com.lowbudgetlcs.repositories.series.ISeriesRepository
import com.lowbudgetlcs.repositories.series.SeriesRepository
import com.lowbudgetlcs.repositories.session.ISessionRepository
import com.lowbudgetlcs.repositories.session.SessionRepository
import com.lowbudgetlcs.repositories.stats.IStatsAggregateRepository
import com.lowbudgetlcs.repositories.stats.IStatsRepository
import com.lowbudgetlcs.repositories.stats.StatsAggregateRepository
import com.lowbudgetlcs.repositories.stats.StatsRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import com.lowbudgetlcs.repositories.team.TeamRepository
import com.lowbudgetlcs.repositories.tournamentcode.ITournamentCodeRepository
import com.lowbudgetlcs.repositories.tournamentcode.TournamentCodeRepository
import com.lowbudgetlcs.repositories.user.IUserRepository
import com.lowbudgetlcs.repositories.user.UserRepostitory
import org.koin.dsl.module

val repositoryModule =
    module {
        single<ITournamentCodeRepository> { TournamentCodeRepository(get()) }
        single<IGameRepository> { GameRepository(get()) }
        single<IRiotMatchDataRepository> { RiotMatchDataRepository(get()) }
        single<IStatsRepository> { StatsRepository(get()) }
        single<IStatsAggregateRepository> { StatsAggregateRepository(get()) }
        single<ITeamRepository> { TeamRepository(get()) }
        single<IEventRepository> { EventRepository(get()) }
        single<IEventGroupRepository> { EventGroupRepository(get()) }
        single<IHistoryRepository> { HistoryRepository(get()) }
        single<IPlayerRepository> { PlayerRepository(get()) }
        single<ISeriesRepository> { SeriesRepository(get()) }
        single<IAccountRepository> { AccountRepository(get()) }
        single<ISessionRepository> { SessionRepository(get()) }
        single<IUserRepository> { UserRepostitory(get()) }
        single<IAppKeyRepository> { AppKeyRepository(get()) }
    }
