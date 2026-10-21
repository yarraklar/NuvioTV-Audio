package com.nuvio.tv.data.remote.api

import com.nuvio.tv.data.remote.dto.GitHubContributorDto
import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface GitHubReleaseApi {

    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun getLatestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubReleaseDto>

    @GET("repos/{owner}/{repo}/releases")
    suspend fun getReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 100
    ): Response<List<GitHubReleaseDto>>

    // A private repo serves release assets only through this endpoint; browser_download_url
    // answers 404. @Streaming keeps the APK out of memory.
    @Streaming
    @Headers("Accept: application/octet-stream")
    @GET("repos/{owner}/{repo}/releases/assets/{assetId}")
    suspend fun downloadReleaseAsset(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("assetId") assetId: Long
    ): Response<ResponseBody>

    @GET("repos/{owner}/{repo}/contributors")
    suspend fun getContributors(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<List<GitHubContributorDto>>
}
