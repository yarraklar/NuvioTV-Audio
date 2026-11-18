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
import org.junit.Assert.assertNull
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
    fun `parseGoogleSinglePayload handles gtx array and dict-chrome-ex object formats`() {
        val gtxPayload = """
            [[["Harika bölüm! ","Great episode! ",null,null,3],["Kesinlikle değer.","Totally worth it.",null,null,3]],null,"en"]
        """.trimIndent()
        val parsedGtx = parseGoogleSinglePayload(gtxPayload)
        assertEquals("Harika bölüm! Kesinlikle değer.", parsedGtx.translatedText)
        assertEquals("en", parsedGtx.detectedSourceLanguage)

        val objectPayload = """
            {"sentences":[{"trans":"Harika film!"}],"src":"en"}
        """.trimIndent()
        val parsedObj = parseGoogleSinglePayload(objectPayload)
        assertEquals("Harika film!", parsedObj.translatedText)
        assertEquals("en", parsedObj.detectedSourceLanguage)
    }

    @Test
    fun `parseGoogleBatchPayload handles auto-detect pairs and explicit plain strings`() {
        val autoBatch = """[["Harika!","en"],["Kötü son.","es"]]"""
        val parsedAuto = parseGoogleBatchPayload(autoBatch, expectedCount = 2)
        assertEquals("Harika!", parsedAuto[0].translatedText)
        assertEquals("en", parsedAuto[0].detectedSourceLanguage)
        assertEquals("Kötü son.", parsedAuto[1].translatedText)
        assertEquals("es", parsedAuto[1].detectedSourceLanguage)

        val explicitBatch = """["Harika!","Kötü son."]"""
        val parsedExplicit = parseGoogleBatchPayload(explicitBatch, expectedCount = 2)
        assertEquals("Harika!", parsedExplicit[0].translatedText)
        assertNull(parsedExplicit[0].detectedSourceLanguage)
        assertEquals("Kötü son.", parsedExplicit[1].translatedText)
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
    fun `service falls back across google endpoints and caches result`() = runTest {
        val callCount = AtomicInteger(0)
        val service = TraktCommentTranslationService(
            transport = CommentTranslateTransport { endpoint, _, _, _ ->
                callCount.incrementAndGet()
                if (endpoint == TranslateEndpoint.GOOGLE_SINGLE_GTX) {
                    throw IOException("transient error")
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
    fun `translateBatch packs multiple comments into one request and caches all`() = runTest {
        val batchCalls = AtomicInteger(0)
        val service = TraktCommentTranslationService(
            transport = CommentTranslateTransport { endpoint, _, _, texts ->
                assertEquals(TranslateEndpoint.GOOGLE_BATCH_GTX, endpoint)
                batchCalls.incrementAndGet()
                assertEquals(3, texts.size)
                """[["Bir","en"],["İki","en"],["Üç","en"]]"""
            }
        )

        val outcomes = service.translateBatch(listOf("One", "Two", "Three"), sourceLang = "auto", targetLang = "tr")

        assertEquals(1, batchCalls.get())
        assertEquals("Bir", outcomes["One"]?.getOrNull()?.translatedText)
        assertEquals("İki", outcomes["Two"]?.getOrNull()?.translatedText)
        assertEquals("Üç", outcomes["Three"]?.getOrNull()?.translatedText)
        assertNotNull(service.getCached("Two", sourceLang = "auto", targetLang = "tr"))
    }

    @Test
    fun `rate limited google falls back to MyMemory and enters cooldown`() = runTest {
        var nowMs = 1_000L
        val hitEndpoints = mutableListOf<TranslateEndpoint>()
        val service = TraktCommentTranslationService(
            transport = CommentTranslateTransport { endpoint, sourceLang, targetLang, texts ->
                hitEndpoints += endpoint
                if (endpoint.isGoogle) {
                    throw TranslateHttpException(429, "Too Many Requests")
                }
                assertEquals("en", sourceLang)
                assertEquals("tr", targetLang)
                """{"responseData":{"translatedText":"Harika bölüm","match":0.9},"quotaFinished":false,"responseStatus":200}"""
            },
            clockMs = { nowMs }
        )

        val first = service.translate("Amazing episode", sourceLang = "auto", targetLang = "tr")
        assertEquals("Harika bölüm", first.translatedText)
        assertTrue(TranslateEndpoint.MYMEMORY in hitEndpoints)

        // During cooldown, Google endpoints are skipped and MyMemory serves directly
        hitEndpoints.clear()
        val second = service.translate("Great cast", sourceLang = "auto", targetLang = "tr")
        assertEquals("Harika bölüm", second.translatedText)
        assertEquals(listOf(TranslateEndpoint.MYMEMORY), hitEndpoints)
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

    @Test
    fun `inferMyMemorySourceLanguage detects script safely`() {
        assertEquals("en", inferMyMemorySourceLanguage("Great show!", targetLang = "tr"))
        assertNull(inferMyMemorySourceLanguage("Buenos días", targetLang = "en"))
        assertEquals("ru", inferMyMemorySourceLanguage("Отличный сериал", targetLang = "en"))
        assertEquals("ja", inferMyMemorySourceLanguage("素晴らしいエピソード", targetLang = "tr"))
    }
}
