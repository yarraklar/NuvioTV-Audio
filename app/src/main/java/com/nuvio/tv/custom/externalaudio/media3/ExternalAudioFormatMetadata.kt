package com.nuvio.tv.custom.externalaudio.media3

import androidx.media3.common.Format
import androidx.media3.common.Label
import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack

internal const val EXTERNAL_AUDIO_ID_METADATA_KEY = "NUVIO_EXTERNAL_AUDIO_ID"

internal fun Format.withExternalAudioTrackMetadata(track: ExternalAudioTrack): Format {
    val idEntry = VorbisComment(EXTERNAL_AUDIO_ID_METADATA_KEY, track.id)
    val taggedMetadata = metadata?.copyWithAppendedEntries(idEntry) ?: Metadata(idEntry)
    return buildUpon()
        .setId(track.id)
        .setLabel(track.label)
        .setLabels(listOf(Label(track.language, track.label)))
        .setLanguage(track.language)
        .setMetadata(taggedMetadata)
        .build()
}

internal fun Format.externalAudioTrackId(): String? {
    val formatMetadata = metadata ?: return null
    for (index in formatMetadata.length() - 1 downTo 0) {
        val entry = formatMetadata[index]
        if (entry is VorbisComment && entry.key == EXTERNAL_AUDIO_ID_METADATA_KEY) {
            return entry.value
        }
    }
    return null
}
