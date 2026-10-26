package com.nuvio.tv.ui.util

import com.nuvio.tv.core.util.parseRuntimeMinutes

fun formatHeroRuntime(runtime: String?): String? {
    val normalized = runtime?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    val totalMinutes = parseRuntimeMinutes(normalized) ?: return runtime
    // TMDB answers with runtime 0, not null, for a title whose length it does not know yet --
    // common for anything newly added. Formatting that produced a literal "0m" next to the
    // genre. No runtime is the honest reading of zero, and callers already drop a null.
    if (totalMinutes <= 0) return null

    val wholeHours = totalMinutes / 60
    val remainingMinutes = totalMinutes % 60
    return when {
        wholeHours > 0 && remainingMinutes > 0 -> "${wholeHours}h ${remainingMinutes}m"
        wholeHours > 0 -> "${wholeHours}h"
        else -> "${remainingMinutes}m"
    }
}

/**
 * Compact USD label for TMDB's budget/revenue figures ("$150M", "$1.5B").
 * Null for zero or negative, which is what TMDB reports for a title whose figures it has not got.
 */
fun formatHeroMoney(amountUsd: Long): String? {
    if (amountUsd <= 0L) return null
    return when {
        amountUsd >= 1_000_000_000L -> {
            val billions = amountUsd / 100_000_000L / 10.0
            val text = String.format(java.util.Locale.US, "%.1f", billions).removeSuffix(".0")
            "$${text}B"
        }
        amountUsd >= 1_000_000L -> "$${amountUsd / 1_000_000L}M"
        else -> "$$amountUsd"
    }
}
