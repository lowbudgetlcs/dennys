package com.lowbudgetlcs.domain.auth

import com.lowbudgetlcs.domain.InvalidRequestException
import java.security.SecureRandom
import java.util.Base64

private const val SECRET_BYTES = 32
const val MIN_PASSWORD_LENGTH = 8
const val MAX_PASSWORD_LENGTH = 128
private val random = SecureRandom()

/** 32 random bytes, base64url without padding: the value handed out once and stored only as a hash. */
fun newSecret(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(SECRET_BYTES).also(random::nextBytes))

fun requireValidPassword(password: String) {
    if (password.length !in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH) {
        throw InvalidRequestException("Passwords must be $MIN_PASSWORD_LENGTH-$MAX_PASSWORD_LENGTH characters.")
    }
}
