package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.domain.user.models.User
import com.lowbudgetlcs.domain.user.models.types.UserId
import com.lowbudgetlcs.domain.user.models.types.Username
import com.sksamuel.hoplite.Masked

interface IAuthService {
    /** Starts a session and returns its token, the only time the raw value exists outside the cookie. */
    suspend fun login(
        username: Username,
        password: Masked,
    ): String

    suspend fun authenticate(token: String): User

    /** The session's active user. Renews the session's expiry while it's in use. */
    suspend fun validateSession(token: String): User

    suspend fun logout(token: String)

    /** Changes the password and signs out every other session of the user; [sessionToken] stays signed in. */
    suspend fun changePassword(
        userId: UserId,
        sessionToken: String,
        currentPassword: Masked,
        newPassword: Masked,
    )
}
