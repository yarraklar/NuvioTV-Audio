package com.nuvio.tv.custom.externalaudio.integration

import android.net.Uri
import android.util.Log
import com.nuvio.tv.custom.externalaudio.addon.ExternalAudioStreamContext
import com.nuvio.tv.custom.externalaudio.failure.ExternalAudioLoadErrorGenerationGuard
import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
import com.nuvio.tv.custom.externalaudio.session.ExternalAudioAddonSession
import com.nuvio.tv.custom.externalaudio.session.ExternalAudioContentIdentity
import com.nuvio.tv.custom.externalaudio.session.canonicalExternalAudioType
import com.nuvio.tv.custom.externalaudio.session.mergeExternalAudioTracks
import com.nuvio.tv.ui.screens.player.PlayerRuntimeController
import com.nuvio.tv.ui.screens.player.buildMediaSessionMetadata
import com.nuvio.tv.ui.screens.player.captureCurrentAudioSelectionForSubtitleRefresh
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val EXTERNAL_AUDIO_LOG_TAG = "ExternalAudio"

/**
 * Owns the fork-only external-audio lifecycle while exposing small hooks to
 * the upstream player controller. The controller remains the host for
 * playback, subtitle state and source replacement; this class owns only the
 * addon/session/failure state needed by the custom feature.
 */
internal class ExternalAudioPlayerIntegration(
    private val controller: PlayerRuntimeController,
    navigationAudioTracks: List<ExternalAudioTrack>,
    navigationContentType: String?,
    navigationVideoId: String?
) {
    private val navigationExternalAudioTracks = navigationAudioTracks
    private val navigationExternalAudioIdentity = canonicalExternalAudioType(navigationContentType)
        ?.let { type ->
            navigationVideoId
                ?.takeIf(String::isNotBlank)
                ?.let { videoId -> ExternalAudioContentIdentity(type, videoId) }
        }

    private var currentTracks: List<ExternalAudioTrack> = navigationAudioTracks
    private val failedTrackIds = mutableSetOf<String>()
    private val loadErrorGuard = ExternalAudioLoadErrorGenerationGuard()
    private val addonSession = ExternalAudioAddonSession()
    private var addonToken: ExternalAudioAddonSession.Token? = null
    private var addonJob: kotlinx.coroutines.Job? = null
    private val recompositionMutex = Mutex()

    fun activeTracks(): List<ExternalAudioTrack> =
        currentTracks.filterNot { it.id in failedTrackIds }

    fun trackById(id: String): ExternalAudioTrack? =
        currentTracks.firstOrNull { it.id == id }

    fun resetForStream() {
        currentTracks = emptyList()
        failedTrackIds.clear()
    }

    fun prepare() {
        addonJob?.cancel()
        addonJob = null
        addonSession.invalidate()
        addonToken = null

        val identity = currentContentIdentity() ?: return
        failedTrackIds.clear()
        currentTracks = mergeExternalAudioTracks(
            baseTracks = navigationExternalAudioTracks.takeIf {
                identity == navigationExternalAudioIdentity
            }.orEmpty(),
            addonTracks = emptyList(),
            failedTrackIds = failedTrackIds
        )
        addonToken = addonSession.start(identity)
    }

    fun startQuery() {
        val token = addonToken ?: return
        val identity = currentContentIdentity() ?: return

        addonJob?.cancel()
        addonJob = controller.scope.launch {
            try {
                val shareContext = try {
                    controller.playerSettingsDataStore.playerSettings.first()
                        .audioAddonShareStreamContextEnabled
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
                val streamContext = if (shareContext) currentStreamContext() else null
                val finalTracks = controller.externalAudioRepository.getExternalAudioTracks(
                    type = identity.type,
                    videoId = identity.videoId,
                    onTracksEmitted = { tracks ->
                        acceptAddonTracks(token, tracks)
                    },
                    streamContext = streamContext
                )
                acceptAddonTracks(token, finalTracks)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Addon discovery is best-effort; primary playback remains active.
            } finally {
                if (addonToken === token) {
                    addonJob = null
                }
            }
        }
    }

    fun playbackReady() {
        val token = addonToken ?: return
        val identity = currentContentIdentity() ?: return
        val pendingTracks = addonSession.openPlaybackGate(identity) ?: return
        applyAddonTracks(token, identity, pendingTracks)
    }

    fun nextLoadErrorHandler(): (ExternalAudioTrack, IOException) -> Unit =
        loadErrorGuard.next(::handleLoadError)

    fun release() {
        addonJob?.cancel()
        addonJob = null
        addonSession.invalidate()
        addonToken = null
        loadErrorGuard.invalidate()
    }

    private fun currentContentIdentity(): ExternalAudioContentIdentity? {
        val type = canonicalExternalAudioType(controller.contentType) ?: return null
        val videoId = controller.currentVideoId?.takeIf(String::isNotBlank) ?: return null
        return ExternalAudioContentIdentity(type, videoId)
    }

    /** Only the explicitly allowed stream fields leave the app. */
    private fun currentStreamContext(): ExternalAudioStreamContext =
        ExternalAudioStreamContext(
            streamUrl = controller.currentStreamUrl.takeIf(String::isNotBlank),
            filename = controller.currentFilename?.takeIf(String::isNotBlank),
            videoSizeBytes = controller.currentVideoSize?.takeIf { it > 0L },
            videoHash = controller.currentVideoHash?.takeIf(String::isNotBlank)
        )

    private fun acceptAddonTracks(
        token: ExternalAudioAddonSession.Token,
        tracks: List<ExternalAudioTrack>
    ) {
        val identity = currentContentIdentity() ?: return
        val changedTracks = addonSession.accept(token, identity, tracks) ?: return
        applyAddonTracks(token, identity, changedTracks)
    }

    private fun applyAddonTracks(
        token: ExternalAudioAddonSession.Token,
        identity: ExternalAudioContentIdentity,
        addonTracks: List<ExternalAudioTrack>
    ) {
        if (addonToken !== token) return
        if (currentContentIdentity() != identity) return

        val mergedTracks = mergeExternalAudioTracks(
            baseTracks = navigationExternalAudioTracks.takeIf {
                identity == navigationExternalAudioIdentity
            }.orEmpty(),
            addonTracks = addonTracks,
            failedTrackIds = failedTrackIds
        )
        if (mergedTracks == currentTracks) return

        currentTracks = mergedTracks
        controller.scope.launch {
            recomposeSources(expectedToken = token, expectedIdentity = identity)
        }
    }

    private fun handleLoadError(
        failedTrack: ExternalAudioTrack,
        error: IOException
    ) {
        if (currentTracks.none { it.id == failedTrack.id }) return
        if (!failedTrackIds.add(failedTrack.id)) return

        Log.e(
            EXTERNAL_AUDIO_LOG_TAG,
            "External audio load failed; rebuilding without track id=${failedTrack.id} " +
                "host=${runCatching { Uri.parse(failedTrack.url).host }.getOrNull() ?: "unknown"} " +
                "reason=${error.javaClass.simpleName}"
        )

        val identity = currentContentIdentity()
        controller.scope.launch {
            recomposeSources(expectedIdentity = identity)
        }
    }

    private suspend fun recomposeSources(
        expectedToken: ExternalAudioAddonSession.Token? = null,
        expectedIdentity: ExternalAudioContentIdentity? = null
    ) {
        recompositionMutex.withLock {
            if (controller.isReleasingPlayer) return@withLock
            if (expectedToken != null && addonToken !== expectedToken) return@withLock
            if (expectedIdentity != null && currentContentIdentity() != expectedIdentity) {
                return@withLock
            }

            val player = controller._exoPlayer ?: return@withLock
            controller.pendingAudioSelectionAfterSubtitleRefresh =
                controller.captureCurrentAudioSelectionForSubtitleRefresh(player)
            val positionMs = player.currentPosition.coerceAtLeast(0L)
            val playWhenReady = player.playWhenReady
            val subtitleConfigurations = player.currentMediaItem
                ?.localConfiguration
                ?.subtitleConfigurations
                .orEmpty()

            runCatching {
                val mediaSource = controller.mediaSourceFactory.createMediaSource(
                    context = controller.context,
                    url = controller.currentStreamUrl,
                    headers = controller.currentHeaders,
                    subtitleConfigurations = subtitleConfigurations,
                    filename = controller.currentFilename,
                    responseHeaders = controller.currentStreamResponseHeaders,
                    mimeTypeOverride = controller.currentStreamMimeType,
                    audioDelayUsProvider = controller.audioDelayUs::get,
                    mediaMetadata = controller.buildMediaSessionMetadata(),
                    externalAudioTracks = activeTracks(),
                    onExternalAudioLoadError = nextLoadErrorHandler()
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
}

internal fun PlayerRuntimeController.activeExternalAudioTracks(): List<ExternalAudioTrack> =
    externalAudioIntegration.activeTracks()

internal fun PlayerRuntimeController.findExternalAudioTrack(id: String): ExternalAudioTrack? =
    externalAudioIntegration.trackById(id)

internal fun PlayerRuntimeController.resetExternalAudioForStream() {
    externalAudioIntegration.resetForStream()
}

internal fun PlayerRuntimeController.prepareExternalAudioAddonSession() {
    externalAudioIntegration.prepare()
}

internal fun PlayerRuntimeController.startExternalAudioAddonQuery() {
    externalAudioIntegration.startQuery()
}

internal fun PlayerRuntimeController.markExternalAudioPlaybackReady() {
    externalAudioIntegration.playbackReady()
}

internal fun PlayerRuntimeController.nextExternalAudioLoadErrorHandler():
    (ExternalAudioTrack, IOException) -> Unit =
    externalAudioIntegration.nextLoadErrorHandler()
