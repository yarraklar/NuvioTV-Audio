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

    private var screenGeneration = 0
    private var itemsGeneration = 0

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

        val gen = ++screenGeneration
        val slug = categories[index].slug

        _uiState.update {
            it.copy(
                selectedCategoryIndex = index,
                selectedCatalogIndex = 0
            )
        }

        loadScreenJob?.cancel()

        val cachedScreen = screensCache[slug]
        if (cachedScreen != null) {
            applyScreenData(cachedScreen, 0, gen)
            return
        }

        loadScreenJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingScreen = true, error = null) }
            if (_uiState.value.visibleCatalogs.isNotEmpty()) {
                kotlinx.coroutines.delay(140)
            }
            if (gen != screenGeneration) return@launch

            val result = repository.getHubScreen(hubRef, slug)
            if (gen != screenGeneration) return@launch

            result.fold(
                onSuccess = { screen ->
                    screensCache[slug] = screen
                    applyScreenData(screen, 0, gen)
                },
                onFailure = { err ->
                    if (gen == screenGeneration) {
                        _uiState.update {
                            it.copy(
                                isLoadingScreen = false,
                                error = err.message ?: "Failed to load screen data"
                            )
                        }
                    }
                }
            )
        }
    }

    private fun applyScreenData(
        screen: com.nuvio.tv.data.remote.wuplay.WuScreenData,
        targetCatalogIndex: Int = 0,
        generation: Int = screenGeneration
    ) {
        if (generation != screenGeneration) return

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

        val gen = ++itemsGeneration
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
            if (_uiState.value.items.isNotEmpty()) {
                kotlinx.coroutines.delay(140)
            }
            if (gen != itemsGeneration) return@launch

            val result = repository.getCatalogItems(catalog, currentFilter)
            if (gen != itemsGeneration) return@launch

            result.fold(
                onSuccess = { items ->
                    itemsCache[cacheKey] = items
                    if (gen == itemsGeneration) {
                        _uiState.update {
                            it.copy(
                                items = items,
                                isLoadingItems = false
                            )
                        }
                    }
                },
                onFailure = { err ->
                    if (gen == itemsGeneration) {
                        _uiState.update {
                            it.copy(
                                isLoadingItems = false,
                                error = err.message ?: "Failed to load items"
                            )
                        }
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
