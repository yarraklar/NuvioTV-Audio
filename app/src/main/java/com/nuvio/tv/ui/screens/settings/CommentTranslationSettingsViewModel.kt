package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.local.CommentTranslationPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommentTranslationSettingsUiState(
    val sourceLanguage: String = CommentTranslationPreferences.SOURCE_AUTO,
    val targetLanguage: String = CommentTranslationPreferences.TARGET_APP_DEFAULT
)

@HiltViewModel
class CommentTranslationSettingsViewModel @Inject constructor(
    private val preferences: CommentTranslationPreferences
) : ViewModel() {

    val uiState: StateFlow<CommentTranslationSettingsUiState> = combine(
        preferences.sourceLanguage,
        preferences.targetLanguage
    ) { source, target ->
        CommentTranslationSettingsUiState(
            sourceLanguage = source,
            targetLanguage = target
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CommentTranslationSettingsUiState()
    )

    fun setSourceLanguage(code: String) {
        viewModelScope.launch {
            preferences.setSourceLanguage(code)
        }
    }

    fun setTargetLanguage(code: String) {
        viewModelScope.launch {
            preferences.setTargetLanguage(code)
        }
    }
}
