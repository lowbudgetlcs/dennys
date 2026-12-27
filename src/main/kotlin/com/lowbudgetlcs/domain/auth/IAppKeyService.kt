package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.domain.auth.models.AppKey
import com.lowbudgetlcs.domain.auth.models.IssuedAppKey
import com.lowbudgetlcs.domain.auth.models.NewAppKey
import com.lowbudgetlcs.domain.auth.models.Scope
import com.lowbudgetlcs.domain.user.models.types.UserId

interface IAppKeyService {
    /** The usable key behind a `dny_` bearer value. Scopes are read on every call, so changes apply at once. */
    suspend fun authenticate(key: String): AppKey

    fun list(): List<AppKey>

    suspend fun issue(
        newKey: NewAppKey,
        issuedBy: UserId,
    ): IssuedAppKey

    fun changeScopes(
        id: Int,
        add: Set<Scope>,
        remove: Set<Scope>,
    ): Set<Scope>

    fun revoke(id: Int)
}
