package com.nuvio.tv.data.repository

import com.nuvio.tv.data.remote.api.CubApi
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Release quality ("WEB-DL", "4K", "TS"…) as published by cub.best, the only source we have for
 * it. The API answers one title per request and only by TMDB id, so callers resolve the id first
 * and answers are cached to keep a D-pad walk from re-asking for the same card.
 *
 * @return the raw cub slug ("webdl"), or null when cub lists no quality for this title. Throws
 * when the request itself failed, so a caller can leave the card unanswered and retry later.
 */
@Singleton
class CubReleaseQualityRepository @Inject constructor(
    private val cubApi: CubApi
) {
    private companion object {
        /** Stands in for "cub has no quality" so that answer is cached instead of re-asked. */
        const val NONE = "-"
        const val MAX_CACHED = 256
    }

    // Access-ordered, evicting the oldest: a walk through one catalogue row stays cached.
    private val cache = object : LinkedHashMap<String, String>(MAX_CACHED + 4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_CACHED
    }.let { java.util.Collections.synchronizedMap(it) }

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()

    suspend fun releaseQuality(tmdbId: String, isSeries: Boolean): String? {
        val key = "$tmdbId:${if (isSeries) "tv" else "movie"}"
        cache[key]?.let { cached -> return cached.takeUnless { it == NONE } }
        inFlight[key]?.let { return it.await() }

        val deferred = CompletableDeferred<String?>()
        inFlight.putIfAbsent(key, deferred)?.let { return it.await() }

        try {
            val requestedId = tmdbId.toIntOrNull()
            val slug = if (requestedId == null) {
                null
            } else {
                // cub ignores an unknown cat or id filter and answers the whole catalogue, so the
                // id is re-checked before the answer is trusted.
                cubApi.search(cat = if (isSeries) "tv" else "movie", id = tmdbId)
                    .body()
                    ?.results
                    ?.firstOrNull { it.id == requestedId }
                    ?.releaseQuality
                    ?.takeIf { it.isNotBlank() }
            }
            cache[key] = slug ?: NONE
            deferred.complete(slug)
            return slug
        } catch (e: CancellationException) {
            deferred.cancel(e)
            throw e
        } catch (e: Exception) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            inFlight.remove(key, deferred)
        }
    }
}
