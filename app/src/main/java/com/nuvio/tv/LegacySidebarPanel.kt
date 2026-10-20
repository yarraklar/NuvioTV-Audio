package com.nuvio.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.AutoResizeText
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.theme.NuvioComponents
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioStrokes
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentBrush
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import androidx.compose.foundation.layout.padding

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LegacySidebarPanel(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    isExpanded: Boolean,
    drawerWidth: Dp,
    openDrawerWidth: Dp,
    openDrawerItemWidth: Dp,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    showProfileSelector: Boolean,
    isRtl: Boolean,
    onSwitchProfile: () -> Unit,
    onClose: () -> Unit,
    onDrawerItemClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(drawerWidth)
            .clipToBounds()
            .background(NuvioTheme.colors.Background)
            .padding(NuvioTheme.spacing.card.outer)
            .selectableGroup()
            .onPreviewKeyEvent { keyEvent ->
                val closeKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                if (keyEvent.key == closeKey && keyEvent.type == KeyEventType.KeyDown) {
                    onClose()
                    true
                } else {
                    false
                }
            }
    ) {
        // The drawer animates its own width, so the rows are measured once at the open width and
        // the clip above reveals them: open/close never re-wraps a label or reflows the list.
        BoxWithConstraints(
            modifier = Modifier
                .requiredWidth(openDrawerWidth - NuvioTheme.spacing.card.outer * 2)
                .fillMaxHeight()
        ) {
            val hasProfileHeader = showProfileSelector && activeProfileName.isNotEmpty()
            val topInset = 30.dp
            val headerHeight = if (hasProfileHeader) NuvioTheme.sizes.sidebar.railItemHeight else 42.dp
            val itemGap = 10.dp
            val rowCount = drawerItems.size.coerceAtLeast(1)
            // Rows only shrink when the list would otherwise reach the header (7-8 items on a
            // 720p TV). 1.1 is the focused row's scale, which has to fit too.
            val rowBudget = maxHeight - topInset - headerHeight - itemGap * (rowCount - 1)
            val itemHeight = (rowBudget / (rowCount * 1.1f))
                .coerceIn(NuvioTheme.sizes.icons.xl, NuvioTheme.sizes.sidebar.railItemHeight)
            // Labels fade with the rail's own reveal so closing does not blank them in one frame.
            val labelAlpha by animateFloatAsState(
                targetValue = if (isExpanded) 1f else 0f,
                animationSpec = tween(
                    durationMillis = NuvioMotion.tokens.durations.fast,
                    easing = NuvioMotion.tokens.easings.standard
                ),
                label = "legacySidebarLabelAlpha"
            )

            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.height(topInset))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerHeight),
                    contentAlignment = Alignment.Center
                ) {
                    if (isExpanded) {
                        if (hasProfileHeader) {
                            var isProfileFocused by remember { mutableStateOf(false) }
                            val profileItemShape = NuvioTheme.shapes.navItem
                            val profileLeadingInset = NuvioTheme.spacing.lg + NuvioTheme.spacing.xxs
                            val profileAvatarSize = NuvioTheme.sizes.sidebar.leadingVisual
                            val profileLabelStart = 60.dp
                            val profileGapAfterAvatar =
                                (profileLabelStart - profileLeadingInset - profileAvatarSize).coerceAtLeast(NuvioTheme.spacing.none)
                            val profileBgColor = if (isProfileFocused) NuvioTheme.colors.FocusBackground else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .width(openDrawerItemWidth)
                                    .height(NuvioTheme.sizes.sidebar.railItemHeight)
                                    .background(color = profileBgColor, shape = profileItemShape)
                                    .onFocusChanged { isProfileFocused = it.isFocused }
                                    .clickable {
                                        onSwitchProfile()
                                        onClose()
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.width(profileLeadingInset))
                                ProfileAvatarCircle(
                                    name = activeProfileName,
                                    colorHex = activeProfileColorHex,
                                    size = profileAvatarSize,
                                    avatarImageUrl = activeProfileAvatarImageUrl,
                                    imageCrossfade = false
                                )
                                Spacer(modifier = Modifier.width(profileGapAfterAvatar))
                                Text(
                                    text = activeProfileName,
                                    color = if (isProfileFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Start,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            BrandWordmark(
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                    verticalArrangement = Arrangement.spacedBy(itemGap, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.Start
                ) {
                    drawerItems.forEach { item ->
                        key(item.route) {
                            LegacySidebarButton(
                                label = item.label,
                                iconRes = item.iconRes,
                                icon = item.icon,
                                selected = selectedDrawerRoute == item.route,
                                expanded = isExpanded,
                                itemHeight = itemHeight,
                                onClick = { onDrawerItemClick(item.route) },
                                labelAlpha = labelAlpha,
                                modifier = Modifier.focusRequester(
                                    drawerItemFocusRequesters.getValue(item.route)
                                )
                                    .width(openDrawerItemWidth)
                                    .offset(x = NuvioTheme.spacing.md)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LegacySidebarButton(
    label: String,
    iconRes: Int?,
    icon: ImageVector?,
    selected: Boolean,
    expanded: Boolean,
    itemHeight: Dp = NuvioTheme.sizes.sidebar.railItemHeight,
    labelAlpha: Float = 1f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val itemShape = NuvioTheme.shapes.navItem
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.FocusBackground
            expanded && selected -> NuvioTheme.colors.Secondary
            else -> Color.Transparent
        },
        label = "legacySidebarItemBackground"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.TextPrimary
            expanded && selected -> NuvioTheme.colors.OnSecondary
            else -> NuvioTheme.colors.TextSecondary
        },
        label = "legacySidebarItemContent"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.TextPrimary
            expanded && selected -> NuvioTheme.colors.OnSecondary
            selected -> NuvioTheme.colors.Secondary
            !expanded -> NuvioTheme.colors.TextTertiary
            else -> NuvioTheme.colors.TextSecondary
        },
        label = "legacySidebarItemIconTint"
    )
    val selectedCollapsedIconBrush = if (selected && !expanded) {
        NuvioTheme.palette.accentBrush()
    } else {
        null
    }
    val itemScale by animateFloatAsState(
        targetValue = if (isFocused && expanded) 1.1f else 1f,
        animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.fast, easing = NuvioMotion.tokens.easings.standard),
        label = "legacySidebarItemScale"
    )

    Card(
        onClick = onClick,
        modifier = modifier
            .height(itemHeight)
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
                transformOrigin = TransformOrigin.Center
            }
            .focusProperties { canFocus = expanded }
            .onFocusChanged { isFocused = it.hasFocus },
        colors = CardDefaults.colors(
            containerColor = backgroundColor,
            focusedContainerColor = backgroundColor,
        ),
        border = CardDefaults.border(
            border = androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(NuvioStrokes.tokens.thin, Color.Transparent),
                shape = itemShape
            )
        ),
        shape = CardDefaults.shape(shape = itemShape),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            DrawerItemIcon(
                iconRes = iconRes,
                icon = icon,
                tint = iconTint,
                brush = selectedCollapsedIconBrush,
                modifier = Modifier
                    .size(NuvioComponents.tokens.sidebar.iconSize)
                    .align(Alignment.CenterStart)
                    .offset(x = 13.dp)
            )
            if (labelAlpha > 0f) {
                AutoResizeText(
                    text = label,
                    color = contentColor,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 54.dp, end = 14.dp)
                        .graphicsLayer { alpha = labelAlpha }
                )
            }
        }
    }
}

@Composable
internal fun DrawerItemIcon(
    iconRes: Int?,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    tint: Color = androidx.tv.material3.LocalContentColor.current,
    brush: Brush? = null
) {
    val iconModifier = if (brush == null) {
        modifier
    } else {
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                }
            }
    }
    val iconTint = if (brush == null) tint else Color.White
    when {
        icon != null -> Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = iconModifier
        )

        iconRes != null -> Icon(
            painter = rememberRawSvgPainter(iconRes),
            contentDescription = null,
            tint = iconTint,
            modifier = iconModifier
        )
    }
}

@Composable
internal fun rememberRawSvgPainter(rawIconRes: Int): Painter {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val sizePx = with(density) { NuvioTheme.spacing.xl.roundToPx() }
    return rememberAsyncImagePainter(
        model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
            .data(rawIconRes)
            .size(sizePx)
            .build()
    )
}
