package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.CommentTranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
    val clientParam: String
) {
    GOOGLE_GTX("https://translate.googleapis.com/translate_a/single", "gtx"),
    GOOGLE_CLIENTS5("https://clients5.google.com/translate_a/single", "dict-chrome-ex")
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

internal fun interface CommentTranslateTransport {
    suspend fun post(
        endpoint: TranslateEndpoint,
        sourceLang: String,
        targetLang: String,
        text: String
    ): String
}

private const val MAX_CHUNK_CHARS = 3500
private const val MAX_CACHE_ENTRIES = 300
private const val REQUEST_TIMEOUT_SECONDS = 15L

/**
 * Translates Trakt comments using keyless Google Translate web endpoints via POST,
 * with automatic chunking for long reviews, endpoint fallback, request coalescing,
 * and a bounded in-memory LRU cache.
 */
@Singleton
class TraktCommentTranslationService internal constructor(
    private val transport: CommentTranslateTransport
) {
    @Inject
    constructor(okHttpClient: OkHttpClient) : this(
        OkHttpCommentTranslateTransport(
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
            val result = executeTranslation(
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

    private suspend fun executeTranslation(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslatedCommentResult {
        val chunks = splitTextIntoTranslationChunks(text)
        val translatedBuilder = StringBuilder(text.length)
        var detectedSource: String? = null

        for (chunk in chunks) {
            translatedBuilder.append(chunk.leadingWhitespace)
            if (chunk.coreText.isNotEmpty()) {
                val parsed = translateChunkWithFallback(
                    chunk = chunk.coreText,
                    sourceLang = sourceLang,
                    targetLang = targetLang
                )
                if (detectedSource == null && !parsed.detectedSourceLanguage.isNullOrBlank()) {
                    detectedSource = CommentTranslationLanguages.normalizeLanguageCode(parsed.detectedSourceLanguage)
                        .ifBlank { parsed.detectedSourceLanguage }
                }
                translatedBuilder.append(parsed.translatedText)
            }
            translatedBuilder.append(chunk.trailingWhitespace)
        }

        val translatedText = translatedBuilder.toString()
        val normalizedTarget = CommentTranslationLanguages.normalizeLanguageCode(targetLang)
        val alreadyTarget = (detectedSource != null && detectedSource == normalizedTarget) ||
            translatedText.trim() == text.trim()

        return TranslatedCommentResult(
            translatedText = translatedText,
            detectedSourceLanguage = detectedSource,
            isAlreadyInTargetLanguage = alreadyTarget
        )
    }

    private suspend fun translateChunkWithFallback(
        chunk: String,
        sourceLang: String,
        targetLang: String
    ): ParsedTranslatePayload {
        var lastError: Throwable? = null
        for (endpoint in TranslateEndpoint.entries) {
            try {
                val rawBody = transport.post(
                    endpoint = endpoint,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    text = chunk
                )
                return parseGoogleTranslatePayload(rawBody)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Translation failed")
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

internal fun parseGoogleTranslatePayload(rawJson: String): ParsedTranslatePayload {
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

private class OkHttpCommentTranslateTransport(
    private val okHttpClient: OkHttpClient
) : CommentTranslateTransport {
    override suspend fun post(
        endpoint: TranslateEndpoint,
        sourceLang: String,
        targetLang: String,
        text: String
    ): String = withContext(Dispatchers.IO) {
        val url = endpoint.baseUrl.toHttpUrl().newBuilder()
            .addQueryParameter("client", endpoint.clientParam)
            .addQueryParameter("sl", sourceLang)
            .addQueryParameter("tl", targetLang)
            .addQueryParameter("dt", "t")
            .build()

        val formBody = FormBody.Builder()
            .add("q", text)
            .build()

        val request = Request.Builder()
            .url(url)
            .post(formBody)
            .header("Accept", "application/json")
            .build()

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
                            IOException("Translation request failed with HTTP ${res.code}")
                        )
                    }
                    return
                }
                val body = res.body?.string().orEmpty()
                if (!continuation.isCancelled) {
                    continuation.resume(body)
                }
            }
        }
    })
}
