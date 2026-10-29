package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent

internal const val HOLD_SPEED_DEFAULT = 2f

/** "2x", not "2.0x"; "1.5x" keeps its fraction. */
internal fun formatHoldSpeed(speed: Float): String {
    val whole = speed.toInt()
    return if (speed == whole.toFloat()) "${whole}x" else "${speed}x"
}

/** Speeds offered for the hold-to-speed setting. */
internal val HOLD_SPEED_OPTIONS = listOf(1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

internal fun isConfirmKey(keyCode: Int): Boolean {
    return keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == KeyEvent.KEYCODE_ENTER ||
        keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
}

/**
 * Hold-to-speed only borrows the OK key when nothing else needs it: playback must be
 * running, no control/dialog/skip button may own focus, and live streams are skipped
 * because changing their speed breaks the live position/latch.
 */
internal fun isHoldSpeedEligible(
    enabled: Boolean,
    showControls: Boolean,
    isPlaying: Boolean,
    skipButtonVisible: Boolean,
    overlayBlocksInput: Boolean,
    isLive: Boolean,
    hasError: Boolean,
    playbackEnded: Boolean,
): Boolean = enabled &&
    !showControls &&
    isPlaying &&
    !skipButtonVisible &&
    !overlayBlocksInput &&
    !isLive &&
    !hasError &&
    !playbackEnded
