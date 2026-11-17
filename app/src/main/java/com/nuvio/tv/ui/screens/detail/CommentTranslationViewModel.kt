package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.local.CommentTranslationLanguages
import com.nuvio.tv.data.local.CommentTranslationPreferences
import com.nuvio.tv.data.repository.TraktCommentTranslationService
import com.nuvio.tv.data.repository.TranslatedCommentResult
import com.nuvio.tv.domain.model.TraktCommentReview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

private const val BATCH_TRANSLATION_CONCURRENCY = 3

/**
 * Isolated ViewModel managing per-list and per-comment Trakt comment translation state.
 * Shared across [CommentsSection] and [CommentOverlay] on the same detail backstack entry
 * without modifying [MetaDetailsViewModel] or [MetaDetailsUiState].
 */
@HiltViewModel
class CommentTranslationViewModel @Inject constructor(
    private val translationService: TraktCommentTranslationService,
    private val preferences: CommentTranslationPreferences
) : ViewModel() {

    var translateAllEnabled by mutableStateOf(false)
        private set

    var isBatchTranslating by mutableStateOf(false)
        private set

    var languageRevision by mutableIntStateOf(0)
        private set

    val perCommentOverrides = mutableStateMapOf<Long, Boolean>()
    val translations = mutableStateMapOf<Long, TranslatedCommentResult>()
    val translatingIds = mutableStateMapOf<Long, Boolean>()
    val failedIds = mutableStateMapOf<Long, Boolean>()

    private var storedSourceLanguage: String = CommentTranslationPreferences.SOURCE_AUTO
    private var storedTargetLanguage: String = CommentTranslationPreferences.TARGET_APP_DEFAULT
    private var activeScopeKey: String? = null
    private var activeLanguagePair: Pair<String, String> = currentLanguagePair()

    private var batchJob: Job? = null
    private val singleJobs = mutableMapOf<Long, Job>()

    init {
        viewModelScope.launch {
            combine(
                preferences.sourceLanguage,
                preferences.targetLanguage
            ) { source, target ->
                source to target
            }.collect { (source, target) ->
                storedSourceLanguage = source
                storedTargetLanguage = target
                val resolvedPair = currentLanguagePair()
                if (resolvedPair != activeLanguagePair) {
                    resetForLanguageChange(resolvedPair)
                }
                languageRevision += 1
            }
        }
    }

    fun isShowingTranslation(commentId: Long): Boolean {
        return perCommentOverrides[commentId] ?: translateAllEnabled
    }

    fun isTranslating(commentId: Long): Boolean {
        return translatingIds[commentId] == true
    }

    fun hasFailed(commentId: Long): Boolean {
        return failedIds[commentId] == true
    }

    fun translationFor(commentId: Long): TranslatedCommentResult? {
        return translations[commentId]
    }

    fun currentTargetLanguage(): String = currentLanguagePair().second

    fun syncComments(comments: List<TraktCommentReview>, scopeKey: String) {
        val currentPair = currentLanguagePair()
        if (activeScopeKey != scopeKey) {
            activeScopeKey = scopeKey
            cancelAllJobs()
            translateAllEnabled = false
            isBatchTranslating = false
            perCommentOverrides.clear()
            translations.clear()
            translatingIds.clear()
            failedIds.clear()
            activeLanguagePair = currentPair
        } else if (currentPair != activeLanguagePair) {
            resetForLanguageChange(currentPair)
        }

        val (sourceLang, targetLang) = activeLanguagePair
        for (review in comments) {
            if (review.id !in translations) {
                translationService.getCached(
                    text = review.comment,
                    sourceLang = sourceLang,
                    targetLang = targetLang
                )?.let { cached ->
                    translations[review.id] = cached
                }
            }
        }

        if (translateAllEnabled) {
            val pending = comments.filter { review ->
                !review.hasSpoilerContent &&
                    review.id !in translations &&
                    review.id !in translatingIds &&
                    perCommentOverrides[review.id] != false
            }
            if (pending.isNotEmpty() && batchJob?.isActive != true) {
                startBatchTranslation(pending)
            }
        }
    }

    fun toggleTranslateAll(comments: List<TraktCommentReview>) {
        if (translateAllEnabled || isBatchTranslating) {
            cancelAllJobs()
            translateAllEnabled = false
            isBatchTranslating = false
            perCommentOverrides.clear()
            translatingIds.clear()
            failedIds.clear()
            return
        }

        translateAllEnabled = true
        perCommentOverrides.clear()
        failedIds.clear()
        val (sourceLang, targetLang) = currentLanguagePair()
        for (review in comments) {
            if (review.id !in translations) {
                translationService.getCached(review.comment, sourceLang, targetLang)?.let { cached ->
                    translations[review.id] = cached
                }
            }
        }
        val toTranslate = comments.filter { review ->
            !review.hasSpoilerContent && review.id !in translations
        }
        if (toTranslate.isNotEmpty()) {
            startBatchTranslation(toTranslate)
        } else {
            isBatchTranslating = false
        }
    }

    fun toggleSingleComment(review: TraktCommentReview, spoilerRevealed: Boolean) {
        if (review.hasSpoilerContent && !spoilerRevealed) return

        val commentId = review.id
        if (isTranslating(commentId)) {
            singleJobs.remove(commentId)?.cancel()
            translatingIds.remove(commentId)
            perCommentOverrides[commentId] = false
            return
        }

        val showing = isShowingTranslation(commentId)
        if (showing && hasFailed(commentId)) {
            failedIds.remove(commentId)
            launchSingleTranslation(review)
            return
        }

        if (showing) {
            perCommentOverrides[commentId] = false
            return
        }

        perCommentOverrides[commentId] = true
        failedIds.remove(commentId)
        val (sourceLang, targetLang) = currentLanguagePair()
        if (commentId !in translations) {
            val cached = translationService.getCached(review.comment, sourceLang, targetLang)
            if (cached != null) {
                translations[commentId] = cached
            } else {
                launchSingleTranslation(review)
            }
        }
    }

    fun ensureTranslatedIfNeeded(review: TraktCommentReview, spoilerRevealed: Boolean) {
        if (!spoilerRevealed) return
        val commentId = review.id
        if (!isShowingTranslation(commentId)) return
        if (commentId in translations || isTranslating(commentId) || hasFailed(commentId)) return

        val (sourceLang, targetLang) = currentLanguagePair()
        val cached = translationService.getCached(review.comment, sourceLang, targetLang)
        if (cached != null) {
            translations[commentId] = cached
            return
        }
        launchSingleTranslation(review)
    }

    private fun startBatchTranslation(targets: List<TraktCommentReview>) {
        batchJob?.cancel()
        val (sourceLang, targetLang) = currentLanguagePair()
        isBatchTranslating = true
        lateinit var launchedJob: Job
        launchedJob = viewModelScope.launch {
            val semaphore = Semaphore(BATCH_TRANSLATION_CONCURRENCY)
            try {
                coroutineScope {
                    targets.map { review ->
                        async {
                            semaphore.withPermit {
                                if (review.id in translations || perCommentOverrides[review.id] == false) {
                                    return@withPermit
                                }
                                translateIntoState(review, sourceLang, targetLang)
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                if (batchJob === launchedJob) {
                    isBatchTranslating = false
                }
            }
        }
        batchJob = launchedJob
    }

    private fun launchSingleTranslation(review: TraktCommentReview) {
        singleJobs.remove(review.id)?.cancel()
        val (sourceLang, targetLang) = currentLanguagePair()
        lateinit var launchedJob: Job
        launchedJob = viewModelScope.launch {
            try {
                translateIntoState(review, sourceLang, targetLang)
            } finally {
                if (singleJobs[review.id] === launchedJob) {
                    singleJobs.remove(review.id)
                }
            }
        }
        singleJobs[review.id] = launchedJob
    }

    private suspend fun translateIntoState(
        review: TraktCommentReview,
        sourceLang: String,
        targetLang: String
    ) {
        translatingIds[review.id] = true
        failedIds.remove(review.id)
        try {
            val result = translationService.translate(
                text = review.comment,
                sourceLang = sourceLang,
                targetLang = targetLang
            )
            if (currentLanguagePair() == sourceLang to targetLang) {
                translations[review.id] = result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            if (currentLanguagePair() == sourceLang to targetLang) {
                failedIds[review.id] = true
            }
        } finally {
            translatingIds.remove(review.id)
        }
    }

    private fun resetForLanguageChange(newPair: Pair<String, String>) {
        activeLanguagePair = newPair
        cancelAllJobs()
        isBatchTranslating = false
        translations.clear()
        translatingIds.clear()
        failedIds.clear()
    }

    private fun cancelAllJobs() {
        batchJob?.cancel()
        batchJob = null
        singleJobs.values.forEach { it.cancel() }
        singleJobs.clear()
    }

    private fun currentLanguagePair(): Pair<String, String> {
        val source = CommentTranslationLanguages.resolveSourceLanguage(storedSourceLanguage)
        val target = CommentTranslationLanguages.resolveTargetLanguage(storedTargetLanguage)
        return source to target
    }
}
