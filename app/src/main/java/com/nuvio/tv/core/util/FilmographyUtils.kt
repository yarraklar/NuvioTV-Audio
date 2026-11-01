package com.nuvio.tv.core.util

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview

/** WuPlay's department vocabulary, in chip order. */
val PERSON_DEPARTMENTS = listOf("Acting", "Self", "Creator", "Directing", "Writing", "Production", "Sound", "Camera")

/** Department -> TMDB crew job names. Keyed on `job`, not on TMDB's broad `department` bucket. */
val DEPARTMENT_JOBS: Map<String, List<String>> = linkedMapOf(
    "Creator" to listOf("Creator"),
    "Directing" to listOf("Director"),
    "Writing" to listOf("Writer", "Screenplay"),
    "Production" to listOf("Producer"),
    "Sound" to listOf("Original Music Composer"),
    "Camera" to listOf("Director of Photography")
)

const val SORT_POPULARITY = "popularity"
const val SORT_RATING = "rating"
const val SORT_RELEASED = "released"

/** Popover order, matching WuPlay. */
val FILMOGRAPHY_SORTS = listOf(SORT_RATING, SORT_POPULARITY, SORT_RELEASED)

fun isSelfCharacter(character: String?): Boolean =
    character.orEmpty().trim().startsWith("Self", ignoreCase = true)

fun departmentsFor(job: String?): List<String> =
    if (job == null) emptyList() else DEPARTMENT_JOBS.filterValues { job in it }.keys.toList()

fun List<MetaPreview>.departmentCounts(): List<Pair<String, Int>> {
    val counts = PERSON_DEPARTMENTS.associateWith { 0 }.toMutableMap()
    forEach { credit -> credit.departments.forEach { d -> counts[d]?.let { counts[d] = it + 1 } } }
    return counts.filterValues { it > 0 }.toList()
}

/** `knownFor` if it is in the vocabulary, else the biggest bucket (first wins on a tie). */
fun List<MetaPreview>.defaultDepartment(knownFor: String?): String? {
    val counts = departmentCounts()
    return knownFor?.takeIf { dept -> counts.any { it.first == dept } }
        ?: counts.maxByOrNull { it.second }?.first
}

fun List<MetaPreview>.filterAndSortFilmography(department: String?, sortId: String): List<MetaPreview> =
    filter { department == null || department in it.departments }.let { list ->
        when (sortId) {
            SORT_RATING -> list.sortedByDescending { it.imdbRating ?: 0f }
            SORT_RELEASED -> list.sortedByDescending { it.released ?: "" }
            else -> list.sortedByDescending { it.popularity ?: 0.0 }
        }
    }

/** Release year used by the stock Nuvio ordering (newest first). */
private fun releaseYearSortKey(releaseInfo: String?): Int =
    releaseInfo?.trim()?.take(4)?.toIntOrNull() ?: 0

/**
 * The pre-port Nuvio filmography, rebuilt from the merged credit list.
 *
 * The old service produced four lists (cast/crew x movie/tv), each filtered by media type and a
 * non-null poster, sorted by vote average, then de-duplicated by TMDB id; `preferCrew` chose per
 * media type with the empty side as fallback. The screen then concatenated movie + tv, de-duped by
 * id and sorted by release year. Everything below mirrors that chain in the same order, which is
 * why `crewCredit` exists on the model: a title the person both acted in and worked on appears in
 * both source lists, and the old code de-duped them per media type before merging.
 */
fun List<MetaPreview>.stockFilmography(preferCrew: Boolean): List<MetaPreview> {
    fun List<MetaPreview>.byMediaType(isSeries: Boolean) = filter {
        (it.type == ContentType.SERIES) == isSeries && it.poster != null
    }.sortedByDescending { it.imdbRating ?: 0f }
        .distinctBy { it.id }

    fun pick(isSeries: Boolean): List<MetaPreview> {
        val cast = byMediaType(isSeries).filter { it.castCredit }
        val crew = byMediaType(isSeries).filter { it.crewCredit }
        return when {
            preferCrew && crew.isNotEmpty() -> crew
            cast.isNotEmpty() -> cast
            else -> crew
        }
    }

    return (pick(isSeries = false) + pick(isSeries = true))
        .distinctBy { it.id }
        .sortedByDescending { releaseYearSortKey(it.releaseInfo) }
}
