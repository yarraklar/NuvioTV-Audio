package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.dto.GitHubReleaseDto

internal object ReleaseSelector {
    /**
     * Every published release, newest first. Prerelease flags are ignored on purpose: the
     * app's own releases are tagged `-audio.N`, which semver (and GitHub) call prerelease,
     * and they must all still be delivered.
     */
    fun newestFirst(releases: List<GitHubReleaseDto>): List<GitHubReleaseDto> = releases
        .asSequence()
        .filterNot(GitHubReleaseDto::draft)
        .mapNotNull { release ->
            val version = VersionUtils.parse(release.tagName) ?: VersionUtils.parse(release.name)
                ?: return@mapNotNull null
            release to version
        }
        .sortedByDescending { it.second }
        .map { it.first }
        .toList()
}
