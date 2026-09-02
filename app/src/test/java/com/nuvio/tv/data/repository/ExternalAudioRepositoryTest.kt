package com.nuvio.tv.data.repository

import com.nuvio.tv.data.remote.dto.ExternalAudioDto
import com.nuvio.tv.data.remote.dto.ExternalAudioResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.ExternalAudioRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalAudioRepositoryTest {
    @Test
    fun `endpoint preserves addon query and encodes request values`() {
        val endpoint = buildExternalAudioUrl(
            baseUrl = "https://addon.example/root?token=abc",
            request = ExternalAudioRequest(
                type = "series",
                videoId = "tt123:1:2",
                streamUrl = "https://stream.example/movie.mkv?key=secret",
                filename = "Movie 1080p.mkv",
                videoSize = 42L,
                videoHash = "deadbeef"
            )
        )!!.toHttpUrl()

        assertEquals(
            listOf("root", "audio", "series", "tt123:1:2.json"),
            endpoint.pathSegments
        )
        assertEquals("abc", endpoint.queryParameter("token"))
        assertEquals(
            "https://stream.example/movie.mkv?key=secret",
            endpoint.queryParameter("streamUrl")
        )
        assertEquals("Movie 1080p.mkv", endpoint.queryParameter("filename"))
        assertEquals("42", endpoint.queryParameter("videoSize"))
        assertEquals("deadbeef", endpoint.queryParameter("videoHash"))
    }

    @Test
    fun `endpoint omits stream context unless supplied`() {
        val endpoint = buildExternalAudioUrl(
            "https://addon.example",
            ExternalAudioRequest(type = "movie", videoId = "tt123")
        )!!.toHttpUrl()

        assertNull(endpoint.query)
    }

    @Test
    fun `response mapping rejects incomplete and non-http tracks`() {
        val tracks = ExternalAudioResponseDto(
            audios = listOf(
                ExternalAudioDto("one", "https://audio.example/one.m4a", "English", "en"),
                ExternalAudioDto("one", "https://audio.example/duplicate.m4a", "Duplicate"),
                ExternalAudioDto("two", "file:///tmp/two.m4a", "Local file"),
                ExternalAudioDto("three", "https://audio.example/three.m4a", null)
            )
        ).toExternalAudioTracks("addon")

        assertEquals(1, tracks.size)
        assertEquals(namespaceExternalAudioTrackId("addon", "one"), tracks.single().id)
        assertEquals("English", tracks.single().label)
        assertEquals("en", tracks.single().language)
    }

    @Test
    fun `tv type is canonicalized to series`() {
        assertEquals("series", canonicalExternalAudioType("TV"))
        assertEquals("movie", canonicalExternalAudioType("MOVIE"))
    }

    @Test
    fun `audio resource respects type and id prefix`() {
        val addon = addon(
            resources = listOf(
                AddonResource(
                    name = "audio",
                    types = listOf("series"),
                    idPrefixes = listOf("tt")
                )
            )
        )

        assertEquals(
            true,
            addon.supportsExternalAudio(
                ExternalAudioRequest(type = "series", videoId = "tt123:1:2")
            )
        )
        assertEquals(
            false,
            addon.supportsExternalAudio(
                ExternalAudioRequest(type = "movie", videoId = "tt123")
            )
        )
        assertEquals(
            false,
            addon.supportsExternalAudio(
                ExternalAudioRequest(type = "series", videoId = "kitsu:123")
            )
        )
    }

    private fun addon(resources: List<AddonResource>) = Addon(
        id = "addon",
        name = "Audio addon",
        version = "1.0.0",
        description = null,
        logo = null,
        baseUrl = "https://addon.example",
        catalogs = emptyList(),
        types = emptyList(),
        resources = resources
    )
}
