package com.nuvio.tv.custom.externalaudio.addon

import com.nuvio.tv.data.remote.dto.AddonManifestDto
import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.domain.model.AddonResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AddonMapperAudioResourceTest {

    @Test
    fun `manifest preserves audio stream and subtitles string resources`() {
        val manifest = manifest(resources = listOf("audio", "stream", "subtitles"))

        assertEquals(
            listOf("audio", "stream", "subtitles"),
            manifest.toDomain("https://addon.example").resources.map(AddonResource::name)
        )
    }

    @Test
    fun `manifest without audio does not create an audio resource`() {
        val manifest = manifest(resources = listOf("stream", "subtitles"))

        assertFalse(manifest.toDomain("https://addon.example").resources.any { it.name == "audio" })
    }

    private fun manifest(resources: List<Any>) = AddonManifestDto(
        id = "com.foo.audio",
        name = "Audio Addon",
        version = "1.0.0",
        resources = resources
    )
}
