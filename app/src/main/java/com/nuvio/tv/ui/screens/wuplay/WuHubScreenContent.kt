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
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nuvio.tv.ui.util.dpadRepeatThrottle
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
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
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    var lastSelectedCategoryIndex by rememberSaveable { mutableIntStateOf(uiState.selectedCategoryIndex) }
    var lastSelectedCatalogIndex by rememberSaveable { mutableIntStateOf(uiState.selectedCatalogIndex) }

    // Stable focus restoration (identical to CatalogSeeAllScreen)
    val restoreFocusRequester = remember { FocusRequester() }
    var focusedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    var shouldRestoreFocus by rememberSaveable { mutableStateOf(false) }

    var genreSelectionJob by remember { mutableStateOf<Job?>(null) }
    var catalogSelectionJob by remember { mutableStateOf<Job?>(null) }
    // Non-null while a genre-focus retry loop is trying to land focus on that index;
    // ANY pill gaining focus (ours or the user's) clears it, so a late retry can
    // never yank focus back after the user already moved.
    var pendingGenreFocusTarget by remember { mutableStateOf<Int?>(null) }
    // Same abort guard for catalog focus retries (see pendingGenreFocusTarget)
    var pendingCatalogFocusTarget by remember { mutableStateOf<Int?>(null) }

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

    // One-press jump to the filter chips. The chips are gated by
    // canFocus = (focusedSection == FILTERS), so flip the gate first and wait for
    // recomposition to apply it; withFrameNanos resumes before composition, so
    // retry with real delays until the gate commits (imperceptible on success).
    fun requestFiltersFocus() {
        focusedSection = FocusedSection.FILTERS
        coroutineScope.launch {
            repeat(2) { withFrameNanos { } }
            repeat(6) {
                val chip = when (uiState.mediaFilter) {
                    "movie" -> filterMoviesRequester
                    "series" -> filterShowsRequester
                    else -> filterAllRequester
                }
                try {
                    chip.requestFocus()
                    return@launch
                } catch (_: Exception) {
                    delay(25)
                }
            }
        }
    }

    // Land on the COMMITTED catalog when entering the catalog column; sync the focus
    // cursor so a stale one can't jump to an old catalog. scrollToItem is suspend, so
    // scroll+focus run in a coroutine. forceIndex: after a category switch the VM
    // resets the catalog selection to 0, but local uiState is stale until the next
    // recomposition — pass 0 explicitly in that case.
    fun requestCatalogsFocus(forceIndex: Int = -1) {
        // User navigation wins over a pending detail-restore; leaving the flag set
        // keeps every catalog pill canFocus=false (dead menu with no escape).
        shouldRestoreFocus = false
        focusedSection = FocusedSection.CATALOGS
        val target = if (forceIndex >= 0) forceIndex
        else uiState.selectedCatalogIndex.coerceIn(
            0,
            (uiState.visibleCatalogs.size - 1).coerceAtLeast(0)
        )
        lastFocusedCatalogIndex = target
        pendingCatalogFocusTarget = target
        coroutineScope.launch {
            if (catalogListState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                try { catalogListState.scrollToItem(target) } catch (_: Exception) {}
            }
            // The canFocus gate above commits on the next recomposition; a request
            // issued before that is silently DENIED (dead press), never thrown.
            repeat(2) { withFrameNanos { } }
            repeat(6) {
                if (focusedSection != FocusedSection.CATALOGS) {
                    // Release the gate: a leaked target leaves only the stale pill
                    // focusable and the fallback lands on the OLD catalog.
                    pendingCatalogFocusTarget = null
                    return@launch
                }
                if (pendingCatalogFocusTarget != target) return@launch
                try {
                    getCatalogRequester(target).requestFocus()
                    pendingCatalogFocusTarget = null
                    return@launch
                }
                catch (_: Exception) { delay(20) }
            }
            pendingCatalogFocusTarget = null
        }
    }

    // Commit the highlighted catalog immediately, mirroring the debounce job's
    // own commit (cancelled here). Callers are never in the GRID, so the job's
    // GRID guard always holds and the grid resets to item 0.
    fun flushCatalogSelection(catalog: WuCatalog, index: Int) {
        catalogSelectionJob?.cancel()
        if (catalog.id >= 0 && index != uiState.selectedCatalogIndex) {
            lastFocusedGridIndex = 0
            onSelectCatalog(index)
            coroutineScope.launch { try { gridState.scrollToItem(0) } catch (_: Exception) {} }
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

    // Land on the COMMITTED category when entering the genres column (same contract
    // as requestCatalogsFocus). The column opens via AnimatedVisibility, so the
    // target pill may not be composed yet — retry until it can take focus.
    fun requestGenresFocus() {
        // User navigation wins over a pending detail-restore (see requestCatalogsFocus)
        shouldRestoreFocus = false
        focusedSection = FocusedSection.GENRES
        isCollapsed = false
        val target = uiState.selectedCategoryIndex.coerceIn(
            0,
            (displayGenres.size - 1).coerceAtLeast(0)
        )
        lastFocusedGenreIndex = target
        pendingGenreFocusTarget = target
        coroutineScope.launch {
            if (genreListState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                try { genreListState.scrollToItem(target) } catch (_: Exception) {}
            }
            // The column composes on the next frame (AnimatedVisibility), so an
            // immediate first attempt always fails — wait 2 frames, then retry on
            // real delays; 14 x 20ms covers the 200ms column slide animation.
            repeat(2) { withFrameNanos { } }
            repeat(14) {
                if (focusedSection != FocusedSection.GENRES || isCollapsed) {
                    // User moved on: release the steering gate, or the stale target
                    // stays the ONLY focusable pill and fallbacks land on the OLD category.
                    pendingGenreFocusTarget = null
                    return@launch
                }
                if (pendingGenreFocusTarget != target) return@launch // newer steering owns the gate
                try {
                    getGenreRequester(target).requestFocus()
                    pendingGenreFocusTarget = null
                    return@launch
                }
                catch (_: Exception) { delay(20) }
            }
            pendingGenreFocusTarget = null
        }
    }

    // Commit the highlighted category immediately, mirroring the debounce job's
    // own commit (which is cancelled here): fresh grid from item 0. Called when
    // leaving the genres column, so the job's GRID guard always holds.
    fun flushGenreSelection(genre: WuHubItem, index: Int): Boolean {
        genreSelectionJob?.cancel()
        val changed = !genre.slug.startsWith("placeholder_") && index != uiState.selectedCategoryIndex
        if (changed) {
            lastFocusedGridIndex = 0
            onSelectCategory(index)
            coroutineScope.launch { try { gridState.scrollToItem(0) } catch (_: Exception) {} }
        }
        return changed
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

    val focusedItemIndex = remember(displayItems, focusedItemKey, lastFocusedGridIndex) {
        if (displayItems.isEmpty()) return@remember 0
        val key = focusedItemKey
        if (key.isNullOrBlank()) return@remember lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
        displayItems.indexOfFirst { it.id == key }.takeIf { it >= 0 }
            ?: lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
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

    // Reset grid scroll & focused index ONLY when category or catalog actually changes —
    // never while the user is browsing the grid (they keep their spot when items swap)
    LaunchedEffect(uiState.selectedCategoryIndex, uiState.selectedCatalogIndex) {
        if (shouldRestoreFocus) return@LaunchedEffect
        if (lastSelectedCategoryIndex != uiState.selectedCategoryIndex || lastSelectedCatalogIndex != uiState.selectedCatalogIndex) {
            lastSelectedCategoryIndex = uiState.selectedCategoryIndex
            lastSelectedCatalogIndex = uiState.selectedCatalogIndex
            if (focusedSection != FocusedSection.GRID) {
                lastFocusedGridIndex = 0
                focusedItemKey = null
                try { gridState.scrollToItem(0) } catch (_: Exception) {}
            }
        }
    }

    // When items update: reset to top only if the user isn't in the grid; if they ARE,
    // the page changed under them — keep their position and re-land focus on the same
    // index of the new list (the previously focused card no longer exists).
    LaunchedEffect(uiState.items) {
        if (shouldRestoreFocus) return@LaunchedEffect
        if (focusedSection != FocusedSection.GRID) {
            lastFocusedGridIndex = 0
            focusedItemKey = null
            try { gridState.scrollToItem(0) } catch (_: Exception) {}
        } else if (uiState.items.isNotEmpty()) {
            val target = lastFocusedGridIndex.coerceIn(0, uiState.items.lastIndex)
            lastFocusedGridIndex = target
            focusedItemKey = uiState.items.getOrNull(target)?.id
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                try { gridState.scrollToItem(target) } catch (_: Exception) {}
            }
            repeat(2) { withFrameNanos { } }
            for (attempt in 0..8) {
                // Never yank focus back into the grid if the user already left it
                if (focusedSection != FocusedSection.GRID) break
                try {
                    // Target card carries restoreFocusRequester (isTarget matches focusedItemKey)
                    restoreFocusRequester.requestFocus()
                    break
                } catch (_: Exception) {
                    delay(20)
                }
            }
        }
    }

    // Restore focus to exact card when returning from detail page (immediate focus, just like CatalogSeeAllScreen)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Only restore after a DETAIL round-trip (recomposed section == GRID).
                // An in-place resume while browsing the columns must not yank focus
                // to the grid and collapse the genre column.
                if (focusedItemKey != null && focusedSection == FocusedSection.GRID) {
                    shouldRestoreFocus = true
                    isCollapsed = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(shouldRestoreFocus, displayItems.size, focusedItemKey) {
        if (!shouldRestoreFocus) return@LaunchedEffect
        if (displayItems.isEmpty()) return@LaunchedEffect

        val targetIndex = focusedItemIndex.coerceIn(0, displayItems.lastIndex)
        val isTargetVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
        if (!isTargetVisible) {
            gridState.scrollToItem(targetIndex)
        }
        for (attempt in 0..5) {
            // If the user moved before the restore landed, their navigation wins:
            // release the flag or every catalog pill stays canFocus=false (dead menu).
            if (focusedSection != FocusedSection.GRID) break
            try {
                restoreFocusRequester.requestFocus()
                break
            } catch (_: Exception) {
                delay(25)
            }
        }
        // Always clear: a stuck shouldRestoreFocus permanently gates every
        // catalog pill's canFocus and short-circuits the reset effects.
        shouldRestoreFocus = false
    }



    // Back handling on TV remote: Filters/Grid -> Catalogs -> Genres -> Home
    BackHandler(enabled = isCollapsed || focusedSection == FocusedSection.GRID || focusedSection == FocusedSection.FILTERS || focusedSection == FocusedSection.CATALOGS) {
        if (focusedSection == FocusedSection.FILTERS) {
            requestCatalogsFocus()
        } else if (focusedSection == FocusedSection.GRID) {
            requestCatalogsFocus()
        } else {
            requestGenresFocus()
        }
    }

    val isSidebarExpanded = LocalSidebarExpanded.current
    val contentFocusRequester = LocalContentFocusRequester.current

    // Restore focus to Genre (or active section) when returning from the left navigation drawer
    LaunchedEffect(isSidebarExpanded) {
        if (!isSidebarExpanded) {
            if (shouldRestoreFocus) return@LaunchedEffect
            delay(40)
            if (!isCollapsed) {
                requestGenresFocus()
            } else {
                when (focusedSection) {
                    FocusedSection.GRID -> {
                        val target = lastFocusedGridIndex.coerceIn(0, (displayItems.size - 1).coerceAtLeast(0))
                        // Target card carries restoreFocusRequester, not getGridRequester —
                        // requesting the per-index one always fails silently and focus drops to the top.
                        try {
                            restoreFocusRequester.requestFocus()
                        } catch (_: Exception) {
                            try { getGridRequester(target).requestFocus() } catch (_: Exception) {}
                        }
                    }
                    else -> {
                        requestCatalogsFocus()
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
                if (shouldRestoreFocus || (isCollapsed && focusedSection == FocusedSection.GRID)) {
                    restoreFocusRequester
                } else if (!isCollapsed) {
                    val target = uiState.selectedCategoryIndex.coerceIn(
                        0,
                        (displayGenres.size - 1).coerceAtLeast(0)
                    )
                    getGenreRequester(target)
                } else {
                    val target = uiState.selectedCatalogIndex.coerceIn(0, (displayCatalogs.size - 1).coerceAtLeast(0))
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
            // Genre column title (slides in/out with column 1)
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
                        requestCatalogsFocus()
                    },
                    onNavigateLeft = {
                        requestGenresFocus()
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
                        requestCatalogsFocus()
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
                        requestCatalogsFocus()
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
                    .dpadRepeatThrottle()
            ) {
                itemsIndexed(
                    items = displayGenres,
                    key = { index, _ -> index }
                ) { index, genre ->
                    val isColumnFocused = focusedSection == FocusedSection.GENRES
                    // Instant focus tracking, same as the catalog column (no ghost lag).
                    val isSelected = !genre.slug.startsWith("placeholder_") &&
                        index == if (isColumnFocused) lastFocusedGenreIndex else uiState.selectedCategoryIndex
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = genre.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        activeColor = AccentColor,
                        selectedBackgroundColor = FocusMutedColor,
                        focusRequester = getGenreRequester(index),
                        // While re-entry steers focus, only the target pill is focusable —
                        // the focus system's fallback search cannot land on an old pill
                        canFocus = !isCollapsed && (pendingGenreFocusTarget == null || pendingGenreFocusTarget == index),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            // Stray landing while re-entry steers focus to
                            // pendingGenreFocusTarget: ignore — must not clear the
                            // pending target, stomp the cursor, or schedule a commit
                            // (that is exactly what re-selected the OLD category).
                            val strayLanding = focused && pendingGenreFocusTarget != null && index != pendingGenreFocusTarget
                            if (!strayLanding) {
                            if (focused) pendingGenreFocusTarget = null
                            if (focused && !shouldRestoreFocus && focusedSection != FocusedSection.CATALOGS && focusedSection != FocusedSection.GRID) {
                                focusedSection = FocusedSection.GENRES
                                lastFocusedGenreIndex = index
                                initialFocusDone = true
                                // Debounce category selection so rapid scrolling doesn't lag
                                genreSelectionJob?.cancel()
                                genreSelectionJob = coroutineScope.launch {
                                    delay(150)
                                    if (!genre.slug.startsWith("placeholder_") && index != uiState.selectedCategoryIndex) {
                                        lastFocusedCatalogIndex = 0
                                        try { catalogListState.scrollToItem(0) } catch (_: Exception) {}
                                        // Don't yank the grid if the user already moved into it
                                        if (focusedSection != FocusedSection.GRID) {
                                            lastFocusedGridIndex = 0
                                            try { gridState.scrollToItem(0) } catch (_: Exception) {}
                                        }
                                        onSelectCategory(index)
                                    }
                                }
                            }
                            } // !strayLanding
                        },
                        onPreviewKeyEvent = { event ->
                            val native = event.nativeKeyEvent
                            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (native.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        // Flush the pending 150ms selection so a fast grid
                                        // round-trip lands back on THIS category, not the
                                        // still-uncommitted old one
                                        val categoryChanged = flushGenreSelection(genre, index)
                                        isCollapsed = true
                                        initialFocusDone = true
                                        // A category switch resets the VM catalog selection to
                                        // 0; local uiState stays stale until recomposition
                                        requestCatalogsFocus(if (categoryChanged) 0 else -1)
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        if (index == displayGenres.lastIndex) true else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index == 0) {
                                            // Leaving the column commits the highlighted category
                                            flushGenreSelection(genre, index)
                                            // One press up from the top category jumps to filter chips
                                            requestFiltersFocus()
                                            true
                                        } else false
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
                    .dpadRepeatThrottle()
            ) {
                itemsIndexed(
                    items = displayCatalogs,
                    key = { index, _ -> index }
                ) { index, catalog ->
                    val isColumnFocused = focusedSection == FocusedSection.CATALOGS
                    // Visual selection tracks FOCUS instantly while in this column (no
                    // 150ms debounce lag = no lingering ghost); elsewhere it shows the
                    // committed selection so the active catalog stays visible from the grid.
                    val isSelected = catalog.id >= 0 &&
                        index == if (isColumnFocused) lastFocusedCatalogIndex else uiState.selectedCatalogIndex
                    var isItemFocused by remember { mutableStateOf(false) }

                    WuTextPillItem(
                        text = catalog.name,
                        isSelected = isSelected,
                        isFocused = isItemFocused && isColumnFocused,
                        activeColor = AccentColor,
                        selectedBackgroundColor = FocusMutedColor,
                        focusRequester = getCatalogRequester(index),
                        // Same steering gate as genres (see there)
                        canFocus = !shouldRestoreFocus && (pendingCatalogFocusTarget == null || pendingCatalogFocusTarget == index),
                        onFocusChanged = { focused ->
                            isItemFocused = focused
                            // Stray landing while re-entry steers focus: ignore (see genres)
                            val strayLanding = focused && pendingCatalogFocusTarget != null && index != pendingCatalogFocusTarget
                            if (!strayLanding) {
                            if (focused) pendingCatalogFocusTarget = null
                            if (focused && !shouldRestoreFocus && focusedSection != FocusedSection.GENRES && focusedSection != FocusedSection.GRID) {
                                focusedSection = FocusedSection.CATALOGS
                                lastFocusedCatalogIndex = index
                                initialFocusDone = true
                                catalogSelectionJob?.cancel()
                                catalogSelectionJob = coroutineScope.launch {
                                    delay(150)
                                    if (catalog.id >= 0 && index != uiState.selectedCatalogIndex) {
                                        // Don't yank the grid if the user already moved into it
                                        if (focusedSection != FocusedSection.GRID) {
                                            lastFocusedGridIndex = 0
                                            try { gridState.scrollToItem(0) } catch (_: Exception) {}
                                        }
                                        onSelectCatalog(index)
                                    }
                                }
                            }
                            } // !strayLanding
                        },
                        onPreviewKeyEvent = { event ->
                            val native = event.nativeKeyEvent
                            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                when (native.keyCode) {
                                    AndroidKeyEvent.KEYCODE_BACK,
                                    AndroidKeyEvent.KEYCODE_ESCAPE,
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                        // Exit-flush: commit the highlighted catalog so a fast
                                        // genres round-trip returns to it, not the old one
                                        flushCatalogSelection(catalog, index)
                                        // Return to genres column on the COMMITTED category
                                        initialFocusDone = true
                                        requestGenresFocus()
                                        true
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        // Move into poster grid without jumping
                                        if (displayItems.isNotEmpty()) {
                                            // Exit-flush: commit the highlighted catalog so a
                                            // fast grid round-trip returns to it (grid resets
                                            // to item 0, matching the debounce job's behavior)
                                            flushCatalogSelection(catalog, index)
                                            focusedSection = FocusedSection.GRID
                                            initialFocusDone = true
                                            val target = lastFocusedGridIndex.coerceIn(0, displayItems.lastIndex)
                                            focusedItemKey = displayItems.getOrNull(target)?.id
                                            try {
                                                restoreFocusRequester.requestFocus()
                                            } catch (_: Exception) {
                                                try { getGridRequester(target).requestFocus() } catch (_: Exception) {}
                                            }
                                            true
                                        } else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                        if (index == displayCatalogs.lastIndex) true else false
                                    }
                                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                        if (index > 0) {
                                            false
                                        } else {
                                            // Exit-flush: commit the highlighted catalog
                                            flushCatalogSelection(catalog, index)
                                            // Jump to filter chips if pressing UP from index 0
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
                                .focusRestorer(restoreFocusRequester)
                                .dpadRepeatThrottle()
                        ) {
                            itemsIndexed(
                                items = displayItems,
                                // Merged catalog rows can repeat an item id — a duplicate
                                // LazyGrid key crashes the whole grid composition (content
                                // never renders); suffix the index to keep keys unique.
                                key = { index, item -> "${index}_${item.id.ifBlank { "item" }}" }
                            ) { index, item ->
                                val itemFocusKey = item.id
                                // focusedItemIndex resolves key->index with a positional fallback,
                                // so exactly ONE card carries restoreFocusRequester; a bare key
                                // match can leave it unattached (refreshed list) or attach it to
                                // duplicates — both make requestFocus throw silently.
                                val isTarget = index == focusedItemIndex
                                WuPosterCard(
                                    item = item,
                                    focusRequester = if (isTarget) restoreFocusRequester else getGridRequester(index),
                                    canFocus = initialFocusDone,
                                    onFocused = {
                                        if (shouldRestoreFocus && focusedItemKey != null && itemFocusKey != focusedItemKey) {
                                            return@WuPosterCard
                                        }
                                        focusedSection = FocusedSection.GRID
                                        lastFocusedGridIndex = index
                                        focusedItemKey = itemFocusKey
                                    },
                                    onClick = {
                                        if (!item.id.startsWith("placeholder_")) {
                                            focusedItemKey = itemFocusKey
                                            lastFocusedGridIndex = index
                                            onNavigateToDetail(item.id, item.apiType, "")
                                        }
                                    },
                                    onPreviewKeyEvent = { event ->
                                        val native = event.nativeKeyEvent
                                        if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                            when (native.keyCode) {
                                                // Top row guard: consume UP so focus does not escape to header
                                                AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                                    if (index < numCols) true else false
                                                }
                                                // Bottom row guard: consume DOWN if there is no row below
                                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    if (index + numCols >= displayItems.size) true else false
                                                }
                                                // Left key navigation: if at column 0, navigate back to Catalogs column
                                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    if (index % numCols == 0) {
                                                        requestCatalogsFocus()
                                                        true
                                                    } else false
                                                }
                                                // Right key navigation: consume at right edge of grid
                                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    if ((index + 1) % numCols == 0) true else false
                                                }
                                                // Back / Escape key navigation: return to Catalogs column
                                                AndroidKeyEvent.KEYCODE_BACK,
                                                AndroidKeyEvent.KEYCODE_ESCAPE -> {
                                                    requestCatalogsFocus()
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
            // Column 1: Genres (slides in/out)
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
    onFocused: () -> Unit,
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
                    if (state.isFocused) onFocused()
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
