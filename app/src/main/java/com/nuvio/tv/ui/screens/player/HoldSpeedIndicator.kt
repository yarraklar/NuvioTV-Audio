@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val BadgeShape = RoundedCornerShape(8.dp)

/** Solid dark fill: no video shows through, so the outline and text stay legible. */
private val BadgeFill = Color(0xFF12161B)

/** Wide, low badge with a thin white outline for the speed the remote is holding. */
@Composable
internal fun HoldSpeedIndicator(speed: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(color = BadgeFill, shape = BadgeShape)
            .border(width = 2.dp, color = Color.White, shape = BadgeShape)
            .height(38.dp)
            // 92dp holds "2x"; the box only widens for values like "1.25x".
            .widthIn(min = 92.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = formatHoldSpeed(speed),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White
        )
    }
}
