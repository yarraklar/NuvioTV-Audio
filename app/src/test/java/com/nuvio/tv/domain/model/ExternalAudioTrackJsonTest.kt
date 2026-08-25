package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioTrackJsonTest {
    @Test
    fun `navigation contract round trips independent headers`() {
        val tracks = listOf(
            ExternalAudioTrack(
                id = "tr-dub",
                url = "http://192.168.1.50:5050/movie-tr.m4a",
                label = "Türkçe Dublaj",
                language = "tr",
                headers = mapOf("Authorization" to "Bearer audio-only")
            )
        )

        val decoded = decodeExternalAudioTracks(encodeExternalAudioTracks(tracks))

        assertEquals(tracks, decoded)
    }

    @Test
    fun `invalid navigation payload fails closed`() {
        assertTrue(decodeExternalAudioTracks("not-json").isEmpty())
    }
}
