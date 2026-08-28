package com.nuvio.tv.custom.externalaudio.addon

/**
 * Optional playback-context payload attached to audio addon queries when the
 * user explicitly enables sharing it in settings.
 *
 * Only ever sent to addons advertising the Nuvio-specific `audio` resource;
 * never to stream/subtitle/meta addon requests. Headers and auth tokens are
 * deliberately excluded from this contract.
 */
data class ExternalAudioStreamContext(
    val streamUrl: String? = null,
    val filename: String? = null,
    val videoSizeBytes: Long? = null,
    val videoHash: String? = null
)
