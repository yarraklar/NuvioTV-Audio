package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.ExternalAudioTrack

internal data class ExternalAudioContentIdentity(
    val type: String,
    val videoId: String
)

internal class ExternalAudioAddonSession {
    internal data class Token(
        val generation: Long,
        val identity: ExternalAudioContentIdentity
    )

    private var generation = 0L
    private var activeIdentity: ExternalAudioContentIdentity? = null
    private var gateOpen = false
    private var pending = emptyList<ExternalAudioTrack>()
    private var lastAccepted = emptyList<ExternalAudioTrack>()
    private var delivered = emptyList<ExternalAudioTrack>()

    @Synchronized
    fun start(identity: ExternalAudioContentIdentity): Token {
        generation += 1
        activeIdentity = identity
        gateOpen = false
        pending = emptyList()
        lastAccepted = emptyList()
        delivered = emptyList()
        return Token(generation, identity)
    }

    @Synchronized
    fun accept(
        token: Token,
        identity: ExternalAudioContentIdentity,
        tracks: List<ExternalAudioTrack>
    ): List<ExternalAudioTrack>? {
        if (
            token.generation != generation ||
            token.identity != activeIdentity ||
            identity != activeIdentity
        ) {
            return null
        }

        if (tracks == lastAccepted) return null
        lastAccepted = tracks

        if (!gateOpen) {
            pending = tracks
            return null
        }

        if (tracks == delivered) return null
        delivered = tracks
        return tracks
    }

    @Synchronized
    fun openPlaybackGate(identity: ExternalAudioContentIdentity): List<ExternalAudioTrack>? {
        if (identity != activeIdentity || gateOpen) return null
        gateOpen = true

        if (pending == delivered) {
            pending = emptyList()
            return null
        }

        val tracks = pending
        pending = emptyList()
        delivered = tracks
        return tracks
    }

    @Synchronized
    fun invalidate() {
        generation += 1
        activeIdentity = null
        gateOpen = false
        pending = emptyList()
        lastAccepted = emptyList()
        delivered = emptyList()
    }
}
