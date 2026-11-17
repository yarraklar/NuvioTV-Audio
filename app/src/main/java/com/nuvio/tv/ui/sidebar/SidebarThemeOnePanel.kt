package com.nuvio.tv.ui.sidebar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.DrawerItemIcon
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

internal val ThemeOneCollapsedWidth = 74.dp
internal val ThemeOneExpandedWidth = 220.dp
private val ThemeOneExpandedInset = 16.dp
private val ThemeOneExpandedCorner = 22.dp

private enum class ThemeOneFocusZone { NONE, SEARCH, MIDDLE, PROFILE, SETTINGS }

@Composable
internal fun SidebarThemeOnePanel(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    isExpanded: Boolean,
    expandProgress: Float,
    labelAlpha: Float,
    sidebarCollapsed: Boolean,
    blurEnabled: Boolean,
    hazeState: HazeState,
    focusSettled: Boolean,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    isRtl: Boolean,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    onProfileClick: () -> Unit,
    onDrawerItemClick: (String) -> Unit
) {
    if (sidebarCollapsed && !isExpanded && expandProgress <= 0.005f) return

    val collapsedWidth = if (sidebarCollapsed) 0.dp else ThemeOneCollapsedWidth
    val panelWidth = lerp(collapsedWidth, ThemeOneExpandedWidth, expandProgress)
    val contentWidth = lerp(ThemeOneCollapsedWidth, ThemeOneExpandedWidth, expandProgress)
    val panelInset = lerp(0.dp, ThemeOneExpandedInset, expandProgress)
    val panelShape = RoundedCornerShape(lerp(0.dp, ThemeOneExpandedCorner, expandProgress))

    val isAmoled = NuvioTheme.colors.Background == Color.Black
    val railBg = NuvioTheme.colors.Background
    val floatBase = if (isAmoled) Color.Black else Color(0xFF141822)
    val floatAlpha = when {
        blurEnabled && isAmoled -> 0.78f
        blurEnabled -> 0.72f
        else -> 0.97f
    }
    val panelBg = lerpColor(railBg, floatBase.copy(alpha = floatAlpha), expandProgress)
    val showPanelBlur = blurEnabled && expandProgress > 0.05f

    val searchItem = remember(drawerItems) {
        drawerItems.firstOrNull { it.route == Screen.Search.route }
    }
    val settingsItem = remember(drawerItems) {
        drawerItems.firstOrNull { it.route == Screen.Settings.route }
    }
    val middleItems = remember(drawerItems) {
        drawerItems.filter { it.route != Screen.Search.route && it.route != Screen.Settings.route }
    }
    val hasProfile = activeProfileName.isNotEmpty()
    val profileFocusRequester = remember { FocusRequester() }

    var focusZone by remember { mutableStateOf(ThemeOneFocusZone.NONE) }
    var focusedMiddleIndex by remember { mutableIntStateOf(-1) }

    val focusRoute: (String?) -> Boolean = { route ->
        val req = route?.let { drawerItemFocusRequesters[it] }
        if (req != null) {
            runCatching { req.requestFocus() }.isSuccess
        } else {
            false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .padding(start = panelInset, top = panelInset, bottom = panelInset)
    ) {
        Box(
            modifier = Modifier
                .width(panelWidth)
                .fillMaxHeight()
                .clip(panelShape)
                .then(
                    if (showPanelBlur) {
                        Modifier.hazeEffect(state = hazeState) {
                            blurRadius = 34.dp * expandProgress
                            noiseFactor = 0.08f * expandProgress
                            inputScale = HazeInputScale.Fixed(0.5f)
                        }
                    } else {
                        Modifier
                    }
                )
                .background(panelBg, panelShape)
                .then(
                    if (expandProgress > 0.01f) {
                        Modifier.border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.18f * expandProgress),
                            shape = panelShape
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .width(contentWidth)
                    .fillMaxHeight()
                    .pointerInput(isExpanded) {
                        if (!isExpanded) {
                            detectTapGestures { onExpand() }
                        }
                    }
                    .padding(start = 11.dp, end = 11.dp, top = 20.dp, bottom = 18.dp)
                    .selectableGroup()
                    .onPreviewKeyEvent { keyEvent ->
                        if (!isExpanded || keyEvent.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        val closeKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                        val stayInsideKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                        when (keyEvent.key) {
                            Key.DirectionUp -> {
                                when (focusZone) {
                                    ThemeOneFocusZone.SEARCH -> true
                                    ThemeOneFocusZone.MIDDLE -> {
                                        if (focusedMiddleIndex > 0) {
                                            focusRoute(middleItems[focusedMiddleIndex - 1].route)
                                        } else if (searchItem != null) {
                                            focusRoute(searchItem.route)
                                        }
                                        true
                                    }
                                    ThemeOneFocusZone.PROFILE, ThemeOneFocusZone.SETTINGS -> {
                                        val target = middleItems.lastOrNull()?.route ?: searchItem?.route
                                        focusRoute(target)
                                        true
                                    }
                                    ThemeOneFocusZone.NONE -> false
                                }
                            }
                            Key.DirectionDown -> {
                                when (focusZone) {
                                    ThemeOneFocusZone.SEARCH -> {
                                        val firstMiddle = middleItems.firstOrNull()?.route
                                        if (firstMiddle != null) {
                                            focusRoute(firstMiddle)
                                        } else if (hasProfile) {
                                            runCatching { profileFocusRequester.requestFocus() }
                                        } else {
                                            focusRoute(settingsItem?.route)
                                        }
                                        true
                                    }
                                    ThemeOneFocusZone.MIDDLE -> {
                                        if (focusedMiddleIndex in 0 until middleItems.lastIndex) {
                                            focusRoute(middleItems[focusedMiddleIndex + 1].route)
                                        } else if (hasProfile) {
                                            runCatching { profileFocusRequester.requestFocus() }
                                        } else if (settingsItem != null) {
                                            focusRoute(settingsItem.route)
                                        }
                                        true
                                    }
                                    ThemeOneFocusZone.PROFILE, ThemeOneFocusZone.SETTINGS -> true
                                    ThemeOneFocusZone.NONE -> false
                                }
                            }
                            closeKey -> {
                                if (focusZone == ThemeOneFocusZone.PROFILE && settingsItem != null) {
                                    focusRoute(settingsItem.route)
                                } else {
                                    onClose()
                                }
                                true
                            }
                            stayInsideKey -> {
                                if (focusZone == ThemeOneFocusZone.SETTINGS && hasProfile) {
                                    runCatching { profileFocusRequester.requestFocus() }
                                }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                if (searchItem != null) {
                    val searchSelected = selectedDrawerRoute == searchItem.route
                    ThemeOneSearchPill(
                        item = searchItem,
                        selected = searchSelected,
                        expanded = isExpanded,
                        expandProgress = expandProgress,
                        labelAlpha = labelAlpha,
                        focusSettled = focusSettled,
                        modifier = Modifier.focusRequester(
                            drawerItemFocusRequesters.getValue(searchItem.route)
                        ),
                        onFocused = {
                            focusZone = ThemeOneFocusZone.SEARCH
                            focusedMiddleIndex = -1
                        },
                        onClick = {
                            if (!isExpanded) onExpand() else onDrawerItemClick(searchItem.route)
                        }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = lerp(2.dp, 4.dp, expandProgress))
                            .padding(top = 14.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val itemGap = 8.dp
                    val rowCount = middleItems.size.coerceAtLeast(1)
                    val budgetPerRow = (maxHeight - itemGap * (rowCount - 1)) / rowCount
                    val rowHeight = budgetPerRow.coerceIn(36.dp, 46.dp)

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(itemGap, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.Start
                    ) {
                        middleItems.forEachIndexed { index, item ->
                            key(item.route) {
                                val isSelected = selectedDrawerRoute == item.route
                                ThemeOneBrowseRow(
                                    item = item,
                                    selected = isSelected,
                                    expanded = isExpanded,
                                    expandProgress = expandProgress,
                                    labelAlpha = labelAlpha,
                                    focusSettled = focusSettled,
                                    rowHeight = rowHeight,
                                    modifier = Modifier.focusRequester(
                                        drawerItemFocusRequesters.getValue(item.route)
                                    ),
                                    onFocused = {
                                        focusZone = ThemeOneFocusZone.MIDDLE
                                        focusedMiddleIndex = index
                                    },
                                    onClick = {
                                        if (!isExpanded) onExpand() else onDrawerItemClick(item.route)
                                    }
                                )
                            }
                        }
                    }
                }

                if (hasProfile || settingsItem != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = lerp(2.dp, 4.dp, expandProgress))
                            .padding(bottom = 14.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )

                    val footHeight = if (hasProfile) {
                        lerp(94.dp, 44.dp, expandProgress)
                    } else {
                        lerp(56.dp, 44.dp, expandProgress)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(footHeight)
                    ) {
                        if (hasProfile) {
                            val profileStartOffset = lerp(0.dp, 3.dp, expandProgress)
                            ThemeOneProfileChip(
                                name = activeProfileName,
                                colorHex = activeProfileColorHex,
                                avatarImageUrl = activeProfileAvatarImageUrl,
                                expanded = isExpanded,
                                expandProgress = expandProgress,
                                labelAlpha = labelAlpha,
                                focusSettled = focusSettled,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = profileStartOffset)
                                    .focusRequester(profileFocusRequester),
                                onFocused = {
                                    focusZone = ThemeOneFocusZone.PROFILE
                                    focusedMiddleIndex = -1
                                },
                                onClick = {
                                    if (!isExpanded) {
                                        onExpand()
                                    } else {
                                        onProfileClick()
                                    }
                                }
                            )
                        }

                        if (settingsItem != null) {
                            val startOffset = lerp(4.dp, if (hasProfile) 151.dp else 77.dp, expandProgress)
                            val bottomOffset = lerp(if (hasProfile) 50.dp else 12.dp, 0.dp, expandProgress)
                            val settingsSelected = selectedDrawerRoute == settingsItem.route
                            ThemeOneSettingsButton(
                                item = settingsItem,
                                selected = settingsSelected,
                                expanded = isExpanded,
                                focusSettled = focusSettled,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset(x = startOffset, y = -bottomOffset)
                                    .focusRequester(
                                        drawerItemFocusRequesters.getValue(settingsItem.route)
                                    ),
                                onFocused = {
                                    focusZone = ThemeOneFocusZone.SETTINGS
                                    focusedMiddleIndex = -1
                                },
                                onClick = {
                                    if (!isExpanded) onExpand() else onDrawerItemClick(settingsItem.route)
                                }
                            )
                        }
                    }
                }
            }

            if (expandProgress < 0.99f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.08f * (1f - expandProgress)))
                )
            }
        }
    }
}

@Composable
private fun ThemeOneSelectableSurface(
    shape: Shape,
    restingBackground: Color,
    restingBorderColor: Color,
    restingBorderWidth: Dp,
    selected: Boolean,
    expanded: Boolean,
    focusSettled: Boolean,
    role: Role,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focusAlpha: Float) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    var isFocused by remember { mutableStateOf(false) }
    val canFocus = expanded && (focusSettled || selected)
    val showFocused = expanded && isFocused
    val focusAlpha by animateFloatAsState(
        targetValue = if (showFocused) 1f else 0f,
        animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.fast),
        label = "themeOneFocusAlpha"
    )
    val scale = lerp(1f, 1.02f, focusAlpha)
    val fadingRestAlpha = 1f - focusAlpha

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            }
            .clip(shape)
            .then(
                if (restingBackground.alpha > 0.001f && fadingRestAlpha > 0.001f) {
                    Modifier.background(
                        color = restingBackground.copy(alpha = restingBackground.alpha * fadingRestAlpha),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (focusAlpha > 0.001f) {
                    Modifier.background(
                        color = NuvioTheme.colors.FocusBackground.copy(alpha = focusAlpha),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (restingBorderWidth > 0.dp && restingBorderColor.alpha > 0.001f && fadingRestAlpha > 0.001f) {
                    Modifier.border(
                        width = restingBorderWidth,
                        color = restingBorderColor.copy(alpha = restingBorderColor.alpha * fadingRestAlpha),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (focusAlpha > 0.001f) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = NuvioTheme.colors.FocusRing.copy(alpha = focusAlpha),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .semantics {
                this.contentDescription = contentDescription
                if (role == Role.Tab) this.selected = selected
            }
            .focusProperties { this.canFocus = canFocus }
            .onFocusChanged {
                isFocused = it.hasFocus
                if (it.hasFocus) onFocused()
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = role,
                onClick = onClick
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        content(focusAlpha)
    }
}

@Composable
private fun ThemeOneSearchPill(
    item: DrawerItem,
    selected: Boolean,
    expanded: Boolean,
    expandProgress: Float,
    labelAlpha: Float,
    focusSettled: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(lerp(15.dp, 23.dp, expandProgress))
    val width = lerp(46.dp, 192.dp, expandProgress)
    val startOffset = 3.dp

    val restingBackground = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.20f)
    } else {
        Color.White.copy(alpha = 0.065f)
    }
    val restingBorderColor = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.45f)
    } else {
        Color.White.copy(alpha = 0.11f)
    }
    val restingIconTint = if (selected) NuvioTheme.colors.FocusRing else Color(0xFFD1D5DB)
    val restingTextColor = if (selected) Color.White else Color(0xFFE5E7EB)

    ThemeOneSelectableSurface(
        shape = shape,
        restingBackground = restingBackground,
        restingBorderColor = restingBorderColor,
        restingBorderWidth = 1.dp,
        selected = selected,
        expanded = expanded,
        focusSettled = focusSettled,
        role = Role.Tab,
        contentDescription = item.label,
        modifier = modifier
            .offset(x = startOffset)
            .width(width)
            .height(46.dp),
        onFocused = onFocused,
        onClick = onClick
    ) { focusAlpha ->
        val iconTint = lerpColor(restingIconTint, Color.White, focusAlpha)
        val textColor = lerpColor(restingTextColor, Color.White, focusAlpha)
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(lerp(46.dp, 48.dp, expandProgress))
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                DrawerItemIcon(
                    iconRes = item.iconRes,
                    icon = item.icon,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            if (labelAlpha > 0.01f) {
                Text(
                    text = item.label,
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (expandProgress > 0.9f) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                        .graphicsLayer { alpha = labelAlpha }
                )
            }
        }
    }
}

@Composable
private fun ThemeOneBrowseRow(
    item: DrawerItem,
    selected: Boolean,
    expanded: Boolean,
    expandProgress: Float,
    labelAlpha: Float,
    focusSettled: Boolean,
    rowHeight: Dp,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)

    val restingBackground = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.16f)
    } else {
        Color.Transparent
    }
    val restingBorderColor = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.34f)
    } else {
        Color.Transparent
    }
    val restingIconTint = if (selected) NuvioTheme.colors.FocusRing else Color(0xFF9EA5B3)
    val restingTextColor = if (selected) Color.White else Color(0xFFB8BDC7)

    ThemeOneSelectableSurface(
        shape = shape,
        restingBackground = restingBackground,
        restingBorderColor = restingBorderColor,
        restingBorderWidth = 1.dp,
        selected = selected,
        expanded = expanded,
        focusSettled = focusSettled,
        role = Role.Tab,
        contentDescription = item.label,
        modifier = modifier
            .padding(horizontal = lerp(0.dp, 3.dp, expandProgress))
            .fillMaxWidth()
            .height(rowHeight),
        onFocused = onFocused,
        onClick = onClick
    ) { focusAlpha ->
        val iconTint = lerpColor(restingIconTint, Color.White, focusAlpha)
        val textColor = lerpColor(restingTextColor, Color.White, focusAlpha)
        val barColor = lerpColor(NuvioTheme.colors.Secondary, NuvioTheme.colors.FocusRing, focusAlpha)

        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .width(3.dp)
                    .height((rowHeight - 20.dp).coerceAtLeast(16.dp))
                    .background(
                        color = barColor,
                        shape = CircleShape
                    )
            )
        }
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(lerp(52.dp, 48.dp, expandProgress))
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                DrawerItemIcon(
                    iconRes = item.iconRes,
                    icon = item.icon,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            if (labelAlpha > 0.01f) {
                Text(
                    text = item.label,
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (expandProgress > 0.9f) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                        .graphicsLayer { alpha = labelAlpha }
                )
            }
        }
    }
}

@Composable
private fun ThemeOneProfileChip(
    name: String,
    colorHex: String,
    avatarImageUrl: String?,
    expanded: Boolean,
    expandProgress: Float,
    labelAlpha: Float,
    focusSettled: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val width = lerp(52.dp, 140.dp, expandProgress)

    ThemeOneSelectableSurface(
        shape = CircleShape,
        restingBackground = Color.White.copy(alpha = 0.055f * expandProgress),
        restingBorderColor = Color.White.copy(alpha = 0.10f * expandProgress),
        restingBorderWidth = 1.dp,
        selected = false,
        expanded = expanded,
        focusSettled = focusSettled,
        role = Role.Button,
        contentDescription = name,
        modifier = modifier
            .width(width)
            .height(44.dp),
        onFocused = onFocused,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(lerp(52.dp, 46.dp, expandProgress))
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                ProfileAvatarCircle(
                    name = name,
                    colorHex = colorHex,
                    size = 32.dp,
                    avatarImageUrl = avatarImageUrl,
                    imageCrossfade = false
                )
            }
            if (labelAlpha > 0.01f) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                        .graphicsLayer { alpha = labelAlpha }
                ) {
                    Text(
                        text = name,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.sidebar_profile_subtitle),
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeOneSettingsButton(
    item: DrawerItem,
    selected: Boolean,
    expanded: Boolean,
    focusSettled: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)

    val restingBackground = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.20f)
    } else {
        Color.White.copy(alpha = 0.06f)
    }
    val restingBorderColor = if (selected) {
        NuvioTheme.colors.Secondary.copy(alpha = 0.45f)
    } else {
        Color.White.copy(alpha = 0.10f)
    }
    val restingIconTint = if (selected) NuvioTheme.colors.FocusRing else Color(0xFFC4C9D4)

    ThemeOneSelectableSurface(
        shape = shape,
        restingBackground = restingBackground,
        restingBorderColor = restingBorderColor,
        restingBorderWidth = 1.dp,
        selected = selected,
        expanded = expanded,
        focusSettled = focusSettled,
        role = Role.Tab,
        contentDescription = item.label,
        modifier = modifier.size(44.dp),
        onFocused = onFocused,
        onClick = onClick
    ) { focusAlpha ->
        val iconTint = lerpColor(restingIconTint, Color.White, focusAlpha)
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            DrawerItemIcon(
                iconRes = item.iconRes,
                icon = item.icon,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
