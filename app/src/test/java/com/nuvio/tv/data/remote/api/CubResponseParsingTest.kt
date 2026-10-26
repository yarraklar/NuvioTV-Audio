package com.nuvio.tv.data.remote.api

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real cub.best bodies, parsed through the same Moshi setup the app's Retrofit uses. Guards the
 * two silent failures: a renamed JSON field, and Moshi dropping a value it cannot bind.
 */
class CubResponseParsingTest {

    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(CubSearchResponse::class.java)

    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResourceAsStream(name)) { "$name missing" }
            .bufferedReader().use { it.readText() }

    @Test
    fun `movie answer carries release_quality`() {
        val title = adapter.fromJson(fixture("cub_movie_848700.json"))!!.results!!.single()
        assertEquals(848700, title.id)
        assertEquals("ts", title.releaseQuality)
    }

    @Test
    fun `series answer carries release_quality`() {
        val title = adapter.fromJson(fixture("cub_tv_60625.json"))!!.results!!.single()
        assertEquals(60625, title.id)
        assertEquals("webdl", title.releaseQuality)
    }

    /** cub omits the key entirely for a title it has no quality for. */
    @Test
    fun `absent release_quality parses as null`() {
        val parsed = adapter.fromJson("""{"page":1,"results":[{"id":94605}],"total_results":1}""")!!
        assertEquals(null, parsed.results!!.single().releaseQuality)
    }
}
