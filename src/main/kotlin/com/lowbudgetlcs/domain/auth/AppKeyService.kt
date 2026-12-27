package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.domain.InvalidRequestException
import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.IssuedAppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.hashing.IHasher
import com.lowbudgetlcs.repositories.appkeys.IAppKeyRepository
import java.time.Instant

const val APP_KEY_PREFIX = "dny_"

class AppKeyService(
    private val repo: IAppKeyRepository,
    private val keyHasher: IHasher,
) : IAppKeyService {
    override suspend fun authenticate(key: String): AppKey =
        repo.findUsable(keyHasher.hash(key)) ?: throw UnauthorizedException("Invalid, expired or revoked App key.")

    override fun list(): List<AppKey> = repo.listUnrevoked()

    override suspend fun issue(
        newKey: NewAppKey,
        issuedBy: UserId,
    ): IssuedAppKey {
        if (newKey.name.isBlank() ||
            newKey.owner.isBlank()
        ) {
            throw InvalidRequestException("A key needs a name and an owner.")
        }
        if (newKey.rateLimitPerMin < 1) throw InvalidRequestException("rateLimitPerMin must be at least 1.")
        if (newKey.expiresAt?.isBefore(Instant.now()) ==
            true
        ) {
            throw InvalidRequestException("expiresAt is in the past.")
        }
        if (Scope.ADMIN in newKey.scopes) throw InvalidRequestException("App keys can't hold the admin scope.")
        val key = APP_KEY_PREFIX + newSecret()
        return IssuedAppKey(key, repo.insert(newKey, keyHasher.hash(key), issuedBy))
    }

    override fun changeScopes(
        id: Int,
        add: Set<Scope>,
        remove: Set<Scope>,
    ): Set<Scope> {
        if (Scope.ADMIN in add) throw InvalidRequestException("App keys can't hold the admin scope.")
        return repo.changeScopes(id, add, remove) ?: throw NoSuchElementException("No active App key with id $id.")
    }

    override fun revoke(id: Int) {
        if (!repo.revoke(id)) throw NoSuchElementException("No App key with id $id.")
    }
}
