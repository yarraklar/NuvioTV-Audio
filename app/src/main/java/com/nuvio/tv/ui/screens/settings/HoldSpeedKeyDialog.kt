@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.player.keyCodeLabel
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Captures the next key press so any remote can drive hold-to-speed, including ones whose
 * OK button is wired to the TV's own power menu.
 */
@Composable
internal fun HoldSpeedKeyDialog(
    currentKeyCode: Int,
    onKeySelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var pressedKeyCode by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.playback_hold_speed_key),
        subtitle = stringResource(R.string.playback_hold_speed_key_dialog_sub),
        width = 460.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.action != KeyEvent.ACTION_DOWN || native.repeatCount > 0) {
                            return@onPreviewKeyEvent true
                        }
                        // Back is the only way out; everything else is a candidate.
                        if (native.keyCode == KeyEvent.KEYCODE_BACK ||
                            native.keyCode == KeyEvent.KEYCODE_ESCAPE
                        ) {
                            onDismiss()
                            return@onPreviewKeyEvent true
                        }
                        pressedKeyCode = native.keyCode
                        onKeySelected(native.keyCode)
                        onDismiss()
                        true
                    }
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = pressedKeyCode?.let(::keyCodeLabel)
                        ?: stringResource(R.string.playback_hold_speed_key_press),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = NuvioTheme.spacing.xl)
                )
            }

            Text(
                text = stringResource(
                    R.string.playback_hold_speed_key_current,
                    keyCodeLabel(currentKeyCode)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
