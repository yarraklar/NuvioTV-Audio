package com.nuvio.tv.ui.screens.wuplay

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.R
import com.nuvio.tv.data.remote.wuplay.WuCatalog
import com.nuvio.tv.data.remote.wuplay.WuHubItem
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.FocusMarqueeText
import com.nuvio.tv.ui.components.LocalCardDepthStyle
import com.nuvio.tv.ui.components.MonochromePosterPlaceholder
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.components.nuvioCardDepth
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val AccentColor = Color(0xFFD95F6A)
private val FocusMutedColor = Color(0xFF3A3A3C)
private val FocusStrongColor = Color(0xFF4C4C4E)
private val ChipInactiveBg = Color(0xFF1A1A1C)
private val TextPrimaryColor = Color(0xFFE8E8E8)
private val TextMutedColor = Color(0xFFA8A8A8)

private enum class FocusedSection {
    GENRES, CATALOGS, GRID, FILTERS
}

private val FocusedSectionSaver = Saver<FocusedSection, String>(
    save = { it.name },
    restore = { runCatching { FocusedSection.valueOf(it) }.getOrDefault(FocusedSection.GENRES) }
)

private fun LazyListState.isItemFullyVisible(index: Int): Boolean {
    val info = layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return false
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    val start = 0
    val end = info.viewportEndOffset - info.afterContentPadding
    return item.offset >= start && (item.offset + item.size) <= end
}

private fun LazyGridState.isItemFullyVisible(index: Int): Boolean {
    val info = layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return false
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    val start = 0
    val end = info.viewportEndOffset - info.afterContentPadding
    return item.offset.y >= start && (item.offset.y + item.size.height) <= end
}

/**
 * Slides and shrinks horizontally based on [collapseProgress] (0f = expanded, 1f = collapsed)
 * without removing the child from composition or squashing its internal measurement width.
 * This keeps LazyListState scroll position and FocusRequesters permanently attached.
 */
private fun Modifier.collapsibleHorizontal(collapseProgress: Float): Modifier =
    this
        .clipToBounds()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val progress = collapseProgress.coerceIn(0f, 1f)
            val currentWidth = (placeable.width * (1f - progress)).roundToInt().coerceAtLeast(0)
            val offsetX = -(placeable.width * progress).roundToInt()
            layout(currentWidth, placeable.height) {
                placeable.placeRelativeWithLayer(offsetX, 0) {
                    alpha = (1f - progress * 1.35f).coerceIn(0f, 1f)
                }
            }
        }

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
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
    var focusedSection by rememberSaveable(stateSaver = FocusedSectionSaver) { mutableStateOf(FocusedSection.GENRES) }

    var lastFocusedGenreIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedCatalogIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedGridIndex by rememberSaveable { mutableIntStateOf(0) }

    var activeFocusedGenreIndex by remember { mutableIntStateOf(-1) }
    var activeFocusedCatalogIndex by remember { mutableIntStateOf(-1) }
    var activeFocusedGridIndex by remember { mutableIntStateOf(-1) }

    var focusedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    var shouldRestoreFocus by rememberSaveable { mutableStateOf(false) }
    var restoreFocusToken by remember { mutableIntStateOf(0) }
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    var steadyContentWidthPx by rememberSaveable { mutableIntStateOf(0) }

    var genreSelectionJob by remember { mutableStateOf<Job?>(null) }
    var catalogSelectionJob by remember { mutableStateOf<Job?>(null) }
    var navigationFocusJob by remember { mutableStateOf<Job?>(null) }

    // Last grid position per genre slug + media filter, so returning to a genre restores where it was left.
    val gridPositionByCategory = remember { mutableMapOf<String, Int>() }

    fun gridPositionKey(categoryIndex: Int): String? =
        uiState.categories.getOrNull(categoryIndex)
            ?.slug
            ?.takeUnless { it.startsWith("placeholder_") }
            ?.let { "$it|${uiState.mediaFilter}" }

    fun gridPositionFor(categoryIndex: Int): Int =
        gridPositionKey(categoryIndex)?.let { gridPositionByCategory[it] } ?: 0

    val genreListState = rememberLazyListState()
    val catalogListState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val genreFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val catalogFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val gridFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }

    val filterMoviesRequester = remember { FocusRequester() }
    val filterShowsRequester = remember { FocusRequester() }
    val filterAllRequester = remember { FocusRequester() }

    fun getGenreRequester(index: Int): FocusRequester =
        genreFocusRequesters.getOrPut(index) { FocusRequester() }

    fun getCatalogRequester(index: Int): FocusRequester =
        catalogFocusRequesters.getOrPut(index) { FocusRequester() }

    fun getGridRequester(index: Int): FocusRequester =
        gridFocusRequesters.getOrPut(index) { FocusRequester() }

    // Placeholder genres displayed while cold-loading categories
    val placeholderGenres = remember {
        List(10) { index ->
            WuHubItem(
                name = "",
                slug = "placeholder_genre_$index"
            )
        }
    }
    val displayGenres = remember(
        uiState.categories,
        placeholderGenres,
        uiState.isLoadingCategories
    ) {
        if (uiState.categories.isNotEmpty()) {
            uiState.categories
        } else if (uiState.isLoadingCategories) {
            placeholderGenres
        } else {
            emptyList()
        }
    }

    // Placeholder catalogs displayed while loading
    val placeholderCatalogs = remember {
        listOf(
            WuCatalog(id = -1, source = "", sourceId = "ph_0", mediaType = "all", name = "", sort = "0"),
            WuCatalog(id = -2, source = "", sourceId = "ph_1", mediaType = "all", name = "", sort = "1"),
            WuCatalog(id = -3, source = "", sourceId = "ph_2", mediaType = "all", name = "", sort = "2")
        )
    }
    val displayCatalogs = remember(
        uiState.visibleCatalogs,
        placeholderCatalogs,
        uiState.isLoadingCategories,
        uiState.isLoadingScreen
    ) {
        if (uiState.visibleCatalogs.isNotEmpty()) {
            uiState.visibleCatalogs
        } else if (uiState.isLoadingCategories || uiState.isLoadingScreen) {
            placeholderCatalogs
        } else {
            emptyList()
        }
    }

    // Placeholder items displayed while loading so grid stays immediately focusable
    val placeholderItems = remember {
        List(15) { index ->
            MetaPreview(
                id = "placeholder_$index",
                type = ContentType.MOVIE,
                name = "",
                poster = null,
                posterShape = PosterShape.POSTER,
                background = null,
                logo = null,
                description = null,
                releaseInfo = null,
                imdbRating = null,
                genres = emptyList()
            )
        }
    }
    val displayItems = remember(
        uiState.items,
        placeholderItems,
        uiState.isLoadingItems,
        uiState.isLoadingScreen,
        uiState.isLoadingCategories
    ) {
        if (uiState.items.isNotEmpty()) {
            uiState.items
        } else if (uiState.isLoadingCategories || uiState.isLoadingScreen || uiState.isLoadingItems) {
            placeholderItems
        } else {
            emptyList()
        }
    }

    fun requestFiltersFocus() {
        navigationFocusJob?.cancel()
        shouldRestoreFocus = false
        focusedSection = FocusedSection.FILTERS
        navigationFocusJob = coroutineScope.launch {
            val chip = when (uiState.mediaFilter) {
                "movie" -> filterMoviesRequester
                "series" -> filterShowsRequester
                else -> filterAllRequester
            }
            chip.requestFocusAfterFrames(frames = 1)
        }
    }

    fun requestGenresFocus() {
        navigationFocusJob?.cancel()
        shouldRestoreFocus = false
        val target = uiState.selectedCategoryIndex.coerceIn(
            0,
            (displayGenres.size - 1).coerceAtLeast(0)
        )
        lastFocusedGenreIndex = target
        isCollapsed = false
        focusedSection = FocusedSection.GENRES
        navigationFocusJob = coroutineScope.launch {
            if (!genreListState.isItemFullyVisible(target)) {
                runCatching { genreListState.scrollToItem(target) }
            }
            getGenreRequester(target).requestFocusAfterFrames(frames = 0)
        }
    }

    fun requestCatalogsFocus(resetToZero: Boolean = false) {
        navigationFocusJob?.cancel()
        shouldRestoreFocus = false
        val target = if (resetToZero) {
            0
        } else {
            uiState.selectedCatalogIndex.coerceIn(
                0,
                (displayCatalogs.size - 1).coerceAtLeast(0)
            )
        }
        lastFocusedCatalogIndex = target
        isCollapsed = true
        focusedSection = FocusedSection.CATALOGS
        navigationFocusJob = coroutineScope.launch {
            if (resetToZero) {
                runCatching { catalogListState.scrollToItem(0) }
            } else if (!catalogListState.isItemFullyVisible(target)) {
                runCatching { catalogListState.scrollToItem(target) }
            }
            getCatalogRequester(target).requestFocusAfterFrames(frames = 0)
        }
    }

    fun requestGridFocus(resetToZero: Boolean = false) {
        if (displayItems.isEmpty()) return
        navigationFocusJob?.cancel()
        shouldRestoreFocus = false
        val target = if (resetToZero) {
            lastFocusedGridIndex = 0
            0
        } else {
            lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
        }
        lastFocusedGridIndex = target
        val targetItem = displayItems.getOrNull(target)
        if (targetItem != null && !targetItem.id.startsWith("placeholder_")) {
            focusedItemKey = targetItem.id
        }
        isCollapsed = true
        focusedSection = FocusedSection.GRID
        navigationFocusJob = coroutineScope.launch {
            if (resetToZero || (target == 0 && (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0))) {
                runCatching { gridState.scrollToItem(0) }
            } else if (!gridState.isItemFullyVisible(target)) {
                runCatching { gridState.scrollToItem(target) }
            }
            getGridRequester(target).requestFocusAfterFrames(frames = 0)
        }
    }

    // Store the current grid position under the genre + filter that is about to be left.
    fun rememberGridPosition() {
        val key = gridPositionKey(uiState.selectedCategoryIndex) ?: return
        gridPositionByCategory[key] = lastFocusedGridIndex
    }

    fun flushGenreSelection(genre: WuHubItem, index: Int): Boolean {
        genreSelectionJob?.cancel()
        val changed = !genre.slug.startsWith("placeholder_") && index != uiState.selectedCategoryIndex
        if (changed) {
            rememberGridPosition()
            lastFocusedCatalogIndex = 0
            lastFocusedGridIndex = gridPositionFor(index)
            focusedItemKey = null
            onSelectCategory(index)
        }
        return changed
    }

    fun flushCatalogSelection(catalog: WuCatalog, index: Int): Boolean {
        catalogSelectionJob?.cancel()
        val changed = catalog.id >= 0 && index != uiState.selectedCatalogIndex
        if (changed) {
            lastFocusedGridIndex = 0
            focusedItemKey = null
            onSelectCatalog(index)
        }
        return changed
    }

    // Initial focus request on first genre pill on cold mount
    LaunchedEffect(Unit) {
        if (!initialFocusDone) {
            val target = lastFocusedGenreIndex.coerceIn(0, (displayGenres.size - 1).coerceAtLeast(0))
            if (getGenreRequester(target).requestFocusAfterFrames(frames = 1)) {
                initialFocusDone = true
            }
        }
    }

    LaunchedEffect(uiState.categories) {
        if (uiState.categories.isNotEmpty() && !initialFocusDone) {
            if (focusedSection == FocusedSection.GENRES) {
                val target = lastFocusedGenreIndex.coerceIn(0, uiState.categories.lastIndex)
                getGenreRequester(target).requestFocusAfterFrames(frames = 1)
            }
            initialFocusDone = true
        }
    }

    // Reset catalog list scroll when visibleCatalogs updates while not focused in Catalogs
    LaunchedEffect(uiState.visibleCatalogs) {
        if (!shouldRestoreFocus && focusedSection != FocusedSection.CATALOGS) {
            if (catalogListState.firstVisibleItemIndex != 0 || catalogListState.firstVisibleItemScrollOffset != 0) {
                runCatching { catalogListState.scrollToItem(0) }
            }
        }
    }

    // Keep focusedItemKey in sync when real items replace placeholders while user is in GRID,
    // and keep the grid on lastFocusedGridIndex (never forced to 0) while user is in another column
    // so leaving to a side column and coming back keeps the previous position.
    LaunchedEffect(focusedSection, lastFocusedGridIndex, uiState.items) {
        if (shouldRestoreFocus || displayItems.isEmpty()) return@LaunchedEffect
        if (focusedSection != FocusedSection.GRID) {
            val target = lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                runCatching { gridState.scrollToItem(target) }
            }
        } else if (uiState.items.isNotEmpty()) {
            if (lastFocusedGridIndex > uiState.items.lastIndex) {
                val clamped = uiState.items.lastIndex
                lastFocusedGridIndex = clamped
                focusedItemKey = uiState.items[clamped].id
                runCatching { gridState.scrollToItem(clamped) }
                getGridRequester(clamped).requestFocusAfterFrames(frames = 1)
            } else {
                focusedItemKey = uiState.items[lastFocusedGridIndex].id
            }
        }
    }

    // Restore focus to exact card when returning from Detail screen
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (focusedItemKey != null && focusedSection == FocusedSection.GRID) {
                    isCollapsed = true
                    if (activeFocusedGridIndex != lastFocusedGridIndex) {
                        shouldRestoreFocus = true
                        restoreFocusToken += 1
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(shouldRestoreFocus, restoreFocusToken, displayItems.size, focusedItemKey) {
        if (!shouldRestoreFocus) return@LaunchedEffect
        if (displayItems.isEmpty()) return@LaunchedEffect

        val key = focusedItemKey
        val targetIndex = if (!key.isNullOrBlank()) {
            displayItems.indexOfFirst { it.id == key }.takeIf { it >= 0 }
                ?: lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
        } else {
            lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
        }
        lastFocusedGridIndex = targetIndex

        // Wait one frame first so LazyVerticalGrid completes its initial layout pass
        // with its restored rememberSaveable scroll state.
        withFrameNanos { }

        val isTargetVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
        if (!isTargetVisible) {
            runCatching { gridState.scrollToItem(targetIndex) }
            withFrameNanos { }
        }

        // Retry across frames until the target card actually acquires and holds focus
        // after NavHost finishes popping the Detail screen.
        repeat(20) {
            if (focusedSection != FocusedSection.GRID) return@LaunchedEffect
            if (activeFocusedGridIndex != targetIndex) {
                runCatching { getGridRequester(targetIndex).requestFocus() }
            }
            withFrameNanos { }
            if (activeFocusedGridIndex == targetIndex) {
                withFrameNanos { }
                if (activeFocusedGridIndex == targetIndex) {
                    shouldRestoreFocus = false
                    return@LaunchedEffect
                }
            }
        }
        shouldRestoreFocus = false
    }

    // Back from grid: first press returns to the first card, next press leaves to Catalogs.
    fun backFromGrid() {
        if (lastFocusedGridIndex != 0) requestGridFocus(resetToZero = true)
        else requestCatalogsFocus(resetToZero = false)
    }

    // Back handling on TV remote: Filters -> active column, Grid -> Catalogs -> Genres -> Home
    BackHandler(
        enabled = isCollapsed ||
            focusedSection == FocusedSection.GRID ||
            focusedSection == FocusedSection.FILTERS ||
            focusedSection == FocusedSection.CATALOGS
    ) {
        when (focusedSection) {
            FocusedSection.FILTERS -> {
                if (isCollapsed) requestCatalogsFocus(resetToZero = false) else requestGenresFocus()
            }
            FocusedSection.GRID -> backFromGrid()
            else -> requestGenresFocus()
        }
    }

    val isSidebarExpanded = LocalSidebarExpanded.current
    val contentFocusRequester = LocalContentFocusRequester.current

    // Restore focus ONLY when the left navigation drawer transitions from expanded -> collapsed
    var wasSidebarExpanded by remember { mutableStateOf(isSidebarExpanded) }
    LaunchedEffect(isSidebarExpanded) {
        if (wasSidebarExpanded && !isSidebarExpanded && !shouldRestoreFocus) {
            delay(40)
            when {
                !isCollapsed -> requestGenresFocus()
                focusedSection == FocusedSection.GRID -> requestGridFocus(resetToZero = false)
                focusedSection == FocusedSection.FILTERS -> requestFiltersFocus()
                else -> requestCatalogsFocus(resetToZero = false)
            }
        }
        wasSidebarExpanded = isSidebarExpanded
    }

    val collapseProgress by animateFloatAsState(
        targetValue = if (isCollapsed) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "GenresColumnCollapse"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                if (constraints.maxWidth > 0 && (steadyContentWidthPx == 0 || constraints.maxWidth < steadyContentWidthPx)) {
                    steadyContentWidthPx = constraints.maxWidth
                }
                val targetWidth = if (steadyContentWidthPx in 1 until constraints.maxWidth) {
                    steadyContentWidthPx
                } else {
                    constraints.maxWidth
                }
                val placeable = measurable.measure(
                    constraints.copy(minWidth = targetWidth, maxWidth = targetWidth)
                )
                layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative(constraints.maxWidth - placeable.width, 0)
                }
            }
            .focusRequester(contentFocusRequester)
            .focusRestorer {
                if (isCollapsed && focusedSection == FocusedSection.GRID) {
                    val target = lastFocusedGridIndex.coerceIn(0, (displayItems.size - 1).coerceAtLeast(0))
                    getGridRequester(target)
                } else if (!isCollapsed) {
                    val target = uiState.selectedCategoryIndex.coerceIn(
                        0,
                        (displayGenres.size - 1).coerceAtLeast(0)
                    )
                    getGenreRequester(target)
                } else {
                    val target = uiState.selectedCatalogIndex.coerceIn(
                        0,
                        (displayCatalogs.size - 1).coerceAtLeast(0)
                    )
                    getCatalogRequester(target)
                }
            }
            .background(NuvioTheme.colors.Background)
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Genre column title (slides in/out in sync with column 1)
            Box(
                modifier = Modifier
                    .collapsibleHorizontal(collapseProgress)
                    .width(162.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimaryColor
                )
            }

            // Media Filter Chips: Movies, Shows, All
            val onFilterChipSelected: (String) -> Unit = { filter ->
                if (uiState.mediaFilter != filter) {
                    rememberGridPosition()
                    lastFocusedCatalogIndex = 0
                    lastFocusedGridIndex = 0
                    focusedItemKey = null
                    onSelectFilter(filter)
                }
            }
            val onExitFiltersDown: () -> Unit = {
                if (isCollapsed) requestCatalogsFocus(resetToZero = false) else requestGenresFocus()
            }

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
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterMoviesRequester,
                    onClick = { onFilterChipSelected("movie") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = onExitFiltersDown,
                    onNavigateLeft = { requestGenresFocus() }
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_shows),
                    selected = uiState.mediaFilter == "series",
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterShowsRequester,
                    onClick = { onFilterChipSelected("series") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = onExitFiltersDown
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_all),
                    selected = uiState.mediaFilter == "all",
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterAllRequester,
                    onClick = { onFilterChipSelected("all") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = onExitFiltersDown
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
            val isColumnFocused = focusedSection == FocusedSection.GENRES
            val isGenreColumnEntered = isColumnFocused && activeFocusedGenreIndex == lastFocusedGenreIndex
            LazyColumn(
                state = genreListState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                modifier = colModifier
                    .width(150.dp)
                    .fillMaxHeight()
                    .dpadRepeatThrottle()
            ) {
                itemsIndexed(
                    items = displayGenres,
                    key = { index, _ -> index }
                ) { index, genre ->
                    var isItemFocused by remember { mutableStateOf(false) }
                    val isSelected = !genre.slug.startsWith("placeholder_") &&
                        if (isColumnFocused && activeFocusedGenreIndex >= 0) {
                            false
                        } else {
                            index == if (isColumnFocused) lastFocusedGenreIndex else uiState.selectedCategoryIndex
                        }

                    WuTextPillItem(
                        text = genre.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        activeColor = AccentColor,
                        selectedBackgroundColor = FocusMutedColor,
                        focusRequester = getGenreRequester(index),
                        canFocus = !isCollapsed && (isGenreColumnEntered || index == lastFocusedGenreIndex),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused) {
                                if (!isGenreColumnEntered && index != lastFocusedGenreIndex) {
                                    return@WuTextPillItem
                                }
                                activeFocusedGenreIndex = index
                                focusedSection = FocusedSection.GENRES
                                lastFocusedGenreIndex = index
                                initialFocusDone = true
                                genreSelectionJob?.cancel()
                                genreSelectionJob = coroutineScope.launch {
                                    delay(150)
                                    if (!genre.slug.startsWith("placeholder_") && index != uiState.selectedCategoryIndex) {
                                        rememberGridPosition()
                                        lastFocusedCatalogIndex = 0
                                        lastFocusedGridIndex = gridPositionFor(index)
                                        focusedItemKey = null
                                        onSelectCategory(index)
                                    }
                                }
                            } else if (activeFocusedGenreIndex == index) {
                                activeFocusedGenreIndex = -1
                            }
                        },
                        onPreviewKeyEvent = { event ->
                            val native = event.nativeKeyEvent
                            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (native.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        val categoryChanged = flushGenreSelection(genre, index)
                                        initialFocusDone = true
                                        requestCatalogsFocus(resetToZero = categoryChanged)
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        genre.slug.startsWith("placeholder_") || index == displayGenres.lastIndex
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index == 0) {
                                            flushGenreSelection(genre, index)
                                            requestFiltersFocus()
                                            true
                                        } else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                        flushGenreSelection(genre, index)
                                        false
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
        fun RenderCatalogsColumn(colModifier: Modifier = Modifier) {
            val isColumnFocused = focusedSection == FocusedSection.CATALOGS
            val isCatalogColumnEntered = isColumnFocused && activeFocusedCatalogIndex == lastFocusedCatalogIndex
            LazyColumn(
                state = catalogListState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(end = 16.dp, bottom = 24.dp),
                modifier = colModifier
                    .width(150.dp)
                    .fillMaxHeight()
                    .dpadRepeatThrottle()
            ) {
                itemsIndexed(
                    items = displayCatalogs,
                    key = { index, _ -> index }
                ) { index, catalog ->
                    var isItemFocused by remember { mutableStateOf(false) }
                    val isSelected = catalog.id >= 0 &&
                        if (isColumnFocused && activeFocusedCatalogIndex >= 0) {
                            false
                        } else {
                            index == if (isColumnFocused) lastFocusedCatalogIndex else uiState.selectedCatalogIndex
                        }

                    WuTextPillItem(
                        text = catalog.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        activeColor = AccentColor,
                        selectedBackgroundColor = FocusMutedColor,
                        focusRequester = getCatalogRequester(index),
                        canFocus = !shouldRestoreFocus && (isCatalogColumnEntered || index == lastFocusedCatalogIndex),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused) {
                                if (!isCatalogColumnEntered && index != lastFocusedCatalogIndex) {
                                    return@WuTextPillItem
                                }
                                activeFocusedCatalogIndex = index
                                focusedSection = FocusedSection.CATALOGS
                                lastFocusedCatalogIndex = index
                                initialFocusDone = true
                                catalogSelectionJob?.cancel()
                                catalogSelectionJob = coroutineScope.launch {
                                    delay(150)
                                    if (catalog.id >= 0 && index != uiState.selectedCatalogIndex) {
                                        lastFocusedGridIndex = 0
                                        focusedItemKey = null
                                        onSelectCatalog(index)
                                    }
                                }
                            } else if (activeFocusedCatalogIndex == index) {
                                activeFocusedCatalogIndex = -1
                            }
                        },
                        onPreviewKeyEvent = { event ->
                            val native = event.nativeKeyEvent
                            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (native.keyCode) {
                                    AndroidKeyEvent.KEYCODE_BACK,
                                    AndroidKeyEvent.KEYCODE_ESCAPE,
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                        flushCatalogSelection(catalog, index)
                                        initialFocusDone = true
                                        requestGenresFocus()
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (displayItems.isNotEmpty()) {
                                            val catalogChanged = flushCatalogSelection(catalog, index)
                                            initialFocusDone = true
                                            requestGridFocus(resetToZero = catalogChanged)
                                            true
                                        } else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        catalog.id < 0 || index == displayCatalogs.lastIndex
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index > 0) {
                                            false
                                        } else {
                                            flushCatalogSelection(catalog, index)
                                            requestFiltersFocus()
                                            true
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

        @Composable
        fun RenderGridContent(numCols: Int, gridModifier: Modifier = Modifier) {
            val isGridColumnFocused = focusedSection == FocusedSection.GRID
            val isGridEntered = isGridColumnFocused && activeFocusedGridIndex == lastFocusedGridIndex
            Box(modifier = gridModifier.fillMaxSize()) {
                when {
                    uiState.error != null && displayItems.isEmpty() -> {
                        ErrorState(
                            message = uiState.error,
                            onRetry = onRetry,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    displayItems.isEmpty() -> {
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
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
                            contentPadding = PaddingValues(top = 18.dp, bottom = NuvioTheme.spacing.xxl),
                            modifier = Modifier
                                .fillMaxSize()
                                .dpadRepeatThrottle()
                        ) {
                            itemsIndexed(
                                items = displayItems,
                                key = { index, _ -> index }
                            ) { index, item ->
                                WuPosterCard(
                                    item = item,
                                    focusRequester = getGridRequester(index),
                                    canFocus = initialFocusDone && (isGridEntered || index == lastFocusedGridIndex),
                                    onFocusChanged = { focused ->
                                        if (focused) {
                                            if (!isGridEntered && index != lastFocusedGridIndex) {
                                                return@WuPosterCard
                                            }
                                            activeFocusedGridIndex = index
                                            focusedSection = FocusedSection.GRID
                                            lastFocusedGridIndex = index
                                            if (!item.id.startsWith("placeholder_")) {
                                                focusedItemKey = item.id
                                            }
                                        } else if (activeFocusedGridIndex == index) {
                                            activeFocusedGridIndex = -1
                                        }
                                    },
                                    onClick = {
                                        if (!item.id.startsWith("placeholder_")) {
                                            focusedItemKey = item.id
                                            lastFocusedGridIndex = index
                                            focusedSection = FocusedSection.GRID
                                            isCollapsed = true
                                            shouldRestoreFocus = true
                                            onNavigateToDetail(item.id, item.apiType, "")
                                        }
                                    },
                                    onPreviewKeyEvent = { event ->
                                        val native = event.nativeKeyEvent
                                        if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                            when (native.keyCode) {
                                                AndroidKeyEvent.KEYCODE_DPAD_UP -> index < numCols
                                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> index + numCols >= displayItems.size
                                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    if (index % numCols == 0) {
                                                        requestCatalogsFocus(resetToZero = false)
                                                        true
                                                    } else false
                                                }
                                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    (index + 1) % numCols == 0 || index == displayItems.lastIndex
                                                }
                                                AndroidKeyEvent.KEYCODE_BACK,
                                                AndroidKeyEvent.KEYCODE_ESCAPE -> {
                                                    backFromGrid()
                                                    true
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

        // Main Horizontal Area (Sabit 5 Sütun Grid)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Column 1: Genres (stays composed so scroll state & FocusRequesters never reset)
            Box(
                modifier = Modifier
                    .collapsibleHorizontal(collapseProgress)
                    .width(150.dp)
                    .fillMaxHeight()
                    .focusProperties { canFocus = !isCollapsed }
            ) {
                RenderGenresColumn()
            }

            // Column 2: Catalogs
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .fillMaxHeight()
            ) {
                RenderCatalogsColumn()
            }

            // Column 3: Grid (5 sütun)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                RenderGridContent(numCols = 5)
            }
        }
    }
}

@Composable
private fun WuTextPillItem(
    text: String,
    isSelected: Boolean,
    isFocused: Boolean,
    activeColor: Color,
    selectedBackgroundColor: Color = Color.Transparent,
    focusRequester: FocusRequester,
    canFocus: Boolean = true,
    onFocusChanged: (Boolean) -> Unit,
    onPreviewKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    modifier: Modifier = Modifier
) {
    val shape = remember { RoundedCornerShape(6.dp) }

    // Focused = full accent; selected-while-focus-elsewhere = muted bg (both columns);
    // unselected text is dimmed so the selection reads at a glance.
    val bgColor = when {
        isFocused -> activeColor
        isSelected -> selectedBackgroundColor
        else -> Color.Transparent
    }

    val textColor = when {
        isFocused || isSelected -> Color.White
        else -> TextMutedColor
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
            .focusProperties { this.canFocus = canFocus }
            .focusRequester(focusRequester)
            .onFocusChanged { state -> onFocusChanged(state.isFocused) }
            .onPreviewKeyEvent(onPreviewKeyEvent)
            .focusable(enabled = canFocus)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (text.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            )
        } else {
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
}

@Composable
private fun WuFilterChip(
    text: String,
    selected: Boolean,
    canFocus: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    onNavigateDown: () -> Unit,
    onNavigateLeft: (() -> Unit)? = null,
    onNavigateRight: (() -> Unit)? = null,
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
            .focusProperties {
                this.canFocus = canFocus
            }
            .focusRequester(focusRequester)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                    when (event.nativeKeyEvent.keyCode) {
                        // Consume UP key so focus doesn't jump to nowhere
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> true
                        // Apply filter strictly when pressing Enter / OK / DPAD_CENTER
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            onClick()
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                        AndroidKeyEvent.KEYCODE_BACK,
                        AndroidKeyEvent.KEYCODE_ESCAPE -> {
                            onNavigateDown()
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (onNavigateLeft != null) {
                                onNavigateLeft()
                                true
                            } else false
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (onNavigateRight != null) {
                                onNavigateRight()
                                true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
            .focusable(enabled = canFocus)
            .clickable(enabled = canFocus, onClick = onClick)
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


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WuPosterCard(
    item: MetaPreview,
    focusRequester: FocusRequester,
    canFocus: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
    onPreviewKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean,
    modifier: Modifier = Modifier
) {
    val posterCardStyle = PosterCardDefaults.Style
    val cardShape = remember(posterCardStyle.cornerRadius) { RoundedCornerShape(posterCardStyle.cornerRadius) }
    val cardDepthStyle = LocalCardDepthStyle.current
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .focusProperties {
                    this.canFocus = canFocus
                }
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    onFocusChanged(state.isFocused)
                }
                .onPreviewKeyEvent(onPreviewKeyEvent),
            shape = CardDefaults.shape(cardShape),
            colors = CardDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(posterCardStyle.focusedBorderWidth),
                    shape = cardShape
                )
            ),
            scale = CardDefaults.scale(focusedScale = 1.04f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .nuvioCardDepth(
                        shape = cardShape,
                        surface = CardDepthSurface.POSTERS,
                        style = cardDepthStyle
                    )
            ) {
                val context = LocalContext.current
                val bgCardColor = NuvioTheme.colors.BackgroundCard
                val bgPainter = remember(bgCardColor) { ColorPainter(bgCardColor) }
                if (item.poster.isNullOrBlank() || item.id.startsWith("placeholder_")) {
                    MonochromePosterPlaceholder()
                } else {
                    val imageRequest = remember(item.poster) {
                        ImageRequest.Builder(context)
                            .data(item.poster)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        placeholder = bgPainter,
                        error = bgPainter,
                        fallback = bgPainter
                    )
                }
            }
        }

        FocusMarqueeText(
            text = if (item.name.isNotBlank() && !item.id.startsWith("placeholder_")) item.name else " ",
            focused = isFocused,
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = NuvioTheme.spacing.sm, start = NuvioTheme.spacing.xxs, end = NuvioTheme.spacing.xxs)
        )
    }
}
