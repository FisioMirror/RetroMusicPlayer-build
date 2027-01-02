package code.name.monkey.retromusic.youtube

import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod

internal object YouTubeAudioStreamSelector {
    private val compatibleFormats = setOf(
        MediaFormat.M4A,
        MediaFormat.MPEG_4,
        MediaFormat.MP3,
        MediaFormat.WAV,
        MediaFormat.FLAC,
        MediaFormat.ALAC
    )

    fun select(streams: List<AudioStream>, quality: AudioQuality): AudioStream? {
        val compatible = streams.filter { isCompatible(it) }
        val progressive = compatible.filter {
            it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val pool = progressive.ifEmpty { compatible }
        val requested = when (quality) {
            AudioQuality.M4A -> pool.filter {
                it.format == MediaFormat.M4A || it.format == MediaFormat.MPEG_4
            }
            AudioQuality.MP3 -> pool.filter { it.format == MediaFormat.MP3 }
            AudioQuality.WAV -> pool.filter { it.format == MediaFormat.WAV }
            else -> pool
        }
        if (requested.isEmpty()) return null

        return when (quality) {
            AudioQuality.LOW -> requested.minByOrNull { it.averageBitrate }
            AudioQuality.HIGH -> requested.filter { it.averageBitrate >= 256_000 }
                .maxByOrNull { it.averageBitrate }
                ?: requested.maxByOrNull { it.averageBitrate }
            AudioQuality.MEDIUM -> requested.filter { it.averageBitrate >= 128_000 }
                .maxByOrNull { it.averageBitrate }
                ?: requested.maxByOrNull { it.averageBitrate }
            else -> requested.maxByOrNull { it.averageBitrate }
        }
    }

    fun isCompatible(stream: AudioStream): Boolean = stream.format in compatibleFormats

    fun suffixFor(stream: AudioStream): String = when (stream.format) {
        MediaFormat.MP3 -> "mp3"
        MediaFormat.M4A, MediaFormat.MPEG_4, MediaFormat.ALAC -> "m4a"
        MediaFormat.WAV -> "wav"
        MediaFormat.FLAC -> "flac"
        else -> stream.format?.suffix?.takeIf { it.isNotBlank() } ?: "m4a"
    }
}
