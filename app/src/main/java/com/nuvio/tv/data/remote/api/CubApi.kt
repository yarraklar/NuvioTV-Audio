package com.nuvio.tv.data.remote.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** cub.best catalogue API — the only source that publishes a title's release quality. */
interface CubApi {
    @GET("/")
    suspend fun search(
        @Query("cat") cat: String,
        @Query("id") id: String
    ): Response<CubSearchResponse>
}

@JsonClass(generateAdapter = true)
data class CubSearchResponse(
    @Json(name = "results") val results: List<CubTitle>? = null
)

@JsonClass(generateAdapter = true)
data class CubTitle(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "release_quality") val releaseQuality: String? = null
)
