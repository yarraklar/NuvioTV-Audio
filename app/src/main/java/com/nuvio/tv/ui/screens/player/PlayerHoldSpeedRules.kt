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

/** Key codes a remote may plausibly offer for hold-to-speed. */
internal val HOLD_KEY_OPTIONS = listOf(
    KeyEvent.KEYCODE_DPAD_CENTER,
    KeyEvent.KEYCODE_MENU,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_BUTTON_A,
    KeyEvent.KEYCODE_BUTTON_X,
    KeyEvent.KEYCODE_BUTTON_Y,
    KeyEvent.KEYCODE_PROG_RED,
    KeyEvent.KEYCODE_PROG_GREEN,
    KeyEvent.KEYCODE_PROG_YELLOW,
    KeyEvent.KEYCODE_PROG_BLUE,
    KeyEvent.KEYCODE_INFO,
    KeyEvent.KEYCODE_GUIDE,
)

/** The OK key is the default; anything else must be chosen explicitly. */
internal const val HOLD_KEY_DEFAULT = KeyEvent.KEYCODE_DPAD_CENTER

/**
 * Whether [keyCode] is the key that drives hold-to-speed. The confirm cluster keeps its
 * play/pause tap behaviour; any other assigned key is consumed only while it is held.
 */
internal fun isHoldSpeedKey(keyCode: Int, assignedKeyCode: Int): Boolean {
    return if (assignedKeyCode == HOLD_KEY_DEFAULT) isConfirmKey(keyCode)
    else keyCode == assignedKeyCode
}

private val HOLD_KEY_LABELS = mapOf(
    KeyEvent.KEYCODE_DPAD_CENTER to "OK",
    KeyEvent.KEYCODE_MENU to "Menu",
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Play/Pause",
    KeyEvent.KEYCODE_BUTTON_A to "A",
    KeyEvent.KEYCODE_BUTTON_X to "X",
    KeyEvent.KEYCODE_BUTTON_Y to "Y",
    KeyEvent.KEYCODE_PROG_RED to "Red",
    KeyEvent.KEYCODE_PROG_GREEN to "Green",
    KeyEvent.KEYCODE_PROG_YELLOW to "Yellow",
    KeyEvent.KEYCODE_PROG_BLUE to "Blue",
    KeyEvent.KEYCODE_INFO to "Info",
    KeyEvent.KEYCODE_GUIDE to "Guide",
    KeyEvent.KEYCODE_SETTINGS to "Settings",
    KeyEvent.KEYCODE_TV_INPUT to "Input",
)

/**
 * Label for the assigned key. A local table rather than KeyEvent.keyCodeToString so the
 * naming stays stable across platform versions; unknown codes fall back to the number.
 */
internal fun keyCodeLabel(keyCode: Int): String {
    return HOLD_KEY_LABELS[keyCode] ?: "Key $keyCode"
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
