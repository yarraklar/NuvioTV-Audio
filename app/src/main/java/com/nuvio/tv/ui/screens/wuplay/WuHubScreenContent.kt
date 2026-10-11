package com.nuvio.tv.ui.screens.wuplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.theme.NuvioTheme

@OptIn(ExperimentalTvMaterial3Api::class)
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
    val posterCardStyle = PosterCardDefaults.Style

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = NuvioTheme.spacing.xxxl)
    ) {
        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

        if (showBuiltInHeader) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
        }

        // Category Chips (Decades / Genres)
        if (uiState.categories.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
            ) {
                itemsIndexed(uiState.categories, key = { _, cat -> cat.slug }) { index, category ->
                    FilterChip(
                        selected = index == uiState.selectedCategoryIndex,
                        onClick = { onSelectCategory(index) },
                        colors = FilterChipDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground,
                            selectedContainerColor = NuvioTheme.colors.Secondary.copy(alpha = 0.25f),
                            focusedSelectedContainerColor = NuvioTheme.colors.Secondary,
                            contentColor = NuvioTheme.colors.TextSecondary,
                            focusedContentColor = NuvioTheme.colors.TextPrimary,
                            selectedContentColor = NuvioTheme.colors.TextPrimary,
                            focusedSelectedContentColor = NuvioTheme.colors.TextPrimary
                        ),
                        shape = FilterChipDefaults.shape(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
        }

        // Filter Chips (All, Movies, Series)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            listOf(
                "all" to stringResource(R.string.wu_filter_all),
                "movie" to stringResource(R.string.wu_filter_movies),
                "series" to stringResource(R.string.wu_filter_series)
            ).forEach { (key, label) ->
                FilterChip(
                    selected = uiState.mediaFilter == key,
                    onClick = { onSelectFilter(key) },
                    colors = FilterChipDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        focusedContainerColor = NuvioTheme.colors.FocusBackground,
                        selectedContainerColor = NuvioTheme.colors.Secondary.copy(alpha = 0.25f),
                        focusedSelectedContainerColor = NuvioTheme.colors.Secondary,
                        contentColor = NuvioTheme.colors.TextSecondary,
                        focusedContentColor = NuvioTheme.colors.TextPrimary,
                        selectedContentColor = NuvioTheme.colors.TextPrimary,
                        focusedSelectedContentColor = NuvioTheme.colors.TextPrimary
                    ),
                    shape = FilterChipDefaults.shape(shape = RoundedCornerShape(20.dp))
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Section / Catalog Chips
        if (uiState.visibleCatalogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
            ) {
                itemsIndexed(uiState.visibleCatalogs, key = { _, cat -> "${cat.id}_${cat.sourceId}" }) { index, catalog ->
                    FilterChip(
                        selected = index == uiState.selectedCatalogIndex,
                        onClick = { onSelectCatalog(index) },
                        colors = FilterChipDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundCard,
                            focusedContainerColor = NuvioTheme.colors.FocusBackground,
                            selectedContainerColor = NuvioTheme.colors.Secondary.copy(alpha = 0.25f),
                            focusedSelectedContainerColor = NuvioTheme.colors.Secondary,
                            contentColor = NuvioTheme.colors.TextSecondary,
                            focusedContentColor = NuvioTheme.colors.TextPrimary,
                            selectedContentColor = NuvioTheme.colors.TextPrimary,
                            focusedSelectedContentColor = NuvioTheme.colors.TextPrimary
                        ),
                        shape = FilterChipDefaults.shape(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text(
                            text = catalog.name,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

        // Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                uiState.isLoadingCategories || uiState.isLoadingScreen || uiState.isLoadingItems -> {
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
                        columns = GridCells.Adaptive(minSize = posterCardStyle.width),
                        contentPadding = PaddingValues(
                            top = NuvioTheme.spacing.sm,
                            bottom = NuvioTheme.spacing.xxxl
                        ),
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { index, item -> "${item.id}_${item.apiType}_$index" }
                        ) { _, item ->
                            GridContentCard(
                                item = item,
                                posterCardStyle = posterCardStyle,
                                showLabel = true,
                                onClick = { onNavigateToDetail(item.id, item.apiType, "") }
                            )
                        }
                    }
                }
            }
        }
    }
}
