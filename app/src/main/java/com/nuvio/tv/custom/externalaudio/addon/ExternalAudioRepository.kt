package com.nuvio.tv.custom.externalaudio.addon

import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack

interface ExternalAudioRepository {
    suspend fun getExternalAudioTracks(
        type: String,
        videoId: String,
        onTracksEmitted: ((List<ExternalAudioTrack>) -> Unit)? = null,
        streamContext: ExternalAudioStreamContext? = null
    ): List<ExternalAudioTrack>
}
