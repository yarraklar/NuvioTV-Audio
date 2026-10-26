package com.nuvio.tv.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeroMoneyFormatterTest {

    @Test
    fun `formats money compactly`() {
        assertEquals("\$150M", formatHeroMoney(150_000_000L))
        assertEquals("\$1.5B", formatHeroMoney(1_500_000_000L))
        assertEquals("\$2B", formatHeroMoney(2_000_000_000L))
        assertEquals("\$750K", formatHeroMoney(750_000L))
        assertEquals("\$950", formatHeroMoney(950L))
    }

    /** TMDB answers 0 for a title whose budget/revenue it does not know. */
    @Test
    fun `returns null for a zero or negative amount`() {
        assertNull(formatHeroMoney(0L))
        assertNull(formatHeroMoney(-1L))
    }
}
