package com.nuvio.tv.custom.externalaudio.media3

import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SilenceMediaSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioCompositionTest {
    @Test
    fun `video source remains first timeline without duration clipping`() {
        val video = SilenceMediaSource.Factory()
            .setDurationUs(10_000_000L)
            .setTag("video-master")
            .createMediaSource()
        val externalAudio = SilenceMediaSource.Factory()
            .setDurationUs(9_999_000L)
            .setTag("external-audio")
            .createMediaSource()

        val composed = composeExternalAudioSources(video, listOf(externalAudio))

        assertTrue(composed is MergingMediaSource)
        assertSame(video, composed.privateMediaSources().first())
        assertFalse(composed.privateBoolean("adjustPeriodTimeOffsets"))
        assertFalse(composed.privateBoolean("clipDurations"))
    }

    @Test
    fun `no external audio preserves original media source instance`() {
        val video = SilenceMediaSource(10_000_000L)

        val composed = composeExternalAudioSources(video, emptyList())

        assertSame(video, composed)
    }

    private fun Any.privateBoolean(fieldName: String): Boolean {
        val field = javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.getBoolean(this)
    }

    private fun Any.privateMediaSources(): Array<MediaSource> {
        val field = javaClass.getDeclaredField("mediaSources")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return field.get(this) as Array<MediaSource>
    }
}
