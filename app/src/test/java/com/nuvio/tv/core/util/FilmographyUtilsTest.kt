package com.nuvio.tv.core.util

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmographyUtilsTest {

    private fun credit(
        id: String,
        departments: List<String>,
        popularity: Double? = null,
        rating: Float? = null,
        released: String? = null
    ) = MetaPreview(
        id = id,
        type = ContentType.MOVIE,
        name = id,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = rating,
        genres = emptyList(),
        released = released,
        popularity = popularity,
        departments = departments
    )

    @Test
    fun `departmentsFor maps WuPlay jobs only`() {
        assertEquals(listOf("Directing"), departmentsFor("Director"))
        assertEquals(listOf("Writing"), departmentsFor("Screenplay"))
        assertEquals(listOf("Production"), departmentsFor("Producer"))
        assertEquals(listOf("Sound"), departmentsFor("Original Music Composer"))
        assertEquals(listOf("Camera"), departmentsFor("Director of Photography"))
        assertEquals(listOf("Creator"), departmentsFor("Creator"))
        assertTrue(departmentsFor("Executive Producer").isEmpty())
        assertTrue(departmentsFor("Editor").isEmpty())
        assertTrue(departmentsFor(null).isEmpty())
    }

    @Test
    fun `isSelfCharacter matches the Self prefix only`() {
        assertTrue(isSelfCharacter("Self"))
        assertTrue(isSelfCharacter("Self - Narrator"))
        assertTrue(isSelfCharacter("  self / presenter"))
        assertFalse(isSelfCharacter("Himself"))
        assertFalse(isSelfCharacter("Nick Fury"))
        assertFalse(isSelfCharacter(null))
    }

    @Test
    fun `departmentCounts keeps vocabulary order and drops empty buckets`() {
        val counts = listOf(
            credit("a", listOf("Acting")),
            credit("b", listOf("Directing")),
            credit("c", listOf("Acting", "Directing")),
            credit("d", emptyList())
        ).departmentCounts()

        assertEquals(listOf("Acting" to 2, "Directing" to 2), counts)
    }

    @Test
    fun `defaultDepartment prefers knownFor then the biggest bucket`() {
        val credits = listOf(credit("a", listOf("Acting")), credit("b", listOf("Directing")))
        assertEquals("Directing", credits.defaultDepartment("Directing"))
        assertEquals("Acting", credits.defaultDepartment("Editing"))
        assertEquals("Acting", credits.defaultDepartment(null))
        assertNull(emptyList<MetaPreview>().defaultDepartment("Acting"))
    }

    @Test
    fun `filterAndSortFilmography filters by department and sorts descending`() {
        val credits = listOf(
            credit("low", listOf("Acting"), popularity = 1.0, rating = 2f, released = "2001-01-01"),
            credit("high", listOf("Directing"), popularity = 9.0, rating = 8f, released = "2099-01-01"),
            credit("mid", listOf("Acting", "Directing"), popularity = null, rating = null, released = null)
        )

        assertEquals(
            listOf("high", "low", "mid"),
            credits.filterAndSortFilmography(null, SORT_POPULARITY).map { it.id }
        )
        assertEquals(
            listOf("high", "low", "mid"),
            credits.filterAndSortFilmography(null, SORT_RATING).map { it.id }
        )
        assertEquals(
            listOf("high", "low", "mid"),
            credits.filterAndSortFilmography(null, SORT_RELEASED).map { it.id }
        )
        assertEquals(
            listOf("high", "mid"),
            credits.filterAndSortFilmography("Directing", SORT_POPULARITY).map { it.id }
        )
        assertTrue(credits.filterAndSortFilmography("acting", SORT_POPULARITY).isEmpty())
    }

    @Test
    fun `stockFilmography keeps performed titles newest first`() {
        val credits = listOf(
            credit("old", listOf("Acting")).copy(releaseInfo = "1990"),
            credit("new", listOf("Acting")).copy(releaseInfo = "2020"),
            credit("directed", listOf("Directing")).copy(releaseInfo = "2030"),
            credit("self", listOf("Self")).copy(releaseInfo = "2005")
        )

        assertEquals(
            listOf("new", "self", "old"),
            credits.stockFilmography().map { it.id }
        )
    }

    @Test
    fun `stockFilmography falls back to crew when the person never acted`() {
        val credits = listOf(
            credit("directed", listOf("Directing")).copy(releaseInfo = "2030"),
            credit("produced", listOf("Production")).copy(releaseInfo = "1999")
        )

        assertEquals(listOf("directed", "produced"), credits.stockFilmography().map { it.id })
    }
}
