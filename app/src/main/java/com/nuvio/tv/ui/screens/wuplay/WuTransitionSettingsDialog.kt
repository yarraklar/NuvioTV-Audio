package com.nuvio.tv.ui.screens.wuplay

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.NuvioDialog
import kotlinx.coroutines.delay

private val DialogAccentColor = Color(0xFFC04B54)
private val DialogItemBg = Color(0xFF1E1E22)
private val DialogItemFocusedBg = Color(0xFF2A2A30)
private val DialogBorderFocused = Color.White
private val DialogBorderInactive = Color(0xFF33333A)
private val DialogTextPrimary = Color(0xFFF0F0F0)
private val DialogTextMuted = Color(0xFFA0A0A8)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WuTransitionSettingsDialog(
    currentMode: WuGridTransitionMode,
    onSelectMode: (WuGridTransitionMode) -> Unit,
    onDismiss: () -> Unit
) {
    val modes = remember { WuGridTransitionMode.values() }
    val focusRequesters = remember { modes.associateWith { FocusRequester() } }

    LaunchedEffect(Unit) {
        delay(60)
        try {
            focusRequesters[currentMode]?.requestFocus()
        } catch (_: Exception) {}
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = "Izgara Geçiş Ayarları (Görsel Hileler)",
        subtitle = "Türler ve Kategoriler arasında gezinirken kartların animasyon ve yeniden dizilme davranışını seçin.",
        width = 580.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            modes.forEach { mode ->
                val isSelected = mode == currentMode
                var isFocused by remember { mutableStateOf(false) }
                val requester = focusRequesters[mode] ?: remember { FocusRequester() }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                isFocused -> DialogItemFocusedBg
                                isSelected -> DialogItemBg
                                else -> DialogItemBg.copy(alpha = 0.6f)
                            }
                        )
                        .border(
                            width = if (isFocused) 2.dp else 1.dp,
                            color = when {
                                isFocused -> DialogBorderFocused
                                isSelected -> DialogAccentColor
                                else -> DialogBorderInactive
                            },
                            shape = RoundedCornerShape(12.dp)
                        )
                        .focusRequester(requester)
                        .onFocusChanged { isFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (event.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                                    AndroidKeyEvent.KEYCODE_ENTER,
                                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                        onSelectMode(mode)
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .focusable()
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = mode.title,
                                    fontSize = 15.sp,
                                    fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isFocused) Color.White else DialogTextPrimary
                                )
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(DialogAccentColor)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "SEÇİLİ",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mode.subtitle,
                                fontSize = 12.sp,
                                color = DialogTextMuted,
                                lineHeight = 16.sp
                            )
                        }

                        if (isSelected) {
                            Spacer(modifier = Modifier.width(12.dp))
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = if (isFocused) Color.White else DialogAccentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
