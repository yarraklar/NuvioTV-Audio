package com.nuvio.tv.ui.util

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseQualityLabelTest {

    /** Every value cub.best actually answered across 120 catalogue pages, plus the user's examples. */
    @Test
    fun `formats every cub release quality slug`() {
        val cases = mapOf(
            "webdl" to "WEB-DL",
            "web-dlrip" to "WEB-DLRip",
            "webrip" to "WEBRip",
            "4k" to "4K",
            "ts" to "TS",
            "tc" to "TC",
            "cam" to "CAM",
            "dvb" to "DVB",
            "bdrip" to "BDRip",
            "dvdrip" to "DVDRip",
            "dvdscr" to "SCR",
            "hdtv" to "HDTV",
            "hdtvrip" to "HDTV",
            "satrip" to "SATRip",
            "sat" to "SATRip",
            "iptvrip" to "IPTVRip",
            "tv" to "TVRip",
            "hdrip" to "HDRip",
            " WEB-DL " to "WEB-DL"
        )
        cases.forEach { (raw, expected) -> assertEquals(raw, expected, releaseQualityLabel(raw)) }
    }

    /** An unknown slug still renders, so a new cub value is never silently dropped. */
    @Test
    fun `uppercases an unknown slug`() {
        assertEquals("SOMETHING-NEW", releaseQualityLabel("something-new"))
    }

    /** A Turkish-locale TV must not turn the ASCII slug into dotted capital I. */
    @Test
    fun `is independent of the device locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals("IPTVRip", releaseQualityLabel("iptvrip"))
            assertEquals("SOMETHING-NEW", releaseQualityLabel("something-new"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `returns null for a blank value`() {
        assertNull(releaseQualityLabel(null))
        assertNull(releaseQualityLabel(""))
        assertNull(releaseQualityLabel("   "))
    }
}
