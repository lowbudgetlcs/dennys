import com.lowbudgetlcs.domain.account.models.NewAccount
import com.lowbudgetlcs.domain.account.models.types.Puuid
import com.lowbudgetlcs.domain.event.models.NewEvent
import com.lowbudgetlcs.domain.event.models.toEventDescription
import com.lowbudgetlcs.domain.event.models.toEventName
import com.lowbudgetlcs.domain.event.models.toRiotTournamentId
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.event.models.types.EventStage
import com.lowbudgetlcs.domain.event.models.types.EventStatus
import com.lowbudgetlcs.domain.eventgroup.models.NewEventGroup
import com.lowbudgetlcs.domain.eventgroup.models.toEventGroupName
import com.lowbudgetlcs.domain.eventgroup.models.types.EventGroupId
import com.lowbudgetlcs.domain.history.HistoryService
import com.lowbudgetlcs.domain.history.models.HistoryEntry
import com.lowbudgetlcs.domain.player.models.NewPlayer
import com.lowbudgetlcs.domain.player.models.toPlayerName
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.series.game.models.GameResult
import com.lowbudgetlcs.domain.series.game.models.NewGame
import com.lowbudgetlcs.domain.series.game.models.toRiotMatchId
import com.lowbudgetlcs.domain.series.models.NewSeries
import com.lowbudgetlcs.domain.series.models.types.SeriesId
import com.lowbudgetlcs.domain.team.TeamService
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.toTeamName
import com.lowbudgetlcs.repositories.account.AccountRepository
import com.lowbudgetlcs.repositories.event.EventRepository
import com.lowbudgetlcs.repositories.eventgroup.EventGroupRepository
import com.lowbudgetlcs.repositories.game.GameRepository
import com.lowbudgetlcs.repositories.history.HistoryRepository
import com.lowbudgetlcs.repositories.player.PlayerRepository
import com.lowbudgetlcs.repositories.riotmatchdata.RiotMatchDataRepository
import com.lowbudgetlcs.repositories.series.SeriesRepository
import com.lowbudgetlcs.repositories.team.TeamRepository
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.StringSpec
import io.kotest.extensions.testcontainers.JdbcDatabaseContainerSpecExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.jooq.ExecuteContext
import org.jooq.ExecuteListener
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.impl.DefaultConfiguration
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

private val MOVER_PUUID = "m".repeat(78)
private val SUB_PUUID = "s".repeat(78)

private fun HistoryEntry.seriesIds() = season.series.map { it.series.id }

class HistoryRepositoryTest :
    StringSpec({
        val postgres =
            PostgreSQLContainer("postgres:15-alpine").apply {
                withCopyFileToContainer(MountableFile.forClasspathResource("sql"), "/docker-entrypoint-initdb.d/")
            }
        val ds = install(JdbcDatabaseContainerSpecExtension(postgres))
        val dsl = DSL.using(ds, SQLDialect.POSTGRES)
        val queries = AtomicInteger()
        val countingDsl =
            DSL.using(
                DefaultConfiguration().set(ds).set(SQLDialect.POSTGRES).set(
                    object : ExecuteListener {
                        override fun executeStart(ctx: ExecuteContext) {
                            queries.incrementAndGet()
                        }
                    },
                ),
            )
        val teams = TeamRepository(dsl)
        val players = PlayerRepository(dsl)
        val rosters = TeamService(teams, players, AccountRepository(dsl), EventRepository(dsl))
        val history = HistoryService(HistoryRepository(countingDsl), teams, players)
        val start = Instant.now().minusSeconds(3_600)
        lateinit var a: Team
        lateinit var b: Team
        var season = EventId(0)
        var oldSeason = EventId(0)
        var mover = PlayerId(0)
        var substitute = PlayerId(0)
        var beforeMove = SeriesId(0)
        var afterMove = SeriesId(0)
        var selfReported = SeriesId(0)
        var unplayed = SeriesId(0)

        beforeSpec {
            val events = EventRepository(dsl)
            val series = SeriesRepository(dsl)
            val games = GameRepository(dsl)
            val matchData = RiotMatchDataRepository(dsl)

            fun event(
                name: String,
                startDate: Instant,
                group: EventGroupId?,
            ) = events
                .insert(
                    NewEvent(
                        name = name.toEventName(),
                        description = "".toEventDescription(),
                        startDate = startDate,
                        endDate = startDate.plusSeconds(1),
                        status = EventStatus.ACTIVE,
                        eventStages = setOf(EventStage.REGULAR_SEASON),
                        eventGroupId = group,
                    ),
                    1.toRiotTournamentId(),
                )!!
                .id

            fun newSeries() =
                series
                    .insert(
                        NewSeries(
                            eventId = season,
                            eventStage = EventStage.REGULAR_SEASON,
                            totalGames = 1,
                            participantIds = a.id to b.id,
                        ),
                    )!!
                    .id

            // Team A always wins on blue side.
            fun play(
                matchId: String?,
                bluePuuid: String,
                redPuuid: String,
            ): SeriesId {
                val id = newSeries()
                val game = games.insert(NewGame(id, null, matchId?.toRiotMatchId(), GameResult(a.id, b.id)))!!
                if (matchId != null) {
                    val match =
                        """
                        { "metadata": { "participants": ["$bluePuuid", "$redPuuid"] },
                          "info": { "participants": [
                            { "puuid": "$bluePuuid", "teamId": 100, "win": true },
                            { "puuid": "$redPuuid", "teamId": 200, "win": false } ] } }
                        """.trimIndent()
                    matchData.save(game.id, Json.parseToJsonElement(match).jsonObject, null)
                }
                return id
            }

            val group = EventGroupRepository(dsl).insert(NewEventGroup("Season 17".toEventGroupName()))!!.id
            // Inserted newest first, so ordering by id would fail.
            season = event("Current", start, group)
            oldSeason = event("Old", start.minusSeconds(86_400), null)
            a = teams.insert(NewTeam("Team A".toTeamName()))!!
            b = teams.insert(NewTeam("Team B".toTeamName()))!!
            teams.addToEvent(a.id, season)
            teams.addToEvent(b.id, season)
            teams.addToEvent(a.id, oldSeason)
            mover = players.insert(NewPlayer("mover".toPlayerName()))!!.id
            substitute = players.insert(NewPlayer("substitute".toPlayerName()))!!.id
            val accounts = AccountRepository(dsl)
            val moverAccount = accounts.insert(NewAccount("mover", "NA1"), Puuid(MOVER_PUUID))!!
            val subAccount = accounts.insert(NewAccount("substitute", "NA1"), Puuid(SUB_PUUID))!!
            accounts.updatePlayerId(moverAccount.id, mover)
            accounts.updatePlayerId(subAccount.id, substitute)

            rosters.addPlayerToTeam(mover, a.id, season)
            beforeMove = play("NA1_1", bluePuuid = MOVER_PUUID, redPuuid = SUB_PUUID)
            rosters.removePlayerFromTeam(mover, a.id, season)
            rosters.addPlayerToTeam(mover, b.id, season)
            afterMove = play("NA1_2", bluePuuid = "x".repeat(78), redPuuid = MOVER_PUUID)
            selfReported = play(null, "", "")
            unplayed = newSeries()
        }

        "a player who moved mid-season has an entry per team, each with the right games, from one query" {
            queries.set(0)
            val (onB, onA) = history.getPlayerHistory(mover)
            queries.get() shouldBe 1

            onA.season.team shouldBe a
            onA.stint?.endedAt.shouldNotBeNull()
            onA.seriesIds() shouldContainExactly listOf(beforeMove)

            onB.season.team shouldBe b
            onB.stint.shouldNotBeNull().endedAt shouldBe null
            onB.seriesIds() shouldContainExactly listOf(afterMove, selfReported)
        }

        "a team's history lists every event it entered, newest first, from one query" {
            queries.set(0)
            val (current, old) = history.getTeamHistory(a.id)
            queries.get() shouldBe 1

            current.season.event.id shouldBe season
            current.season.eventGroup?.name shouldBe "Season 17".toEventGroupName()
            current.seriesIds() shouldContainExactly listOf(beforeMove, afterMove, selfReported, unplayed)
            current.season.series
                .first()
                .games
                .single()
                .game.result shouldBe GameResult(a.id, b.id)
            current.season.roster.map { it.id } shouldContainExactly listOf(mover)
            current.season.roster
                .single()
                .stint
                ?.endedAt
                .shouldNotBeNull()

            old.season.event.id shouldBe oldSeason
            old.season.eventGroup shouldBe null
            old.season.series.shouldBeEmpty()
        }

        "captaincies belong to the roster stint they started in, in both histories, from one query" {
            val captain = players.insert(NewPlayer("captain".toPlayerName()))!!.id
            val successor = players.insert(NewPlayer("successor".toPlayerName()))!!.id
            val team = teams.insert(NewTeam("Captained".toTeamName()))!!.id
            listOf(season, oldSeason).forEach { event ->
                teams.addToEvent(team, event)
                rosters.addPlayerToTeam(captain, team, event)
                rosters.setCaptain(captain, team, event)
            }
            rosters.addPlayerToTeam(successor, team, season)
            rosters.setCaptain(successor, team, season)
            rosters.removePlayerFromTeam(captain, team, season)
            rosters.addPlayerToTeam(captain, team, season)

            queries.set(0)
            val (rejoined, first, old) = history.getPlayerHistory(captain)
            queries.get() shouldBe 1
            old.season.event.id shouldBe oldSeason
            old.season.roster
                .single()
                .captainStints
                .single()
                .endedAt shouldBe null

            val roster = first.season.roster
            roster.map { it.id to it.captainStints.map { stint -> stint.endedAt == null } } shouldContainExactly
                listOf(captain to listOf(false), successor to listOf(true), captain to emptyList())
            rejoined.season.roster shouldBe roster
            history
                .getTeamHistory(team)
                .first()
                .season.roster shouldBe roster
        }

        "someone who played without being rostered appears without dates, in both histories" {
            val entry = history.getPlayerHistory(substitute).single()
            entry.season.team shouldBe b
            entry.stint shouldBe null
            entry.seriesIds() shouldContainExactly listOf(beforeMove)

            val roster =
                history
                    .getTeamHistory(b.id)
                    .single()
                    .season.roster
            roster.map { it.id to (it.stint != null) } shouldContainExactly
                listOf(mover to true, substitute to false)
        }
    })
