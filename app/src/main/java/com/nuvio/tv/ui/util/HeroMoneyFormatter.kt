package com.nuvio.tv.ui.util

/**
 * Compact USD label for TMDB's budget/revenue figures ("$150M", "$750K", "$1.5B").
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
        amountUsd >= 1_000L -> "$${amountUsd / 1_000L}K"
        else -> "$$amountUsd"
    }
}
