package com.nuvio.tv.custom.externalaudio.addon

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ExternalAudioResponseDto(
    @Json(name = "audios") val audios: List<Any> = emptyList()
)
