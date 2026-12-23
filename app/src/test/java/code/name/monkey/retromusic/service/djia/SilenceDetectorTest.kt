package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SilenceDetectorTest {

    private val sampleRate = 22050

    private fun toneSamples(seconds: Double, frequency: Double = 440.0, amplitude: Double = 0.5): ShortArray {
        val n = (seconds * sampleRate).toInt()
        return ShortArray(n) { i ->
            (sin(2.0 * PI * frequency * i / sampleRate) * amplitude * 32767.0).toInt().toShort()
        }
    }

    private fun silenceSamples(seconds: Double): ShortArray {
        val n = (seconds * sampleRate).toInt()
        return ShortArray(n)
    }

    private fun concat(vararg parts: ShortArray): ShortArray {
        val out = ShortArray(parts.sumOf { it.size })
        var off = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, off, p.size)
            off += p.size
        }
        return out
    }

    private fun toPcm16(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    @Test
    fun entradaVaciaDevuelveInvalid() {
        val m = SilenceDetector.detect(ShortArray(0), sampleRate)
        assertEquals(0L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(0L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
        assertEquals(0f, m.confidence, 0f)
        assertFalse(m.allSilent)
    }

    @Test
    fun sampleRateInvalidoDevuelveInvalid() {
        val m = SilenceDetector.detect(toneSamples(1.0), 0)
        assertEquals(0L, m.durationMs)
        assertEquals(0f, m.confidence, 0f)
        assertFalse(m.allSilent)
        assertEquals(SilenceDetector.DEFAULT_THRESHOLD_DB, m.effectiveThresholdDb, 0.001f)
    }

    @Test
    fun tonoSinSilenciosDevuelveIntroCeroYOutroAlFinal() {
        val samples = toneSamples(2.0)
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(2000L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(2000L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
        assertFalse(m.allSilent)
        assertTrue("confianza esperada alta, fue ${m.confidence}", m.confidence > 0.9f)
    }

    @Test
    fun silencioInicialDeUnSegundoSeDetectaComoIntro() {
        val samples = concat(silenceSamples(1.0), toneSamples(2.0))
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(3000L, m.durationMs)
        assertEquals(1000L, m.introMs)
        assertEquals(3000L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
        assertFalse(m.allSilent)
    }

    @Test
    fun silencioFinalDeUnSegundoSeDetectaComoOutro() {
        val samples = concat(toneSamples(2.0), silenceSamples(1.0))
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(3000L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(2000L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
        assertFalse(m.allSilent)
    }

    @Test
    fun silencioInternoLargoSeListaConRangoExacto() {
        val samples = concat(toneSamples(1.0), silenceSamples(1.0), toneSamples(1.0))
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(3000L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(3000L, m.outroMs)
        assertEquals(1, m.internalSilences.size)
        assertEquals(1000L, m.internalSilences[0].startMs)
        assertEquals(2000L, m.internalSilences[0].endMs)
        assertEquals(1000L, m.internalSilences[0].durationMs)
        assertFalse(m.allSilent)
    }

    @Test
    fun silencioInternoCortoNoSeLista() {
        val samples = concat(toneSamples(1.0), silenceSamples(0.2), toneSamples(1.0))
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(2200L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(2200L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
    }

    @Test
    fun minSilenceMsConfigurableDescartaSilencioInterno() {
        val samples = concat(toneSamples(1.0), silenceSamples(0.6), toneSamples(1.0))
        val default = SilenceDetector.detect(samples, sampleRate)
        assertEquals(1, default.internalSilences.size)
        val strict = SilenceDetector.detect(
            samples,
            sampleRate,
            SilenceDetector.Config(minSilenceMs = 1000)
        )
        assertTrue(strict.internalSilences.isEmpty())
    }

    @Test
    fun silencioInicialCortoNoCuentaComoIntro() {
        val samples = concat(silenceSamples(0.2), toneSamples(2.0))
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(0L, m.introMs)
        assertEquals(2200L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
    }

    @Test
    fun pistaTodaEnSilencioSeMarcaAllSilent() {
        val samples = silenceSamples(2.0)
        val m = SilenceDetector.detect(samples, sampleRate)
        assertEquals(2000L, m.durationMs)
        assertTrue(m.allSilent)
        assertEquals(0L, m.introMs)
        assertEquals(2000L, m.outroMs)
        assertTrue(m.internalSilences.isEmpty())
    }

    @Test
    fun margenAdaptativoEvitaMarcarPistaSilenciosaEntera() {
        // RMS ~ -57 dBFS: por debajo del umbral base -40, pero el margen adaptativo baja el umbral a ~ -63.
        val samples = toneSamples(2.0, amplitude = 0.002)
        val adaptive = SilenceDetector.detect(samples, sampleRate)
        assertFalse(adaptive.allSilent)
        assertEquals(0L, adaptive.introMs)
        assertEquals(2000L, adaptive.outroMs)
        val fixed = SilenceDetector.detect(
            samples,
            sampleRate,
            SilenceDetector.Config(adaptiveMarginDb = 0f)
        )
        assertTrue(fixed.allSilent)
        assertEquals(-40f, fixed.effectiveThresholdDb, 0.001f)
    }

    @Test
    fun umbralConfigurableCambiaLaClasificacion() {
        // RMS ~ -15 dBFS (amplitud 0.25). Con umbral -20 y sin adaptativo NO es silencio
        // (-15 > -20); con umbral -10 sí (-15 < -10).
        val samples = toneSamples(2.0, amplitude = 0.25)
        val loudThreshold = SilenceDetector.detect(
            samples,
            sampleRate,
            SilenceDetector.Config(thresholdDb = -20f, adaptiveMarginDb = 0f)
        )
        assertFalse(loudThreshold.allSilent)
        assertEquals(-20f, loudThreshold.effectiveThresholdDb, 0.001f)
        val quietThreshold = SilenceDetector.detect(
            samples,
            sampleRate,
            SilenceDetector.Config(thresholdDb = -10f, adaptiveMarginDb = 0f)
        )
        assertTrue(quietThreshold.allSilent)
        assertEquals(-10f, quietThreshold.effectiveThresholdDb, 0.001f)
    }

    @Test
    fun pcm16LittleEndianEquivaleASamples() {
        val samples = concat(silenceSamples(1.0), toneSamples(2.0))
        val viaSamples = SilenceDetector.detect(samples, sampleRate)
        val viaPcm = SilenceDetector.detectPcm16(toPcm16(samples), sampleRate, 1)
        assertEquals(viaSamples, viaPcm)
    }

    @Test
    fun pcm16EstereoPromediaCanales() {
        val mono = toneSamples(2.0)
        val stereo = ByteArray(mono.size * 4)
        for (i in mono.indices) {
            val v = mono[i].toInt()
            val lo = (v and 0xFF).toByte()
            val hi = ((v shr 8) and 0xFF).toByte()
            stereo[i * 4] = lo
            stereo[i * 4 + 1] = hi
            stereo[i * 4 + 2] = lo
            stereo[i * 4 + 3] = hi
        }
        val m = SilenceDetector.detectPcm16(stereo, sampleRate, 2)
        assertEquals(2000L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(2000L, m.outroMs)
        assertFalse(m.allSilent)
        val m4 = SilenceDetector.detectPcm16(stereo, sampleRate, 4)
        assertEquals(1000L, m4.durationMs)
    }

    @Test
    fun pcm16VacioOInvalidoDevuelveInvalid() {
        val a = SilenceDetector.detectPcm16(ByteArray(0), sampleRate, 1)
        assertEquals(0f, a.confidence, 0f)
        assertFalse(a.allSilent)
        val b = SilenceDetector.detectPcm16(ByteArray(1), sampleRate, 1)
        assertEquals(0f, b.confidence, 0f)
        val c = SilenceDetector.detectPcm16(ByteArray(4), sampleRate, 8)
        assertEquals(0f, c.confidence, 0f)
    }

    @Test
    fun framesCercaDelUmbralBajanLaConfianza() {
        // RMS ~ -42.2 dBFS: a ~2 dB del umbral -40 con margen adaptativo 0 -> todos los frames borderline.
        val samples = toneSamples(2.0, amplitude = 0.011)
        val m = SilenceDetector.detect(
            samples,
            sampleRate,
            SilenceDetector.Config(adaptiveMarginDb = 0f)
        )
        assertTrue("confianza esperada baja, fue ${m.confidence}", m.confidence < 0.2f)
        assertTrue(m.allSilent)
    }

    @Test
    fun encodeDecodeRangosIdaYVuelta() {
        val ranges = listOf(
            SilenceDetector.SilenceRange(1000L, 2500L),
            SilenceDetector.SilenceRange(4000L, 5200L)
        )
        val text = SilenceDetector.encodeRanges(ranges)
        assertEquals("1000-2500;4000-5200", text)
        assertEquals(ranges, SilenceDetector.decodeRanges(text))
    }

    @Test
    fun encodeRangosVacioDevuelveTextoVacio() {
        assertEquals("", SilenceDetector.encodeRanges(emptyList()))
        assertTrue(SilenceDetector.decodeRanges("").isEmpty())
        assertTrue(SilenceDetector.decodeRanges("   ").isEmpty())
    }

    @Test
    fun decodeRangosIgnoraEntradasInvalidas() {
        val text = "abc;1-;x-y;500-100;-20-30;300-;700-900;0-0;1000-2000;"
        val ranges = SilenceDetector.decodeRanges(text)
        assertEquals(
            listOf(
                SilenceDetector.SilenceRange(700L, 900L),
                SilenceDetector.SilenceRange(1000L, 2000L)
            ),
            ranges
        )
    }

    @Test
    fun determinismoMismaEntradaMismoResultado() {
        val samples = concat(silenceSamples(0.6), toneSamples(1.4), silenceSamples(0.8), toneSamples(1.0))
        val a = SilenceDetector.detect(samples, sampleRate)
        val b = SilenceDetector.detect(samples, sampleRate)
        assertEquals(a, b)
        assertEquals(600L, a.introMs)
        // 83790 muestras * 1000 / 22050 = 3799 (división entera; 3800 sería redondeo).
        assertEquals(3799L, a.outroMs)
        assertEquals(1, a.internalSilences.size)
    }
}
