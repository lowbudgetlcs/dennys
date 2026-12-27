package com.lowbudgetlcs.domain.auth.models

import com.sksamuel.hoplite.Masked

// Type Extensions
fun String.toMasked(): Masked = Masked(this)
