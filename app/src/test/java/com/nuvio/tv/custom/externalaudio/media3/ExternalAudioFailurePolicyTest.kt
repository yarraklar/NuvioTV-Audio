package com.nuvio.tv.custom.externalaudio.media3

import androidx.media3.common.C
import com.nuvio.tv.custom.externalaudio.failure.ExternalAudioLoadErrorGenerationGuard
import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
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
    fun `retryable error below loader threshold does not trigger fallback`() {
        val errors = mutableListOf<IOException>()
        val reporter = ExternalAudioLoadErrorReporter(errors::add)
        reporter.recordPolicyDecision(1L, retryDelayMs = 750L, errorCount = 2, minimumRetryCount = 6)

        reporter.onLoadError(1L, IOException("timeout"), wasCanceled = false)

        assertTrue(errors.isEmpty())
    }

    @Test
    fun `retry exhaustion triggers fallback exactly once`() {
        val errors = mutableListOf<IOException>()
        val reporter = ExternalAudioLoadErrorReporter(errors::add)
        reporter.recordPolicyDecision(2L, retryDelayMs = 3_000L, errorCount = 7, minimumRetryCount = 6)

        reporter.onLoadError(2L, IOException("exhausted"), wasCanceled = false)
        reporter.onLoadError(2L, IOException("duplicate"), wasCanceled = false)

        assertEquals(listOf("exhausted"), errors.map { it.message })
    }

    @Test
    fun `deferred retry is retained even above loader threshold`() {
        val errors = mutableListOf<IOException>()
        val reporter = ExternalAudioLoadErrorReporter(errors::add)
        reporter.recordPolicyDecision(3L, retryDelayMs = 3_000L, errorCount = 7, minimumRetryCount = 6)

        reporter.onLoadError(3L, IOException("deferred"), wasCanceled = true)

        assertTrue(errors.isEmpty())
    }

    @Test
    fun `non retryable policy result triggers fallback once`() {
        val errors = mutableListOf<IOException>()
        val reporter = ExternalAudioLoadErrorReporter(errors::add)
        reporter.recordPolicyDecision(4L, C.TIME_UNSET, errorCount = 1, minimumRetryCount = 6)

        reporter.onLoadError(4L, IOException("404"), wasCanceled = true)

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
