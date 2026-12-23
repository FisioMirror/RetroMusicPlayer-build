/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class BlockNarratorLlmTest {

    // ---------- Helpers ----------

    private fun facts(
        phase: DjIaEngine.MixPhase = DjIaEngine.MixPhase.MAIN_SET,
        avgEnergy: Float? = 0.6f,
        avgBpm: Int? = 120,
        topGenre: String? = "Rock",
        dayPart: DayPart? = null
    ): DjBlockNarrator.BlockFacts =
        DjBlockNarrator.BlockFacts(
            phase = phase,
            songCount = 6,
            totalMinutes = 30,
            avgEnergy = avgEnergy,
            avgBpm = avgBpm,
            topGenre = topGenre,
            deepCutCount = 1,
            throwbackCount = 0,
            dayPart = dayPart
        )

    // ---------- parseLlmNarrative ----------

    @Test
    fun parseFormatoTuberia_devuelveNarrativaLlm() {
        val n = BlockNarratorLlm.parseLlmNarrative("Noche de verano | Temas relajados para cerrar el día")
        assertNotNull("no nula", n)
        assertEquals("título", "Noche de verano", n!!.title)
        assertEquals("justificación", "Temas relajados para cerrar el día", n.justification)
        assertEquals("source llm", BlockNarratorLlm.SOURCE_LLM, n.source)
    }

    @Test
    fun parseFormatoJson_devuelveNarrativaLlm() {
        val n = BlockNarratorLlm.parseLlmNarrative(
            "{\"title\":\"Noche de verano\",\"justification\":\"Temas relajados para cerrar\"}"
        )
        assertNotNull("no nula", n)
        assertEquals("título json", "Noche de verano", n!!.title)
        assertEquals("justificación json", "Temas relajados para cerrar", n.justification)
        assertEquals("source llm", BlockNarratorLlm.SOURCE_LLM, n.source)
    }

    @Test
    fun parseFormatoJsonJustificacionEs_devuelveNarrativaLlm() {
        val n = BlockNarratorLlm.parseLlmNarrative(
            "{\"title\":\"Noche\",\"justificacion\":\"Cierre suave de la sesión\"}"
        )
        assertNotNull("no nula", n)
        assertEquals("título", "Noche", n!!.title)
        assertEquals("justificación clave es", "Cierre suave de la sesión", n.justification)
    }

    @Test
    fun parseNuloVacioBlanco_devuelveNull() {
        assertNull("nulo", BlockNarratorLlm.parseLlmNarrative(null))
        assertNull("vacío", BlockNarratorLlm.parseLlmNarrative(""))
        assertNull("blanco", BlockNarratorLlm.parseLlmNarrative("   "))
    }

    @Test
    fun parseLineasExtra_tomaPrimeraUtil() {
        val n = BlockNarratorLlm.parseLlmNarrative(
            "relleno que no tiene tubo ni json\nTítulo bueno | Justificación buena"
        )
        assertNotNull("no nula", n)
        assertEquals("toma la primera línea útil", "Título bueno", n!!.title)
        assertEquals("justificación útil", "Justificación buena", n.justification)
    }

    @Test
    fun parseSinTuboNiJson_devuelveNull() {
        assertNull(BlockNarratorLlm.parseLlmNarrative("solo texto sin estructura"))
        assertNull(BlockNarratorLlm.parseLlmNarrative("Título sin justificación"))
    }

    // ---------- sanitize ----------

    @Test
    fun sanitizeEliminaSaltosDeLineaYEspacios() {
        val sucio = DjBlockNarrator.BlockNarrative("  Tít\nulo  ", "jus\nti\nficación  ", "llm")
        val limpia = BlockNarratorLlm.sanitize(sucio)
        assertEquals("título sin saltos", "Tít ulo", limpia.title)
        // sanitize reemplaza cada corrida de saltos por UN espacio (no los elimina): "jus\nti\nficación" -> "jus ti ficación".
        assertEquals("justificación sin saltos", "jus ti ficación", limpia.justification)
        assertEquals("source se conserva", "llm", limpia.source)
    }

    @Test
    fun sanitizeAplicaLimitesDeLargo() {
        val tituloLargo = "A".repeat(100)
        val justificacionLarga = "B".repeat(300)
        val entrada = DjBlockNarrator.BlockNarrative(tituloLargo, justificacionLarga, "llm")
        val salida = BlockNarratorLlm.sanitize(entrada)
        assertTrue("título <= 40", salida.title.length <= BlockNarratorLlm.MAX_TITLE_CHARS)
        assertTrue("justificación <= 120", salida.justification.length <= BlockNarratorLlm.MAX_JUSTIFICATION_CHARS)
        assertEquals("título acotado a 40", 40, salida.title.length)
        assertEquals("justificación acotada a 120", 120, salida.justification.length)
    }

    // ---------- narrate (orquestador con lambda inyectable) ----------

    @Test
    fun narrateLlmOk_devuelveSourceLlm() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts()) { _ ->
            "Título de prueba | Justificación de prueba para el bloque"
        }
        assertEquals("source llm", BlockNarratorLlm.SOURCE_LLM, n.source)
        assertTrue("título no vacío", n.title.isNotEmpty())
        assertTrue("justificación no vacía", n.justification.isNotEmpty())
    }

    @Test
    fun narrateLambdaNulo_devuelveTemplate() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts(), llm = null)
        assertEquals("source template", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
    }

    @Test
    fun narrateSalidaNoParseable_devuelveTemplate() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts()) { _ ->
            "esto no tiene ni tubo ni json válido"
        }
        assertEquals("source template", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
    }

    @Test
    fun narrateVaciedadDespuesDeSanitizar_devuelveTemplate() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts()) { _ ->
            "   |   "
        }
        assertEquals("source template", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
    }

    @Test
    fun narrateLanzaExcepcion_devuelveTemplate() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts()) { _ ->
            throw RuntimeException("caída del modelo")
        }
        assertEquals("source template", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
    }

    @Test
    fun narrateTimeout_devuelveTemplate() = runBlocking {
        val n = BlockNarratorLlm.narrate(facts()) { _ ->
            delay(6000) // supera NARRATE_TIMEOUT_MS (5000)
            Pair("no se usa", "no se usa").toString()
        }
        assertEquals("source template tras timeout", DjBlockNarrator.SOURCE_TEMPLATE, n.source)
    }

    @Test
    fun narrateMismosFacts_esDeterminista() = runBlocking {
        val f = facts()
        val n1 = BlockNarratorLlm.narrate(f) { _ -> "Título fijo | Justificación fija" }
        val n2 = BlockNarratorLlm.narrate(f) { _ -> "Título fijo | Justificación fija" }
        assertEquals(n1, n2)
    }

    // ---------- prompt: campos opcionales nulos no rompen ----------

    @Test
    fun promptSinEnergiaNiGenero_noRompe() = runBlocking {
        val f = facts(avgEnergy = null, topGenre = null, avgBpm = null)
        val prompt = BlockNarratorLlm.buildLlmPrompt(f)
        assertTrue("prompt no vacío", prompt.isNotEmpty())
        assertTrue("contiene desconocida", prompt.contains("desconocida"))
        assertTrue("contiene variado", prompt.contains("variado"))
        // El narrador con un lambda que devuelve algo válido no tira.
        val n = BlockNarratorLlm.narrate(f) { _ -> "Título | Justificación válida" }
        assertNotNull("narrativa no nula", n)
        assertEquals("source llm", BlockNarratorLlm.SOURCE_LLM, n.source)
    }
}
