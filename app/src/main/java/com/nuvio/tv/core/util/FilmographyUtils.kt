package com.nuvio.tv.core.util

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
 * Pre-port Nuvio behaviour, reproduced exactly from the merged list:
 * - crew rows = titles with a crew credit (an unmapped job leaves `departments` empty),
 *   cast rows = titles with an Acting/Self credit; a title can be both,
 * - `preferCrew` picks the crew list, falling back to cast when the crew list is empty,
 *   and the other way round for the cast list (this is what the old service `when` did),
 * - poster-less rows are dropped (the old mappers required `posterPath`),
 * - distinct by bare id, newest release year first.
 */
fun List<MetaPreview>.stockFilmography(preferCrew: Boolean): List<MetaPreview> {
    val crewRows = filter { credit ->
        credit.departments.isEmpty() || credit.departments.any { it != "Acting" && it != "Self" }
    }
    val castRows = filter { credit ->
        credit.departments.any { it == "Acting" || it == "Self" }
    }
    val chosen = if (preferCrew) {
        crewRows.ifEmpty { castRows }
    } else {
        castRows.ifEmpty { crewRows }
    }
    return chosen
        .filter { it.poster != null }
        .distinctBy { it.id }
        .sortedByDescending { releaseYearSortKey(it.releaseInfo) }
}
