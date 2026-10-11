package com.nuvio.tv.ui.screens.wuplay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R

@Composable
fun DecadesScreen(
    showBuiltInHeader: Boolean = true,
    viewModel: DecadesViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    WuHubScreenContent(
        title = stringResource(R.string.nav_decades),
        showBuiltInHeader = showBuiltInHeader,
        uiState = uiState,
        onSelectCategory = viewModel::selectCategory,
        onSelectFilter = viewModel::setMediaFilter,
        onSelectCatalog = viewModel::selectCatalog,
        onRetry = viewModel::retry,
        onNavigateToDetail = onNavigateToDetail
    )
}
