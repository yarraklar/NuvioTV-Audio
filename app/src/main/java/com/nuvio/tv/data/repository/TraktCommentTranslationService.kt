package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.CommentTranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranslatedCommentResult(
    val translatedText: String,
    val detectedSourceLanguage: String?,
    val isAlreadyInTargetLanguage: Boolean
)

internal enum class TranslateEndpoint(
    val baseUrl: String,
    val clientParam: String,
    val isBatchCapable: Boolean = false,
    val isGoogle: Boolean = true
) {
    GOOGLE_BATCH_GTX("https://translate.googleapis.com/translate_a/t", "dict-chrome-ex", isBatchCapable = true),
    GOOGLE_BATCH_CLIENTS5("https://clients5.google.com/translate_a/t", "dict-chrome-ex", isBatchCapable = true),
    GOOGLE_SINGLE_GTX("https://translate.googleapis.com/translate_a/single", "gtx"),
    GOOGLE_SINGLE_CLIENTS5("https://clients5.google.com/translate_a/single", "dict-chrome-ex"),
    GOOGLE_SINGLE_WEB("https://translate.google.com/translate_a/single", "gtx"),
    MYMEMORY("https://api.mymemory.translated.net/get", "mymemory", isGoogle = false)
}

internal data class TranslationChunk(
    val leadingWhitespace: String,
    val coreText: String,
    val trailingWhitespace: String
)

internal data class ParsedTranslatePayload(
    val translatedText: String,
    val detectedSourceLanguage: String?
)

internal class TranslateHttpException(
    val statusCode: Int,
    message: String
) : IOException(message)

internal fun interface CommentTranslateTransport {
    suspend fun request(
        endpoint: TranslateEndpoint,
        sourceLang: String,
        targetLang: String,
        texts: List<String>
    ): String
}

private const val MAX_CHUNK_CHARS = 3500
private const val MAX_MYMEMORY_CHUNK_CHARS = 450
private const val MAX_BATCH_ITEM_CHARS = 1800
private const val MAX_BATCH_TOTAL_CHARS = 3000
private const val MAX_BATCH_SIZE = 8
private const val MAX_CACHE_ENTRIES = 300
private const val REQUEST_TIMEOUT_SECONDS = 15L
private const val RATE_LIMIT_BACKOFF_MS = 600L
private const val GOOGLE_COOLDOWN_MS = 30_000L

/**
 * Translates Trakt comments using keyless Google Translate batch/single endpoints
 * with HTTP 429 rate-limit backoff, Google host rotation, an independent MyMemory
 * fallback for non-Google resiliency, request coalescing, and an LRU cache.
 */
@Singleton
class TraktCommentTranslationService internal constructor(
    private val transport: CommentTranslateTransport,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    @Inject
    constructor(okHttpClient: OkHttpClient) : this(
        transport = OkHttpCommentTranslateTransport(
            okHttpClient.newBuilder()
                .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        )
    )

    private data class CacheKey(
        val text: String,
        val sourceLang: String,
        val targetLang: String
    )

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<CacheKey, TranslatedCommentResult>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, TranslatedCommentResult>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }
    private val inFlight = mutableMapOf<CacheKey, Deferred<TranslatedCommentResult>>()

    @Volatile
    private var googleCooldownUntilMs: Long = 0L

    fun getCached(text: String, sourceLang: String, targetLang: String): TranslatedCommentResult? {
        val resolvedSource = CommentTranslationLanguages.resolveSourceLanguage(sourceLang)
        val resolvedTarget = CommentTranslationLanguages.normalizeLanguageCode(targetLang).ifBlank { "en" }
        val key = CacheKey(text = text, sourceLang = resolvedSource, targetLang = resolvedTarget)
        synchronized(cacheLock) {
            return cache[key]
        }
    }

    suspend fun translate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslatedCommentResult {
        val resolvedSource = CommentTranslationLanguages.resolveSourceLanguage(sourceLang)
        val resolvedTarget = CommentTranslationLanguages.normalizeLanguageCode(targetLang).ifBlank { "en" }

        trivialResultOrNull(text, resolvedSource, resolvedTarget)?.let { return it }

        val key = CacheKey(text = text, sourceLang = resolvedSource, targetLang = resolvedTarget)
        val existingOrDeferred: Any = synchronized(cacheLock) {
            cache[key]?.let { return@synchronized it }
            inFlight[key]?.let { return@synchronized it }
            val created = CompletableDeferred<TranslatedCommentResult>()
            inFlight[key] = created
            created to true
        }

        if (existingOrDeferred is TranslatedCommentResult) {
            return existingOrDeferred
        }
        if (existingOrDeferred is Deferred<*>) {
            @Suppress("UNCHECKED_CAST")
            return (existingOrDeferred as Deferred<TranslatedCommentResult>).await()
        }

        @Suppress("UNCHECKED_CAST")
        val ownDeferred = (existingOrDeferred as Pair<CompletableDeferred<TranslatedCommentResult>, Boolean>).first
        return try {
            val result = executeSingleTranslation(
                text = text,
                sourceLang = resolvedSource,
                targetLang = resolvedTarget
            )
            synchronized(cacheLock) {
                cache[key] = result
                inFlight.remove(key)
            }
            ownDeferred.complete(result)
            result
        } catch (cancelled: CancellationException) {
            synchronized(cacheLock) {
                inFlight.remove(key)
            }
            ownDeferred.cancel(cancelled)
            throw cancelled
        } catch (t: Throwable) {
            synchronized(cacheLock) {
                inFlight.remove(key)
            }
            ownDeferred.completeExceptionally(t)
            throw t
        }
    }

    /**
     * Translates a slice of comments efficiently by packing eligible items into
     * multi-query Google `translate_a/t` batch requests, then falling back per-item
     * across Google single endpoints and MyMemory if a batch fails.
     */
    suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String,
        targetLang: String
    ): Map<String, Result<TranslatedCommentResult>> {
        val resolvedSource = CommentTranslationLanguages.resolveSourceLanguage(sourceLang)
        val resolvedTarget = CommentTranslationLanguages.normalizeLanguageCode(targetLang).ifBlank { "en" }
        val results = LinkedHashMap<String, Result<TranslatedCommentResult>>(texts.size)
        val pendingUnique = LinkedHashSet<String>()

        for (text in texts) {
            if (text in results) continue
            val trivial = trivialResultOrNull(text, resolvedSource, resolvedTarget)
            if (trivial != null) {
                results[text] = Result.success(trivial)
                continue
            }
            val cached = getCached(text, resolvedSource, resolvedTarget)
            if (cached != null) {
                results[text] = Result.success(cached)
                continue
            }
            pendingUnique.add(text)
        }

        if (pendingUnique.isEmpty()) return results

        val longItems = mutableListOf<String>()
        val batchableItems = mutableListOf<String>()
        for (item in pendingUnique) {
            if (item.length > MAX_BATCH_ITEM_CHARS) {
                longItems += item
            } else {
                batchableItems += item
            }
        }

        if (batchableItems.isNotEmpty()) {
            for (group in packForBatch(batchableItems)) {
                val groupResult = if (!isGoogleInCooldown()) {
                    tryGoogleBatch(group, resolvedSource, resolvedTarget)
                } else {
                    null
                }
                if (groupResult != null) {
                    groupResult.forEach { (original, translated) ->
                        val cacheKey = CacheKey(original, resolvedSource, resolvedTarget)
                        synchronized(cacheLock) {
                            cache[cacheKey] = translated
                        }
                        results[original] = Result.success(translated)
                    }
                } else {
                    for (item in group) {
                        results[item] = runCatching {
                            translate(item, resolvedSource, resolvedTarget)
                        }
                    }
                }
            }
        }

        for (longItem in longItems) {
            results[longItem] = runCatching {
                translate(longItem, resolvedSource, resolvedTarget)
            }
        }

        return results
    }

    private fun packForBatch(items: List<String>): List<List<String>> {
        val groups = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var currentChars = 0

        for (item in items) {
            val wouldExceedCount = current.size >= MAX_BATCH_SIZE
            val wouldExceedChars = current.isNotEmpty() && (currentChars + item.length > MAX_BATCH_TOTAL_CHARS)
            if (wouldExceedCount || wouldExceedChars) {
                groups += current
                current = mutableListOf()
                currentChars = 0
            }
            current += item
            currentChars += item.length
        }
        if (current.isNotEmpty()) {
            groups += current
        }
        return groups
    }

    private suspend fun tryGoogleBatch(
        items: List<String>,
        sourceLang: String,
        targetLang: String
    ): Map<String, TranslatedCommentResult>? {
        val batchEndpoints = listOf(
            TranslateEndpoint.GOOGLE_BATCH_GTX,
            TranslateEndpoint.GOOGLE_BATCH_CLIENTS5
        )
        var allRateLimited = true
        for ((index, endpoint) in batchEndpoints.withIndex()) {
            try {
                val rawBody = transport.request(
                    endpoint = endpoint,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    texts = items
                )
                val parsedList = parseGoogleBatchPayload(rawBody, items.size)
                return items.indices.associate { idx ->
                    val original = items[idx]
                    val parsed = parsedList[idx]
                    original to buildFinalResult(original, parsed.translatedText, parsed.detectedSourceLanguage, targetLang)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (httpError: TranslateHttpException) {
                if (httpError.statusCode == 429) {
                    if (index < batchEndpoints.lastIndex) {
                        delay(RATE_LIMIT_BACKOFF_MS)
                    }
                } else {
                    allRateLimited = false
                }
            } catch (_: Throwable) {
                allRateLimited = false
            }
        }
        if (allRateLimited) {
            googleCooldownUntilMs = clockMs() + GOOGLE_COOLDOWN_MS
        }
        return null
    }

    private suspend fun executeSingleTranslation(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslatedCommentResult {
        if (!isGoogleInCooldown()) {
            try {
                return translateViaGoogleSingle(text, sourceLang, targetLang)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (googleError: Throwable) {
                val fallback = tryTranslateViaMyMemory(text, sourceLang, targetLang)
                if (fallback != null) return fallback
                throw googleError
            }
        }

        val myMemoryResult = tryTranslateViaMyMemory(text, sourceLang, targetLang)
        if (myMemoryResult != null) return myMemoryResult

        return translateViaGoogleSingle(text, sourceLang, targetLang)
    }

    private suspend fun translateViaGoogleSingle(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslatedCommentResult {
        val chunks = splitTextIntoTranslationChunks(text, MAX_CHUNK_CHARS)
        val translatedBuilder = StringBuilder(text.length)
        var detectedSource: String? = null
        val googleEndpoints = listOf(
            TranslateEndpoint.GOOGLE_SINGLE_GTX,
            TranslateEndpoint.GOOGLE_SINGLE_CLIENTS5,
            TranslateEndpoint.GOOGLE_SINGLE_WEB
        )

        for (chunk in chunks) {
            translatedBuilder.append(chunk.leadingWhitespace)
            if (chunk.coreText.isNotEmpty()) {
                val parsed = executeAcrossEndpoints(
                    endpoints = googleEndpoints,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    text = chunk.coreText,
                    parser = ::parseGoogleSinglePayload
                )
                if (detectedSource == null && !parsed.detectedSourceLanguage.isNullOrBlank()) {
                    detectedSource = parsed.detectedSourceLanguage
                }
                translatedBuilder.append(parsed.translatedText)
            }
            translatedBuilder.append(chunk.trailingWhitespace)
        }

        return buildFinalResult(
            originalText = text,
            translatedText = translatedBuilder.toString(),
            rawDetectedSource = detectedSource,
            targetLang = targetLang
        )
    }

    private suspend fun tryTranslateViaMyMemory(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslatedCommentResult? {
        val effectiveSource = if (sourceLang == "auto") {
            inferMyMemorySourceLanguage(text, targetLang) ?: return null
        } else {
            sourceLang
        }
        if (effectiveSource == targetLang) {
            return TranslatedCommentResult(
                translatedText = text,
                detectedSourceLanguage = effectiveSource,
                isAlreadyInTargetLanguage = true
            )
        }

        return try {
            val chunks = splitTextIntoTranslationChunks(text, MAX_MYMEMORY_CHUNK_CHARS)
            val builder = StringBuilder(text.length)
            for (chunk in chunks) {
                builder.append(chunk.leadingWhitespace)
                if (chunk.coreText.isNotEmpty()) {
                    val raw = transport.request(
                        endpoint = TranslateEndpoint.MYMEMORY,
                        sourceLang = effectiveSource,
                        targetLang = targetLang,
                        texts = listOf(chunk.coreText)
                    )
                    val parsed = parseMyMemoryPayload(raw)
                    builder.append(parsed.translatedText)
                }
                builder.append(chunk.trailingWhitespace)
            }
            buildFinalResult(
                originalText = text,
                translatedText = builder.toString(),
                rawDetectedSource = effectiveSource,
                targetLang = targetLang
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun executeAcrossEndpoints(
        endpoints: List<TranslateEndpoint>,
        sourceLang: String,
        targetLang: String,
        text: String,
        parser: (String) -> ParsedTranslatePayload
    ): ParsedTranslatePayload {
        var lastError: Throwable? = null
        var sawOnlyRateLimits = true

        for ((index, endpoint) in endpoints.withIndex()) {
            try {
                val rawBody = transport.request(
                    endpoint = endpoint,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    texts = listOf(text)
                )
                return parser(rawBody)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (httpError: TranslateHttpException) {
                lastError = httpError
                if (httpError.statusCode == 429) {
                    if (index < endpoints.lastIndex) {
                        delay(RATE_LIMIT_BACKOFF_MS)
                    }
                } else {
                    sawOnlyRateLimits = false
                }
            } catch (t: Throwable) {
                lastError = t
                sawOnlyRateLimits = false
            }
        }

        if (sawOnlyRateLimits) {
            googleCooldownUntilMs = clockMs() + GOOGLE_COOLDOWN_MS
        }
        throw lastError ?: IllegalStateException("Translation failed")
    }

    private fun isGoogleInCooldown(): Boolean = clockMs() < googleCooldownUntilMs

    private fun trivialResultOrNull(
        text: String,
        resolvedSource: String,
        resolvedTarget: String
    ): TranslatedCommentResult? {
        if (text.isBlank()) {
            return TranslatedCommentResult(
                translatedText = text,
                detectedSourceLanguage = null,
                isAlreadyInTargetLanguage = true
            )
        }
        if (resolvedSource != "auto" && resolvedSource == resolvedTarget) {
            return TranslatedCommentResult(
                translatedText = text,
                detectedSourceLanguage = resolvedSource,
                isAlreadyInTargetLanguage = true
            )
        }
        return null
    }

    private fun buildFinalResult(
        originalText: String,
        translatedText: String,
        rawDetectedSource: String?,
        targetLang: String
    ): TranslatedCommentResult {
        val detectedSource = rawDetectedSource
            ?.takeIf { it.isNotBlank() }
            ?.let { CommentTranslationLanguages.normalizeLanguageCode(it).ifBlank { it } }
        val normalizedTarget = CommentTranslationLanguages.normalizeLanguageCode(targetLang)
        val alreadyTarget = (detectedSource != null && detectedSource == normalizedTarget) ||
            translatedText.trim() == originalText.trim()

        return TranslatedCommentResult(
            translatedText = translatedText,
            detectedSourceLanguage = detectedSource,
            isAlreadyInTargetLanguage = alreadyTarget
        )
    }
}

internal fun splitTextIntoTranslationChunks(
    text: String,
    maxChars: Int = MAX_CHUNK_CHARS
): List<TranslationChunk> {
    if (text.length <= maxChars) {
        return listOf(
            TranslationChunk(
                leadingWhitespace = "",
                coreText = text,
                trailingWhitespace = ""
            )
        )
    }

    val result = mutableListOf<TranslationChunk>()
    var start = 0
    while (start < text.length) {
        val remaining = text.length - start
        val rawEnd = if (remaining <= maxChars) {
            text.length
        } else {
            findChunkBreakIndex(text, start, start + maxChars)
        }
        val slice = text.substring(start, rawEnd)
        val leadingCount = slice.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) slice.length else it }
        val trailingStart = if (leadingCount == slice.length) {
            slice.length
        } else {
            slice.indexOfLast { !it.isWhitespace() } + 1
        }
        result += TranslationChunk(
            leadingWhitespace = slice.substring(0, leadingCount),
            coreText = slice.substring(leadingCount, trailingStart),
            trailingWhitespace = slice.substring(trailingStart)
        )
        start = rawEnd
    }
    return result
}

private fun findChunkBreakIndex(text: String, start: Int, hardLimit: Int): Int {
    val minBreak = start + (hardLimit - start) / 2
    val doubleNewline = text.lastIndexOf("\n\n", hardLimit - 2)
    if (doubleNewline >= minBreak) return doubleNewline + 2

    val singleNewline = text.lastIndexOf('\n', hardLimit - 1)
    if (singleNewline >= minBreak) return singleNewline + 1

    for (marker in arrayOf(". ", "! ", "? ")) {
        val sentenceIdx = text.lastIndexOf(marker, hardLimit - 2)
        if (sentenceIdx >= minBreak) return sentenceIdx + 2
    }

    val spaceIdx = text.lastIndexOf(' ', hardLimit - 1)
    if (spaceIdx >= minBreak) return spaceIdx + 1

    return hardLimit
}

private val translateJson = Json { ignoreUnknownKeys = true }

internal fun parseGoogleBatchPayload(
    rawJson: String,
    expectedCount: Int
): List<ParsedTranslatePayload> {
    val root = translateJson.parseToJsonElement(rawJson) as? JsonArray
        ?: throw IllegalStateException("Expected JSON array from batch translate")
    if (root.size != expectedCount) {
        throw IllegalStateException("Batch size mismatch: expected $expectedCount, got ${root.size}")
    }
    return root.map { item ->
        when (item) {
            is JsonArray -> {
                val translated = (item.getOrNull(0) as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (translated.isEmpty()) {
                    throw IllegalStateException("Empty batch translation entry")
                }
                val detected = (item.getOrNull(1) as? JsonPrimitive)?.contentOrNull
                ParsedTranslatePayload(translatedText = translated, detectedSourceLanguage = detected)
            }
            is JsonPrimitive -> {
                val translated = item.contentOrNull.orEmpty()
                if (translated.isEmpty()) {
                    throw IllegalStateException("Empty batch translation string")
                }
                ParsedTranslatePayload(translatedText = translated, detectedSourceLanguage = null)
            }
            else -> throw IllegalStateException("Unexpected batch item type")
        }
    }
}

internal fun parseGoogleSinglePayload(rawJson: String): ParsedTranslatePayload {
    val element = translateJson.parseToJsonElement(rawJson)

    if (element is JsonArray) {
        val segments = element.firstOrNull()?.jsonArray
            ?: throw IllegalStateException("Missing translation segments")
        val builder = StringBuilder()
        for (segment in segments) {
            val pair = segment as? JsonArray ?: continue
            val part = (pair.firstOrNull() as? JsonPrimitive)?.contentOrNull ?: continue
            builder.append(part)
        }
        val translated = builder.toString()
        if (translated.isEmpty()) {
            throw IllegalStateException("Empty translation result")
        }
        val detected = (element.getOrNull(2) as? JsonPrimitive)?.contentOrNull
        return ParsedTranslatePayload(
            translatedText = translated,
            detectedSourceLanguage = detected
        )
    }

    if (element is JsonObject) {
        val sentences = element["sentences"]?.jsonArray
            ?: throw IllegalStateException("Missing translation sentences")
        val builder = StringBuilder()
        for (sentence in sentences) {
            val trans = sentence.jsonObject["trans"]?.jsonPrimitive?.contentOrNull ?: continue
            builder.append(trans)
        }
        val translated = builder.toString()
        if (translated.isEmpty()) {
            throw IllegalStateException("Empty translation result")
        }
        val detected = element["src"]?.jsonPrimitive?.contentOrNull
        return ParsedTranslatePayload(
            translatedText = translated,
            detectedSourceLanguage = detected
        )
    }

    throw IllegalStateException("Unexpected translation payload format")
}

internal fun parseMyMemoryPayload(rawJson: String): ParsedTranslatePayload {
    val root = translateJson.parseToJsonElement(rawJson) as? JsonObject
        ?: throw IllegalStateException("Unexpected MyMemory payload")
    val quotaFinished = root["quotaFinished"]?.jsonPrimitive?.booleanOrNull == true
    val status = root["responseStatus"]?.jsonPrimitive?.intOrNull ?: 200
    if (quotaFinished || status != 200) {
        throw TranslateHttpException(statusCode = if (status == 429 || quotaFinished) 429 else status, message = "MyMemory status $status")
    }
    val translated = root["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.contentOrNull.orEmpty()
    if (translated.isBlank()) {
        throw IllegalStateException("Empty MyMemory translation")
    }
    return ParsedTranslatePayload(
        translatedText = translated,
        detectedSourceLanguage = null
    )
}

internal fun inferMyMemorySourceLanguage(text: String, targetLang: String): String? {
    var latinCount = 0
    var cyrillicCount = 0
    var arabicCount = 0
    var japaneseKanaCount = 0
    var hangulCount = 0
    var cjkCount = 0
    var hebrewCount = 0
    var greekCount = 0

    for (ch in text) {
        if (!ch.isLetter()) continue
        when (Character.UnicodeBlock.of(ch)) {
            Character.UnicodeBlock.CYRILLIC -> cyrillicCount++
            Character.UnicodeBlock.ARABIC -> arabicCount++
            Character.UnicodeBlock.HIRAGANA, Character.UnicodeBlock.KATAKANA -> japaneseKanaCount++
            Character.UnicodeBlock.HANGUL_SYLLABLES, Character.UnicodeBlock.HANGUL_JAMO -> hangulCount++
            Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> cjkCount++
            Character.UnicodeBlock.HEBREW -> hebrewCount++
            Character.UnicodeBlock.GREEK -> greekCount++
            Character.UnicodeBlock.BASIC_LATIN,
            Character.UnicodeBlock.LATIN_1_SUPPLEMENT,
            Character.UnicodeBlock.LATIN_EXTENDED_A,
            Character.UnicodeBlock.LATIN_EXTENDED_B -> latinCount++
        }
    }

    val inferred = when {
        japaneseKanaCount > 0 -> "ja"
        hangulCount > 0 -> "ko"
        cjkCount > 0 && cjkCount >= latinCount -> "zh-CN"
        cyrillicCount > latinCount -> "ru"
        arabicCount > latinCount -> "ar"
        hebrewCount > latinCount -> "he"
        greekCount > latinCount -> "el"
        latinCount > 0 && targetLang != "en" -> "en"
        else -> null
    }
    return inferred?.takeIf { it != targetLang }
}

private class OkHttpCommentTranslateTransport(
    private val okHttpClient: OkHttpClient
) : CommentTranslateTransport {
    override suspend fun request(
        endpoint: TranslateEndpoint,
        sourceLang: String,
        targetLang: String,
        texts: List<String>
    ): String = withContext(Dispatchers.IO) {
        val request = if (endpoint == TranslateEndpoint.MYMEMORY) {
            val url = endpoint.baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", texts.first())
                .addQueryParameter("langpair", "$sourceLang|$targetLang")
                .build()
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()
        } else {
            val urlBuilder = endpoint.baseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("client", endpoint.clientParam)
                .addQueryParameter("sl", sourceLang)
                .addQueryParameter("tl", targetLang)
            if (!endpoint.isBatchCapable) {
                urlBuilder.addQueryParameter("dt", "t")
            }
            val formBuilder = FormBody.Builder()
            texts.forEach { formBuilder.add("q", it) }

            Request.Builder()
                .url(urlBuilder.build())
                .post(formBuilder.build())
                .header("Accept", "application/json")
                .build()
        }

        okHttpClient.newCall(request).awaitBody()
    }
}

private suspend fun Call.awaitBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) {
                continuation.resumeWithException(e)
            }
        }

        override fun onResponse(call: Call, response: Response) {
            response.use { res ->
                if (!res.isSuccessful) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(
                            TranslateHttpException(
                                statusCode = res.code,
                                message = "Translation request failed with HTTP ${res.code}"
                            )
                        )
                    }
                    return
                }
                val body = res.body.string()
                if (!continuation.isCancelled) {
                    continuation.resume(body)
                }
            }
        }
    })
}
