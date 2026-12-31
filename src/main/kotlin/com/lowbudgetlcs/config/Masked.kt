package com.lowbudgetlcs.config

@JvmInline
value class Masked(
    val value: String,
) {
    override fun toString(): String = "*****"
}
