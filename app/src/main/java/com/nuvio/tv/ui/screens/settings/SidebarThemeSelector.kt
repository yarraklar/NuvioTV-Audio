@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SidebarTheme
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

private val ThemeOnePreviewEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
internal fun SidebarThemeSection(
    selectedTheme: SidebarTheme,
    modernSidebarEnabled: Boolean,
    onSelectTheme: (SidebarTheme) -> Unit
) {
    var focusedTheme by remember { mutableStateOf<SidebarTheme?>(null) }
    val previewTheme = focusedTheme ?: selectedTheme

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = SettingsRowContentInset),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = stringResource(R.string.layout_sidebar_theme),
                style = MaterialTheme.typography.titleMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                text = stringResource(R.string.layout_sidebar_theme_sub),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                SidebarTheme.entries.forEach { theme ->
                    SidebarThemeOptionCard(
                        title = theme.localizedTitle(),
                        subtitle = theme.localizedSubtitle(modernSidebarEnabled),
                        isSelected = selectedTheme == theme,
                        onFocused = { focused ->
                            focusedTheme = when {
                                focused -> theme
                                focusedTheme == theme -> null
                                else -> focusedTheme
                            }
                        },
                        onClick = { onSelectTheme(theme) }
                    )
                }
            }

            SidebarThemePreviewCard(
                theme = previewTheme,
                modernDefaultEnabled = modernSidebarEnabled,
                modifier = Modifier
                    .width(268.dp)
                    .aspectRatio(16f / 9f)
            )
        }
    }
}

@Composable
private fun SidebarThemeOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onFocused: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(SettingsSecondaryCardRadius)

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    onFocused(nowFocused)
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = shape
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = shape
            )
        ),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected || isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = NuvioTheme.colors.FocusRing,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SidebarThemePreviewCard(
    theme: SidebarTheme,
    modernDefaultEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    var previewExpanded by remember(theme, modernDefaultEnabled) { mutableStateOf(false) }

    LaunchedEffect(theme, modernDefaultEnabled) {
        previewExpanded = false
        delay(550L)
        while (true) {
            previewExpanded = true
            delay(1350L)
            previewExpanded = false
            delay(950L)
        }
    }

    val isThemeOne = theme == SidebarTheme.THEME_1
    val progress by animateFloatAsState(
        targetValue = if (previewExpanded) 1f else 0f,
        animationSpec = tween(
            durationMillis = when {
                isThemeOne && previewExpanded -> 370
                isThemeOne -> 250
                previewExpanded -> 340
                else -> 280
            },
            easing = if (isThemeOne) ThemeOnePreviewEasing else FastOutSlowInEasing
        ),
        label = "sidebarThemePreviewProgress"
    )

    val bg = NuvioTheme.colors.Background
    val secondary = NuvioTheme.colors.Secondary
    val focusRing = NuvioTheme.colors.FocusRing
    val focusBg = NuvioTheme.colors.FocusBackground
    val isAmoled = bg == Color.Black
    val frameShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .focusProperties { canFocus = false }
            .clip(frameShape)
            .background(bg)
            .border(1.dp, NuvioTheme.colors.Border, frameShape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sceneStartX = when {
                isThemeOne -> size.width * (74f / 1280f)
                !modernDefaultEnabled -> size.width * (54f / 1280f)
                else -> 0f
            }
            drawPreviewTvScene(
                sceneStartX = sceneStartX,
                bg = bg,
                accent = secondary
            )

            when {
                isThemeOne -> drawThemeOnePreview(
                    progress = progress,
                    bg = bg,
                    isAmoled = isAmoled,
                    accent = secondary,
                    focusRing = focusRing,
                    focusBg = focusBg
                )
                modernDefaultEnabled -> drawModernDefaultPreview(
                    progress = progress,
                    isAmoled = isAmoled,
                    accent = secondary,
                    focusRing = focusRing
                )
                else -> drawLegacyDefaultPreview(
                    progress = progress,
                    bg = bg,
                    accent = secondary,
                    focusBg = focusBg
                )
            }
        }

        val stateLabel = stringResource(
            if (previewExpanded) R.string.sidebar_theme_preview_open else R.string.sidebar_theme_preview_closed
        )
        Text(
            text = stateLabel,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun DrawScope.drawPreviewTvScene(
    sceneStartX: Float,
    bg: Color,
    accent: Color
) {
    val w = size.width
    val h = size.height
    val contentW = (w - sceneStartX).coerceAtLeast(1f)
    val padX = sceneStartX + contentW * 0.045f
    val usableW = (w - padX - contentW * 0.045f).coerceAtLeast(1f)

    // Hero area
    val heroH = h * 0.48f
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.38f), bg),
            center = Offset(sceneStartX + contentW * 0.72f, h * 0.22f),
            radius = contentW * 0.55f
        ),
        topLeft = Offset(sceneStartX, 0f),
        size = Size(contentW, heroH)
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.80f),
        topLeft = Offset(padX, heroH * 0.44f),
        size = Size(usableW * 0.40f, h * 0.065f),
        cornerRadius = CornerRadius(h * 0.02f)
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.35f),
        topLeft = Offset(padX, heroH * 0.57f),
        size = Size(usableW * 0.56f, h * 0.032f),
        cornerRadius = CornerRadius(h * 0.015f)
    )

    // Row 1 (landscape cards)
    val row1Y = heroH + h * 0.04f
    val cwW = usableW * 0.22f
    val cwH = h * 0.16f
    val gap = usableW * 0.024f
    for (i in 0 until 4) {
        val x = padX + i * (cwW + gap)
        if (x < w) {
            drawRoundRect(
                color = if (i == 0) accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f),
                topLeft = Offset(x, row1Y),
                size = Size(cwW, cwH),
                cornerRadius = CornerRadius(h * 0.025f)
            )
            if (i == 0) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.9f),
                    topLeft = Offset(x, row1Y + cwH - h * 0.018f),
                    size = Size(cwW * 0.65f, h * 0.018f),
                    cornerRadius = CornerRadius(h * 0.01f)
                )
            }
        }
    }

    // Row 2 (poster cards)
    val row2Y = row1Y + cwH + h * 0.06f
    val pW = usableW * 0.135f
    val pH = h * 0.22f
    for (i in 0 until 6) {
        val x = padX + i * (pW + gap * 0.85f)
        if (x < w) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset(x, row2Y),
                size = Size(pW, pH),
                cornerRadius = CornerRadius(h * 0.025f)
            )
        }
    }
}

private fun DrawScope.drawThemeOnePreview(
    progress: Float,
    bg: Color,
    isAmoled: Boolean,
    accent: Color,
    focusRing: Color,
    focusBg: Color
) {
    val w = size.width
    val h = size.height
    val sx = w / 1280f
    val sy = h / 720f

    if (progress > 0.005f) {
        drawRect(color = Color.Black.copy(alpha = 0.38f * progress))
    }

    val inset = lerp(0f, 16f * sy, progress)
    val panelW = lerp(74f * sx, 220f * sx, progress)
    val panelH = h - inset * 2f
    val corner = lerp(0f, 22f * sy, progress)
    val floatBg = (if (isAmoled) Color.Black else Color(0xFF12151D)).copy(alpha = if (isAmoled) 0.92f else 0.88f)
    val panelColor = lerpColor(bg, floatBg, progress)

    val panelPath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(Offset(inset, inset), Size(panelW, panelH)),
                cornerRadius = CornerRadius(corner)
            )
        )
    }

    clipPath(panelPath) {
        drawRect(color = panelColor, topLeft = Offset(inset, inset), size = Size(panelW, panelH))

        val padH = 11f * sx
        val padTop = 20f * sy
        val padBot = 18f * sy
        val innerX = inset + padH
        val innerW = panelW - padH * 2f
        val lblAlpha = ((progress - 0.15f) / 0.85f).coerceIn(0f, 1f)

        // Search pill (NO HIZLI tag)
        val srX = innerX + lerp(3f, 2f, progress) * sx
        val srY = inset + padTop
        val srW = lerp(46f, 194f, progress) * sx
        val srH = 46f * sy
        val srR = lerp(15f, 23f, progress) * sy
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(srX, srY),
            size = Size(srW, srH),
            cornerRadius = CornerRadius(srR)
        )
        drawCircle(
            color = Color(0xFFD1D5DB),
            radius = 7f * sy,
            center = Offset(srX + 23f * sx, srY + srH * 0.5f)
        )
        if (lblAlpha > 0.01f) {
            drawRoundRect(
                color = Color(0xFFE5E7EB).copy(alpha = lblAlpha),
                topLeft = Offset(srX + 46f * sx, srY + srH * 0.38f),
                size = Size(48f * sx, 10f * sy),
                cornerRadius = CornerRadius(5f * sy)
            )
        }

        // Top divider
        val div1Y = srY + srH + 14f * sy
        drawRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(innerX + innerW * 0.03f, div1Y),
            size = Size(innerW * 0.94f, 1.5f * sy)
        )

        // Footer bounds
        val footH = 98f * sy
        val footY = inset + panelH - padBot - footH
        val div2Y = footY - 12f * sy
        drawRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(innerX + innerW * 0.03f, div2Y),
            size = Size(innerW * 0.94f, 1.5f * sy)
        )

        // Middle 5 rows
        val midCenterY = (div1Y + div2Y) * 0.5f
        val rowH = 48f * sy
        val rowGap = 6f * sy
        val totalMidH = 5f * rowH + 4f * rowGap
        val startMidY = midCenterY - totalMidH * 0.5f
        val lblWidths = floatArrayOf(82f, 58f, 74f, 52f, 88f)
        for (i in 0 until 5) {
            val rY = startMidY + i * (rowH + rowGap)
            val isFocusedRow = i == 0 && progress > 0.35f
            val isSel = i == 0
            val rColor = when {
                isFocusedRow -> focusBg
                isSel -> accent.copy(alpha = 0.18f)
                else -> Color.Transparent
            }
            if (rColor != Color.Transparent) {
                drawRoundRect(
                    color = rColor,
                    topLeft = Offset(innerX, rY),
                    size = Size(innerW, rowH),
                    cornerRadius = CornerRadius(14f * sy)
                )
            }
            if (isFocusedRow) {
                drawRoundRect(
                    color = focusRing,
                    topLeft = Offset(innerX, rY),
                    size = Size(innerW, rowH),
                    cornerRadius = CornerRadius(14f * sy),
                    style = Stroke(width = (1.8f * sy).coerceAtLeast(1f))
                )
            }
            if (isSel || isFocusedRow) {
                drawRoundRect(
                    color = if (isFocusedRow) focusRing else accent,
                    topLeft = Offset(innerX, rY + 11f * sy),
                    size = Size(3.5f * sx, rowH - 22f * sy),
                    cornerRadius = CornerRadius(3f * sy)
                )
            }
            drawCircle(
                color = if (isFocusedRow) Color.White else if (isSel) focusRing else Color(0xFF9EA5B3),
                radius = 8f * sy,
                center = Offset(innerX + 26f * sx, rY + rowH * 0.5f)
            )
            if (lblAlpha > 0.01f) {
                drawRoundRect(
                    color = (if (isFocusedRow || isSel) Color.White else Color(0xFFB8BDC7)).copy(alpha = lblAlpha),
                    topLeft = Offset(innerX + 52f * sx, rY + rowH * 0.39f),
                    size = Size(lblWidths[i] * sx, 10f * sy),
                    cornerRadius = CornerRadius(5f * sy)
                )
            }
        }

        // Bottom profile chip
        val profW = lerp(52f, 142f, progress) * sx
        val profH = 44f * sy
        val profX = innerX + lerp(0f, 2f, progress) * sx
        val profY = footY + footH - profH
        if (progress > 0.02f) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.06f * progress),
                topLeft = Offset(profX, profY),
                size = Size(profW, profH),
                cornerRadius = CornerRadius(profH * 0.5f)
            )
        }
        drawCircle(
            color = accent,
            radius = 15f * sy,
            center = Offset(profX + 26f * sx, profY + profH * 0.5f)
        )
        if (lblAlpha > 0.01f) {
            drawRoundRect(
                color = Color.White.copy(alpha = lblAlpha * 0.9f),
                topLeft = Offset(profX + 52f * sx, profY + profH * 0.36f),
                size = Size(54f * sx, 10f * sy),
                cornerRadius = CornerRadius(5f * sy)
            )
        }

        // Settings gear smoothly shifting above avatar -> right of profile
        val setSize = 44f * sx
        val setH = 44f * sy
        val setX = innerX + lerp(4f, 152f, progress) * sx
        val setBottom = lerp(50f, 0f, progress) * sy
        val setY = footY + footH - setH - setBottom
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(setX, setY),
            size = Size(setSize, setH),
            cornerRadius = CornerRadius(14f * sy)
        )
        drawCircle(
            color = Color(0xFFC4C9D4),
            radius = 7.5f * sy,
            center = Offset(setX + setSize * 0.5f, setY + setH * 0.5f)
        )
    }

    if (progress > 0.01f) {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.16f * progress),
            topLeft = Offset(inset, inset),
            size = Size(panelW, panelH),
            cornerRadius = CornerRadius(corner),
            style = Stroke(width = (1.5f * sy).coerceAtLeast(1f))
        )
    }
    if (progress < 0.99f) {
        drawLine(
            color = Color.White.copy(alpha = 0.08f * (1f - progress)),
            start = Offset(inset + panelW, inset),
            end = Offset(inset + panelW, inset + panelH),
            strokeWidth = (1.5f * sy).coerceAtLeast(1f)
        )
    }
}

private fun DrawScope.drawLegacyDefaultPreview(
    progress: Float,
    bg: Color,
    accent: Color,
    focusBg: Color
) {
    val w = size.width
    val h = size.height
    val sx = w / 1280f
    val sy = h / 720f

    if (progress > 0.005f) {
        drawRect(color = Color.Black.copy(alpha = 0.45f * progress))
    }

    val panelW = lerp(72f, 196f, progress) * sx
    drawRect(color = bg, topLeft = Offset.Zero, size = Size(panelW, h))
    drawLine(
        color = Color.White.copy(alpha = 0.08f),
        start = Offset(panelW, 0f),
        end = Offset(panelW, h),
        strokeWidth = (1.2f * sy).coerceAtLeast(1f)
    )

    val lblAlpha = ((progress - 0.2f) / 0.8f).coerceIn(0f, 1f)
    if (lblAlpha > 0.01f) {
        drawCircle(
            color = accent.copy(alpha = lblAlpha),
            radius = 16f * sy,
            center = Offset(38f * sx, 64f * sy)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f * lblAlpha),
            topLeft = Offset(68f * sx, 58f * sy),
            size = Size(68f * sx, 12f * sy),
            cornerRadius = CornerRadius(6f * sy)
        )
    }

    val rowH = 44f * sy
    val gap = 10f * sy
    val startY = h * 0.25f
    for (i in 0 until 6) {
        val y = startY + i * (rowH + gap)
        val isSel = i == 0
        if (isSel && progress > 0.2f) {
            drawRoundRect(
                color = focusBg.copy(alpha = progress),
                topLeft = Offset(14f * sx, y),
                size = Size((panelW - 28f * sx).coerceAtLeast(0f), rowH),
                cornerRadius = CornerRadius(12f * sy)
            )
        }
        drawCircle(
            color = if (isSel) accent else Color(0xFF8A919E),
            radius = 8f * sy,
            center = Offset(36f * sx, y + rowH * 0.5f)
        )
        if (lblAlpha > 0.01f) {
            drawRoundRect(
                color = (if (isSel) Color.White else Color(0xFFB3B8C2)).copy(alpha = lblAlpha),
                topLeft = Offset(62f * sx, y + rowH * 0.38f),
                size = Size(72f * sx, 10f * sy),
                cornerRadius = CornerRadius(5f * sy)
            )
        }
    }
}

private fun DrawScope.drawModernDefaultPreview(
    progress: Float,
    isAmoled: Boolean,
    accent: Color,
    focusRing: Color
) {
    val w = size.width
    val h = size.height
    val sx = w / 1280f
    val sy = h / 720f
    val inset = 18f * sy

    // Collapsed floating pill
    if (progress < 0.98f) {
        val pillAlpha = 1f - progress
        drawRoundRect(
            color = Color(0xFF1C1C1E).copy(alpha = 0.95f * pillAlpha),
            topLeft = Offset(inset, inset),
            size = Size(138f * sx, 44f * sy),
            cornerRadius = CornerRadius(22f * sy)
        )
        drawCircle(
            color = Color.White.copy(alpha = pillAlpha),
            radius = 8f * sy,
            center = Offset(inset + 24f * sx, inset + 22f * sy)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f * pillAlpha),
            topLeft = Offset(inset + 42f * sx, inset + 16f * sy),
            size = Size(70f * sx, 12f * sy),
            cornerRadius = CornerRadius(6f * sy)
        )
    }

    // Expanded modern floating card
    if (progress > 0.02f) {
        val scale = 0.92f + 0.08f * progress
        val cardW = 210f * sx * scale
        val cardH = (h - inset * 2f) * scale
        val cardColor = (if (isAmoled) Color.Black else Color(0xFF161618)).copy(alpha = 0.92f * progress)
        val radius = 28f * sy
        drawRoundRect(
            color = cardColor,
            topLeft = Offset(inset, inset),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(radius)
        )
        drawCircle(
            color = accent.copy(alpha = progress),
            radius = 15f * sy,
            center = Offset(inset + 34f * sx, inset + 48f * sy)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.82f * progress),
            topLeft = Offset(inset + 60f * sx, inset + 42f * sy),
            size = Size(72f * sx, 12f * sy),
            cornerRadius = CornerRadius(6f * sy)
        )

        val startY = inset + cardH * 0.25f
        val rowH = 42f * sy
        val gap = 10f * sy
        for (i in 0 until 6) {
            val y = startY + i * (rowH + gap)
            val isSel = i == 0
            if (isSel) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.26f * progress),
                    topLeft = Offset(inset + 14f * sx, y),
                    size = Size(cardW - 28f * sx, rowH),
                    cornerRadius = CornerRadius(rowH * 0.5f)
                )
            }
            drawCircle(
                color = (if (isSel) focusRing else Color.White.copy(alpha = 0.78f)).copy(alpha = progress),
                radius = 8f * sy,
                center = Offset(inset + 36f * sx, y + rowH * 0.5f)
            )
            drawRoundRect(
                color = (if (isSel) accent else Color.White.copy(alpha = 0.78f)).copy(alpha = progress),
                topLeft = Offset(inset + 58f * sx, y + rowH * 0.39f),
                size = Size(74f * sx, 10f * sy),
                cornerRadius = CornerRadius(5f * sy)
            )
        }
    }
}

@Composable
private fun SidebarTheme.localizedTitle(): String = when (this) {
    SidebarTheme.DEFAULT -> stringResource(R.string.layout_sidebar_theme_default)
    SidebarTheme.THEME_1 -> stringResource(R.string.layout_sidebar_theme_1)
}

@Composable
private fun SidebarTheme.localizedSubtitle(modernSidebarEnabled: Boolean): String = when (this) {
    SidebarTheme.DEFAULT -> stringResource(
        if (modernSidebarEnabled) {
            R.string.layout_sidebar_theme_default_modern_sub
        } else {
            R.string.layout_sidebar_theme_default_legacy_sub
        }
    )
    SidebarTheme.THEME_1 -> stringResource(R.string.layout_sidebar_theme_1_sub)
}
