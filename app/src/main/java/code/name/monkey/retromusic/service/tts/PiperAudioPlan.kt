package code.name.monkey.retromusic.service.tts

internal object PiperAudioPlan {
    const val CHUNK_FRAMES = 4_096

    fun isPlayable(samples: FloatArray?, sampleRate: Int): Boolean =
        samples != null && samples.isNotEmpty() && sampleRate > 0 && samples.none { !it.isFinite() }

    fun chunkEnd(offset: Int, totalFrames: Int): Int =
        (offset + CHUNK_FRAMES).coerceAtMost(totalFrames)
}
