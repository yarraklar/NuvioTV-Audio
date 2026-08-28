package com.nuvio.tv.custom.externalaudio.failure

import com.nuvio.tv.custom.externalaudio.model.ExternalAudioTrack
import java.io.IOException

internal class ExternalAudioLoadErrorGenerationGuard {
    private var generation: Long = 0L

    @Synchronized
    fun next(
        callback: (ExternalAudioTrack, IOException) -> Unit
    ): (ExternalAudioTrack, IOException) -> Unit {
        val callbackGeneration = ++generation
        return { track, error ->
            val isCurrent = synchronized(this) { callbackGeneration == generation }
            if (isCurrent) callback(track, error)
        }
    }

    @Synchronized
    fun invalidate() {
        generation += 1L
    }
}
