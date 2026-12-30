package com.lowbudgetlcs.domain.auth.models

import com.lowbudgetlcs.config.Masked

// Type Extensions
fun String.toMasked(): Masked = Masked(this)
