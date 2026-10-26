package com.nuvio.tv.data.repository

import com.nuvio.tv.data.remote.api.CubSearchResponse
import com.nuvio.tv.data.remote.api.CubTitle
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

class CubReleaseQualityRepositoryTest {

    private fun apiReturning(vararg titles: CubTitle) = mockk<com.nuvio.tv.data.remote.api.CubApi> {
        coEvery { search(any(), any()) } returns Response.success(
            CubSearchResponse(results = titles.toList())
        )
    }

    /** cub answers lowercase slugs; the repository hands them on as-is. */
    @Test
    fun `returns the slug cub publishes`() = runTest {
        val repo = CubReleaseQualityRepository(apiReturning(CubTitle(id = 848700, releaseQuality = "ts")))
        assertEquals("ts", repo.releaseQuality("848700", isSeries = false))
    }

    /** cub answers an empty release_quality for a title it has no quality for. */
    @Test
    fun `returns null when cub has no quality for the title`() = runTest {
        val repo = CubReleaseQualityRepository(apiReturning(CubTitle(id = 94605, releaseQuality = "")))
        assertNull(repo.releaseQuality("94605", isSeries = true))
        assertNull(repo.releaseQuality("94605", isSeries = true))
    }

    /**
     * cub ignores an unknown id and answers the whole catalogue. Trusting the first row would put
     * another title's quality on this card, so the id must be matched.
     */
    @Test
    fun `ignores rows that are not the requested title`() = runTest {
        val api = apiReturning(
            CubTitle(id = 136916, releaseQuality = "dvb"),
            CubTitle(id = 1518769, releaseQuality = "ts")
        )
        val repo = CubReleaseQualityRepository(api)
        assertNull(repo.releaseQuality("848700", isSeries = false))
    }

    /** An empty answer and a failure are different outcomes: only the first is worth caching. */
    @Test
    fun `propagates a request failure instead of caching it`() = runTest {
        var calls = 0
        val api = mockk<com.nuvio.tv.data.remote.api.CubApi> {
            coEvery { search(any(), any()) } answers {
                calls++
                if (calls == 1) throw IOException("offline")
                Response.success(CubSearchResponse(results = listOf(CubTitle(603, "4K"))))
            }
        }
        val repo = CubReleaseQualityRepository(api)

        try {
            repo.releaseQuality("603", isSeries = false)
            fail("a failed request must not be reported as 'no quality'")
        } catch (expected: IOException) {
            assertEquals("offline", expected.message)
        }
        assertEquals("4K", repo.releaseQuality("603", isSeries = false))
    }

    /** A catalog walk asks for the same title repeatedly; only one request may reach cub. */
    @Test
    fun `caches the answer per title`() = runTest {
        var calls = 0
        val api = mockk<com.nuvio.tv.data.remote.api.CubApi> {
            coEvery { search(any(), any()) } answers {
                calls++
                Response.success(CubSearchResponse(results = listOf(CubTitle(603, "4K"))))
            }
        }
        val repo = CubReleaseQualityRepository(api)
        repeat(5) { repo.releaseQuality("603", isSeries = false) }
        assertEquals(1, calls)
    }

    /** The same TMDB id can be a movie or a series; the two answers must not collide. */
    @Test
    fun `keys the cache by media type`() = runTest {
        var calls = 0
        val api = mockk<com.nuvio.tv.data.remote.api.CubApi> {
            coEvery { search(any(), any()) } answers {
                calls++
                Response.success(CubSearchResponse(results = listOf(CubTitle(603, if (calls == 1) "4K" else "webdl"))))
            }
        }
        val repo = CubReleaseQualityRepository(api)
        assertEquals("4K", repo.releaseQuality("603", isSeries = false))
        assertEquals("webdl", repo.releaseQuality("603", isSeries = true))
        assertTrue(calls == 2)
    }

    @Test
    fun `skips a non-numeric id without asking cub`() = runTest {
        var calls = 0
        val api = mockk<com.nuvio.tv.data.remote.api.CubApi> {
            coEvery { search(any(), any()) } answers { calls++; Response.success(CubSearchResponse()) }
        }
        val repo = CubReleaseQualityRepository(api)
        assertNull(repo.releaseQuality("tt0133093", isSeries = false))
        assertEquals(0, calls)
    }
}
