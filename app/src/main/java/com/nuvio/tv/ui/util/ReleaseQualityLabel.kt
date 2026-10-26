package com.nuvio.tv.ui.util

import java.util.Locale

/**
 * cub.best publishes `release_quality` as a lowercase slug ("webdl", "4k", "ts"…). Show it the way
 * a release name is normally written, and uppercase the slug for values not listed here so a new
 * cub value still renders readably instead of disappearing.
 *
 * Locale.US on purpose: a Turkish default locale turns "iptvrip" into "İPTVRİP".
 */
fun releaseQualityLabel(raw: String?): String? {
    val value = raw?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return null
    return when (value) {
        "4k", "2160p", "uhd" -> "4K"
        "1080p" -> "1080p"
        "720p" -> "720p"
        "webdl", "web-dl" -> "WEB-DL"
        "webdlrip", "web-dlrip" -> "WEB-DLRip"
        "webrip" -> "WEBRip"
        "bluray", "blu-ray" -> "BluRay"
        "bdremux", "remux" -> "REMUX"
        "bdrip", "brrip" -> "BDRip"
        "hdrip", "hc" -> "HDRip"
        "dvdrip" -> "DVDRip"
        "dvdscr", "scr" -> "SCR"
        "hdtv", "hdtvrip" -> "HDTV"
        "tvrip", "tv" -> "TVRip"
        "satrip", "sat" -> "SATRip"
        "iptvrip" -> "IPTVRip"
        "dvb" -> "DVB"
        "ts" -> "TS"
        "tc" -> "TC"
        "cam", "camrip" -> "CAM"
        else -> value.uppercase(Locale.US)
    }
}
