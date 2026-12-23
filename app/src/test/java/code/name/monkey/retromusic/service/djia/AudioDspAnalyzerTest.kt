package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.min

class AudioDspAnalyzerTest {

    private val sampleRate = 22050
    private val HOP = 512

    @Test
    fun clicks120BpmAreDetected() {
        val pcm = toPcm16(generateClicks(120, 8.0), 1)
        val result = AudioDspAnalyzer.analyzePcm16(pcm, sampleRate, 1)
        assertTrue("BPM esperado 115..125, fue ${result.bpm}", result.bpm in 115..125)
    }

    @Test
    fun clicks90BpmAreDetected() {
        val pcm = toPcm16(generateClicks(90, 8.0), 1)
        val result = AudioDspAnalyzer.analyzePcm16(pcm, sampleRate, 1)
        assertTrue("BPM esperado 86..94, fue ${result.bpm}", result.bpm in 86..94)
    }

    @Test
    fun clicks140BpmAreDetected() {
        val pcm = toPcm16(generateClicks(140, 8.0), 1)
        val result = AudioDspAnalyzer.analyzePcm16(pcm, sampleRate, 1)
        assertTrue("BPM esperado 135..145, fue ${result.bpm}", result.bpm in 135..145)
    }

    @Test
    fun silenceReturnsSentinels() {
        val pcm = ByteArray(sampleRate * 2)
        val result = AudioDspAnalyzer.analyzePcm16(pcm, sampleRate, 1)
        assertEquals(-1, result.bpm)
        assertEquals(-60f, result.loudnessDb, 0.001f)
        assertEquals(0f, result.energy, 0.001f)
    }

    @Test
    fun sine440HzLoudnessAndEnergy() {
        val samples = generateSine(440.0, 16384, sampleRate, 2.0)
        val result = AudioDspAnalyzer.analyzeSamples(samples, sampleRate)
        assertTrue("loudnessDb entre -10 y -4, fue ${result.loudnessDb}",
            result.loudnessDb in -10f..-4f)
        assertTrue("energy > 0.5, fue ${result.energy}", result.energy > 0.5f)
    }

    @Test
    fun pcm16MatchesShortArray() {
        val samples = generateSine(440.0, 16384, sampleRate, 2.0)
        val pcm = toPcm16(samples, 1)
        val fromSamples = AudioDspAnalyzer.analyzeSamples(samples, sampleRate)
        val fromPcm = AudioDspAnalyzer.analyzePcm16(pcm, sampleRate, 1)
        assertEquals("loudnessDb debe coincidir", fromSamples.loudnessDb, fromPcm.loudnessDb, 0.01f)
        assertEquals("bpm debe coincidir", fromSamples.bpm, fromPcm.bpm)
    }

    @Test
    fun stereoInterleavedMatchesMonoLoudness() {
        val samples = generateSine(440.0, 16384, sampleRate, 2.0)
        val stereoPcm = toPcm16(samples, 2)
        val monoPcm = toPcm16(samples, 1)
        val stereo = AudioDspAnalyzer.analyzePcm16(stereoPcm, sampleRate, 2)
        val mono = AudioDspAnalyzer.analyzePcm16(monoPcm, sampleRate, 1)
        assertTrue("loudness estéreo similar al mono (1 dB), estéreo=${stereo.loudnessDb} mono=${mono.loudnessDb}",
            (stereo.loudnessDb - mono.loudnessDb).absoluteValue <= 1f)
    }

    @Test
    fun emptyArrayAndZeroSampleRateDoNotThrow() {
        val result = AudioDspAnalyzer.analyzeSamples(shortArrayOf(), 0)
        assertEquals(-1, result.bpm)
        assertEquals(-60f, result.loudnessDb, 0.001f)
        assertEquals(0f, result.energy, 0.001f)
        assertEquals(0, result.sampleRate)
    }

    // ---------- helpers de generación ----------

    private fun generateClicks(bpm: Int, durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val samples = ShortArray(n)
        val clickSamples = (20.0 / 1000.0 * sampleRate).toInt() // pulso de 20 ms
        // Período expresado en hops (múltiplo de HOP_SIZE=512) para que el pulso
        // caiga dentro de un frame y la autocorrelación lo detecte robustamente.
        val periodHops = max(1, kotlin.math.round(60.0 * sampleRate / (HOP * bpm)).toInt())
        var hop = 0
        while (hop * HOP < n) {
            val start = hop * HOP
            val end = min(n, start + clickSamples)
            var i = start
            while (i < end) {
                samples[i] = 16000.toShort()
                i++
            }
            hop += periodHops
        }
        return samples
    }

    private fun generateSine(freqHz: Double, amplitude: Int, sampleRate: Int, durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val samples = ShortArray(n)
        val phaseStep = 2.0 * PI * freqHz / sampleRate
        var i = 0
        while (i < n) {
            samples[i] = (amplitude * sin(phaseStep * i)).toInt().toShort()
            i++
        }
        return samples
    }

    private fun toPcm16(samples: ShortArray, channels: Int): ByteArray {
        val pcm = ByteArray(samples.size * channels * 2)
        var idx = 0
        for (s in samples) {
            val b = s.toInt()
            val lo = (b and 0xFF).toByte()
            val hi = (b.shr(8) and 0xFF).toByte()
            repeat(channels) {
                pcm[idx] = lo
                pcm[idx + 1] = hi
                idx += 2
            }
        }
        return pcm
    }
}
