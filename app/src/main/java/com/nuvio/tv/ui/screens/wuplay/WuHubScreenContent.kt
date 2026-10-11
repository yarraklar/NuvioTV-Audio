package com.nuvio.tv.ui.screens.wuplay

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalSidebarExpanded
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.MonochromePosterPlaceholder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BgColor = Color(0xFF0F0F10)
private val CardBgColor = Color(0xFF232326)
private val AccentColor = Color(0xFFD95F6A)
private val FocusMutedColor = Color(0xFF3A3A3C)
private val FocusStrongColor = Color(0xFF4C4C4E)
private val ChipInactiveBg = Color(0xFF1A1A1C)
private val TextPrimaryColor = Color(0xFFE8E8E8)
private val TextMutedColor = Color(0xFFA8A8A8)

private enum class FocusedSection {
    GENRES, CATALOGS, GRID, FILTERS
}

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun WuHubScreenContent(
    title: String,
    showBuiltInHeader: Boolean,
    uiState: WuHubUiState,
    onSelectCategory: (Int) -> Unit,
    onSelectFilter: (String) -> Unit,
    onSelectCatalog: (Int) -> Unit,
    onRetry: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()

    var isCollapsed by rememberSaveable { mutableStateOf(false) }
    var focusedSection by remember { mutableStateOf(FocusedSection.GENRES) }

    var lastFocusedGenreIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedCatalogIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedGridIndex by rememberSaveable { mutableIntStateOf(0) }

    val genreListState = rememberLazyListState()
    val catalogListState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val genreFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val catalogFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val gridFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }

    val filterMoviesRequester = remember { FocusRequester() }
    val filterShowsRequester = remember { FocusRequester() }
    val filterAllRequester = remember { FocusRequester() }
    val filterSettingsRequester = remember { FocusRequester() }

    fun getGenreRequester(index: Int): FocusRequester =
        genreFocusRequesters.getOrPut(index) { FocusRequester() }

    fun getCatalogRequester(index: Int): FocusRequester =
        catalogFocusRequesters.getOrPut(index) { FocusRequester() }

    fun getGridRequester(index: Int): FocusRequester =
        gridFocusRequesters.getOrPut(index) { FocusRequester() }

    val context = LocalContext.current
    var transitionMode by rememberSaveable {
        mutableStateOf(WuPreferences.getTransitionMode(context))
    }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Delayed column switch for classic mode
    var delayedClassicColumns by remember { mutableIntStateOf(4) }
    LaunchedEffect(isCollapsed) {
        if (isCollapsed) {
            delay(270)
            delayedClassicColumns = 5
        } else {
            delayedClassicColumns = 4
        }
    }

    val gridColumns = when (transitionMode) {
        WuGridTransitionMode.OVERLAY -> 5
        WuGridTransitionMode.FIXED_5_COLUMNS -> 5
        WuGridTransitionMode.FADE_THROUGH,
        WuGridTransitionMode.SNAP_TO_TOP -> if (isCollapsed) 5 else 4
        WuGridTransitionMode.CLASSIC -> delayedClassicColumns
    }

    // Hile 3 (Dissolve/Fade): animates grid alpha when collapsing/expanding
    var gridFadeAlpha by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(isCollapsed, transitionMode) {
        if (transitionMode == WuGridTransitionMode.FADE_THROUGH) {
            gridFadeAlpha = 0.15f
            delay(130)
            gridFadeAlpha = 1f
        } else {
            gridFadeAlpha = 1f
        }
    }
    val animatedGridAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = gridFadeAlpha,
        animationSpec = tween(durationMillis = 140),
        label = "gridFadeAlpha"
    )

    // Hile 4 (Snap to Top): gently resets grid scroll to 0 when returning to Genres
    LaunchedEffect(focusedSection, transitionMode) {
        if (transitionMode == WuGridTransitionMode.SNAP_TO_TOP && focusedSection == FocusedSection.GENRES) {
            try { gridState.scrollToItem(0) } catch (_: Exception) {}
        }
    }

    // Strict synchronization of isCollapsed with focusedSection
    LaunchedEffect(focusedSection) {
        when (focusedSection) {
            FocusedSection.GENRES -> {
                if (isCollapsed) isCollapsed = false
            }
            FocusedSection.CATALOGS, FocusedSection.GRID -> {
                if (!isCollapsed) isCollapsed = true
            }
            FocusedSection.FILTERS -> {}
        }
    }

    // Smart focus helper that does not force redundant scrolling
    fun requestListFocusSmart(
        state: LazyListState,
        requester: FocusRequester?,
        targetIndex: Int
    ) {
        if (requester == null) return
        val isVisible = state.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
        if (isVisible) {
            try {
                requester.requestFocus()
            } catch (_: Exception) {}
        } else {
            coroutineScope.launch {
                state.animateScrollToItem(targetIndex)
                delay(30)
                try {
                    requester.requestFocus()
                } catch (_: Exception) {}
            }
        }
    }

    fun requestGridFocusSmart(
        state: LazyGridState,
        requester: FocusRequester?,
        targetIndex: Int
    ) {
        if (requester == null) return
        val isVisible = state.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
        if (isVisible) {
            try {
                requester.requestFocus()
            } catch (_: Exception) {}
        } else {
            coroutineScope.launch {
                state.animateScrollToItem(targetIndex)
                delay(30)
                try {
                    requester.requestFocus()
                } catch (_: Exception) {}
            }
        }
    }

    // Initial focus request on first genre (Action)
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.categories) {
        if (!initialFocusDone && uiState.categories.isNotEmpty()) {
            delay(120)
            try {
                getGenreRequester(0).requestFocus()
                initialFocusDone = true
            } catch (_: Exception) {}
        }
    }

    // Back handling on TV remote: Grid -> Catalogs -> Genres
    BackHandler(enabled = isCollapsed || focusedSection == FocusedSection.GRID) {
        if (focusedSection == FocusedSection.GRID) {
            focusedSection = FocusedSection.CATALOGS
            val target = lastFocusedCatalogIndex.coerceIn(
                0,
                (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
            )
            requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
        } else if (isCollapsed) {
            focusedSection = FocusedSection.GENRES
            isCollapsed = false
            val target = lastFocusedGenreIndex.coerceIn(
                0,
                (uiState.categories.size - 1).coerceAtLeast(0)
            )
            coroutineScope.launch {
                delay(35)
                requestListFocusSmart(genreListState, getGenreRequester(target), target)
            }
        }
    }

    val isSidebarExpanded = LocalSidebarExpanded.current
    val contentFocusRequester = LocalContentFocusRequester.current

    // Restore focus to Genre (or active section) when returning from the left navigation drawer
    LaunchedEffect(isSidebarExpanded) {
        if (!isSidebarExpanded) {
            delay(40)
            if (!isCollapsed) {
                val target = lastFocusedGenreIndex.coerceIn(
                    0,
                    (uiState.categories.size - 1).coerceAtLeast(0)
                )
                requestListFocusSmart(genreListState, getGenreRequester(target), target)
            } else {
                when (focusedSection) {
                    FocusedSection.GRID -> {
                        val target = lastFocusedGridIndex.coerceIn(0, (uiState.items.size - 1).coerceAtLeast(0))
                        requestGridFocusSmart(gridState, getGridRequester(target), target)
                    }
                    else -> {
                        val target = lastFocusedCatalogIndex.coerceIn(0, (uiState.visibleCatalogs.size - 1).coerceAtLeast(0))
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(contentFocusRequester)
            .focusRestorer {
                if (!isCollapsed) {
                    val target = lastFocusedGenreIndex.coerceIn(
                        0,
                        (uiState.categories.size - 1).coerceAtLeast(0)
                    )
                    getGenreRequester(target)
                } else {
                    when (focusedSection) {
                        FocusedSection.GRID -> {
                            val target = lastFocusedGridIndex.coerceIn(0, (uiState.items.size - 1).coerceAtLeast(0))
                            getGridRequester(target)
                        }
                        else -> {
                            val target = lastFocusedCatalogIndex.coerceIn(0, (uiState.visibleCatalogs.size - 1).coerceAtLeast(0))
                            getCatalogRequester(target)
                        }
                    }
                }
            }
            .background(BgColor)
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Genre column title (smoothly collapses with column 1)
            AnimatedVisibility(
                visible = !isCollapsed,
                enter = slideInHorizontally(
                    initialOffsetX = { -it },
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) + expandHorizontally(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(140)),
                exit = slideOutHorizontally(
                    targetOffsetX = { -it },
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) + shrinkHorizontally(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(140))
            ) {
                Box(
                    modifier = Modifier.width(150.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimaryColor
                    )
                }
            }

            // Media Filter Chips: Movies, Shows, All, Tune
            // canFocus = (focusedSection == FocusedSection.FILTERS) guarantees that focus NEVER
            // leaks into filter chips from the drawer or 2D navigation!
            Row(
                modifier = Modifier.focusProperties {
                    canFocus = (focusedSection == FocusedSection.FILTERS)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WuFilterChip(
                    text = stringResource(R.string.wu_filter_movies),
                    selected = uiState.mediaFilter == "movie",
                    focusRequester = filterMoviesRequester,
                    onClick = { onSelectFilter("movie") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    },
                    onNavigateLeft = {
                        if (!isCollapsed) {
                            focusedSection = FocusedSection.GENRES
                            val target = lastFocusedGenreIndex.coerceIn(
                                0,
                                (uiState.categories.size - 1).coerceAtLeast(0)
                            )
                            requestListFocusSmart(genreListState, getGenreRequester(target), target)
                        }
                    }
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_shows),
                    selected = uiState.mediaFilter == "series",
                    focusRequester = filterShowsRequester,
                    onClick = { onSelectFilter("series") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    }
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_all),
                    selected = uiState.mediaFilter == "all",
                    focusRequester = filterAllRequester,
                    onClick = { onSelectFilter("all") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    }
                )

                WuTuneButton(
                    focusRequester = filterSettingsRequester,
                    onClick = { showSettingsDialog = true },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    }
                )
            }

            Spacer(modifier = Modifier.width(26.dp))

            // Breadcrumbs: Popular | Action
            val currentCatalogName = uiState.visibleCatalogs.getOrNull(uiState.selectedCatalogIndex)?.name.orEmpty()
            val currentGenreName = uiState.categories.getOrNull(uiState.selectedCategoryIndex)?.name.orEmpty()

            if (currentCatalogName.isNotBlank() || currentGenreName.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = currentCatalogName,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimaryColor
                    )
                    if (currentCatalogName.isNotBlank() && currentGenreName.isNotBlank()) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(AccentColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = currentGenreName,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = TextMutedColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Column Renderers
        @Composable
        fun RenderGenresColumn(colModifier: Modifier = Modifier) {
            LazyColumn(
                state = genreListState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                modifier = colModifier
                    .width(150.dp)
                    .fillMaxHeight()
            ) {
                itemsIndexed(
                    items = uiState.categories,
                    key = { _, cat -> cat.slug }
                ) { index, genre ->
                    val isSelected = index == uiState.selectedCategoryIndex
                    val isColumnFocused = focusedSection == FocusedSection.GENRES
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = genre.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused,
                        isColumnActive = isColumnFocused,
                        activeColor = AccentColor,
                        inactiveColor = AccentColor.copy(alpha = 0.35f),
                        focusRequester = getGenreRequester(index),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused) {
                                focusedSection = FocusedSection.GENRES
                                lastFocusedGenreIndex = index
                                // When genre actually changes, reset catalog index to 0 (Popular)
                                if (index != uiState.selectedCategoryIndex) {
                                    lastFocusedCatalogIndex = 0
                                    lastFocusedGridIndex = 0
                                    coroutineScope.launch {
                                        try { catalogListState.scrollToItem(0) } catch (_: Exception) {}
                                        try { gridState.scrollToItem(0) } catch (_: Exception) {}
                                    }
                                    onSelectCategory(index)
                                }
                            }
                        },
                        onPreviewKeyEvent = { event ->
                            if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (event.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        // Collapse genre column and move to catalog column
                                        focusedSection = FocusedSection.CATALOGS
                                        isCollapsed = true
                                        val target = lastFocusedCatalogIndex.coerceIn(
                                            0,
                                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                                        )
                                        coroutineScope.launch {
                                            delay(30)
                                            requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                                        }
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> false
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> if (index == 0) true else false
                                    else -> false
                                }
                            } else false
                        }
                    )
                }
            }
        }

        @Composable
        fun RenderCatalogsColumn(colModifier: Modifier = Modifier) {
            LazyColumn(
                state = catalogListState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(end = 16.dp, bottom = 24.dp),
                modifier = colModifier
                    .width(150.dp)
                    .fillMaxHeight()
            ) {
                itemsIndexed(
                    items = uiState.visibleCatalogs,
                    key = { _, cat -> "${cat.id}_${cat.sourceId}" }
                ) { index, catalog ->
                    val isSelected = index == uiState.selectedCatalogIndex
                    val isColumnFocused = focusedSection == FocusedSection.CATALOGS
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = catalog.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused,
                        isColumnActive = isColumnFocused,
                        activeColor = AccentColor,
                        inactiveColor = FocusMutedColor,
                        focusRequester = getCatalogRequester(index),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused) {
                                focusedSection = FocusedSection.CATALOGS
                                lastFocusedCatalogIndex = index
                                if (index != uiState.selectedCatalogIndex) {
                                    onSelectCatalog(index)
                                }
                            }
                        },
                        onPreviewKeyEvent = { event ->
                            if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (event.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                        // Expand genres column and smoothly focus on first press!
                                        focusedSection = FocusedSection.GENRES
                                        isCollapsed = false
                                        val target = lastFocusedGenreIndex.coerceIn(
                                            0,
                                            (uiState.categories.size - 1).coerceAtLeast(0)
                                        )
                                        coroutineScope.launch {
                                            delay(35)
                                            requestListFocusSmart(genreListState, getGenreRequester(target), target)
                                        }
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        // Move into poster grid without jumping
                                        if (uiState.items.isNotEmpty()) {
                                            focusedSection = FocusedSection.GRID
                                            val target = lastFocusedGridIndex.coerceIn(0, uiState.items.lastIndex)
                                            requestGridFocusSmart(gridState, getGridRequester(target), target)
                                            true
                                        } else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        // ONLY jump to filter buttons if consciously pressing UP from index 0!
                                        if (index == 0) {
                                            focusedSection = FocusedSection.FILTERS
                                            coroutineScope.launch {
                                                delay(30)
                                                val chip = when (uiState.mediaFilter) {
                                                    "movie" -> filterMoviesRequester
                                                    "series" -> filterShowsRequester
                                                    else -> filterAllRequester
                                                }
                                                try { chip.requestFocus() } catch (_: Exception) {}
                                            }
                                            true
                                        } else false
                                    }
                                    else -> false
                                }
                            } else false
                        }
                    )
                }
            }
        }

        @Composable
        fun RenderGridContent(numCols: Int, gridModifier: Modifier = Modifier) {
            Box(modifier = gridModifier.fillMaxSize()) {
                when {
                    // Only show LoadingIndicator if items list is totally empty (cold start)
                    uiState.items.isEmpty() && (uiState.isLoadingCategories || uiState.isLoadingScreen || uiState.isLoadingItems) -> {
                        LoadingIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    uiState.error != null && uiState.items.isEmpty() -> {
                        ErrorState(
                            message = uiState.error,
                            onRetry = onRetry,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    uiState.items.isEmpty() -> {
                        EmptyScreenState(
                            title = stringResource(R.string.wu_empty_items),
                            icon = Icons.Default.Search,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(numCols),
                            state = gridState,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            // 18dp top padding ensures scaled cards never overflow into the top bar
                            contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = uiState.items,
                                key = { _, item -> "${item.id}_${item.apiType}" }
                            ) { index, item ->
                                WuPosterCard(
                                    item = item,
                                    focusRequester = getGridRequester(index),
                                    onFocused = {
                                        focusedSection = FocusedSection.GRID
                                        lastFocusedGridIndex = index
                                    },
                                    onClick = {
                                        onNavigateToDetail(item.id, item.apiType, "")
                                    },
                                    onPreviewKeyEvent = { event ->
                                        if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                            when (event.nativeKeyEvent.keyCode) {
                                                // STRICT COLUMN NAVIGATION: Moving down always stays in the exact same column!
                                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    val nextRowIndex = index + numCols
                                                    if (nextRowIndex in uiState.items.indices) {
                                                        requestGridFocusSmart(
                                                            gridState,
                                                            getGridRequester(nextRowIndex),
                                                            nextRowIndex
                                                        )
                                                        true
                                                    } else {
                                                        true
                                                    }
                                                }
                                                // STRICT COLUMN NAVIGATION: Moving up always stays in the exact same column!
                                                AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                                    val prevRowIndex = index - numCols
                                                    if (prevRowIndex >= 0) {
                                                        requestGridFocusSmart(
                                                            gridState,
                                                            getGridRequester(prevRowIndex),
                                                            prevRowIndex
                                                        )
                                                        true
                                                    } else {
                                                        true
                                                    }
                                                }
                                                // Left key navigation
                                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    if (index % numCols == 0) {
                                                        focusedSection = FocusedSection.CATALOGS
                                                        val target = lastFocusedCatalogIndex.coerceIn(
                                                            0,
                                                            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
                                                        )
                                                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                                                        true
                                                    } else {
                                                        val leftIndex = index - 1
                                                        if (leftIndex >= 0) {
                                                            requestGridFocusSmart(gridState, getGridRequester(leftIndex), leftIndex)
                                                            true
                                                        } else false
                                                    }
                                                }
                                                // Right key navigation
                                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    if ((index + 1) % numCols == 0) {
                                                        true
                                                    } else {
                                                        val rightIndex = index + 1
                                                        if (rightIndex in uiState.items.indices) {
                                                            requestGridFocusSmart(gridState, getGridRequester(rightIndex), rightIndex)
                                                            true
                                                        } else false
                                                    }
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main Horizontal Area
        if (transitionMode == WuGridTransitionMode.OVERLAY) {
            // HILE 2 (DEFAULT): OVERLAY PANEL
            // The 5-column Grid stays rock solid in the background at full remaining width.
            // Column 1 (Genres) slides in from the left over the cards as a floating panel!
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Layer 0: The Grid (always 5 columns, width is constant next to collapsed Column 2)
                Row(modifier = Modifier.fillMaxSize()) {
                    Spacer(modifier = Modifier.width(166.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        RenderGridContent(numCols = 5)
                    }
                }

                // Layer 1: Left Navigation Panels (floating on top with background)
                Row(
                    modifier = Modifier.fillMaxHeight()
                ) {
                    // Column 1: Genres
                    AnimatedVisibility(
                        visible = !isCollapsed,
                        enter = slideInHorizontally(
                            initialOffsetX = { -it },
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) + expandHorizontally(
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(140)),
                        exit = slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) + shrinkHorizontally(
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) + fadeOut(animationSpec = tween(140))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(150.dp)
                                .fillMaxHeight()
                                .background(BgColor)
                        ) {
                            RenderGenresColumn()
                        }
                    }

                    // Column 2: Catalogs
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .fillMaxHeight()
                            .background(BgColor)
                    ) {
                        RenderCatalogsColumn()
                    }
                }
            }
        } else {
            // SIDE-BY-SIDE MODE (For Hile 1: Fixed 5, Hile 3: Fade, Hile 4: Snap to Top, and Classic)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Column 1: Genres
                AnimatedVisibility(
                    visible = !isCollapsed,
                    enter = slideInHorizontally(
                        initialOffsetX = { -it },
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    ) + expandHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    ) + fadeIn(animationSpec = tween(140)),
                    exit = slideOutHorizontally(
                        targetOffsetX = { -it },
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    ) + shrinkHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    ) + fadeOut(animationSpec = tween(140))
                ) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .fillMaxHeight()
                    ) {
                        RenderGenresColumn()
                    }
                }

                // Column 2: Catalogs
                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .fillMaxHeight()
                ) {
                    RenderCatalogsColumn()
                }

                // Column 3: Grid
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer { alpha = animatedGridAlpha }
                ) {
                    RenderGridContent(numCols = gridColumns)
                }
            }
        }
    }

    if (showSettingsDialog) {
        WuTransitionSettingsDialog(
            currentMode = transitionMode,
            onSelectMode = { newMode ->
                transitionMode = newMode
                WuPreferences.setTransitionMode(context, newMode)
                showSettingsDialog = false
            },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun WuTextPillItem(
    text: String,
    isSelected: Boolean,
    isFocused: Boolean,
    isColumnActive: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onPreviewKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    modifier: Modifier = Modifier
) {
    val shape = remember { RoundedCornerShape(6.dp) }

    val bgColor = when {
        isFocused -> activeColor
        isSelected && isColumnActive -> activeColor
        isSelected && !isColumnActive -> inactiveColor
        else -> Color.Transparent
    }

    val textColor = when {
        isFocused || isSelected -> Color.White
        else -> TextPrimaryColor
    }

    val fontWeight = when {
        isFocused || isSelected -> FontWeight.SemiBold
        else -> FontWeight.Normal
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(bgColor)
            .focusRequester(focusRequester)
            .onFocusChanged { state -> onFocusChanged(state.isFocused) }
            .onPreviewKeyEvent(onPreviewKeyEvent)
            .focusable()
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = fontWeight,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WuFilterChip(
    text: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    onNavigateDown: () -> Unit,
    onNavigateLeft: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = remember { RoundedCornerShape(10.dp) }

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(
                when {
                    isFocused -> FocusStrongColor
                    selected -> FocusMutedColor
                    else -> ChipInactiveBg
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    isFocused -> Color.White
                    selected -> Color(0xFF3E3E40)
                    else -> FocusMutedColor
                },
                shape = shape
            )
            .focusRequester(focusRequester)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                    when (event.nativeKeyEvent.keyCode) {
                        // Apply filter strictly when pressing Enter / OK / DPAD_CENTER
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            onClick()
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            onNavigateDown()
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (onNavigateLeft != null) {
                                onNavigateLeft()
                                true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected || isFocused) TextPrimaryColor else TextMutedColor
        )
    }
}

@Composable
private fun WuTuneButton(
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    onNavigateDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = remember { RoundedCornerShape(10.dp) }

    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(if (isFocused) FocusStrongColor else ChipInactiveBg)
            .border(
                width = 1.dp,
                color = if (isFocused) Color.White else FocusMutedColor,
                shape = shape
            )
            .focusRequester(focusRequester)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                    when (event.nativeKeyEvent.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            onClick()
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            onNavigateDown()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = "Filter settings",
            tint = if (isFocused) Color.White else TextMutedColor,
            modifier = Modifier.size(16.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WuPosterCard(
    item: MetaPreview,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onPreviewKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(10.dp) }
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .onPreviewKeyEvent(onPreviewKeyEvent),
        shape = CardDefaults.shape(cardShape),
        colors = CardDefaults.colors(
            containerColor = CardBgColor,
            focusedContainerColor = CardBgColor
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = cardShape
            )
        ),
        // 1.035f scale + 18dp top padding ensures the card never overflows over the top bar buttons!
        scale = CardDefaults.scale(focusedScale = 1.035f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
        ) {
            val bgPainter = remember { ColorPainter(CardBgColor) }
            if (item.poster.isNullOrBlank()) {
                MonochromePosterPlaceholder()
            } else {
                AsyncImage(
                    model = item.poster,
                    contentDescription = item.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholder = bgPainter,
                    error = bgPainter
                )
            }
        }
    }
}
