package com.nuvio.tv.ui.screens.wuplay

import com.nuvio.tv.data.repository.WuplayRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DecadesViewModel @Inject constructor(
    repository: WuplayRepository
) : WuHubViewModel(repository, "decades")
