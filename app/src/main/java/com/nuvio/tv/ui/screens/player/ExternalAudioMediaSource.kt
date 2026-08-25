package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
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

internal class ExternalAudioLoadErrorReporter(
    private val onFirstError: (IOException) -> Unit
) {
    private val reported = AtomicBoolean(false)

    fun onLoadError(error: IOException, wasCanceled: Boolean) {
        // Media3 1.8.0 reports wasCanceled=true when its LoadErrorAction will not retry.
        // It is therefore not a user-cancellation signal and must not suppress fallback.
        @Suppress("UNUSED_VARIABLE")
        val media3WillNotRetry = wasCanceled
        if (reported.compareAndSet(false, true)) {
            onFirstError(error)
        }
    }
}
