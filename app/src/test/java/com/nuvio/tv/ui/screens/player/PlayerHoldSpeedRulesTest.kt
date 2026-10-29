package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHoldSpeedRulesTest {

    private fun eligible(
        enabled: Boolean = true,
        showControls: Boolean = false,
        isPlaying: Boolean = true,
        skipButtonVisible: Boolean = false,
        overlayBlocksInput: Boolean = false,
        isLive: Boolean = false,
        hasError: Boolean = false,
        playbackEnded: Boolean = false,
    ) = isHoldSpeedEligible(
        enabled = enabled,
        showControls = showControls,
        isPlaying = isPlaying,
        skipButtonVisible = skipButtonVisible,
        overlayBlocksInput = overlayBlocksInput,
        isLive = isLive,
        hasError = hasError,
        playbackEnded = playbackEnded,
    )

    @Test
    fun `holding OK boosts while controls are hidden and playback runs`() {
        assertTrue(eligible())
    }

    @Test
    fun `disabled by the setting`() {
        assertFalse(eligible(enabled = false))
    }

    @Test
    fun `controls visible keep OK for the focused button`() {
        assertFalse(eligible(showControls = true))
    }

    @Test
    fun `skip intro button owns OK when visible`() {
        assertFalse(eligible(skipButtonVisible = true))
    }

    @Test
    fun `pause overlay and dialogs block the boost`() {
        assertFalse(eligible(overlayBlocksInput = true))
    }

    @Test
    fun `paused video does not boost`() {
        assertFalse(eligible(isPlaying = false))
    }

    @Test
    fun `live streams do not boost`() {
        assertFalse(eligible(isLive = true))
    }

    @Test
    fun `hold badge drops the trailing zero`() {
        assertEquals("2x", formatHoldSpeed(2f))
        assertEquals("3x", formatHoldSpeed(3f))
        assertEquals("1.5x", formatHoldSpeed(1.5f))
        assertEquals("1.25x", formatHoldSpeed(1.25f))
    }

    @Test
    fun `only whole multiples lose the decimal`() {
        assertEquals("2.5x", formatHoldSpeed(2.5f))
        assertEquals("1.75x", formatHoldSpeed(1.75f))
    }

    @Test
    fun `error and finished playback do not boost`() {
        assertFalse(eligible(hasError = true))
        assertFalse(eligible(playbackEnded = true))
    }
}
