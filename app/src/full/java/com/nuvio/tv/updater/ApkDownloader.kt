package com.nuvio.tv.updater

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.GitHubReleaseApi
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class ApkDownloader @Inject constructor(
    private val gitHubReleaseApi: GitHubReleaseApi
) {

    suspend fun download(
        assetId: Long,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destinationFile.parentFile?.mkdirs()
            if (destinationFile.exists()) destinationFile.delete()

            // The release repo is private, so the download goes through the authenticated API
            // endpoint instead of browser_download_url (which 404s).
            val response = gitHubReleaseApi.downloadReleaseAsset(
                owner = BuildConfig.GITHUB_OWNER,
                repo = BuildConfig.GITHUB_REPO,
                assetId = assetId
            )
            if (!response.isSuccessful) error("Download failed: HTTP ${response.code()}")
            val body = response.body() ?: error("Empty download body")
            val total = body.contentLength().takeIf { it > 0 }

            body.use { source ->
                source.byteStream().use { input ->
                    FileOutputStream(destinationFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }
            }
            destinationFile
        }
    }
}
