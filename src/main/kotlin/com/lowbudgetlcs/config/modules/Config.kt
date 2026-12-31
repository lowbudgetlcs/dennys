package com.lowbudgetlcs.config.modules

import com.lowbudgetlcs.config.AppConfig
import com.lowbudgetlcs.config.CookieConfig
import com.lowbudgetlcs.config.DatabaseConfig
import com.lowbudgetlcs.config.RiotConfig
import org.koin.dsl.module

val configModule =
    module {
        single<AppConfig> { AppConfig.fromEnv() }
        single<RiotConfig> { get<AppConfig>().riot }
        single<DatabaseConfig> { get<AppConfig>().database }
        single<CookieConfig> { get<AppConfig>().cookie }
    }
