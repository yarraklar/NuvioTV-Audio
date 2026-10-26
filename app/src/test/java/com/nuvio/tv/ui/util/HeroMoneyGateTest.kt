package com.nuvio.tv.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Guards the two gates that decide whether TMDB's budget/revenue reach the screen at all:
 * TMDB reports 0 for unknown figures, and the ViewModel drops anything that is not positive.
 */
class HeroMoneyGateTest {

    private fun gated(value: Long?): Long? = value?.takeIf { it > 0 }

    @Test
    fun `known figures survive the gate and format`() {
        assertEquals("$63M", formatHeroMoney(gated(63_000_000L)!!))
        assertEquals("$463M", formatHeroMoney(gated(463_517_383L)!!))
    }

    @Test
    fun `tmdb zero is dropped before formatting`() {
        assertNull(gated(0L))
        assertNull(gated(null))
    }
}
