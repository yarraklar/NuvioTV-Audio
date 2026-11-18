package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.data.local.CommentTranslationPreferences
import com.nuvio.tv.data.repository.CommentTranslateTransport
import com.nuvio.tv.data.repository.TraktCommentTranslationService
import com.nuvio.tv.data.repository.TranslateEndpoint
import com.nuvio.tv.domain.model.TraktCommentReview
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class CommentTranslationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createPreferences(
        sourceFlow: MutableStateFlow<String> = MutableStateFlow(CommentTranslationPreferences.SOURCE_AUTO),
        targetFlow: MutableStateFlow<String> = MutableStateFlow("tr")
    ): CommentTranslationPreferences {
        return mockk {
            every { sourceLanguage } returns sourceFlow
            every { targetLanguage } returns targetFlow
        }
    }

    private fun createService(
        callCounter: AtomicInteger = AtomicInteger(0)
    ): TraktCommentTranslationService {
        return TraktCommentTranslationService(
            transport = CommentTranslateTransport { endpoint, _, targetLang, texts ->
                callCounter.incrementAndGet()
                if (endpoint.isBatchCapable) {
                    val itemsJson = texts.joinToString(",") { text ->
                        val escaped = "$targetLang:$text".replace("\"", "\\\"")
                        """["$escaped","en"]"""
                    }
                    "[$itemsJson]"
                } else {
                    val text = texts.first()
                    val escaped = "$targetLang:$text".replace("\"", "\\\"")
                    """[[["$escaped","$text"]],null,"en"]"""
                }
            }
        )
    }

    private fun sampleComment(
        id: Long,
        text: String,
        spoiler: Boolean = false
    ) = TraktCommentReview(
        id = id,
        authorDisplayName = "User $id",
        comment = text,
        spoiler = spoiler
    )

    @Test
    fun `toggleTranslateAll packs comments into batch requests and skips unrevealed spoilers`() = runTest {
        val calls = AtomicInteger(0)
        val viewModel = CommentTranslationViewModel(createService(calls), createPreferences())
        val c1 = sampleComment(1L, "Great movie")
        val c2 = sampleComment(2L, "Secret ending", spoiler = true)
        val c3 = sampleComment(3L, "Loved the soundtrack")

        viewModel.syncComments(listOf(c1, c2, c3), "TITLE:")
        advanceUntilIdle()

        viewModel.toggleTranslateAll(listOf(c1, c2, c3))
        advanceUntilIdle()

        assertTrue(viewModel.translateAllEnabled)
        assertTrue(viewModel.isShowingTranslation(1L))
        assertEquals("tr:Great movie", viewModel.translationFor(1L)?.translatedText)
        assertEquals("tr:Loved the soundtrack", viewModel.translationFor(3L)?.translatedText)
        assertNull(viewModel.translationFor(2L))
        // Both non-spoiler comments translated in a single batched HTTP request!
        assertEquals(1, calls.get())

        // Opening the spoiler comment and revealing it translates it automatically when Translate All is active
        viewModel.ensureTranslatedIfNeeded(c2, spoilerRevealed = true)
        advanceUntilIdle()
        assertEquals("tr:Secret ending", viewModel.translationFor(2L)?.translatedText)
        assertEquals(2, calls.get())
    }

    @Test
    fun `single comment toggle smartly reverts to original when Translate All is active`() = runTest {
        val calls = AtomicInteger(0)
        val viewModel = CommentTranslationViewModel(createService(calls), createPreferences())
        val c1 = sampleComment(1L, "First")
        val c2 = sampleComment(2L, "Second")

        viewModel.syncComments(listOf(c1, c2), "TITLE:")
        advanceUntilIdle()

        viewModel.toggleTranslateAll(listOf(c1, c2))
        advanceUntilIdle()
        assertTrue(viewModel.isShowingTranslation(1L))
        assertTrue(viewModel.isShowingTranslation(2L))

        // Inside overlay for comment 1: clicking reverts only comment 1 to original
        viewModel.toggleSingleComment(c1, spoilerRevealed = true)
        assertFalse(viewModel.isShowingTranslation(1L))
        assertTrue(viewModel.isShowingTranslation(2L))
        assertTrue(viewModel.translateAllEnabled)

        // Clicking again toggles comment 1 back to cached translation with zero extra requests
        viewModel.toggleSingleComment(c1, spoilerRevealed = true)
        assertTrue(viewModel.isShowingTranslation(1L))
        assertEquals(1, calls.get())
    }

    @Test
    fun `single comment toggle translates only that comment when Translate All is off`() = runTest {
        val calls = AtomicInteger(0)
        val viewModel = CommentTranslationViewModel(createService(calls), createPreferences())
        val c1 = sampleComment(1L, "First")
        val c2 = sampleComment(2L, "Second")

        viewModel.syncComments(listOf(c1, c2), "TITLE:")
        advanceUntilIdle()

        viewModel.toggleSingleComment(c1, spoilerRevealed = true)
        advanceUntilIdle()

        assertFalse(viewModel.translateAllEnabled)
        assertTrue(viewModel.isShowingTranslation(1L))
        assertFalse(viewModel.isShowingTranslation(2L))
        assertEquals("tr:First", viewModel.translationFor(1L)?.translatedText)
        assertEquals(1, calls.get())
    }

    @Test
    fun `syncComments translates paginated items when active and resets on scope change`() = runTest {
        val calls = AtomicInteger(0)
        val viewModel = CommentTranslationViewModel(createService(calls), createPreferences())
        val c1 = sampleComment(1L, "Page 1")
        val c2 = sampleComment(2L, "Page 2")

        viewModel.syncComments(listOf(c1), "TITLE:")
        advanceUntilIdle()

        viewModel.toggleTranslateAll(listOf(c1))
        advanceUntilIdle()
        assertEquals(1, calls.get())

        // Pagination adds c2 while Translate All is active
        viewModel.syncComments(listOf(c1, c2), "TITLE:")
        advanceUntilIdle()
        assertEquals("tr:Page 2", viewModel.translationFor(2L)?.translatedText)
        assertEquals(2, calls.get())

        // Switching to EPISODE mode resets Translate All
        viewModel.syncComments(listOf(sampleComment(3L, "Ep 1")), "EPISODE:ep1")
        advanceUntilIdle()
        assertFalse(viewModel.translateAllEnabled)
        assertFalse(viewModel.isShowingTranslation(3L))
    }

    @Test
    fun `changing target language preference clears previous translations`() = runTest {
        val targetFlow = MutableStateFlow("tr")
        val viewModel = CommentTranslationViewModel(
            createService(),
            createPreferences(targetFlow = targetFlow)
        )
        val c1 = sampleComment(1L, "Hello")

        viewModel.syncComments(listOf(c1), "TITLE:")
        advanceUntilIdle()

        viewModel.toggleSingleComment(c1, spoilerRevealed = true)
        advanceUntilIdle()
        assertEquals("tr:Hello", viewModel.translationFor(1L)?.translatedText)

        targetFlow.value = "de"
        advanceUntilIdle()
        assertNull(viewModel.translationFor(1L))

        viewModel.ensureTranslatedIfNeeded(c1, spoilerRevealed = true)
        advanceUntilIdle()
        assertEquals("de:Hello", viewModel.translationFor(1L)?.translatedText)
    }
}
