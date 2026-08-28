package com.nuvio.tv.custom.externalaudio.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ExternalAudioTrack(
    val id: String,
    val url: String,
    val label: String,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap()
)

private val externalAudioJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun encodeExternalAudioTracks(tracks: List<ExternalAudioTrack>): String =
    externalAudioJson.encodeToString(tracks)

internal fun decodeExternalAudioTracks(json: String?): List<ExternalAudioTrack> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching { externalAudioJson.decodeFromString<List<ExternalAudioTrack>>(json) }
        .getOrDefault(emptyList())
        .filter { track ->
            track.id.isNotBlank() && track.url.isNotBlank() && track.label.isNotBlank()
        }
        .distinctBy(ExternalAudioTrack::id)
}
