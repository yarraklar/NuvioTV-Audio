package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.CommentTranslationLanguages
import com.nuvio.tv.data.local.CommentTranslationPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class TraktCommentTranslationServiceTest {

    @Test
    fun `language normalization maps regional and legacy Android locale codes`() {
        assertEquals("id", CommentTranslationLanguages.normalizeLanguageCode("in"))
        assertEquals("id", CommentTranslationLanguages.normalizeLanguageCode("in-ID"))
        assertEquals("he", CommentTranslationLanguages.normalizeLanguageCode("iw"))
        assertEquals("zh-CN", CommentTranslationLanguages.normalizeLanguageCode("zh-CN"))
        assertEquals("zh-CN", CommentTranslationLanguages.normalizeLanguageCode("zh-Hans"))
        assertEquals("zh-TW", CommentTranslationLanguages.normalizeLanguageCode("zh-TW"))
        assertEquals("zh-TW", CommentTranslationLanguages.normalizeLanguageCode("zh-Hant"))
        assertEquals("es", CommentTranslationLanguages.normalizeLanguageCode("es-419"))
        assertEquals("sr", CommentTranslationLanguages.normalizeLanguageCode("sr-Latn"))
        assertEquals("pt", CommentTranslationLanguages.normalizeLanguageCode("pt-BR"))
        assertEquals("en", CommentTranslationLanguages.normalizeLanguageCode("en-US"))
        assertEquals("auto", CommentTranslationLanguages.normalizeLanguageCode("auto"))
    }

    @Test
    fun `target language resolution defaults to app locale and allows explicit override`() {
        assertEquals(
            "tr",
            CommentTranslationLanguages.resolveTargetLanguage(
                storedTarget = CommentTranslationPreferences.TARGET_APP_DEFAULT,
                appLocaleTag = "tr",
                systemLocale = Locale.ENGLISH
            )
        )
        assertEquals(
            "de",
            CommentTranslationLanguages.resolveTargetLanguage(
                storedTarget = CommentTranslationPreferences.TARGET_APP_DEFAULT,
                appLocaleTag = "",
                systemLocale = Locale.GERMAN
            )
        )
        assertEquals(
            "en",
            CommentTranslationLanguages.resolveTargetLanguage(
                storedTarget = "en",
                appLocaleTag = "tr",
                systemLocale = Locale.forLanguageTag("tr-TR")
            )
        )
    }

    @Test
    fun `parseGoogleTranslatePayload handles gtx array and dict-chrome-ex object formats`() {
        val gtxPayload = """
            [[["Harika bölüm! ","Great episode! ",null,null,3],["Kesinlikle değer.","Totally worth it.",null,null,3]],null,"en"]
        """.trimIndent()
        val parsedGtx = parseGoogleTranslatePayload(gtxPayload)
        assertEquals("Harika bölüm! Kesinlikle değer.", parsedGtx.translatedText)
        assertEquals("en", parsedGtx.detectedSourceLanguage)

        val objectPayload = """
            {"sentences":[{"trans":"Harika film!"}],"src":"en"}
        """.trimIndent()
        val parsedObj = parseGoogleTranslatePayload(objectPayload)
        assertEquals("Harika film!", parsedObj.translatedText)
        assertEquals("en", parsedObj.detectedSourceLanguage)
    }

    @Test
    fun `splitTextIntoTranslationChunks preserves paragraph breaks and respects maxChars`() {
        val p1 = "A".repeat(45)
        val p2 = "B".repeat(45)
        val p3 = "C".repeat(45)
        val text = "$p1\n\n$p2\n\n$p3"

        val chunks = splitTextIntoTranslationChunks(text, maxChars = 60)

        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.coreText.length <= 60 })
        val rejoined = buildString {
            chunks.forEach { chunk ->
                append(chunk.leadingWhitespace)
                append(chunk.coreText)
                append(chunk.trailingWhitespace)
            }
        }
        assertEquals(text, rejoined)
    }

    @Test
    fun `service falls back to clients5 on primary error and caches result`() = runTest {
        val callCount = AtomicInteger(0)
        val service = TraktCommentTranslationService(
            transport = CommentTranslateTransport { endpoint, _, _, _ ->
                callCount.incrementAndGet()
                if (endpoint == TranslateEndpoint.GOOGLE_GTX) {
                    throw IOException("429 rate limited")
                }
                """[[["Güzel dizi.","Great show."]],null,"en"]"""
            }
        )

        val first = service.translate("Great show.", sourceLang = "auto", targetLang = "tr")
        assertEquals("Güzel dizi.", first.translatedText)
        assertEquals("en", first.detectedSourceLanguage)
        assertFalse(first.isAlreadyInTargetLanguage)
        assertEquals(2, callCount.get())

        val cached = service.getCached("Great show.", sourceLang = "auto", targetLang = "tr")
        assertNotNull(cached)

        val second = service.translate("Great show.", sourceLang = "auto", targetLang = "tr")
        assertEquals("Güzel dizi.", second.translatedText)
        assertEquals(2, callCount.get())
    }

    @Test
    fun `service skips network when explicit source matches target and coalesces concurrent calls`() = runTest {
        val callCount = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val service = TraktCommentTranslationService(
            transport = CommentTranslateTransport { _, _, _, _ ->
                callCount.incrementAndGet()
                gate.await()
                """[[["Harika","Awesome"]],null,"en"]"""
            }
        )

        val sameLang = service.translate("Zaten Türkçe", sourceLang = "tr", targetLang = "tr")
        assertEquals("Zaten Türkçe", sameLang.translatedText)
        assertTrue(sameLang.isAlreadyInTargetLanguage)
        assertEquals(0, callCount.get())

        val firstAsync = async { service.translate("Awesome", sourceLang = "auto", targetLang = "tr") }
        val secondAsync = async { service.translate("Awesome", sourceLang = "auto", targetLang = "tr") }
        gate.complete(Unit)

        val results = awaitAll(firstAsync, secondAsync)
        assertEquals("Harika", results[0].translatedText)
        assertEquals("Harika", results[1].translatedText)
        assertEquals(1, callCount.get())
    }
}
