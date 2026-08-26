package com.nuvio.tv.data.repository

/**
 * Tuning constants for the external-audio addon pipeline.
 */
object ExternalAudioAddons {
    /**
     * How long a single audio addon has to answer a discovery request.
     *
     * Deliberately generous: real sync servers may need minutes to prepare a
     * corrected audio track, and the player never blocks on this — the video
     * is already playing and the track list arrives via late-arrival emission.
     * The OkHttp client that serves this pipeline ([com.nuvio.tv.core.di
     * .NetworkModule] `audioAddon` client) uses a read timeout >= this value.
     */
    const val PER_ADDON_TIMEOUT_MS = 300_000L

    /**
     * Read timeout for the dedicated audio-addon HTTP client. Kept slightly
     * above [PER_ADDON_TIMEOUT_MS] so OkHttp never fires before the coroutine
     * window closes.
     */
    const val CLIENT_READ_TIMEOUT_MS = 330_000L

    /** Legacy shared-addon-client window kept for reference/tests. */
    const val LEGACY_PER_ADDON_TIMEOUT_MS = 20_000L
}
