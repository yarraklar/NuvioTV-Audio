package com.nuvio.tv.custom.externalaudio.session

import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack

internal data class ExternalAudioContentIdentity(
    val type: String,
    val videoId: String
)

internal fun canonicalExternalAudioType(type: String?): String? = type
    ?.trim()
    ?.takeIf(String::isNotBlank)
    ?.let { if (it.equals("tv", ignoreCase = true)) "series" else it.lowercase() }

internal fun mergeExternalAudioTracks(
    baseTracks: List<ExternalAudioTrack>,
    addonTracks: List<ExternalAudioTrack>,
    failedTrackIds: Set<String>
): List<ExternalAudioTrack> = (baseTracks + addonTracks)
    .filterNot { it.id in failedTrackIds }
    .distinctBy(ExternalAudioTrack::id)

internal class ExternalAudioAddonSession {
    internal sealed interface Token

    private class SessionToken(
        val generation: Long,
        val identity: ExternalAudioContentIdentity
    ) : Token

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
        return SessionToken(generation, identity)
    }

    @Synchronized
    fun accept(
        token: Token,
        identity: ExternalAudioContentIdentity,
        tracks: List<ExternalAudioTrack>
    ): List<ExternalAudioTrack>? {
        val sessionToken = token as? SessionToken ?: return null
        if (
            sessionToken.generation != generation ||
            sessionToken.identity != activeIdentity ||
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
