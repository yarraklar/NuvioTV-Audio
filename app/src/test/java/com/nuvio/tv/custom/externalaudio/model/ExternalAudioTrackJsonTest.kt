package com.nuvio.tv.custom.externalaudio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `language may be omitted from navigation JSON`() {
        val decoded = decodeExternalAudioTracks(
            """[{"id":"tr-dub","url":"https://audio.example/tr.m4a","label":"Türkçe Dublaj"}]"""
        )

        assertEquals(1, decoded.size)
        assertNull(decoded.single().language)
        assertTrue(decoded.single().headers.isEmpty())
    }

    @Test
    fun `language and headers default when constructing a track`() {
        val track = ExternalAudioTrack(
            id = "tr-dub",
            url = "https://audio.example/tr.m4a",
            label = "Türkçe Dublaj"
        )

        assertNull(track.language)
        assertTrue(track.headers.isEmpty())
    }

    @Test
    fun `invalid required fields are filtered without discarding valid siblings`() {
        val decoded = decodeExternalAudioTracks(
            """[
              {"id":"","url":"https://audio.example/a.m4a","label":"A"},
              {"id":"bad-url","url":"","label":"B"},
              {"id":"bad-label","url":"https://audio.example/c.m4a","label":""},
              {"id":"ok","url":"https://audio.example/ok.m4a","label":"Valid","language":"tr"}
            ]"""
        )

        assertEquals(listOf("ok"), decoded.map(ExternalAudioTrack::id))
        assertEquals("tr", decoded.single().language)
    }
}
