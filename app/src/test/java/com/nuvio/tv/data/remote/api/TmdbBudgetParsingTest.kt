package com.nuvio.tv.data.remote.api

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * End-to-end check that TMDB's budget/revenue actually reach TmdbDetailsResponse, using a real
 * /movie/{id} response body. Guards against the two silent failure modes: a renamed or absent
 * JSON field, and Moshi dropping a value it cannot bind.
 */
class TmdbBudgetParsingTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(TmdbDetailsResponse::class.java)

    private fun fixture(): String =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("tmdb_movie_603.json")) {
            "tmdb_movie_603.json missing from test resources"
        }.bufferedReader().use { it.readText() }

    @Test
    fun `real tmdb response carries budget and revenue`() {
        val parsed = adapter.fromJson(fixture())!!
        assertEquals(603, parsed.id)
        assertEquals(63_000_000L, parsed.budget)
        assertEquals(463_517_383L, parsed.revenue)
    }

    @Test
    fun `absent figures parse as null rather than zero`() {
        val parsed = adapter.fromJson("""{"id":1,"title":"No figures"}""")!!
        assertEquals(null, parsed.budget)
        assertEquals(null, parsed.revenue)
    }
}
