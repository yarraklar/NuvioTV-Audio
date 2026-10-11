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
import androidx.compose.material3.Icon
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import com.nuvio.tv.data.remote.wuplay.WuCatalog
import com.nuvio.tv.data.remote.wuplay.WuHubItem
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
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

private val FocusedSectionSaver = Saver<FocusedSection, String>(
    save = { it.name },
    restore = { runCatching { FocusedSection.valueOf(it) }.getOrDefault(FocusedSection.GENRES) }
)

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
    var focusedSection by rememberSaveable(stateSaver = FocusedSectionSaver) { mutableStateOf(FocusedSection.GENRES) }

    var lastFocusedGenreIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedCatalogIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastFocusedGridIndex by rememberSaveable { mutableIntStateOf(0) }

    var lastSelectedCategoryIndex by rememberSaveable { mutableIntStateOf(uiState.selectedCategoryIndex) }
    var lastSelectedCatalogIndex by rememberSaveable { mutableIntStateOf(uiState.selectedCatalogIndex) }
    var pendingDetailRestore by rememberSaveable { mutableStateOf(false) }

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

    // Smart focus helper that requests focus immediately without scrolling if already visible, or smoothly animates if offscreen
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
                return
            } catch (_: Exception) {}
        }
        coroutineScope.launch {
            if (!state.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }) {
                try {
                    state.animateScrollToItem(targetIndex)
                } catch (_: Exception) {
                    try { state.scrollToItem(targetIndex) } catch (_: Exception) {}
                }
            }
            for (attempt in 0..12) {
                try {
                    requester.requestFocus()
                    break
                } catch (_: Exception) {
                    delay(20)
                }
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
                return
            } catch (_: Exception) {}
        }
        coroutineScope.launch {
            if (!state.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }) {
                try {
                    state.animateScrollToItem(targetIndex)
                } catch (_: Exception) {
                    try { state.scrollToItem(targetIndex) } catch (_: Exception) {}
                }
            }
            for (attempt in 0..12) {
                try {
                    requester.requestFocus()
                    break
                } catch (_: Exception) {
                    delay(20)
                }
            }
        }
    }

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

    // Placeholder items displayed while cold-loading so grid is immediately interactive and focusable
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

    // Initial focus request on first genre pill (runs on mount using displayGenres)
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialFocusDone) {
            for (attempt in 0..8) {
                if (focusedSection != FocusedSection.GENRES) {
                    initialFocusDone = true
                    break
                }
                try {
                    val target = lastFocusedGenreIndex.coerceIn(0, (displayGenres.size - 1).coerceAtLeast(0))
                    getGenreRequester(target).requestFocus()
                    initialFocusDone = true
                    break
                } catch (_: Exception) {
                    delay(30)
                }
            }
        }
    }

    // When real categories arrive, update focus if still in GENRES and not yet done; NEVER hijack if user moved!
    LaunchedEffect(uiState.categories) {
        if (uiState.categories.isNotEmpty()) {
            if (focusedSection == FocusedSection.GENRES && !initialFocusDone) {
                val target = lastFocusedGenreIndex.coerceIn(0, uiState.categories.lastIndex)
                try {
                    getGenreRequester(target).requestFocus()
                    initialFocusDone = true
                } catch (_: Exception) {}
            } else {
                initialFocusDone = true
            }
        }
    }

    // Reset grid scroll & focused index ONLY when category or catalog actually changes!
    LaunchedEffect(uiState.selectedCategoryIndex, uiState.selectedCatalogIndex) {
        if (pendingDetailRestore) return@LaunchedEffect
        if (lastSelectedCategoryIndex != uiState.selectedCategoryIndex || lastSelectedCatalogIndex != uiState.selectedCatalogIndex) {
            lastSelectedCategoryIndex = uiState.selectedCategoryIndex
            lastSelectedCatalogIndex = uiState.selectedCatalogIndex
            lastFocusedGridIndex = 0
            try { gridState.scrollToItem(0) } catch (_: Exception) {}
        }
    }

    // When items update, ensure grid is at top if not currently browsing grid
    LaunchedEffect(uiState.items) {
        if (pendingDetailRestore) return@LaunchedEffect
        if (focusedSection != FocusedSection.GRID) {
            lastFocusedGridIndex = 0
            try { gridState.scrollToItem(0) } catch (_: Exception) {}
        } else if (uiState.items.isNotEmpty()) {
            if (lastFocusedGridIndex > uiState.items.lastIndex) {
                lastFocusedGridIndex = uiState.items.lastIndex
                try {
                    getGridRequester(lastFocusedGridIndex).requestFocus()
                } catch (_: Exception) {}
            }
        }
    }

    // Restore focus to exact card when returning from detail page
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (pendingDetailRestore) {
                    focusedSection = FocusedSection.GRID
                    isCollapsed = true
                    coroutineScope.launch {
                        val target = lastFocusedGridIndex.coerceIn(
                            0,
                            (displayItems.size - 1).coerceAtLeast(0)
                        )
                        if (!gridState.layoutInfo.visibleItemsInfo.any { it.index == target }) {
                            try { gridState.scrollToItem(target) } catch (_: Exception) {}
                        }
                        delay(40)
                        for (attempt in 0..15) {
                            try {
                                getGridRequester(target).requestFocus()
                                break
                            } catch (_: Exception) {
                                delay(25)
                            }
                        }
                        delay(120)
                        pendingDetailRestore = false
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Automatically recover genre focus when column 1 opens
    LaunchedEffect(isCollapsed, focusedSection) {
        if (!isCollapsed && focusedSection == FocusedSection.GENRES) {
            val target = lastFocusedGenreIndex.coerceIn(
                0,
                (displayGenres.size - 1).coerceAtLeast(0)
            )
            for (attempt in 0..15) {
                if (focusedSection != FocusedSection.GENRES || isCollapsed) break
                try {
                    getGenreRequester(target).requestFocus()
                    break
                } catch (_: Exception) {
                    delay(20)
                }
            }
        }
    }

    // Back handling on TV remote: Filters/Grid -> Catalogs -> Genres -> Home
    BackHandler(enabled = isCollapsed || focusedSection == FocusedSection.GRID || focusedSection == FocusedSection.FILTERS || focusedSection == FocusedSection.CATALOGS) {
        if (focusedSection == FocusedSection.FILTERS) {
            focusedSection = FocusedSection.CATALOGS
            val target = lastFocusedCatalogIndex.coerceIn(
                0,
                (displayCatalogs.size - 1).coerceAtLeast(0)
            )
            requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
        } else if (focusedSection == FocusedSection.GRID) {
            focusedSection = FocusedSection.CATALOGS
            val target = lastFocusedCatalogIndex.coerceIn(
                0,
                (displayCatalogs.size - 1).coerceAtLeast(0)
            )
            requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
        } else {
            focusedSection = FocusedSection.GENRES
            isCollapsed = false
            val target = lastFocusedGenreIndex.coerceIn(
                0,
                (displayGenres.size - 1).coerceAtLeast(0)
            )
            requestListFocusSmart(genreListState, getGenreRequester(target), target)
        }
    }

    val isSidebarExpanded = LocalSidebarExpanded.current
    val contentFocusRequester = LocalContentFocusRequester.current

    // Restore focus to Genre (or active section) when returning from the left navigation drawer
    LaunchedEffect(isSidebarExpanded) {
        if (!isSidebarExpanded) {
            if (pendingDetailRestore) return@LaunchedEffect
            delay(40)
            if (!isCollapsed) {
                val target = lastFocusedGenreIndex.coerceIn(
                    0,
                    (displayGenres.size - 1).coerceAtLeast(0)
                )
                requestListFocusSmart(genreListState, getGenreRequester(target), target)
            } else {
                when (focusedSection) {
                    FocusedSection.GRID -> {
                        val target = lastFocusedGridIndex.coerceIn(0, (displayItems.size - 1).coerceAtLeast(0))
                        requestGridFocusSmart(gridState, getGridRequester(target), target)
                    }
                    else -> {
                        val target = lastFocusedCatalogIndex.coerceIn(0, (displayCatalogs.size - 1).coerceAtLeast(0))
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
                if (pendingDetailRestore || (isCollapsed && focusedSection == FocusedSection.GRID)) {
                    val target = lastFocusedGridIndex.coerceIn(0, (displayItems.size - 1).coerceAtLeast(0))
                    getGridRequester(target)
                } else if (!isCollapsed) {
                    val target = lastFocusedGenreIndex.coerceIn(
                        0,
                        (displayGenres.size - 1).coerceAtLeast(0)
                    )
                    getGenreRequester(target)
                } else {
                    val target = lastFocusedCatalogIndex.coerceIn(0, (displayCatalogs.size - 1).coerceAtLeast(0))
                    getCatalogRequester(target)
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
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + expandHorizontally(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(130)),
                exit = slideOutHorizontally(
                    targetOffsetX = { -it },
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + shrinkHorizontally(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(130))
            ) {
                Box(
                    modifier = Modifier.width(162.dp),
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
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterMoviesRequester,
                    onClick = { onSelectFilter("movie") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (displayCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    },
                    onNavigateLeft = {
                        focusedSection = FocusedSection.GENRES
                        isCollapsed = false
                        val target = lastFocusedGenreIndex.coerceIn(
                            0,
                            (displayGenres.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(genreListState, getGenreRequester(target), target)
                    }
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_shows),
                    selected = uiState.mediaFilter == "series",
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterShowsRequester,
                    onClick = { onSelectFilter("series") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (displayCatalogs.size - 1).coerceAtLeast(0)
                        )
                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                    }
                )

                WuFilterChip(
                    text = stringResource(R.string.wu_filter_all),
                    selected = uiState.mediaFilter == "all",
                    canFocus = (focusedSection == FocusedSection.FILTERS),
                    focusRequester = filterAllRequester,
                    onClick = { onSelectFilter("all") },
                    onFocus = { focusedSection = FocusedSection.FILTERS },
                    onNavigateDown = {
                        focusedSection = FocusedSection.CATALOGS
                        val target = lastFocusedCatalogIndex.coerceIn(
                            0,
                            (displayCatalogs.size - 1).coerceAtLeast(0)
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
                    items = displayGenres,
                    key = { index, _ -> index }
                ) { index, genre ->
                    val isSelected = index == uiState.selectedCategoryIndex
                    val isColumnFocused = focusedSection == FocusedSection.GENRES
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = genre.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        isColumnActive = isColumnFocused,
                        activeColor = AccentColor,
                        inactiveColor = AccentColor.copy(alpha = 0.35f),
                        focusRequester = getGenreRequester(index),
                        canFocus = !isCollapsed,
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused && !pendingDetailRestore && focusedSection != FocusedSection.CATALOGS && focusedSection != FocusedSection.GRID) {
                                focusedSection = FocusedSection.GENRES
                                lastFocusedGenreIndex = index
                                initialFocusDone = true
                                // When genre actually changes and is not a placeholder, reset catalog index to 0 (Popular)
                                if (!genre.slug.startsWith("placeholder_") && index != uiState.selectedCategoryIndex) {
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
                                        focusedSection = FocusedSection.CATALOGS
                                        isCollapsed = true
                                        initialFocusDone = true
                                        val target = lastFocusedCatalogIndex.coerceIn(
                                            0,
                                            (displayCatalogs.size - 1).coerceAtLeast(0)
                                        )
                                        requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        val nextIndex = index + 1
                                        if (nextIndex in displayGenres.indices) {
                                            requestListFocusSmart(genreListState, getGenreRequester(nextIndex), nextIndex)
                                            true
                                        } else {
                                            true
                                        }
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index > 0) {
                                            val prevIndex = index - 1
                                            requestListFocusSmart(genreListState, getGenreRequester(prevIndex), prevIndex)
                                            true
                                        } else {
                                            true
                                        }
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> false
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
                    items = displayCatalogs,
                    key = { index, _ -> index }
                ) { index, catalog ->
                    val isSelected = index == uiState.selectedCatalogIndex
                    val isColumnFocused = focusedSection == FocusedSection.CATALOGS
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = catalog.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        isColumnActive = isColumnFocused,
                        activeColor = AccentColor,
                        inactiveColor = FocusMutedColor,
                        focusRequester = getCatalogRequester(index),
                        canFocus = !pendingDetailRestore,
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            if (focused && !pendingDetailRestore && focusedSection != FocusedSection.GENRES && focusedSection != FocusedSection.GRID) {
                                focusedSection = FocusedSection.CATALOGS
                                lastFocusedCatalogIndex = index
                                initialFocusDone = true
                                if (catalog.id >= 0 && index != uiState.selectedCatalogIndex) {
                                    lastFocusedGridIndex = 0
                                    coroutineScope.launch {
                                        try { gridState.scrollToItem(0) } catch (_: Exception) {}
                                    }
                                    onSelectCatalog(index)
                                }
                            }
                        },
                        onPreviewKeyEvent = { event ->
                            if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (event.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_BACK,
                                    AndroidKeyEvent.KEYCODE_ESCAPE,
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                        // Expand genres column and smoothly focus on first press!
                                        focusedSection = FocusedSection.GENRES
                                        isCollapsed = false
                                        initialFocusDone = true
                                        val target = lastFocusedGenreIndex.coerceIn(
                                            0,
                                            (displayGenres.size - 1).coerceAtLeast(0)
                                        )
                                        requestListFocusSmart(genreListState, getGenreRequester(target), target)
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        // Move into poster grid without jumping
                                        if (displayItems.isNotEmpty()) {
                                            focusedSection = FocusedSection.GRID
                                            initialFocusDone = true
                                            val target = lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
                                            requestGridFocusSmart(gridState, getGridRequester(target), target)
                                            true
                                        } else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        val nextIndex = index + 1
                                        if (nextIndex in displayCatalogs.indices) {
                                            requestListFocusSmart(catalogListState, getCatalogRequester(nextIndex), nextIndex)
                                            true
                                        } else {
                                            true
                                        }
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index > 0) {
                                            val prevIndex = index - 1
                                            requestListFocusSmart(catalogListState, getCatalogRequester(prevIndex), prevIndex)
                                            true
                                        } else {
                                            // ONLY jump to filter buttons if consciously pressing UP from index 0!
                                            focusedSection = FocusedSection.FILTERS
                                            val chip = when (uiState.mediaFilter) {
                                                "movie" -> filterMoviesRequester
                                                "series" -> filterShowsRequester
                                                else -> filterAllRequester
                                            }
                                            try {
                                                chip.requestFocus()
                                            } catch (_: Exception) {
                                                coroutineScope.launch {
                                                    for (attempt in 0..6) {
                                                        try {
                                                            chip.requestFocus()
                                                            break
                                                        } catch (_: Exception) {
                                                            delay(20)
                                                        }
                                                    }
                                                }
                                            }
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
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            // 18dp top padding ensures scaled cards never overflow into the top bar
                            contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = displayItems,
                                key = { index, _ -> index }
                            ) { index, item ->
                                WuPosterCard(
                                    item = item,
                                    focusRequester = getGridRequester(index),
                                    canFocus = initialFocusDone,
                                    onFocused = {
                                        focusedSection = FocusedSection.GRID
                                        lastFocusedGridIndex = index
                                    },
                                    onClick = {
                                        if (!item.id.startsWith("placeholder_")) {
                                            pendingDetailRestore = true
                                            lastFocusedGridIndex = index
                                            onNavigateToDetail(item.id, item.apiType, "")
                                        }
                                    },
                                    onPreviewKeyEvent = { event ->
                                        if (event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                                            when (event.nativeKeyEvent.keyCode) {
                                                // STRICT COLUMN NAVIGATION: Moving down always stays in the exact same column!
                                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    val nextRowIndex = index + numCols
                                                    if (nextRowIndex in displayItems.indices) {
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
                                                            (displayCatalogs.size - 1).coerceAtLeast(0)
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
                                                        if (rightIndex in displayItems.indices) {
                                                            requestGridFocusSmart(gridState, getGridRequester(rightIndex), rightIndex)
                                                            true
                                                        } else false
                                                    }
                                                }
                                                // Back / Escape key navigation
                                                AndroidKeyEvent.KEYCODE_BACK,
                                                AndroidKeyEvent.KEYCODE_ESCAPE -> {
                                                    focusedSection = FocusedSection.CATALOGS
                                                    val target = lastFocusedCatalogIndex.coerceIn(
                                                        0,
                                                        (displayCatalogs.size - 1).coerceAtLeast(0)
                                                    )
                                                    requestListFocusSmart(catalogListState, getCatalogRequester(target), target)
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

        // Main Horizontal Area (Hile 1: Sabit 5 Sütun)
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
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + expandHorizontally(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(130)),
                exit = slideOutHorizontally(
                    targetOffsetX = { -it },
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + shrinkHorizontally(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(130))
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

            // Column 3: Grid (Her zaman 5 sütun - Hile 1)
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
    isColumnActive: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    focusRequester: FocusRequester,
    canFocus: Boolean = true,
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
            .focusProperties {
                this.canFocus = canFocus
            }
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
