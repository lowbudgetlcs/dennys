package io.kotest.provided

import io.kotest.core.config.AbstractProjectConfig
import io.kotest.engine.concurrency.SpecExecutionMode
import support.postgres

class ProjectConfig : AbstractProjectConfig() {
    override val specExecutionMode = SpecExecutionMode.Concurrent

    override suspend fun beforeProject() {
        postgres.start()
    }

    override suspend fun afterProject() {
        postgres.stop()
    }
}
