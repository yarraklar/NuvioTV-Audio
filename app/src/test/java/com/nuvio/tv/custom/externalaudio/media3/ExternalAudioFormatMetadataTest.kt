package com.nuvio.tv.custom.externalaudio.media3

import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioFormatMetadataTest {
    @Test
    fun `external audio identity survives Media3 format id rewriting`() {
        val originalMetadata = Metadata(
            VorbisComment("SOURCE", "container"),
            VorbisComment(EXTERNAL_AUDIO_ID_METADATA_KEY, "container-spoof")
        )
        val format = Format.Builder()
            .setId("container-track-id")
            .setLabel("Container label")
            .setLanguage("en")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setMetadata(originalMetadata)
            .build()
        val track = ExternalAudioTrack(
            id = "tr-dub",
            url = "http://192.168.1.50:5050/movie-tr.m4a",
            label = "Türkçe Dublaj",
            language = "tr"
        )

        val tagged = format.withExternalAudioTrackMetadata(track)
        val rewrittenByMergingMediaSource = tagged.buildUpon()
            .setId("1:${tagged.id}")
            .build()

        assertEquals("tr-dub", rewrittenByMergingMediaSource.externalAudioTrackId())
        assertEquals("Türkçe Dublaj", rewrittenByMergingMediaSource.label)
        assertEquals("tr", rewrittenByMergingMediaSource.language)
        assertTrue(
            (0 until rewrittenByMergingMediaSource.metadata!!.length()).any { index ->
                val entry = rewrittenByMergingMediaSource.metadata!![index]
                entry is VorbisComment && entry.key == "SOURCE" && entry.value == "container"
            }
        )
    }
}
