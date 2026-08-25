package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.ExternalAudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalAudioAddonSessionTest {
    @Test
    fun `audio arriving before first playable gate is held then flushed once`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("movie", "tt15239678")
        val token = session.start(identity)
        val tracks = listOf(track("late"))

        assertNull(session.accept(token, identity, tracks))
        assertEquals(tracks, session.openPlaybackGate(identity))
        assertNull(session.openPlaybackGate(identity))
    }

    @Test
    fun `changed audio arriving after the gate is delivered immediately`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("series", "tt1234567:1:3")
        val token = session.start(identity)
        val tracks = listOf(track("late"))
        session.openPlaybackGate(identity)

        assertEquals(tracks, session.accept(token, identity, tracks))
    }

    @Test
    fun `identical cumulative audio is not delivered twice`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("movie", "tt15239678")
        val token = session.start(identity)
        val tracks = listOf(track("tr-dub"), track("en-commentary"))
        session.openPlaybackGate(identity)

        assertEquals(tracks, session.accept(token, identity, tracks))
        assertNull(session.accept(token, identity, tracks))
    }

    @Test
    fun `stale generation and content identity ignore late audio`() {
        val session = ExternalAudioAddonSession()
        val oldIdentity = ExternalAudioContentIdentity("series", "tt1234567:1:2")
        val oldToken = session.start(oldIdentity)
        val currentIdentity = ExternalAudioContentIdentity("series", "tt1234567:1:3")
        val currentToken = session.start(currentIdentity)

        assertNull(session.accept(oldToken, oldIdentity, listOf(track("stale-generation"))))
        assertNull(session.accept(currentToken, oldIdentity, listOf(track("stale-content"))))
        assertNull(session.openPlaybackGate(oldIdentity))
    }

    @Test
    fun `invalidated session ignores audio and playback gate`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("movie", "tt15239678")
        val token = session.start(identity)
        session.invalidate()

        assertNull(session.accept(token, identity, listOf(track("released"))))
        assertNull(session.openPlaybackGate(identity))
    }

    private fun track(id: String) = ExternalAudioTrack(
        id = id,
        url = "https://audio.example/$id.m4a",
        label = "Track $id",
        language = "tr",
        headers = mapOf("X-Audio-Key" to id)
    )
}
