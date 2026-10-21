package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.api.GitHubReleaseApi
import com.nuvio.tv.data.remote.dto.GitHubAssetDto
import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class UpdateRepositoryTest {

    private val api: GitHubReleaseApi = mockk()

    // The app downloads private-repo assets through the API endpoint, so the update must
    // carry the asset id rather than browser_download_url.
    @Test
    fun `latest update exposes the asset id`() = runTest {
        coEvery { api.getReleases(any(), any(), any()) } returns Response.success(
            listOf(release(assetId = 42, name = "Nuvio-Audio-1.0.0-audio.7-universal.apk"))
        )

        val update = UpdateRepository(api).getLatestUpdate().getOrThrow()

        assertEquals(42L, update.assetId)
        assertEquals("1.0.0-audio.7", update.tag.removePrefix("v"))
    }

    @Test
    fun `release without an asset id fails instead of downloading a 404 url`() = runTest {
        coEvery { api.getReleases(any(), any(), any()) } returns Response.success(
            listOf(release(assetId = null, name = "Nuvio-Audio-1.0.0-audio.7-universal.apk"))
        )

        val result = UpdateRepository(api).getLatestUpdate()

        assertTrue(result.isFailure)
    }

    @Test
    fun `newest audio tag wins even though it is a prerelease`() = runTest {
        coEvery { api.getReleases(any(), any(), any()) } returns Response.success(
            listOf(
                release(assetId = 1, name = "Nuvio-Audio-1.0.0-audio.6-universal.apk", tag = "v1.0.0-audio.6"),
                release(assetId = 2, name = "Nuvio-Audio-1.0.0-audio.7-universal.apk", tag = "v1.0.0-audio.7")
            )
        )

        val update = UpdateRepository(api).getLatestUpdate().getOrThrow()

        assertEquals("v1.0.0-audio.7", update.tag)
        assertEquals(2L, update.assetId)
    }

    private fun release(assetId: Long?, name: String, tag: String = "v1.0.0-audio.7") = GitHubReleaseDto(
        tagName = tag,
        name = "Nuvio Audio 1.0.0",
        assets = listOf(
            GitHubAssetDto(
                id = assetId,
                name = name,
                browserDownloadUrl = "https://github.com/x/y/releases/download/v1/$name"
            )
        )
    )
}
