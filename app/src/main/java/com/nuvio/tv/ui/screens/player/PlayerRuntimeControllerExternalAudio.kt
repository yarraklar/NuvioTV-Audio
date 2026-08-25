package com.nuvio.tv.ui.screens.player

import android.net.Uri
import android.util.Log
import com.nuvio.tv.domain.model.ExternalAudioTrack
import java.io.IOException

private const val EXTERNAL_AUDIO_LOG_TAG = "ExternalAudio"

internal class ExternalAudioLoadErrorGenerationGuard {
    private var generation: Long = 0L

    @Synchronized
    fun next(
        callback: (ExternalAudioTrack, IOException) -> Unit
    ): (ExternalAudioTrack, IOException) -> Unit {
        val callbackGeneration = ++generation
        return { track, error ->
            val isCurrent = synchronized(this) { callbackGeneration == generation }
            if (isCurrent) callback(track, error)
        }
    }

    @Synchronized
    fun invalidate() {
        generation += 1L
    }
}

internal fun PlayerRuntimeController.activeExternalAudioTracks(): List<ExternalAudioTrack> =
    currentExternalAudioTracks.filterNot { it.id in failedExternalAudioTrackIds }

internal fun PlayerRuntimeController.nextExternalAudioLoadErrorHandler():
    (ExternalAudioTrack, IOException) -> Unit =
    externalAudioLoadErrorGuard.next(::handleExternalAudioLoadError)

internal fun PlayerRuntimeController.handleExternalAudioLoadError(
    failedTrack: ExternalAudioTrack,
    error: IOException
) {
    if (currentExternalAudioTracks.none { it.id == failedTrack.id }) return
    if (!failedExternalAudioTrackIds.add(failedTrack.id)) return

    Log.e(
        EXTERNAL_AUDIO_LOG_TAG,
        "External audio load failed; rebuilding without track id=${failedTrack.id} " +
            "host=${runCatching { Uri.parse(failedTrack.url).host }.getOrNull() ?: "unknown"}",
        error
    )

    val player = _exoPlayer ?: return
    pendingAudioSelectionAfterSubtitleRefresh = captureCurrentAudioSelectionForSubtitleRefresh(player)
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val playWhenReady = player.playWhenReady
    val subtitleConfigurations = player.currentMediaItem
        ?.localConfiguration
        ?.subtitleConfigurations
        .orEmpty()

    runCatching {
        player.setMediaSource(
            mediaSourceFactory.createMediaSource(
                context = context,
                url = currentStreamUrl,
                headers = currentHeaders,
                subtitleConfigurations = subtitleConfigurations,
                filename = currentFilename,
                responseHeaders = currentStreamResponseHeaders,
                mimeTypeOverride = currentStreamMimeType,
                audioDelayUsProvider = audioDelayUs::get,
                mediaMetadata = buildMediaSessionMetadata(),
                externalAudioTracks = activeExternalAudioTracks(),
                onExternalAudioLoadError = nextExternalAudioLoadErrorHandler()
            ),
            positionMs
        )
        player.prepare()
        player.playWhenReady = playWhenReady
        Log.w(
            EXTERNAL_AUDIO_LOG_TAG,
            "External audio fallback active; video and embedded tracks preserved at positionMs=$positionMs"
        )
    }.onFailure { fallbackError ->
        Log.e(
            EXTERNAL_AUDIO_LOG_TAG,
            "Failed to rebuild main playback after external audio error",
            fallbackError
        )
    }
}
