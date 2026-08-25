package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingAudioSelectionMatcherTest {
    @Test
    fun `stable external id wins over Media3 id and label matching`() {
        val tracks = listOf(
            TrackInfo(
                index = 0,
                name = "Türkçe Dublaj (AAC)",
                language = "tr",
                trackId = "0:embedded-tr"
            ),
            TrackInfo(
                index = 1,
                name = "Türkçe Dublaj (AAC)",
                language = "tr",
                trackId = "1:any-media3-id",
                externalAudioTrackId = "tr-dub"
            )
        )

        val index = findPendingAudioSelectionIndex(
            audioTracks = tracks,
            externalAudioTrackId = "tr-dub",
            language = "tr",
            name = "Türkçe Dublaj (AAC)"
        )

        assertEquals(1, index)
    }

    @Test
    fun `embedded track still restores by existing name fallback`() {
        val tracks = listOf(
            TrackInfo(index = 0, name = "English AC3", language = "en"),
            TrackInfo(index = 1, name = "English TrueHD", language = "en")
        )

        val index = findPendingAudioSelectionIndex(
            audioTracks = tracks,
            externalAudioTrackId = null,
            language = "en",
            name = "English TrueHD"
        )

        assertEquals(1, index)
    }
}
