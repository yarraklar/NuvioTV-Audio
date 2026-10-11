package com.nuvio.tv.data.remote.wuplay

data class WuHubItem(
    val name: String,
    val slug: String,
    val logoPath: String = ""
)

data class WuCatalog(
    val id: Int,
    val source: String,
    val sourceId: String,
    val mediaType: String,
    val name: String,
    val sort: String
)

data class WuRow(
    val catalogId: Int,
    val position: Int
)

data class WuScreenData(
    val name: String,
    val systemKey: String,
    val viewType: String,
    val rows: List<WuRow> = emptyList(),
    val catalogs: List<WuCatalog> = emptyList()
)

data class WuItem(
    val imdbId: String,
    val type: String,
    val name: String,
    val poster: String = "",
    val background: String = "",
    val logo: String = "",
    val description: String = "",
    val releaseInfo: String = "",
    val imdbRating: String = "",
    val tomatoes: String = "",
    val runtime: String = "",
    val certification: String = "",
    val genres: List<String> = emptyList()
)
