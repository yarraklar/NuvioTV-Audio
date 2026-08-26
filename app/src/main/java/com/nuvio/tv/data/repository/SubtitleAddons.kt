package com.nuvio.tv.data.repository

/**
 * Tuning constants for the subtitle-addon fetch pipeline.
 */
object SubtitleAddons {
    /**
     * How long a single subtitle addon has to answer a discovery request.
     * Generous on purpose: subtitle addons may sync/prepare results slowly,
     * and Nuvio never blocks playback on this — subtitles arrive through the
     * existing progressive emission path while the video is already playing.
     *
     * The OkHttp client that serves this pipeline (NetworkModule
     * `subtitleAddon` client) uses a read timeout >= this value.
     */
    const val PER_ADDON_TIMEOUT_MS = 300_000L

    /**
     * Read timeout for the dedicated subtitle-addon HTTP client. Kept slightly
     * above [PER_ADDON_TIMEOUT_MS] so OkHttp never fires before the coroutine
     * window closes. Consumed by [com.nuvio.tv.core.di.NetworkModule].
     */
    const val CLIENT_READ_TIMEOUT_MS = 330_000L
}
