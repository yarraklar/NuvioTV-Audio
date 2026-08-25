package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.ExternalAudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ExternalAudioFailurePolicyTest {
    private val track = ExternalAudioTrack(
        id = "tr-dub",
        url = "http://192.168.1.50:5050/movie-tr.m4a",
        label = "Türkçe Dublaj",
        language = "tr"
    )

    @Test
    fun `terminal Media3 load errors trigger fallback exactly once`() {
        val errors = mutableListOf<IOException>()
        val reporter = ExternalAudioLoadErrorReporter(errors::add)

        reporter.onLoadError(IOException("404"), wasCanceled = true)
        reporter.onLoadError(IOException("duplicate"), wasCanceled = false)

        assertEquals(listOf("404"), errors.map { it.message })
    }

    @Test
    fun `callbacks from replaced compositions are ignored`() {
        val guard = ExternalAudioLoadErrorGenerationGuard()
        val handledIds = mutableListOf<String>()
        val first = guard.next { failedTrack, _ -> handledIds += failedTrack.id }
        val second = guard.next { failedTrack, _ -> handledIds += failedTrack.id }

        first(track, IOException("stale"))
        second(track, IOException("current"))

        assertEquals(listOf("tr-dub"), handledIds)
        guard.invalidate()
        second(track, IOException("released"))
        assertTrue(handledIds.size == 1)
    }
}
