package com.nuvio.tv.domain.repository

import com.nuvio.tv.data.repository.ExternalAudioStreamContext
import com.nuvio.tv.domain.model.ExternalAudioTrack

interface ExternalAudioRepository {
    suspend fun getExternalAudioTracks(
        type: String,
        videoId: String,
        onTracksEmitted: ((List<ExternalAudioTrack>) -> Unit)? = null,
        streamContext: ExternalAudioStreamContext? = null
    ): List<ExternalAudioTrack>
}
