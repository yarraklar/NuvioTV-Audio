package com.nuvio.tv.data.remote.dto

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ExternalAudioResponseDto(
    val audios: List<ExternalAudioDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ExternalAudioDto(
    val id: String? = null,
    val url: String? = null,
    val label: String? = null,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap()
)
