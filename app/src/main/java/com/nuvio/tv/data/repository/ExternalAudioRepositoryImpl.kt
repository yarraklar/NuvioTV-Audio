package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.network.safeApiCall
import com.nuvio.tv.data.mapper.toExternalAudioTracks
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.ExternalAudioTrack
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.ExternalAudioRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets.UTF_8
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ExternalAudioRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val api: AddonApi,
    private val addonRepository: AddonRepository
) : ExternalAudioRepository {

    override suspend fun getExternalAudioTracks(
        type: String,
        videoId: String,
        onTracksEmitted: ((List<ExternalAudioTrack>) -> Unit)?,
        streamContext: ExternalAudioStreamContext?
    ): List<ExternalAudioTrack> = withContext(Dispatchers.IO) {
        val requestType = canonicalType(type)
        val addons = try {
            installedAddonsOrEmpty().enabledAddons()
                .filter { it.supportsAudioResource(requestType, videoId) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withContext emptyList()
        }
        val results = arrayOfNulls<List<ExternalAudioTrack>>(addons.size)
        val emissionMutex = Mutex()

        supervisorScope {
            addons.mapIndexed { index, addon ->
                async {
                    val tracks = try {
                        withTimeoutOrNull(PER_ADDON_TIMEOUT_MS) {
                            fetchAddonTracks(addon, requestType, videoId, streamContext)
                        }.orEmpty()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    emissionMutex.withLock {
                        results[index] = tracks
                        if (tracks.isNotEmpty() && onTracksEmitted != null) {
                            val snapshot = results.filterNotNull().flatten()
                            withContext(Dispatchers.Main.immediate) {
                                onTracksEmitted(snapshot)
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        results.filterNotNull().flatten()
    }

    private suspend fun installedAddonsOrEmpty(): List<Addon> =
        withTimeoutOrNull(INSTALLED_ADDONS_WAIT_MS) {
            addonRepository.getInstalledAddons()
                .filter { it.isNotEmpty() }
                .firstOrNull()
        }.orEmpty()

    private suspend fun fetchAddonTracks(
        addon: Addon,
        requestType: String,
        videoId: String,
        streamContext: ExternalAudioStreamContext?
    ): List<ExternalAudioTrack> {
        val endpoint = buildEndpoint(addon.baseUrl, requestType, videoId, streamContext)
        return when (val result = safeApiCall(context) { api.getExternalAudios(endpoint) }) {
            is NetworkResult.Success -> result.data.toExternalAudioTracks(addon.id)
            is NetworkResult.Error,
            NetworkResult.Loading -> emptyList()
        }
    }

    private fun Addon.supportsAudioResource(requestType: String, videoId: String): Boolean =
        resources.any { resource ->
            if (!resource.name.equals(AUDIO_RESOURCE, ignoreCase = true)) {
                return@any false
            }
            val supportsType = resource.types.isEmpty() || resource.types.any {
                canonicalType(it) == requestType
            }
            if (!supportsType) {
                return@any false
            }
            val prefixes = resource.idPrefixes?.takeIf { it.isNotEmpty() }
                ?: idPrefixes.takeIf { it.isNotEmpty() }
            prefixes == null || prefixes.any(videoId::startsWith)
        }

    private fun buildEndpoint(
        baseUrl: String,
        type: String,
        videoId: String,
        streamContext: ExternalAudioStreamContext? = null
    ): String {
        val queryStart = baseUrl.indexOf('?')
        val basePath = if (queryStart >= 0) {
            baseUrl.substring(0, queryStart).trimEnd('/')
        } else {
            baseUrl.trimEnd('/')
        }
        val baseQuery = if (queryStart >= 0) baseUrl.substring(queryStart) else ""
        val contextQuery = buildStreamContextQuery(streamContext, baseQuery)
        return "$basePath/audio/${encodePathSegment(type)}/${encodePathSegment(videoId)}.json$baseQuery$contextQuery"
    }

    /**
     * Builds the optional `streamUrl/filename/videoSize/videoHash` query suffix.
     * The addon's own base query (if any) is always emitted first so the
     * context params are appended with a correct separator. Blank/absent
     * fields are skipped entirely; an empty result adds nothing.
     */
    private fun buildStreamContextQuery(
        context: ExternalAudioStreamContext?,
        baseQuery: String
    ): String {
        if (context == null) return ""
        val params = mutableListOf<String>()
        context.streamUrl?.takeIf(String::isNotBlank)?.let { params += "streamUrl=${encodePathSegment(it)}" }
        context.filename?.takeIf(String::isNotBlank)?.let { params += "filename=${encodePathSegment(it)}" }
        context.videoSizeBytes?.let { params += "videoSize=$it" }
        context.videoHash?.takeIf(String::isNotBlank)?.let { params += "videoHash=${encodePathSegment(it)}" }
        if (params.isEmpty()) return ""
        val separator = if (baseQuery.contains('=')) "&" else "?"
        return "$separator${params.joinToString("&")}"
    }

    private fun canonicalType(type: String): String =
        if (type.equals("tv", ignoreCase = true)) "series" else type.lowercase()

    private fun encodePathSegment(value: String): String =
        URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private companion object {
        const val AUDIO_RESOURCE = "audio"
        const val INSTALLED_ADDONS_WAIT_MS = 750L
        const val PER_ADDON_TIMEOUT_MS = 20_000L
    }
}
