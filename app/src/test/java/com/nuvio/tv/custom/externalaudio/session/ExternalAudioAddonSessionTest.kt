package com.nuvio.tv.custom.externalaudio.session

import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class ExternalAudioAddonSessionTest {
    @Test
    fun `external audio type canonicalization maps tv without accepting missing identity`() {
        assertEquals("series", canonicalExternalAudioType("TV"))
        assertEquals("movie", canonicalExternalAudioType(" Movie "))
        assertNull(canonicalExternalAudioType(null))
        assertNull(canonicalExternalAudioType("   "))
    }

    @Test
    fun `route tracks win id collisions while addon order remains stable`() {
        val merged = mergeExternalAudioTracks(
            baseTracks = listOf(track("route"), track("shared")),
            addonTracks = listOf(track("addon-a"), track("shared"), track("addon-b")),
            failedTrackIds = emptySet()
        )

        assertEquals(
            listOf("route", "shared", "addon-a", "addon-b"),
            merged.map(ExternalAudioTrack::id)
        )
    }

    @Test
    fun `failed track ids are excluded from the merged list`() {
        val merged = mergeExternalAudioTracks(
            baseTracks = listOf(track("route"), track("failed-route")),
            addonTracks = listOf(track("addon"), track("failed-addon")),
            failedTrackIds = setOf("failed-route", "failed-addon")
        )

        assertEquals(listOf("route", "addon"), merged.map(ExternalAudioTrack::id))
    }

    @Test
    fun `audio arriving before first playable gate is held then flushed once`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("movie", "tt15239678")
        val token = session.start(identity)
        val firstTracks = listOf(track("first"))
        val latestTracks = listOf(track("first"), track("latest"))

        assertNull(session.accept(token, identity, firstTracks))
        assertNull(session.accept(token, identity, latestTracks))
        assertEquals(latestTracks, session.openPlaybackGate(identity))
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
    fun `old token is rejected when the same content starts a new generation`() {
        val session = ExternalAudioAddonSession()
        val identity = ExternalAudioContentIdentity("movie", "tt15239678")
        val oldToken = session.start(identity)
        val currentToken = session.start(identity)
        session.openPlaybackGate(identity)
        val currentTracks = listOf(track("current"))

        assertNull(session.accept(oldToken, identity, listOf(track("stale"))))
        assertEquals(currentTracks, session.accept(currentToken, identity, currentTracks))
    }

    @Test
    fun `token exposes no construction state or copy API`() {
        val tokenClass = ExternalAudioAddonSession.Token::class.java

        assertTrue(tokenClass.declaredConstructors.all { Modifier.isPrivate(it.modifiers) })
        assertTrue(tokenClass.declaredFields.all { Modifier.isPrivate(it.modifiers) })
        assertTrue(tokenClass.declaredMethods.all { Modifier.isPrivate(it.modifiers) })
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
