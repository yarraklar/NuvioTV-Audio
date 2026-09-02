package com.nuvio.tv.ui.screens.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.TrackOutput
import com.nuvio.tv.domain.model.ExternalAudioTrack
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal fun mergeExternalAudio(
    context: Context,
    primarySource: MediaSource,
    tracks: List<ExternalAudioTrack>,
    createDataSourceFactory: (Context, Map<String, String>) -> DataSource.Factory,
    loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    onLoadError: ((ExternalAudioTrack, IOException) -> Unit)?
): MediaSource {
    if (tracks.isEmpty()) return primarySource

    val audioSources = tracks.map { track ->
        val dataSourceFactory = createDataSourceFactory(
            context,
            PlayerMediaSourceFactory.sanitizeHeaders(track.headers)
        )
        ProgressiveMediaSource.Factory(
            dataSourceFactory,
            ExternalAudioExtractorsFactory(DefaultExtractorsFactory(), track)
        )
            .setLoadErrorHandlingPolicy(
                ExternalAudioLoadErrorPolicy(loadErrorHandlingPolicy) { error ->
                    onLoadError?.invoke(track, error)
                }
            )
            .createMediaSource(
                MediaItem.Builder()
                    .setUri(track.url)
                    .setMediaId(track.id)
                    .build()
            )
    }

    return MergingMediaSource(
        false,
        false,
        *arrayOf(primarySource, *audioSources.toTypedArray())
    )
}

private class ExternalAudioExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val track: ExternalAudioTrack
) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> =
        delegate.createExtractors().tagAudioFormats()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> = delegate.createExtractors(uri, responseHeaders).tagAudioFormats()

    private fun Array<Extractor>.tagAudioFormats(): Array<Extractor> = map { extractor ->
        object : ForwardingExtractor(extractor) {
            override fun init(output: ExtractorOutput) {
                super.init(ExternalAudioExtractorOutput(output, track))
            }
        }
    }.toTypedArray()
}

private class ExternalAudioExtractorOutput(
    output: ExtractorOutput,
    private val track: ExternalAudioTrack
) : ForwardingExtractorOutput(output) {
    override fun track(id: Int, type: Int): TrackOutput {
        val output = super.track(id, type)
        if (type != C.TRACK_TYPE_AUDIO) return output

        return object : ForwardingTrackOutput(output) {
            override fun format(format: Format) {
                super.format(
                    format.buildUpon()
                        .setId(track.id)
                        .setLabel(track.label)
                        .setLanguage(track.language)
                        .build()
                )
            }
        }
    }
}

/**
 * External children must never make the primary video fatal. The delegate
 * controls normal retries; once it would give up, the controller removes that
 * child and rebuilds the merge while this policy keeps it alive briefly.
 */
private class ExternalAudioLoadErrorPolicy(
    private val delegate: LoadErrorHandlingPolicy,
    private val onTerminalError: (IOException) -> Unit
) : LoadErrorHandlingPolicy {
    private val reported = AtomicBoolean(false)

    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val retryDelayMs = delegate.getRetryDelayMsFor(info)
        val retryLimit = delegate.getMinimumLoadableRetryCount(info.mediaLoadData.dataType)
        val terminal = retryDelayMs == C.TIME_UNSET || info.errorCount > retryLimit

        if (terminal && reported.compareAndSet(false, true)) {
            onTerminalError(info.exception)
        }
        return if (terminal) REMOVAL_GRACE_PERIOD_MS else retryDelayMs
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = Int.MAX_VALUE

    override fun getFallbackSelectionFor(
        fallbackOptions: LoadErrorHandlingPolicy.FallbackOptions,
        loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo
    ): LoadErrorHandlingPolicy.FallbackSelection? =
        delegate.getFallbackSelectionFor(fallbackOptions, loadErrorInfo)

    override fun onLoadTaskConcluded(loadTaskId: Long) {
        delegate.onLoadTaskConcluded(loadTaskId)
    }

    private companion object {
        const val REMOVAL_GRACE_PERIOD_MS = 500L
    }
}
