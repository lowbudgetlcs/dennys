package com.lowbudgetlcs.domain.team

import com.lowbudgetlcs.domain.ConflictException
import com.lowbudgetlcs.domain.event.models.types.EventId
import com.lowbudgetlcs.domain.player.models.Player
import com.lowbudgetlcs.domain.player.models.toPlayerWithAccounts
import com.lowbudgetlcs.domain.player.models.types.PlayerId
import com.lowbudgetlcs.domain.team.models.NewTeam
import com.lowbudgetlcs.domain.team.models.Team
import com.lowbudgetlcs.domain.team.models.TeamQuery
import com.lowbudgetlcs.domain.team.models.TeamUpdate
import com.lowbudgetlcs.domain.team.models.TeamWithPlayers
import com.lowbudgetlcs.domain.team.models.checkCanJoin
import com.lowbudgetlcs.domain.team.models.filterByString
import com.lowbudgetlcs.domain.team.models.toTeamWithPlayers
import com.lowbudgetlcs.domain.team.models.types.TeamId
import com.lowbudgetlcs.domain.team.models.types.TeamName
import com.lowbudgetlcs.repositories.DatabaseException
import com.lowbudgetlcs.repositories.account.IAccountRepository
import com.lowbudgetlcs.repositories.event.IEventRepository
import com.lowbudgetlcs.repositories.player.IPlayerRepository
import com.lowbudgetlcs.repositories.team.ITeamRepository
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class TeamService(
    private val teamRepository: ITeamRepository,
    private val playerRepository: IPlayerRepository,
    private val accountRepository: IAccountRepository,
    private val eventRepository: IEventRepository,
) : ITeamService {
    private val logger: Logger = LoggerFactory.getLogger(this::class.java)

    // shortcut: in-process lock, move to a DB lock if Denny's ever runs more than one container.
    private val rosterWrites = Any()

    override fun getAllTeams(query: TeamQuery?): List<Team> {
        logger.debug("Fetching all teams...")
        return teamRepository.getAll().filterByString(query)
    }

    override fun getTeam(id: TeamId): Team {
        logger.debug("Fetching team '$id'...")
        return teamRepository.getById(id) ?: throw NoSuchElementException("Team not found")
    }

    override fun getTeamWithPlayers(
        id: TeamId,
        eventId: EventId,
    ): TeamWithPlayers {
        logger.debug("Getting team by '$id' (with players in event '$eventId')...")
        val team = getTeamInEvent(id, eventId)
        val roster = playerRepository.getRoster(id, eventId)
        val accountsByPlayer = accountRepository.getByPlayerIds(roster.map { it.id }).groupBy { it.playerId }
        return team.toTeamWithPlayers(
            eventId,
            roster.map { it.toPlayerWithAccounts(accountsByPlayer[it.id].orEmpty()) },
            teamRepository.getCaptainId(id, eventId),
        )
    }

    override fun addPlayerToTeam(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers =
        synchronized(rosterWrites) {
            logger.debug("Adding player '$playerId' to team '$teamId'...")
            getTeamInEvent(teamId, eventId)
            getPlayer(playerId)
            teamRepository.getStintsInSeason(playerId, eventId).checkCanJoin(teamId, eventId)
            teamRepository.insertPlayerTeamLink(teamId, eventId, playerId)
            getTeamWithPlayers(teamId, eventId)
        }

    override fun removePlayerFromTeam(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers =
        synchronized(rosterWrites) {
            logger.debug("Removing player '$playerId' from team '$teamId'...")
            getTeamInEvent(teamId, eventId)
            getPlayer(playerId)
            if (teamRepository.getCaptainId(teamId, eventId) == playerId) {
                throw ConflictException(
                    "Player '${playerId.value}' is this team's captain. Make another player captain first.",
                    reason = "CAPTAIN_REQUIRES_REPLACEMENT",
                )
            }
            if (!teamRepository.endPlayerTeamLink(teamId, eventId, playerId)) throw notOnRoster(playerId, eventId)
            getTeamWithPlayers(teamId, eventId)
        }

    override fun setCaptain(
        playerId: PlayerId,
        teamId: TeamId,
        eventId: EventId,
    ): TeamWithPlayers =
        synchronized(rosterWrites) {
            logger.debug("Making player '$playerId' captain of team '$teamId'...")
            getTeamInEvent(teamId, eventId)
            if (playerRepository.getRoster(teamId, eventId).none { it.id == playerId }) {
                throw notOnRoster(playerId, eventId)
            }
            if (teamRepository.getCaptainId(teamId, eventId) != playerId) {
                teamRepository.setCaptain(teamId, eventId, playerId)
            }
            getTeamWithPlayers(teamId, eventId)
        }

    override fun createTeam(team: NewTeam): Team {
        logger.debug("Creating new team...")
        logger.debug(team.toString())
        val name = team.name.value
        require(name.isNotBlank()) { "Team name cannot be blank" }
        checkNameIsFree(team.name)
        team.eventId?.let {
            eventRepository.getById(it) ?: throw NoSuchElementException("Event with id '${it.value}' not found.")
        }

        return teamRepository.insert(team) ?: throw DatabaseException("Failed to create team")
    }

    override fun patchTeam(
        teamId: TeamId,
        patch: TeamUpdate,
    ): Team {
        logger.debug("Patching team '$teamId'...")
        logger.debug(patch.toString())
        val team = getTeam(teamId)
        patch.name?.let { checkNameIsFree(it, teamId) }
        return teamRepository.update(team, patch) ?: throw DatabaseException("Failed to patch team.")
    }

    private fun getPlayer(id: PlayerId): Player {
        logger.debug("Fetching player '$id'...")
        val player = playerRepository.getById(id) ?: throw NoSuchElementException("Player '${id.value}' not found.")
        return player
    }

    private fun notOnRoster(
        playerId: PlayerId,
        eventId: EventId,
    ) = NoSuchElementException("Player '${playerId.value}' is not on this team's roster in event '${eventId.value}'.")

    private fun getTeamInEvent(
        id: TeamId,
        eventId: EventId,
    ): Team {
        val team = getTeam(id)
        if (!teamRepository.isInEvent(id, eventId)) {
            throw NoSuchElementException("Team '${id.value}' is not in event '${eventId.value}'.")
        }
        return team
    }

    private fun checkNameIsFree(
        name: TeamName,
        teamId: TeamId? = null,
    ) {
        val owner = teamRepository.getByName(name)
        check(
            owner == null || owner.id == teamId,
        ) { "Team ${owner?.id?.value} is already named '${owner?.name?.value}'." }
    }
}
