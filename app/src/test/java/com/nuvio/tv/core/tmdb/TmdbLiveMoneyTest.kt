package com.nuvio.tv.core.tmdb

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.ContentType
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/** Live end-to-end check against TMDB for a title whose figures are known to exist. */
class TmdbLiveMoneyTest {

    private fun api(): TmdbApi = Retrofit.Builder()
        .baseUrl("https://api.themoviedb.org/3/")
        .client(OkHttpClient())
        .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().add(KotlinJsonAdapterFactory()).build()))
        .build()
        .create(TmdbApi::class.java)

    @Test
    fun `live tmdb enrichment carries budget and revenue`() = runTest {
        assumeTrue("no TMDB key in this build", BuildConfig.TMDB_API_KEY.isNotBlank())
        val enrichment = TmdbMetadataService(api()).fetchEnrichment(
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
