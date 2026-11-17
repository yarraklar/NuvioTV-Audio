package com.nuvio.tv.ui.sidebar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavHostController
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.SidebarFocusRecoveryEffect
import com.nuvio.tv.domain.model.SidebarTheme
import com.nuvio.tv.isBlockedContentKey
import com.nuvio.tv.navigateToDrawerRoute
import com.nuvio.tv.ui.navigation.NuvioNavHost
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberDrawerItemFocusRequesters
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

private val BlueprintTransitionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val THEME_ONE_OPEN_MS = 370
private const val THEME_ONE_CLOSE_MS = 250
private const val THEME_ONE_LABEL_OPEN_MS = 200
private const val THEME_ONE_LABEL_CLOSE_MS = 120
private const val THEME_ONE_SCRIM_ALPHA = 0.38f

@Composable
internal fun ThemedSidebarScaffold(
    sidebarTheme: SidebarTheme,
    longPressBackHeld: MutableState<Boolean>,
    navController: NavHostController,
    startDestination: String,
    currentRoute: String?,
    rootRoutes: Set<String>,
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    sidebarCollapsed: Boolean,
    sidebarBlurEnabled: Boolean,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    showProfileSelector: Boolean,
    onSwitchProfile: () -> Unit,
    onNavigate: (String) -> Unit,
    onExitApp: () -> Unit
) {
    val showSidebar = currentRoute in rootRoutes
    val drawerItemFocusRequesters = rememberDrawerItemFocusRequesters(drawerItems)
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val contentFocusRequester = remember { FocusRequester() }
    val sidebarHazeState = remember { HazeState() }

    var isExpanded by remember { mutableStateOf(false) }
    var pendingSidebarFocusRequest by remember { mutableStateOf(false) }
    var focusSettled by remember { mutableStateOf(true) }

    LaunchedEffect(currentRoute) {
        longPressBackHeld.value = false
        isExpanded = false
    }

    val openSidebar: () -> Unit = {
        focusSettled = false
        pendingSidebarFocusRequest = true
        isExpanded = true
    }

    val closeSidebar: () -> Unit = {
        pendingSidebarFocusRequest = false
        focusSettled = true
        // Transfer focus back to the restored content item BEFORE clearing isExpanded so Compose
        // does not drop focus to the topmost cached row on frame 0 when sidebar items disable focus.
        val landed = runCatching { contentFocusRequester.requestFocus() }.getOrDefault(false)
        if (!landed) {
            focusManager.moveFocus(if (isRtl) FocusDirection.Left else FocusDirection.Right)
        }
        isExpanded = false
    }

    BackHandler(enabled = showSidebar && !isExpanded) {
        openSidebar()
    }

    BackHandler(enabled = showSidebar && isExpanded) {
        if (longPressBackHeld.value) return@BackHandler
        onExitApp()
    }

    LaunchedEffect(isExpanded, selectedDrawerRoute, showSidebar, pendingSidebarFocusRequest) {
        if (!showSidebar || !pendingSidebarFocusRequest || !isExpanded) {
            return@LaunchedEffect
        }
        focusSettled = true
        val targetRoute = selectedDrawerRoute ?: drawerItems.firstOrNull()?.route ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        val requester = drawerItemFocusRequesters[targetRoute] ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        repeat(4) {
            withFrameNanos { }
            val focused = runCatching {
                requester.requestFocus()
                true
            }.getOrDefault(false)
            if (focused) {
                pendingSidebarFocusRequest = false
                return@LaunchedEffect
            }
        }
        pendingSidebarFocusRequest = false
    }

    SidebarFocusRecoveryEffect(
        drawerItems = drawerItems,
        selectedDrawerRoute = selectedDrawerRoute,
        drawerItemFocusRequesters = drawerItemFocusRequesters,
        sidebarOwnsFocus = showSidebar && isExpanded
    )

    val transition = updateTransition(
        targetState = showSidebar && isExpanded,
        label = "themedSidebarTransition"
    )
    val expandProgress by transition.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = if (targetState) THEME_ONE_OPEN_MS else THEME_ONE_CLOSE_MS,
                easing = BlueprintTransitionEasing
            )
        },
        label = "themedSidebarExpandProgress"
    ) { expanded ->
        if (expanded) 1f else 0f
    }
    val labelAlpha by transition.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = if (targetState) THEME_ONE_LABEL_OPEN_MS else THEME_ONE_LABEL_CLOSE_MS,
                easing = FastOutSlowInEasing
            )
        },
        label = "themedSidebarLabelAlpha"
    ) { expanded ->
        if (expanded) 1f else 0f
    }

    val railVisibility by animateFloatAsState(
        targetValue = if (showSidebar) 1f else 0f,
        animationSpec = tween(
            durationMillis = NuvioMotion.tokens.durations.medium,
            easing = BlueprintTransitionEasing
        ),
        label = "themedSidebarRailVisibility"
    )
    val collapsedContentPadding = when (sidebarTheme) {
        SidebarTheme.DEFAULT, SidebarTheme.THEME_1 -> ThemeOneCollapsedWidth
    }
    val contentStartPadding = if (!sidebarCollapsed) {
        collapsedContentPadding * railVisibility
    } else {
        NuvioTheme.spacing.none
    }
    val shouldApplySidebarHaze = (showSidebar || railVisibility > 0.005f) && sidebarBlurEnabled

    Box(modifier = Modifier.fillMaxSize()) {
        // Background content stays fixed (scale = 1f, translationX = 0f) when sidebar opens/closes.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (shouldApplySidebarHaze) Modifier.hazeSource(state = sidebarHazeState)
                    else Modifier
                )
                .padding(start = contentStartPadding)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.key == Key.Back) {
                        if (
                            keyEvent.type == KeyEventType.KeyDown &&
                            showSidebar &&
                            !isExpanded &&
                            keyEvent.nativeKeyEvent.isLongPress
                        ) {
                            if (!longPressBackHeld.value) {
                                longPressBackHeld.value = true
                                openSidebar()
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (longPressBackHeld.value) {
                            if (keyEvent.type == KeyEventType.KeyUp) longPressBackHeld.value = false
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (
                        isExpanded &&
                        expandProgress > 0.05f &&
                        (keyEvent.type == KeyEventType.KeyDown || keyEvent.type == KeyEventType.KeyUp) &&
                        isBlockedContentKey(keyEvent.key)
                    ) {
                        true
                    } else {
                        false
                    }
                }
                .onKeyEvent { keyEvent ->
                    val openKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                    if (
                        showSidebar &&
                        !isExpanded &&
                        keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == openKey
                    ) {
                        if (focusManager.moveFocus(if (isRtl) FocusDirection.Right else FocusDirection.Left)) {
                            true
                        } else {
                            openSidebar()
                            true
                        }
                    } else {
                        false
                    }
                }
        ) {
            CompositionLocalProvider(
                LocalSidebarExpanded provides isExpanded,
                LocalContentFocusRequester provides contentFocusRequester
            ) {
                NuvioNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    hideBuiltInHeaders = false
                )
            }
        }

        if (showSidebar && expandProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = THEME_ONE_SCRIM_ALPHA * expandProgress))
                    .pointerInput(isExpanded) {
                        if (isExpanded) {
                            detectTapGestures { closeSidebar() }
                        }
                    }
            )
        }

        if (showSidebar || (!sidebarCollapsed && railVisibility > 0.005f) || expandProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        if (!sidebarCollapsed && railVisibility < 0.999f) {
                            val railOffsetPx = collapsedContentPadding.toPx() * (1f - railVisibility)
                            translationX = if (isRtl) railOffsetPx else -railOffsetPx
                            alpha = railVisibility.coerceIn(0f, 1f)
                        }
                    }
            ) {
                when (sidebarTheme) {
                    SidebarTheme.THEME_1, SidebarTheme.DEFAULT -> SidebarThemeOnePanel(
                        drawerItems = drawerItems,
                        selectedDrawerRoute = selectedDrawerRoute,
                        isExpanded = showSidebar && isExpanded,
                        expandProgress = expandProgress,
                        labelAlpha = labelAlpha,
                        sidebarCollapsed = sidebarCollapsed,
                        blurEnabled = sidebarBlurEnabled,
                        hazeState = sidebarHazeState,
                        focusSettled = focusSettled,
                        drawerItemFocusRequesters = drawerItemFocusRequesters,
                        activeProfileName = activeProfileName,
                        activeProfileColorHex = activeProfileColorHex,
                        activeProfileAvatarImageUrl = activeProfileAvatarImageUrl,
                        isRtl = isRtl,
                        onExpand = openSidebar,
                        onClose = closeSidebar,
                        onProfileClick = {
                            if (showProfileSelector) {
                                onSwitchProfile()
                                closeSidebar()
                            } else {
                                isExpanded = false
                                navController.navigate(Screen.ManageProfiles.route)
                            }
                        },
                        onDrawerItemClick = { targetRoute ->
                            keyboardController?.hide()
                            onNavigate(targetRoute)
                            navigateToDrawerRoute(
                                navController = navController,
                                currentRoute = currentRoute,
                                targetRoute = targetRoute
                            )
                            if (currentRoute == targetRoute) {
                                closeSidebar()
                            } else {
                                isExpanded = false
                            }
                        }
                    )
                }
            }
        }
    }
}
