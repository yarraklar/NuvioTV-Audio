package com.nuvio.tv.ui.screens.wuplay

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.remote.wuplay.WuCatalog
import com.nuvio.tv.data.remote.wuplay.WuHubItem
import com.nuvio.tv.data.repository.WuplayRepository
import com.nuvio.tv.domain.model.MetaPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WuHubUiState(
    val hubRef: String,
    val categories: List<WuHubItem> = emptyList(),
    val selectedCategoryIndex: Int = 0,
    val mediaFilter: String = "all", // "all", "movie", "series"
    val allCatalogs: List<WuCatalog> = emptyList(),
    val visibleCatalogs: List<WuCatalog> = emptyList(),
    val selectedCatalogIndex: Int = 0,
    val items: List<MetaPreview> = emptyList(),
    val isLoadingCategories: Boolean = false,
    val isLoadingScreen: Boolean = false,
    val isLoadingItems: Boolean = false,
    val error: String? = null
)

abstract class WuHubViewModel(
    private val repository: WuplayRepository,
    val hubRef: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(WuHubUiState(hubRef = hubRef))
    val uiState: StateFlow<WuHubUiState> = _uiState.asStateFlow()

    private var loadScreenJob: Job? = null
    private var loadItemsJob: Job? = null

    private val screensCache = mutableMapOf<String, com.nuvio.tv.data.remote.wuplay.WuScreenData>()
    private val itemsCache = mutableMapOf<String, List<MetaPreview>>()
    private val selectedCatalogPerGenre = mutableMapOf<String, Int>()

    init {
        loadCategories()
    }

    fun loadCategories() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCategories = true, error = null) }
            val result = repository.getCategories(hubRef)
            result.fold(
                onSuccess = { items ->
                    _uiState.update {
                        it.copy(
                            categories = items,
                            isLoadingCategories = false,
                            selectedCategoryIndex = 0
                        )
                    }
                    if (items.isNotEmpty()) {
                        selectCategory(0)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingCategories = false,
                            error = err.message ?: "Failed to load categories"
                        )
                    }
                }
            )
        }
    }

    fun selectCategory(index: Int) {
        val categories = _uiState.value.categories
        if (index !in categories.indices) return

        // If the genre has not changed and catalogs are already populated, keep existing state
        if (index == _uiState.value.selectedCategoryIndex && _uiState.value.visibleCatalogs.isNotEmpty()) {
            return
        }

        val slug = categories[index].slug
        val targetCatalogIndex = selectedCatalogPerGenre[slug] ?: 0

        _uiState.update {
            it.copy(
                selectedCategoryIndex = index,
                selectedCatalogIndex = targetCatalogIndex,
                allCatalogs = emptyList(),
                visibleCatalogs = emptyList()
            )
        }

        loadScreenJob?.cancel()

        val cachedScreen = screensCache[slug]
        if (cachedScreen != null) {
            applyScreenData(cachedScreen, targetCatalogIndex)
            return
        }

        loadScreenJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingScreen = true, error = null) }
            kotlinx.coroutines.delay(160)
            val result = repository.getHubScreen(hubRef, slug)
            result.fold(
                onSuccess = { screen ->
                    screensCache[slug] = screen
                    applyScreenData(screen, targetCatalogIndex)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingScreen = false,
                            error = err.message ?: "Failed to load screen data"
                        )
                    }
                }
            )
        }
    }

    private fun applyScreenData(
        screen: com.nuvio.tv.data.remote.wuplay.WuScreenData,
        targetCatalogIndex: Int = 0
    ) {
        val catalogsById = screen.catalogs.associateBy { it.id }
        val sortedCatalogs = screen.rows.mapNotNull { row -> catalogsById[row.catalogId] }
            .ifEmpty { screen.catalogs }

        val visible = sortedCatalogs.filter {
            repository.mediaMatches(it.mediaType, _uiState.value.mediaFilter)
        }

        val safeCatalogIndex = targetCatalogIndex.coerceIn(0, (visible.size - 1).coerceAtLeast(0))

        _uiState.update {
            it.copy(
                allCatalogs = sortedCatalogs,
                visibleCatalogs = visible,
                selectedCatalogIndex = safeCatalogIndex,
                isLoadingScreen = false
            )
        }

        if (visible.isNotEmpty()) {
            selectCatalog(safeCatalogIndex)
        }
    }

    fun setMediaFilter(filter: String) {
        if (_uiState.value.mediaFilter == filter) return
        val currentAll = _uiState.value.allCatalogs
        val visible = currentAll.filter {
            repository.mediaMatches(it.mediaType, filter)
        }
        _uiState.update {
            it.copy(
                mediaFilter = filter,
                visibleCatalogs = visible,
                selectedCatalogIndex = 0
            )
        }
        if (visible.isNotEmpty()) {
            selectCatalog(0)
        }
    }

    fun selectCatalog(index: Int) {
        val visible = _uiState.value.visibleCatalogs
        if (index !in visible.indices) return

        val currentGenreSlug = _uiState.value.categories
            .getOrNull(_uiState.value.selectedCategoryIndex)?.slug
        if (currentGenreSlug != null) {
            selectedCatalogPerGenre[currentGenreSlug] = index
        }

        val catalog = visible[index]
        val currentFilter = _uiState.value.mediaFilter
        val cacheKey = "${catalog.id}_${catalog.sourceId}_$currentFilter"

        _uiState.update {
            it.copy(
                selectedCatalogIndex = index,
                isLoadingItems = true,
                error = null
            )
        }

        val cachedItems = itemsCache[cacheKey]
        if (cachedItems != null) {
            _uiState.update {
                it.copy(
                    items = cachedItems,
                    isLoadingItems = false
                )
            }
            return
        }

        loadItemsJob?.cancel()
        loadItemsJob = viewModelScope.launch {
            kotlinx.coroutines.delay(160)
            val result = repository.getCatalogItems(catalog, currentFilter)
            result.fold(
                onSuccess = { items ->
                    itemsCache[cacheKey] = items
                    _uiState.update {
                        it.copy(
                            items = items,
                            isLoadingItems = false
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingItems = false,
                            error = err.message ?: "Failed to load items"
                        )
                    }
                }
            )
        }
    }

    fun retry() {
        val state = _uiState.value
        if (state.categories.isEmpty()) {
            loadCategories()
        } else if (state.visibleCatalogs.isEmpty()) {
            selectCategory(state.selectedCategoryIndex)
        } else {
            selectCatalog(state.selectedCatalogIndex)
        }
    }
}
