package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.ExternalAudioResponseDto
import com.nuvio.tv.domain.model.ExternalAudioTrack
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets.UTF_8

fun ExternalAudioResponseDto.toExternalAudioTracks(addonId: String): List<ExternalAudioTrack> =
    audios.mapNotNull { rawAudio ->
        (rawAudio as? Map<*, *>)?.toExternalAudioTrackOrNull(addonId)
    }.distinctBy(ExternalAudioTrack::id)

fun namespaceExternalAudioTrackId(addonId: String, rawTrackId: String): String =
    "${percentEncode(addonId)}::${percentEncode(rawTrackId)}"

private fun Map<*, *>.toExternalAudioTrackOrNull(addonId: String): ExternalAudioTrack? {
    val rawTrackId = stringValue("id") ?: return null
    val url = stringValue("url") ?: return null
    val label = stringValue("label") ?: return null
    if (!isHttpUrl(url)) return null

    val headers = stringHeadersOrNull() ?: return null
    return ExternalAudioTrack(
        id = namespaceExternalAudioTrackId(addonId, rawTrackId),
        url = url,
        label = label,
        language = this["language"] as? String,
        headers = headers
    )
}

private fun Map<*, *>.stringValue(key: String): String? =
    (this[key] as? String)?.takeIf(String::isNotBlank)

private fun Map<*, *>.stringHeadersOrNull(): Map<String, String>? {
    val rawHeaders = this["headers"] ?: return emptyMap()
    if (rawHeaders !is Map<*, *>) return null

    val headers = LinkedHashMap<String, String>()
    rawHeaders.forEach { (key, value) ->
        if (key !is String || value !is String) return null
        headers[key] = value
    }
    return headers
}

private fun isHttpUrl(value: String): Boolean = runCatching {
    URI(value).scheme?.lowercase() in setOf("http", "https")
}.getOrDefault(false)

private fun percentEncode(value: String): String =
    URLEncoder.encode(value, UTF_8).replace("+", "%20")
