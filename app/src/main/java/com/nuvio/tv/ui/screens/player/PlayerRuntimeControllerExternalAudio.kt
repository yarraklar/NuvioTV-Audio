package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.data.repository.canonicalExternalAudioType
import com.nuvio.tv.domain.model.ExternalAudioRequest
import com.nuvio.tv.domain.model.ExternalAudioTrack
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ExternalAudioPlaybackState {
    var generation: Long = 0L
    var sourceGeneration: Long = 0L
    var discoveryStarted: Boolean = false
    var discoveryJob: Job? = null
    var tracks: List<ExternalAudioTrack> = emptyList()
    val failedTrackIds: MutableSet<String> = mutableSetOf()
    val rebuildMutex = Mutex()
}

internal fun PlayerRuntimeController.resetExternalAudio() {
    externalAudioState.discoveryJob?.cancel()
    externalAudioState.discoveryJob = null
    externalAudioState.generation++
    externalAudioState.sourceGeneration++
    externalAudioState.discoveryStarted = false
    externalAudioState.tracks = emptyList()
    externalAudioState.failedTrackIds.clear()
    mediaSourceFactory.externalAudioTracks = emptyList()
    mediaSourceFactory.onExternalAudioLoadError = null
}

internal fun PlayerRuntimeController.startExternalAudioDiscovery() {
    if (externalAudioState.discoveryStarted || isReleasingPlayer) return

    val type = contentType
        ?.takeIf(String::isNotBlank)
        ?.let(::canonicalExternalAudioType)
        ?: return
    val id = currentVideoId?.takeIf(String::isNotBlank)
        ?: contentId?.takeIf(String::isNotBlank)
        ?: return
    val shareStreamContext = currentPlayerSettingsForReport
        .audioAddonShareStreamContextEnabled

    externalAudioState.discoveryStarted = true
    val generation = externalAudioState.generation
    val request = ExternalAudioRequest(
        type = type,
        videoId = id,
        streamUrl = currentStreamUrl.takeIf { shareStreamContext && it.isNotBlank() },
        filename = currentFilename?.takeIf { shareStreamContext && it.isNotBlank() },
        videoSize = currentVideoSize?.takeIf { shareStreamContext && it > 0L },
        videoHash = currentVideoHash?.takeIf { shareStreamContext && it.isNotBlank() }
    )

    externalAudioState.discoveryJob = scope.launch {
        try {
            externalAudioRepository.observe(request).collect { discoveredTracks ->
                if (generation != externalAudioState.generation) return@collect

                val usableTracks = discoveredTracks.filterNot {
                    it.id in externalAudioState.failedTrackIds
                }
                if (usableTracks == externalAudioState.tracks) return@collect

                externalAudioState.tracks = usableTracks
                rebuildExternalAudioSource(generation)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(EXTERNAL_AUDIO_TAG, "Addon discovery failed: ${error.javaClass.simpleName}")
        } finally {
            if (generation == externalAudioState.generation) {
                externalAudioState.discoveryJob = null
            }
        }
    }
}

private suspend fun PlayerRuntimeController.rebuildExternalAudioSource(
    generation: Long
): Unit = externalAudioState.rebuildMutex.withLock {
    if (generation != externalAudioState.generation || isReleasingPlayer) return@withLock
    val player = _exoPlayer ?: return@withLock
    val tracks = externalAudioState.tracks.filterNot {
        it.id in externalAudioState.failedTrackIds
    }
    if (tracks == mediaSourceFactory.externalAudioTracks) return@withLock

    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val playWhenReady = player.playWhenReady
    val subtitleConfigurations = player.currentMediaItem
        ?.localConfiguration
        ?.subtitleConfigurations
        .orEmpty()
    val previousTracks = mediaSourceFactory.externalAudioTracks
    val previousLoadErrorHandler = mediaSourceFactory.onExternalAudioLoadError
    val previousSourceGeneration = externalAudioState.sourceGeneration
    val sourceGeneration = previousSourceGeneration + 1L

    mediaSourceFactory.externalAudioTracks = tracks
    mediaSourceFactory.onExternalAudioLoadError = { track, error ->
        handleExternalAudioLoadError(generation, sourceGeneration, track, error)
    }

    val result = runCatching {
        val mediaSource = mediaSourceFactory.createMediaSource(
            context = context,
            url = currentStreamUrl,
            headers = currentHeaders,
            subtitleConfigurations = subtitleConfigurations,
            filename = currentFilename,
            responseHeaders = currentStreamResponseHeaders,
            mimeTypeOverride = currentStreamMimeType,
            audioDelayUsProvider = audioDelayUs::get,
            mediaMetadata = buildMediaSessionMetadata()
        )
        pendingAudioSelectionAfterSubtitleRefresh =
            captureCurrentAudioSelectionForSubtitleRefresh(player)
        externalAudioState.sourceGeneration = sourceGeneration
        player.setMediaSource(mediaSource, positionMs)
        player.prepare()
        player.playWhenReady = playWhenReady
    }
    result.onFailure { error ->
        externalAudioState.sourceGeneration = previousSourceGeneration
        mediaSourceFactory.externalAudioTracks = previousTracks
        mediaSourceFactory.onExternalAudioLoadError = previousLoadErrorHandler
        Log.w(EXTERNAL_AUDIO_TAG, "Source rebuild failed: ${error.javaClass.simpleName}")
    }
    Unit
}

private fun PlayerRuntimeController.handleExternalAudioLoadError(
    generation: Long,
    sourceGeneration: Long,
    track: ExternalAudioTrack,
    error: IOException
) {
    // Media3 reports load-policy decisions from its loader thread. Keep all
    // controller state changes on the scope's main dispatcher with discovery.
    scope.launch {
        if (generation != externalAudioState.generation) return@launch
        if (sourceGeneration != externalAudioState.sourceGeneration) return@launch
        if (!externalAudioState.failedTrackIds.add(track.id)) return@launch

        Log.w(EXTERNAL_AUDIO_TAG, "Audio track removed: ${error.javaClass.simpleName}")
        rebuildExternalAudioSource(generation)
    }
}

private const val EXTERNAL_AUDIO_TAG = "ExternalAudio"
