package com.nuvio.tv.custom.externalaudio.media3

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSourceEventListener
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.TrackOutput
import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal fun composeExternalAudioSources(
    videoSource: MediaSource,
    externalAudioSources: List<MediaSource>
): MediaSource {
    if (externalAudioSources.isEmpty()) return videoSource
    return MergingMediaSource(
        false,
        false,
        *arrayOf(videoSource, *externalAudioSources.toTypedArray())
    )
}

/**
 * Builds and composes the external progressive audio children while keeping
 * the caller's video source as child 0 of the Media3 merge.
 */
internal fun composeExternalAudioSources(
    context: Context,
    videoSource: MediaSource,
    externalAudioTracks: List<ExternalAudioTrack>,
    createDataSourceFactory: (Context, Map<String, String>) -> DataSource.Factory,
    sanitizeHeaders: (Map<String, String>) -> Map<String, String>,
    loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    onLoadError: ((ExternalAudioTrack, IOException) -> Unit)?
): MediaSource {
    val externalAudioSources = externalAudioTracks.map { track ->
        buildExternalAudioMediaSource(
            context = context,
            track = track,
            createDataSourceFactory = createDataSourceFactory,
            sanitizeHeaders = sanitizeHeaders,
            loadErrorHandlingPolicy = loadErrorHandlingPolicy,
            onLoadError = onLoadError
        )
    }
    return composeExternalAudioSources(videoSource, externalAudioSources)
}

private fun buildExternalAudioMediaSource(
    context: Context,
    track: ExternalAudioTrack,
    createDataSourceFactory: (Context, Map<String, String>) -> DataSource.Factory,
    sanitizeHeaders: (Map<String, String>) -> Map<String, String>,
    loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    onLoadError: ((ExternalAudioTrack, IOException) -> Unit)?
): MediaSource {
    val dataSourceFactory = createDataSourceFactory(context, sanitizeHeaders(track.headers))
    val extractorsFactory = ExternalAudioExtractorsFactory(
        delegate = DefaultExtractorsFactory(),
        track = track
    )
    val reporter = ExternalAudioLoadErrorReporter { error ->
        onLoadError?.invoke(track, error)
    }
    val externalAudioLoadErrorHandlingPolicy = ExternalAudioLoadErrorHandlingPolicy(
        delegate = loadErrorHandlingPolicy,
        reporter = reporter
    )
    // External audio is a progressive file contract (for example M4A/AAC), not HLS/DASH.
    // Using ProgressiveMediaSource guarantees that the tagging ExtractorsFactory is applied.
    val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
        .setLoadErrorHandlingPolicy(externalAudioLoadErrorHandlingPolicy)
        .createMediaSource(
            MediaItem.Builder()
                .setUri(track.url)
                .setMediaId(track.id)
                .build()
        )

    mediaSource.addEventListener(
        android.os.Handler(android.os.Looper.getMainLooper()),
        object : MediaSourceEventListener {
            override fun onLoadError(
                windowIndex: Int,
                mediaPeriodId: MediaSource.MediaPeriodId?,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean
            ) {
                reporter.onLoadError(loadEventInfo.loadTaskId, error, wasCanceled)
            }
        }
    )
    return mediaSource
}

internal class ExternalAudioExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val track: ExternalAudioTrack
) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> =
        delegate.createExtractors().tagExternalAudioFormats(track)

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> = delegate.createExtractors(uri, responseHeaders)
        .tagExternalAudioFormats(track)

    private fun Array<Extractor>.tagExternalAudioFormats(
        track: ExternalAudioTrack
    ): Array<Extractor> = map { extractor ->
        object : ForwardingExtractor(extractor) {
            override fun init(output: ExtractorOutput) {
                super.init(ExternalAudioExtractorOutput(output, track))
            }
        }
    }.toTypedArray()
}

internal class ExternalAudioExtractorOutput(
    output: ExtractorOutput,
    private val track: ExternalAudioTrack
) : ForwardingExtractorOutput(output) {
    override fun track(id: Int, type: Int): TrackOutput {
        val output = super.track(id, type)
        if (type != C.TRACK_TYPE_AUDIO) return output
        return object : ForwardingTrackOutput(output) {
            override fun format(format: androidx.media3.common.Format) {
                super.format(format.withExternalAudioTrackMetadata(track))
            }
        }
    }
}

private enum class ExternalAudioLoadDecision { TRANSIENT, NON_RETRIABLE, RETRIES_EXHAUSTED }

internal class ExternalAudioLoadErrorReporter(
    private val onTerminalError: (IOException) -> Unit
) {
    private val decisions = ConcurrentHashMap<Long, ExternalAudioLoadDecision>()
    private val reported = AtomicBoolean(false)

    fun recordPolicyDecision(
        loadTaskId: Long,
        retryDelayMs: Long,
        errorCount: Int,
        minimumRetryCount: Int
    ) {
        decisions[loadTaskId] = when {
            retryDelayMs == C.TIME_UNSET -> ExternalAudioLoadDecision.NON_RETRIABLE
            errorCount > minimumRetryCount -> ExternalAudioLoadDecision.RETRIES_EXHAUSTED
            else -> ExternalAudioLoadDecision.TRANSIENT
        }
    }

    fun onLoadError(loadTaskId: Long, error: IOException, wasCanceled: Boolean) {
        val decision = decisions.remove(loadTaskId) ?: return
        val terminal = when (decision) {
            ExternalAudioLoadDecision.NON_RETRIABLE -> wasCanceled
            ExternalAudioLoadDecision.RETRIES_EXHAUSTED -> !wasCanceled
            ExternalAudioLoadDecision.TRANSIENT -> false
        }
        if (terminal && reported.compareAndSet(false, true)) onTerminalError(error)
    }
}

internal class ExternalAudioLoadErrorHandlingPolicy(
    private val delegate: LoadErrorHandlingPolicy,
    private val reporter: ExternalAudioLoadErrorReporter
) : LoadErrorHandlingPolicy {
    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val retryDelayMs = delegate.getRetryDelayMsFor(info)
        reporter.recordPolicyDecision(
            loadTaskId = info.loadEventInfo.loadTaskId,
            retryDelayMs = retryDelayMs,
            errorCount = info.errorCount,
            minimumRetryCount = delegate.getMinimumLoadableRetryCount(info.mediaLoadData.dataType)
        )
        return retryDelayMs
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        delegate.getMinimumLoadableRetryCount(dataType)

    override fun getFallbackSelectionFor(
        fallbackOptions: LoadErrorHandlingPolicy.FallbackOptions,
        loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo
    ): LoadErrorHandlingPolicy.FallbackSelection? =
        delegate.getFallbackSelectionFor(fallbackOptions, loadErrorInfo)

    override fun onLoadTaskConcluded(loadTaskId: Long) =
        delegate.onLoadTaskConcluded(loadTaskId)
}
