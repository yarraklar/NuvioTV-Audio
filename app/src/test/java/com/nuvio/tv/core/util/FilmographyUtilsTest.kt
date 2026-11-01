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
        released: String? = null,
        poster: String? = "https://image/p.jpg",
        crewCredit: Boolean = false,
        castCredit: Boolean = true,
        type: ContentType = ContentType.MOVIE
    ) = MetaPreview(
        id = id,
        type = type,
        name = id,
        poster = poster,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = rating,
        genres = emptyList(),
        released = released,
        popularity = popularity,
        departments = departments,
        castCredit = castCredit,
        crewCredit = crewCredit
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
    fun `stockFilmography cast mode keeps performed titles newest first`() {
        val credits = listOf(
            credit("old", listOf("Acting")).copy(releaseInfo = "1990"),
            credit("new", listOf("Acting")).copy(releaseInfo = "2020"),
            credit("directed", listOf("Directing"), crewCredit = true, castCredit = false).copy(releaseInfo = "2030"),
            credit("self", listOf("Self")).copy(releaseInfo = "2005")
        )

        assertEquals(
            listOf("new", "self", "old"),
            credits.stockFilmography(preferCrew = false).map { it.id }
        )
    }

    @Test
    fun `stockFilmography crew mode keeps crew titles and falls back to cast`() {
        val credits = listOf(
            credit("acted", listOf("Acting")).copy(releaseInfo = "1990"),
            credit("directed", listOf("Directing"), rating = 6f, crewCredit = true, castCredit = false).copy(releaseInfo = "2030"),
            credit("edited", emptyList(), rating = 8f, crewCredit = true, castCredit = false).copy(releaseInfo = "2010")
        )

        // Crew list wins and keeps the old vote-average order before the final year sort.
        assertEquals(
            listOf("directed", "edited"),
            credits.stockFilmography(preferCrew = true).map { it.id }
        )
        // No crew at all -> the old service fell back to the cast list.
        val castOnly = listOf(credit("acted", listOf("Acting")).copy(releaseInfo = "1990"))
        assertEquals(
            listOf("acted"),
            castOnly.stockFilmography(preferCrew = true).map { it.id }
        )
    }

    @Test
    fun `stockFilmography dedupes per media type like the old service`() {
        // Same title credits the person as both cast and crew: the old code kept one row per list.
        val credits = listOf(
            credit("movie", listOf("Acting"), rating = 5f).copy(releaseInfo = "2020"),
            credit("movie", listOf("Directing"), rating = 9f, crewCredit = true, castCredit = false).copy(
                releaseInfo = "2020"
            )
        )

        assertEquals(
            listOf("movie"),
            credits.stockFilmography(preferCrew = false).map { it.id }
        )
        assertEquals(1, credits.stockFilmography(preferCrew = true).size)
    }

    @Test
    fun `stockFilmography drops poster-less rows like the old mappers`() {
        val credits = listOf(
            credit("withPoster", listOf("Acting")),
            credit("noPoster", listOf("Acting"), poster = null)
        )

        assertEquals(
            listOf("withPoster"),
            credits.stockFilmography(preferCrew = false).map { it.id }
        )
    }
}
