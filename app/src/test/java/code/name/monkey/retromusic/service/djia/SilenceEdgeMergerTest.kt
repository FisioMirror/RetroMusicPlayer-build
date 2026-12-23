package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceEdgeMergerTest {

    private fun markers(
        durationMs: Long,
        introMs: Long = 0L,
        outroMs: Long,
        confidence: Float = 1f,
        thresholdDb: Float = -40f,
        allSilent: Boolean = false
    ) = SilenceDetector.Markers(
        durationMs = durationMs,
        introMs = introMs,
        outroMs = outroMs,
        internalSilences = emptyList(),
        confidence = confidence,
        effectiveThresholdDb = thresholdDb,
        allSilent = allSilent
    )

    @Test
    fun sinCabezaNiColaDevuelveOutroAlFinal() {
        val m = SilenceEdgeMerger.merge(200_000L, null, null, 30)
        assertEquals(200_000L, m.durationMs)
        assertEquals(0L, m.introMs)
        assertEquals(200_000L, m.outroMs)
        assertEquals(0f, m.confidence, 0f)
        assertFalse(m.headAnalyzed)
        assertFalse(m.tailAnalyzed)
        assertEquals(SilenceDetector.DEFAULT_THRESHOLD_DB, m.effectiveThresholdDb, 0.001f)
    }

    @Test
    fun cabezaConIntroSeConservaYOutroQuedaAlFinal() {
        val head = markers(30_000L, introMs = 1_000L, outroMs = 30_000L)
        val m = SilenceEdgeMerger.merge(200_000L, head, null, 30)
        assertEquals(1_000L, m.introMs)
        assertEquals(200_000L, m.outroMs)
        assertTrue(m.headAnalyzed)
        assertFalse(m.tailAnalyzed)
    }

    @Test
    fun colaConSilencioFinalCalculaOutroAbsoluto() {
        // Cola de 30 s con 500 ms de silencio final: outro absoluto = 200000 - 500.
        val tail = markers(30_000L, outroMs = 29_500L)
        val m = SilenceEdgeMerger.merge(200_000L, null, tail, 30)
        assertEquals(0L, m.introMs)
        assertEquals(199_500L, m.outroMs)
        assertEquals(500L, SilenceEdgeMerger.tailSilenceMs(m))
    }

    @Test
    fun colaTodaEnSilencioElOutroEsElInicioDeLaCola() {
        // allSilent -> tail.outroMs == tail.durationMs (convención SilenceDetector).
        val tail = markers(30_000L, outroMs = 30_000L, allSilent = true)
        val m = SilenceEdgeMerger.merge(200_000L, null, tail, 30)
        assertEquals(170_000L, m.outroMs)
        assertEquals(30_000L, SilenceEdgeMerger.tailSilenceMs(m))
    }

    @Test
    fun colaQueTerminaConSonidoDejaOutroEnLaDuracion() {
        val tail = markers(30_000L, outroMs = 30_000L, allSilent = false)
        val m = SilenceEdgeMerger.merge(200_000L, null, tail, 30)
        assertEquals(200_000L, m.outroMs)
        assertEquals(0L, SilenceEdgeMerger.tailSilenceMs(m))
        assertFalse(SilenceEdgeMerger.hasAnyMarker(m))
    }

    @Test
    fun confianzaEsElMinimoDeCabezaYCola() {
        val head = markers(30_000L, outroMs = 30_000L, confidence = 0.9f)
        val tail = markers(30_000L, outroMs = 30_000L, confidence = 0.4f)
        val m = SilenceEdgeMerger.merge(200_000L, head, tail, 30)
        assertEquals(0.4f, m.confidence, 0.001f)
    }

    @Test
    fun umbralVieneDeLaCabezaODeLaColaODelDefault() {
        val head = markers(30_000L, outroMs = 30_000L, thresholdDb = -50f)
        val tail = markers(30_000L, outroMs = 30_000L, thresholdDb = -30f)
        assertEquals(-50f, SilenceEdgeMerger.merge(100_000L, head, tail, 30).effectiveThresholdDb, 0.001f)
        assertEquals(-30f, SilenceEdgeMerger.merge(100_000L, null, tail, 30).effectiveThresholdDb, 0.001f)
        assertEquals(
            SilenceDetector.DEFAULT_THRESHOLD_DB,
            SilenceEdgeMerger.merge(100_000L, null, null, 30).effectiveThresholdDb,
            0.001f
        )
    }

    @Test
    fun acotaIntroYOutroAlRangoValido() {
        val head = markers(30_000L, introMs = 999_000L, outroMs = 30_000L)
        val tail = markers(30_000L, outroMs = 29_999L)
        val m = SilenceEdgeMerger.merge(10_000L, head, tail, 30)
        assertEquals(10_000L, m.introMs)
        assertTrue(m.outroMs in 0L..10_000L)
    }

    @Test
    fun helpersDeSilencioEIntro() {
        val head = markers(30_000L, introMs = 2_000L, outroMs = 30_000L)
        val tail = markers(30_000L, outroMs = 28_000L)
        val m = SilenceEdgeMerger.merge(200_000L, head, tail, 30)
        assertEquals(2_000L, SilenceEdgeMerger.headSilenceMs(m))
        assertEquals(2_000L, SilenceEdgeMerger.tailSilenceMs(m))
        assertTrue(SilenceEdgeMerger.hasAnyMarker(m))
    }

    @Test
    fun formatMsFormateaMinutosSegundos() {
        assertEquals("0:00", SilenceEdgeMerger.formatMs(0L))
        assertEquals("0:05", SilenceEdgeMerger.formatMs(5_400L))
        assertEquals("1:05", SilenceEdgeMerger.formatMs(65_000L))
        assertEquals("59:59", SilenceEdgeMerger.formatMs(3_599_000L))
        assertEquals("0:00", SilenceEdgeMerger.formatMs(-5L))
    }

    @Test
    fun thresholdLabelConSigno() {
        assertEquals("-40 dBFS", SilenceEdgeMerger.thresholdLabel(-40f))
        assertEquals("0 dBFS", SilenceEdgeMerger.thresholdLabel(0f))
    }

    @Test
    fun determinismoMismaEntradaMismoResultado() {
        val head = markers(30_000L, introMs = 1_500L, outroMs = 30_000L)
        val tail = markers(30_000L, outroMs = 27_000L)
        val a = SilenceEdgeMerger.merge(180_000L, head, tail, 30)
        val b = SilenceEdgeMerger.merge(180_000L, head, tail, 30)
        assertEquals(a, b)
    }
}
