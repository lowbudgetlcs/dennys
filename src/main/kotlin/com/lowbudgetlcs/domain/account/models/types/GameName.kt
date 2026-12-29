package com.lowbudgetlcs.domain.account.models.types

data class GameName(
    val name: String,
    val tag: String,
) {
    companion object {
        fun fromNullable(
            name: String?,
            tag: String?,
        ): GameName? = if (name != null && tag != null) GameName(name, tag) else null
    }
}
