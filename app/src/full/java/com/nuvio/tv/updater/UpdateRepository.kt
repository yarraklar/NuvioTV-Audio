package com.nuvio.tv.updater

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.GitHubReleaseApi
import com.nuvio.tv.updater.model.AppUpdate
import javax.inject.Inject
import javax.inject.Singleton

internal class NoEligibleUpdateException :
    IllegalStateException("No compatible APK release found")

@Singleton
class UpdateRepository @Inject constructor(
    private val gitHubReleaseApi: GitHubReleaseApi
) {

    suspend fun getLatestUpdate(): Result<AppUpdate> {
        return runCatching {
            // /releases/latest skips prereleases, and every audio release is tagged -audio.N,
            // so the full list is sorted here instead.
            val response = gitHubReleaseApi.getReleases(
                owner = BuildConfig.GITHUB_OWNER,
                repo = BuildConfig.GITHUB_REPO
            )
            if (!response.isSuccessful) {
                error("GitHub API error: ${response.code()}")
            }
            val releases = response.body() ?: error("Empty GitHub release response")

            val (dto, asset) = ReleaseSelector
                .newestFirst(releases)
                .firstNotNullOfOrNull { release ->
                    AbiSelector.chooseBestApkAsset(release.assets)?.let { asset ->
                        release to asset
                    }
                }
                ?: throw NoEligibleUpdateException()
            val assetId = asset.id ?: error("Release asset has no id")

            val tag = dto.tagName?.takeIf { it.isNotBlank() }
                ?: dto.name?.takeIf { it.isNotBlank() }
                ?: error("Release has no tag/name")

            AppUpdate(
                tag = tag,
                title = dto.name?.takeIf { it.isNotBlank() } ?: tag,
                notes = dto.body.orEmpty(),
                releaseUrl = dto.htmlUrl,
                assetId = assetId,
                assetName = asset.name,
                assetSizeBytes = asset.size
            )
        }
    }
}
