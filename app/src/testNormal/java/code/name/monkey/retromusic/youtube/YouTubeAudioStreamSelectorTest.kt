package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod

class YouTubeAudioStreamSelectorTest {

    private fun stream(
        format: MediaFormat,
        bitrate: Int,
        deliveryMethod: DeliveryMethod = DeliveryMethod.PROGRESSIVE_HTTP
    ): AudioStream = AudioStream.Builder()
        .setId("${format.name}-$bitrate-${deliveryMethod.name}")
        .setContent("https://example.invalid/audio", true)
        .setMediaFormat(format)
        .setDeliveryMethod(deliveryMethod)
        .setAverageBitrate(bitrate)
        .build()

    @Test
    fun `best quality never selects WebM Opus`() {
        val opus = stream(MediaFormat.WEBMA_OPUS, 160_000)
        val m4a = stream(MediaFormat.M4A, 128_000)

        val selected = YouTubeAudioStreamSelector.select(listOf(opus, m4a), AudioQuality.BEST)

        assertEquals(m4a, selected)
        assertTrue(YouTubeAudioStreamSelector.isCompatible(m4a))
    }

    @Test
    fun `webm only returns null instead of a fallback`() {
        val opus = stream(MediaFormat.WEBMA_OPUS, 160_000)

        assertNull(YouTubeAudioStreamSelector.select(listOf(opus), AudioQuality.BEST))
    }

    @Test
    fun `m4a preference ignores MP3 and WebM`() {
        val mp3 = stream(MediaFormat.MP3, 320_000)
        val m4a = stream(MediaFormat.M4A, 128_000)
        val opus = stream(MediaFormat.OPUS, 160_000)

        val selected = YouTubeAudioStreamSelector.select(listOf(mp3, opus, m4a), AudioQuality.M4A)

        assertEquals(m4a, selected)
    }

    @Test
    fun `mp3 preference returns null when MP3 is unavailable`() {
        val m4a = stream(MediaFormat.M4A, 128_000)

        assertNull(YouTubeAudioStreamSelector.select(listOf(m4a), AudioQuality.MP3))
    }

    @Test
    fun `progressive compatible stream is preferred over remote only compatible stream`() {
        val remote = stream(MediaFormat.M4A, 256_000, DeliveryMethod.HLS)
        val progressive = stream(MediaFormat.MP3, 128_000)

        val selected = YouTubeAudioStreamSelector.select(listOf(remote, progressive), AudioQuality.BEST)

        assertEquals(progressive, selected)
    }

    @Test
    fun `suffix matches the selected compatible format`() {
        assertEquals("mp3", YouTubeAudioStreamSelector.suffixFor(stream(MediaFormat.MP3, 128_000)))
        assertEquals("m4a", YouTubeAudioStreamSelector.suffixFor(stream(MediaFormat.M4A, 128_000)))
        assertEquals("wav", YouTubeAudioStreamSelector.suffixFor(stream(MediaFormat.WAV, 128_000)))
    }

    @Test
    fun `high and medium choose the highest bitrate instead of the first match`() {
        val medium = stream(MediaFormat.M4A, 192_000)
        val high = stream(MediaFormat.M4A, 256_000)
        val highest = stream(MediaFormat.M4A, 320_000)
        val streams = listOf(medium, high, highest)

        assertEquals(highest, YouTubeAudioStreamSelector.select(streams, AudioQuality.HIGH))
        assertEquals(highest, YouTubeAudioStreamSelector.select(streams, AudioQuality.MEDIUM))
    }

    @Test
    fun `wav preference only selects WAV when it is available`() {
        val wav = stream(MediaFormat.WAV, 1_411_000)
        val m4a = stream(MediaFormat.M4A, 256_000)

        assertEquals(wav, YouTubeAudioStreamSelector.select(listOf(m4a, wav), AudioQuality.WAV))
        assertNull(YouTubeAudioStreamSelector.select(listOf(m4a), AudioQuality.WAV))
        assertEquals("wav", AudioQuality.WAV.outputFormat)
    }
}
