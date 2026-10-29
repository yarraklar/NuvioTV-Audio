package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent

/** Speed applied while OK is held on the remote. */
internal const val HOLD_SPEED_BOOST = 2f

/** "2x", not "2.0x". */
internal fun formatHoldSpeed(speed: Float): String {
    val whole = speed.toInt()
    return if (speed == whole.toFloat()) "${whole}x" else "${speed}x"
}

internal fun isConfirmKey(keyCode: Int): Boolean {
    return keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == KeyEvent.KEYCODE_ENTER ||
        keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
}

/**
 * Hold-to-2x only borrows the OK key when nothing else needs it: playback must be
 * running, no control/dialog/skip button may own focus, and live streams are skipped
 * because changing their speed breaks the live position/latch.
 */
internal fun isHoldSpeedEligible(
    showControls: Boolean,
    isPlaying: Boolean,
    skipButtonVisible: Boolean,
    overlayBlocksInput: Boolean,
    isLive: Boolean,
    hasError: Boolean,
    playbackEnded: Boolean,
): Boolean = !showControls &&
    isPlaying &&
    !skipButtonVisible &&
    !overlayBlocksInput &&
    !isLive &&
    !hasError &&
    !playbackEnded
