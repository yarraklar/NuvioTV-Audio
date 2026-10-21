package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseSelectorTest {
    @Test
    fun `newest version is first even when the tag looks like a prerelease`() {
        val releases = listOf(
            release("v1.0.0-audio.6"),
            release("v1.0.0-audio.10"),
            release("v1.0.0-audio.9")
        )

        val selected = ReleaseSelector.newestFirst(releases)

        assertEquals(
            listOf("v1.0.0-audio.10", "v1.0.0-audio.9", "v1.0.0-audio.6"),
            selected.map { it.tagName }
        )
    }

    @Test
    fun `drafts and unparseable tags are excluded`() {
        val releases = listOf(
            release("v1.1.0", draft = true),
            release("nightly"),
            release("v1.0.0-audio.7")
        )

        val selected = ReleaseSelector.newestFirst(releases)

        assertEquals(listOf("v1.0.0-audio.7"), selected.map { it.tagName })
    }

    private fun release(tag: String, draft: Boolean = false) = GitHubReleaseDto(
        tagName = tag,
        name = tag,
        draft = draft,
        // GitHub also flags these tags as prerelease; selection must ignore that.
        prerelease = true
    )
}
