package com.lowbudgetlcs.repositories.appkeys

import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.models.types.UserId

interface IAppKeyRepository {
    /** The key with this hash, unless it's revoked or expired. */
    fun findUsable(keyHash: String): AppKey?

    fun listUnrevoked(): List<AppKey>

    fun insert(
        newKey: NewAppKey,
        keyHash: String,
        issuedBy: UserId,
    ): AppKey

    /** The key's scopes after the change, or null when no unrevoked key has [id]. */
    fun changeScopes(
        id: Int,
        add: Set<Scope>,
        remove: Set<Scope>,
    ): Set<Scope>?

    /** False when no key has [id]. Revoking twice keeps the first revocation time. */
    fun revoke(id: Int): Boolean
}
