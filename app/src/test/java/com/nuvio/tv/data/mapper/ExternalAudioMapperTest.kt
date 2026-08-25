package com.nuvio.tv.data.mapper

import com.nuvio.tv.data.remote.dto.ExternalAudioResponseDto
import com.nuvio.tv.domain.model.ExternalAudioTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class ExternalAudioMapperTest {

    @Test
    fun `valid response maps optional fields and stable addon namespace`() {
        val response = ExternalAudioResponseDto(
            audios = listOf(
                mapOf(
                    "id" to "tr-dub",
                    "url" to "https://audio.example/tr.m4a",
                    "label" to "Türkçe Dublaj",
                    "language" to "tr",
                    "headers" to mapOf("X-Audio-Key" to "audio-only")
                )
            )
        )

        assertEquals(
            listOf(
                ExternalAudioTrack(
                    id = "com.foo.audio::tr-dub",
                    url = "https://audio.example/tr.m4a",
                    label = "Türkçe Dublaj",
                    language = "tr",
                    headers = mapOf("X-Audio-Key" to "audio-only")
                )
            ),
            response.toExternalAudioTracks("com.foo.audio")
        )
    }

    @Test
    fun `empty response maps to no tracks`() {
        assertEquals(emptyList<ExternalAudioTrack>(), ExternalAudioResponseDto().toExternalAudioTracks("com.foo.audio"))
    }

    @Test
    fun `non-map entries are ignored`() {
        val response = ExternalAudioResponseDto(
            audios = listOf("not a map", 42, validAudio())
        )

        assertEquals(listOf("com.foo.audio::tr-dub"), response.toExternalAudioTracks("com.foo.audio").map { it.id })
    }

    @Test
    fun `invalid entry does not drop a valid sibling`() {
        val response = ExternalAudioResponseDto(
            audios = listOf(
                mapOf("id" to "bad", "url" to "ftp://audio.example/bad.m4a", "label" to "Bad"),
                mapOf("id" to " ", "url" to "https://audio.example/no-id.m4a", "label" to "No ID"),
                mapOf("id" to "no-url", "url" to " ", "label" to "No URL"),
                mapOf("id" to "blank-label", "url" to "https://audio.example/blank.m4a", "label" to "   "),
                mapOf("id" to "bad-headers", "url" to "https://audio.example/headers.m4a", "label" to "Bad headers", "headers" to mapOf("X-Key" to 7)),
                validAudio()
            )
        )

        assertEquals(listOf("com.foo.audio::tr-dub"), response.toExternalAudioTracks("com.foo.audio").map { it.id })
    }

    @Test
    fun `omitted optional language and headers use defaults`() {
        val response = ExternalAudioResponseDto(audios = listOf(validAudio()))

        assertEquals(
            ExternalAudioTrack(
                id = "com.foo.audio::tr-dub",
                url = "https://audio.example/tr.m4a",
                label = "Türkçe Dublaj"
            ),
            response.toExternalAudioTracks("com.foo.audio").single()
        )
    }

    @Test
    fun `null optional language and headers use defaults`() {
        val response = ExternalAudioResponseDto(
            audios = listOf(
                mapOf(
                    "id" to "tr-dub",
                    "url" to "https://audio.example/tr.m4a",
                    "label" to "Türkçe Dublaj",
                    "language" to null,
                    "headers" to null
                )
            )
        )

        assertEquals(
            ExternalAudioTrack(
                id = "com.foo.audio::tr-dub",
                url = "https://audio.example/tr.m4a",
                label = "Türkçe Dublaj"
            ),
            response.toExternalAudioTracks("com.foo.audio").single()
        )
    }

    @Test
    fun `same raw track id remains distinct across addons`() {
        val response = ExternalAudioResponseDto(audios = listOf(validAudio()))

        assertEquals("com.foo.audio::tr-dub", response.toExternalAudioTracks("com.foo.audio").single().id)
        assertEquals("com.bar.audio::tr-dub", response.toExternalAudioTracks("com.bar.audio").single().id)
    }

    @Test
    fun `namespaced id percent encodes addon and track components independently`() {
        assertEquals(
            "com.foo%2Faudio%3Fstable::tr%3A%3Adub%20%2F%201",
            namespaceExternalAudioTrackId("com.foo/audio?stable", "tr::dub / 1")
        )
    }

    @Test
    fun `duplicate raw ids within addon keep first valid track`() {
        val response = ExternalAudioResponseDto(
            audios = listOf(
                validAudio(url = "https://audio.example/first.m4a", label = "First"),
                validAudio(url = "https://audio.example/second.m4a", label = "Second")
            )
        )

        assertEquals(
            listOf(
                ExternalAudioTrack(
                    id = "com.foo.audio::tr-dub",
                    url = "https://audio.example/first.m4a",
                    label = "First"
                )
            ),
            response.toExternalAudioTracks("com.foo.audio")
        )
    }

    private fun validAudio(
        url: String = "https://audio.example/tr.m4a",
        label: String = "Türkçe Dublaj"
    ): Map<String, String> = mapOf(
        "id" to "tr-dub",
        "url" to url,
        "label" to label
    )
}
