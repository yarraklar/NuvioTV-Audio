package com.nuvio.tv.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeroMoneyFormatterTest {

    /** Every magnitude the hero row can meet, boundaries included. */
    @Test
    fun `formats every magnitude compactly`() {
        val cases = mapOf(
            1L to "\$1",
            950L to "\$950",
            999L to "\$999",
            1_000L to "\$1K",
            9_500L to "\$9.5K",
            12_500L to "\$12.5K",
            60_000L to "\$60K",
            750_000L to "\$750K",
            999_999L to "\$999.9K",
            1_000_000L to "\$1M",
            1_200_000L to "\$1.2M",
            1_900_000L to "\$1.9M",
            9_999_999L to "\$9.9M",
            10_000_000L to "\$10M",
            150_000_000L to "\$150M",
            999_999_999L to "\$999.9M",
            1_000_000_000L to "\$1B",
            1_500_000_000L to "\$1.5B",
            2_000_000_000L to "\$2B",
            2_797_800_000L to "\$2.7B",
            100_000_000_000L to "\$100B"
        )
        cases.forEach { (usd, expected) -> assertEquals("$usd", expected, formatHeroMoney(usd)) }
    }

    /** TMDB answers 0 for a title whose budget/revenue it does not know. */
    @Test
    fun `returns null for a zero or negative amount`() {
        assertNull(formatHeroMoney(0L))
        assertNull(formatHeroMoney(-1L))
        assertNull(formatHeroMoney(Long.MIN_VALUE))
    }
}
