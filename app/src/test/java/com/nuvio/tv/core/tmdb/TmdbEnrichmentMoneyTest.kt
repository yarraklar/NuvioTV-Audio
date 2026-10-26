package com.nuvio.tv.core.tmdb

import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbCreditsResponse
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.data.remote.api.TmdbImagesResponse
import com.nuvio.tv.data.remote.api.TmdbMovieReleaseDatesResponse
import com.nuvio.tv.data.remote.api.TmdbVideosResponse
import com.nuvio.tv.domain.model.ContentType
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import retrofit2.Response

/**
 * Project Hail Mary (TMDB 687163) really carries a $200M budget and $684M revenue, yet the hero
 * row showed neither while runtime and the release date from the same enrichment call did show.
 * This checks the service actually forwards the two fields it now reads off the details response.
 */
class TmdbEnrichmentMoneyTest {

    @Test
    fun `fetchEnrichment forwards budget and revenue`() = runTest {
        val api = mockk<TmdbApi>()
        coEvery { api.getMovieDetails(any(), any(), any()) } returns Response.success(
            TmdbDetailsResponse(
                id = 687163,
                title = "Project Hail Mary",
                releaseDate = "2026-03-15",
                runtime = 157,
                budget = 200_000_000L,
                revenue = 684_586_806L
            )
        )
        coEvery { api.getMovieCredits(any(), any(), any()) } returns Response.success(TmdbCreditsResponse())
        coEvery { api.getMovieImages(any(), any(), any()) } returns Response.success(TmdbImagesResponse())
        coEvery { api.getMovieReleaseDates(any(), any()) } returns Response.success(TmdbMovieReleaseDatesResponse())
        coEvery { api.getMovieVideos(any(), any(), any()) } returns Response.success(TmdbVideosResponse(id = 687163))

        val enrichment = TmdbMetadataService(api).fetchEnrichment(
            tmdbId = "687163",
            contentType = ContentType.MOVIE,
            language = "en"
        )

        assertNotNull(enrichment)
        assertEquals(157, enrichment?.runtimeMinutes)
        assertEquals(200_000_000L, enrichment?.budget)
        assertEquals(684_586_806L, enrichment?.revenue)
    }
}
