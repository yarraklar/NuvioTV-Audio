package com.nuvio.tv.ui.util

/**
 * Compact USD label for TMDB's budget/revenue figures ("$750K", "$1.2M", "$150M", "$1.5B").
 * Null for zero or negative, which is what TMDB reports for a title whose figures it has not got.
 */
fun formatHeroMoney(amountUsd: Long): String? {
    if (amountUsd <= 0L) return null
    return when {
        amountUsd >= 1_000_000_000L -> scaledMoney(amountUsd / 100_000_000L, "B")
        amountUsd >= 1_000_000L -> scaledMoney(amountUsd / 100_000L, "M")
        amountUsd >= 1_000L -> "$${amountUsd / 1_000L}K"
        else -> "$$amountUsd"
    }
}

/** [tenths] is the figure cut to one decimal place: 19 -> "$1.9M", 1500 -> "$150M". */
private fun scaledMoney(tenths: Long, suffix: String): String =
    if (tenths % 10L == 0L) "$${tenths / 10}$suffix"
    else "$${tenths / 10}.${tenths % 10}$suffix"
