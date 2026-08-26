package com.nuvio.tv.ui.screens.player

import android.net.Uri
import android.util.Log
import com.nuvio.tv.data.repository.ExternalAudioStreamContext
import com.nuvio.tv.domain.model.ExternalAudioTrack
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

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

private fun PlayerRuntimeController.currentExternalAudioContentIdentity(): ExternalAudioContentIdentity? {
    val type = canonicalExternalAudioType(contentType) ?: return null
    val videoId = currentVideoId?.takeIf(String::isNotBlank) ?: return null
    return ExternalAudioContentIdentity(type, videoId)
}

/**
 * Snapshot of the selected stream for audio-addon context sharing. Only the
 * fields in [ExternalAudioStreamContext] leave the app; headers and auth
 * tokens are deliberately never included.
 */
internal fun PlayerRuntimeController.currentExternalAudioStreamContext(): ExternalAudioStreamContext =
    ExternalAudioStreamContext(
        streamUrl = currentStreamUrl.takeIf(String::isNotBlank),
        filename = currentFilename?.takeIf(String::isNotBlank),
        videoSizeBytes = currentVideoSize?.takeIf { it > 0L },
        videoHash = currentVideoHash?.takeIf(String::isNotBlank)
    )

internal fun PlayerRuntimeController.prepareExternalAudioAddonSession() {
    externalAudioAddonJob?.cancel()
    externalAudioAddonJob = null
    externalAudioAddonSession.invalidate()
    externalAudioAddonToken = null

    val identity = currentExternalAudioContentIdentity() ?: return
    failedExternalAudioTrackIds.clear()
    currentExternalAudioTracks = mergeExternalAudioTracks(
        baseTracks = navigationExternalAudioTracks.takeIf {
            identity == navigationExternalAudioIdentity
        }.orEmpty(),
        addonTracks = emptyList(),
        failedTrackIds = failedExternalAudioTrackIds
    )
    externalAudioAddonToken = externalAudioAddonSession.start(identity)
}

internal fun PlayerRuntimeController.startExternalAudioAddonQuery() {
    val token = externalAudioAddonToken ?: return
    val identity = currentExternalAudioContentIdentity() ?: return

    externalAudioAddonJob?.cancel()
    externalAudioAddonJob = scope.launch {
        try {
            val shareContext = try {
                playerSettingsDataStore.playerSettings.first().audioAddonShareStreamContextEnabled
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(
                    EXTERNAL_AUDIO_LOG_TAG,
                    "Failed to read audio-addon share setting; defaulting to not sharing",
                    error
                )
                false
            }
            val context = if (shareContext) currentExternalAudioStreamContext() else null
            val finalTracks = externalAudioRepository.getExternalAudioTracks(
                type = identity.type,
                videoId = identity.videoId,
                onTracksEmitted = { tracks ->
                    acceptExternalAudioAddonTracks(token, tracks)
                },
                streamContext = context
            )
            acceptExternalAudioAddonTracks(token, finalTracks)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Addon discovery is best-effort; primary playback remains active.
        } finally {
            if (externalAudioAddonToken === token) {
                externalAudioAddonJob = null
            }
        }
    }
}

private fun PlayerRuntimeController.acceptExternalAudioAddonTracks(
    token: ExternalAudioAddonSession.Token,
    tracks: List<ExternalAudioTrack>
) {
    val identity = currentExternalAudioContentIdentity() ?: return
    val changedTracks = externalAudioAddonSession.accept(token, identity, tracks) ?: return
    applyExternalAudioAddonTracks(token, identity, changedTracks)
}

internal fun PlayerRuntimeController.markExternalAudioPlaybackReady() {
    val token = externalAudioAddonToken ?: return
    val identity = currentExternalAudioContentIdentity() ?: return
    val pendingTracks = externalAudioAddonSession.openPlaybackGate(identity) ?: return
    applyExternalAudioAddonTracks(token, identity, pendingTracks)
}

private fun PlayerRuntimeController.applyExternalAudioAddonTracks(
    token: ExternalAudioAddonSession.Token,
    identity: ExternalAudioContentIdentity,
    addonTracks: List<ExternalAudioTrack>
) {
    if (externalAudioAddonToken !== token) return
    if (currentExternalAudioContentIdentity() != identity) return

    val mergedTracks = mergeExternalAudioTracks(
        baseTracks = navigationExternalAudioTracks.takeIf {
            identity == navigationExternalAudioIdentity
        }.orEmpty(),
        addonTracks = addonTracks,
        failedTrackIds = failedExternalAudioTrackIds
    )
    if (mergedTracks == currentExternalAudioTracks) return

    currentExternalAudioTracks = mergedTracks
    scope.launch {
        recomposeExternalAudioSources(
            expectedToken = token,
            expectedIdentity = identity
        )
    }
}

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
            "host=${runCatching { Uri.parse(failedTrack.url).host }.getOrNull() ?: "unknown"} " +
            "reason=${error.javaClass.simpleName}"
    )

    val identity = currentExternalAudioContentIdentity()
    scope.launch {
        recomposeExternalAudioSources(expectedIdentity = identity)
    }
}

private suspend fun PlayerRuntimeController.recomposeExternalAudioSources(
    expectedToken: ExternalAudioAddonSession.Token? = null,
    expectedIdentity: ExternalAudioContentIdentity? = null
) {
    externalAudioRecompositionMutex.withLock {
        if (isReleasingPlayer) return@withLock
        if (expectedToken != null && externalAudioAddonToken !== expectedToken) return@withLock
        if (
            expectedIdentity != null &&
            currentExternalAudioContentIdentity() != expectedIdentity
        ) {
            return@withLock
        }

        val player = _exoPlayer ?: return@withLock
        pendingAudioSelectionAfterSubtitleRefresh = captureCurrentAudioSelectionForSubtitleRefresh(player)
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val playWhenReady = player.playWhenReady
        val subtitleConfigurations = player.currentMediaItem
            ?.localConfiguration
            ?.subtitleConfigurations
            .orEmpty()

        runCatching {
            val mediaSource = mediaSourceFactory.createMediaSource(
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
            )
            player.setMediaSource(mediaSource, positionMs)
            player.prepare()
            player.playWhenReady = playWhenReady
            Log.w(
                EXTERNAL_AUDIO_LOG_TAG,
                "External audio sources recomposed at positionMs=$positionMs"
            )
        }.onFailure { recomposeError ->
            Log.e(
                EXTERNAL_AUDIO_LOG_TAG,
                "Failed to recompose external audio sources " +
                    "reason=${recomposeError.javaClass.simpleName}"
            )
        }
    }
}
