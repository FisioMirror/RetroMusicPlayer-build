package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import code.name.monkey.retromusic.service.djia.SilenceDetector.Markers

/**
 * DJ-A1 — Pruebas puras de [DjAdaptiveCrossfade.plan()].
 *
 * Sin imports de Android ni SharedPreferences: ejecuta en JVM con JUnit 4.
 * Cada rama de [DjAdaptiveCrossfade.plan] tiene al menos un caso.
 */
class DjAdaptiveCrossfadeTest {

    // ---------- helpers ----------

    private fun markers(
        durationMs: Long = 300_000,
        introMs: Long = 0,
        outroMs: Long = 0,
        internalSilences: Int = 0,
        confidence: Float = 0.9f
    ): Markers =
        Markers(
            durationMs = durationMs,
            introMs = introMs,
            outroMs = outroMs,
            internalSilences = List(internalSilences) { i -> SilenceDetector.SilenceRange(1000L * i, 2000L * i) },
            confidence = confidence,
            effectiveThresholdDb = -40f,
            allSilent = false
        )

    // ---------- DJ-A1 desactivado ----------

    @Test
    fun disabled_devuelveFadePorDefectoYEnabledFalso() {
        val plan = DjAdaptiveCrossfade.plan(markers(), enabled = false)
        assertFalse("enabled debe ser false", plan.enabled)
        assertEquals("fadeIn es el default", 800L, plan.fadeInMs)
        assertEquals("fadeOut es el default", 800L, plan.fadeOutMs)
        assertTrue("razon menciona desactivado", plan.reason.contains("desactivado"))
    }

    @Test
    fun disabled_conMarcadoresSigueSiendoFijo() {
        val plan = DjAdaptiveCrossfade.plan(markers(introMs = 5000, outroMs = 5000), enabled = false)
        assertFalse("enabled false aunque haya marcadores", plan.enabled)
        assertEquals("fadeIn default aunque haya intro larga", 800L, plan.fadeInMs)
    }

    // ---------- activado, sin datos útiles ----------

    @Test
    fun enabled_markersNulos_usaFadePorDefecto() {
        val plan = DjAdaptiveCrossfade.plan(null, enabled = true)
        assertTrue("enabled true", plan.enabled)
        assertEquals("fadeIn default", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeInMs)
        assertEquals("fadeOut default", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeOutMs)
        assertTrue("razon menciona sin marcadores", plan.reason.contains("sin marcadores"))
    }

    @Test
    fun enabled_confianzaBaja_usaFadePorDefecto() {
        val m = markers(confidence = 0.3f) // debajo de MIN_CONFIDENCE (0.6)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertTrue("enabled true", plan.enabled)
        assertEquals("fadeIn default por baja confianza", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeInMs)
        assertEquals("fadeOut default por baja confianza", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeOutMs)
        assertTrue("razon menciona confianza", plan.reason.contains("confianza"))
    }

    // ---------- intro / outro largos acortan la rampa ----------

    @Test
    fun enabled_introLargo_acortaFadeIn() {
        val m = markers(introMs = 3000, outroMs = 0, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertTrue("enabled true", plan.enabled)
        // intro >= 1500 -> fadeIn <= DEFAULT/2 = 400, pero >= MIN_FADE_MS = 300
        assertTrue("fadeIn acortado (300..400): ${plan.fadeInMs}", plan.fadeInMs in 300L..400L)
        assertEquals("fadeOut sin acortar", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeOutMs)
    }

    @Test
    fun enabled_outroLargo_acortaFadeOut() {
        val m = markers(introMs = 0, outroMs = 3000, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertTrue("enabled true", plan.enabled)
        assertEquals("fadeIn sin acortar", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeInMs)
        assertTrue("fadeOut acortado (300..400): ${plan.fadeOutMs}", plan.fadeOutMs in 300L..400L)
    }

    @Test
    fun enabled_introYOutroLargos_ambosAcortados() {
        val m = markers(introMs = 3000, outroMs = 3000, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertTrue("fadeIn acortado: ${plan.fadeInMs}", plan.fadeInMs in 300L..400L)
        assertTrue("fadeOut acortado: ${plan.fadeOutMs}", plan.fadeOutMs in 300L..400L)
    }

    // ---------- silencios internos frecuentes ----------

    @Test
    fun enabled_tresSilenciosInternos_ajustaFade() {
        val m = markers(introMs = 0, outroMs = 0, internalSilences = 3, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertTrue("enabled true", plan.enabled)
        // 0.75 * 800 = 600, clamped >= 300
        assertEquals("fade ajustado 0.75 del default", 600L, plan.fadeInMs)
        assertEquals("fadeOut ajustado 0.75 del default", 600L, plan.fadeOutMs)
        assertTrue("razon menciona silencios internos", plan.reason.contains("internalSilences=3"))
    }

    @Test
    fun enabled_dosSilenciosInternos_noAjusta() {
        val m = markers(introMs = 0, outroMs = 0, internalSilences = 2, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true)
        assertEquals("con 2 silencios no se ajusta, queda default", DjAdaptiveCrossfade.DEFAULT_FADE_MS, plan.fadeInMs)
    }

    // ---------- clamping a MIN y MAX ----------

    @Test
    fun enabled_defaultMuyPequeno_seClampeaAMin() {
        val m = markers(introMs = 0, outroMs = 0, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true, defaultFadeMs = 100)
        assertEquals("clampeado a MIN_FADE_MS=300", DjAdaptiveCrossfade.MIN_FADE_MS, plan.fadeInMs)
        assertEquals("clampeado a MIN_FADE_MS=300", DjAdaptiveCrossfade.MIN_FADE_MS, plan.fadeOutMs)
    }

    @Test
    fun enabled_defaultMuyGrande_seClampeaAMax() {
        val m = markers(introMs = 0, outroMs = 0, confidence = 0.9f)
        val plan = DjAdaptiveCrossfade.plan(m, enabled = true, defaultFadeMs = 5000)
        assertEquals("clampeado a MAX_FADE_MS=2000", DjAdaptiveCrossfade.MAX_FADE_MS, plan.fadeInMs)
        assertEquals("clampeado a MAX_FADE_MS=2000", DjAdaptiveCrossfade.MAX_FADE_MS, plan.fadeOutMs)
    }

    // ---------- motivo legible ----------

    @Test
    fun plan_tieneMotivoNoVacio() {
        val plan = DjAdaptiveCrossfade.plan(markers(), enabled = true)
        assertTrue("motivo no vacío", plan.reason.isNotBlank())
        assertTrue("motivo menciona confidence", plan.reason.contains("confidence"))
    }
}
