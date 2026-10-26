package com.nuvio.tv.ui.util

/**
 * Compact USD label for TMDB's budget/revenue figures: "$750K", "$1.2M", "$150M", "$1.5B".
 * One decimal is kept while the figure has one, whole numbers drop it -- the shape every
 * compact counter uses. Null for zero or negative, which is what TMDB reports for a title
 * whose figures it has not got.
 */
fun formatHeroMoney(amountUsd: Long): String? {
    if (amountUsd <= 0L) return null
    val divisor = when {
        amountUsd >= 1_000_000_000L -> 1_000_000_000L
        amountUsd >= 1_000_000L -> 1_000_000L
        amountUsd >= 1_000L -> 1_000L
        else -> return "$$amountUsd"
    }
    val suffix = when (divisor) {
        1_000_000_000L -> "B"
        1_000_000L -> "M"
        else -> "K"
    }
    val tenths = amountUsd / (divisor / 10)
    return if (tenths % 10L == 0L) "$${tenths / 10}$suffix"
    else "$${tenths / 10}.${tenths % 10}$suffix"
}
