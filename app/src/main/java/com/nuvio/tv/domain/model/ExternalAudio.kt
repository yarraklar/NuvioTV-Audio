package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class ExternalAudioTrack(
    val id: String,
    val url: String,
    val label: String,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap()
)

@Immutable
data class ExternalAudioRequest(
    val type: String,
    val videoId: String,
    val streamUrl: String? = null,
    val filename: String? = null,
    val videoSize: Long? = null,
    val videoHash: String? = null
)
