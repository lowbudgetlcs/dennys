package com.lowbudgetlcs.repositories.tokens

import com.lowbudgetlcs.domain.auth.models.AccessToken

interface IAccessTokenRepository {
    fun getByTokenHash(tokenHash: String): AccessToken?
}
