package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.network.safeApiCall
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.ExternalAudioResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.ExternalAudioRequest
import com.nuvio.tv.domain.model.ExternalAudioTrack
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val EXTERNAL_AUDIO_TIMEOUT_MS = 300_000L
internal const val EXTERNAL_AUDIO_READ_TIMEOUT_MS = EXTERNAL_AUDIO_TIMEOUT_MS + 30_000L

class ExternalAudioRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val addonRepository: AddonRepository,
    @param:Named("externalAudio") private val api: AddonApi
) {
    fun observe(request: ExternalAudioRequest): Flow<List<ExternalAudioTrack>> = channelFlow {
        val addons = withTimeoutOrNull(INSTALLED_ADDONS_WAIT_MS) {
            addonRepository.getInstalledAddons()
                .filter { it.isNotEmpty() }
                .firstOrNull()
        }.orEmpty()
            .enabledAddons()
            .filter { it.supportsExternalAudio(request) }

        val results = arrayOfNulls<List<ExternalAudioTrack>>(addons.size)
        val mutex = Mutex()

        supervisorScope {
            addons.mapIndexed { index, addon ->
                async {
                    val tracks = try {
                        withTimeoutOrNull(EXTERNAL_AUDIO_TIMEOUT_MS) {
                            fetch(addon, request)
                        }.orEmpty()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        emptyList()
                    }

                    if (tracks.isNotEmpty()) {
                        val snapshot = mutex.withLock {
                            results[index] = tracks
                            results.filterNotNull().flatten()
                        }
                        send(snapshot)
                    }
                }
            }.awaitAll()
        }
    }.distinctUntilChanged()

    private suspend fun fetch(
        addon: Addon,
        request: ExternalAudioRequest
    ): List<ExternalAudioTrack> {
        val url = buildExternalAudioUrl(addon.baseUrl, request) ?: return emptyList()
        return when (val result = safeApiCall(context) { api.getExternalAudio(url) }) {
            is NetworkResult.Success -> result.data.toExternalAudioTracks(addon.id)
            is NetworkResult.Error,
            NetworkResult.Loading -> emptyList()
        }
    }
}

internal fun Addon.supportsExternalAudio(request: ExternalAudioRequest): Boolean =
    resources.any { resource ->
        resource.name.equals("audio", ignoreCase = true) &&
            resource.supports(request.type, request.videoId, idPrefixes)
    }

private fun AddonResource.supports(
    requestedType: String,
    videoId: String,
    addonIdPrefixes: List<String>
): Boolean {
    val supportsType = types.isEmpty() || types.any {
        canonicalExternalAudioType(it) == requestedType
    }
    if (!supportsType) return false

    val prefixes = idPrefixes?.takeIf { it.isNotEmpty() }
        ?: addonIdPrefixes.takeIf { it.isNotEmpty() }
    return prefixes == null || prefixes.any(videoId::startsWith)
}

internal fun canonicalExternalAudioType(type: String): String =
    type.trim().lowercase().let { if (it == "tv") "series" else it }

internal fun buildExternalAudioUrl(
    baseUrl: String,
    request: ExternalAudioRequest
): String? {
    val builder = baseUrl.toHttpUrlOrNull()
        ?.newBuilder()
        ?.addPathSegment("audio")
        ?.addPathSegment(request.type)
        ?.addPathSegment("${request.videoId}.json")
        ?: return null

    request.streamUrl?.takeIf(String::isNotBlank)?.let {
        builder.addQueryParameter("streamUrl", it)
    }
    request.filename?.takeIf(String::isNotBlank)?.let {
        builder.addQueryParameter("filename", it)
    }
    request.videoSize?.takeIf { it > 0L }?.let {
        builder.addQueryParameter("videoSize", it.toString())
    }
    request.videoHash?.takeIf(String::isNotBlank)?.let {
        builder.addQueryParameter("videoHash", it)
    }
    return builder.build().toString()
}

internal fun ExternalAudioResponseDto.toExternalAudioTracks(
    addonId: String
): List<ExternalAudioTrack> = audios.mapNotNull { audio ->
    val id = audio.id?.takeIf(String::isNotBlank) ?: return@mapNotNull null
    val url = audio.url?.takeIf(String::isNotBlank)?.toHttpUrlOrNull()?.toString()
        ?: return@mapNotNull null
    val label = audio.label?.takeIf(String::isNotBlank) ?: return@mapNotNull null
    ExternalAudioTrack(
        id = namespaceExternalAudioTrackId(addonId, id),
        url = url,
        label = label,
        language = audio.language?.takeIf(String::isNotBlank),
        headers = audio.headers
    )
}.distinctBy(ExternalAudioTrack::id)

internal fun namespaceExternalAudioTrackId(addonId: String, rawTrackId: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$addonId\u0000$rawTrackId".toByteArray(StandardCharsets.UTF_8))
    val suffix = digest.take(12).joinToString(separator = "") { byte ->
        "%02x".format(byte.toInt() and 0xff)
    }
    return "nuvio-external-audio:$suffix"
}

private const val INSTALLED_ADDONS_WAIT_MS = 1_000L
