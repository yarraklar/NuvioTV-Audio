package com.nuvio.tv.data.repository

import com.nuvio.tv.data.remote.wuplay.WuApiClient
import com.nuvio.tv.data.remote.wuplay.WuCatalog
import com.nuvio.tv.data.remote.wuplay.WuHubItem
import com.nuvio.tv.data.remote.wuplay.WuItem
import com.nuvio.tv.data.remote.wuplay.WuScreenData
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WuplayRepository @Inject constructor(
    private val apiClient: WuApiClient
) {
    suspend fun getCategories(hubRef: String): Result<List<WuHubItem>> = runCatching {
        apiClient.getHubItems(hubRef)
    }

    suspend fun getHubScreen(hubRef: String, slug: String): Result<WuScreenData> = runCatching {
        apiClient.getHubItemScreen(hubRef, slug)
    }

    suspend fun getCatalogItems(
        catalog: WuCatalog,
        mediaFilter: String?
    ): Result<List<MetaPreview>> = runCatching {
        val filterParam = if (mediaFilter == "all") null else mediaFilter
        val wuItems = apiClient.getCatalogItems(catalog, filterParam)
        wuItems.map { toMetaPreview(it, catalog) }
    }

    fun mediaMatches(mediaType: String, filter: String): Boolean {
        val type = if (mediaType.equals("tv", ignoreCase = true)) "series" else mediaType.lowercase()
        val normFilter = filter.lowercase()
        if ((normFilter == "movie" || normFilter == "series") && type != normFilter) {
            return type != "movie" && type != "series"
        }
        return true
    }

    private fun toMetaPreview(item: WuItem, catalog: WuCatalog): MetaPreview {
        val isSeries = item.type.equals("series", ignoreCase = true) ||
                item.type.equals("tv", ignoreCase = true)
        val contentType = if (isSeries) ContentType.SERIES else ContentType.MOVIE
        val id = item.imdbId.ifBlank { "${catalog.sourceId}_${item.name}" }

        return MetaPreview(
            id = id,
            type = contentType,
            rawType = if (isSeries) "series" else "movie",
            name = item.name,
            poster = item.poster.takeIf { it.isNotBlank() },
            posterShape = PosterShape.POSTER,
            background = item.background.takeIf { it.isNotBlank() },
            logo = item.logo.takeIf { it.isNotBlank() },
            description = item.description.takeIf { it.isNotBlank() },
            releaseInfo = item.releaseInfo.takeIf { it.isNotBlank() },
            imdbRating = item.imdbRating.toFloatOrNull(),
            genres = item.genres,
            runtime = item.runtime.takeIf { it.isNotBlank() },
            ageRating = item.certification.takeIf { it.isNotBlank() },
            imdbId = item.imdbId.takeIf { it.isNotBlank() }
        )
    }
}
