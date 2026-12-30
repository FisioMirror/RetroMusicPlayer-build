/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.lyrics.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLyricsTranslationEngineTest {

    @Test
    fun traduceSinSalirDelMotorYConservaLineas() {
        var receivedPrompt = ""
        val engine = LocalLyricsTranslationEngine { prompt, _, _ ->
            receivedPrompt = prompt
            "Hola\nMundo"
        }

        val result = engine.translate("Hello\nWorld", "es")

        assertEquals("Hola\nMundo", result)
        assertTrue(receivedPrompt.contains("Idioma destino: es"))
        assertNull(engine.lastError)
    }

    @Test
    fun respuestaConDistintaCantidadDeLineasNoSeAcepta() {
        val original = "Hello\nWorld"
        val engine = LocalLyricsTranslationEngine { _, _, _ -> "Solo una línea" }

        val result = engine.translate(original, "es")

        assertEquals(original, result)
        assertNotNull(engine.lastError)
    }

    @Test
    fun motorNoDisponibleDevuelveOriginalConErrorExplicito() {
        val original = "Hello"
        val engine = LocalLyricsTranslationEngine { _, _, _ -> null }

        assertEquals(original, engine.translate(original, "es"))
        assertTrue(engine.lastError.orEmpty().contains("GGUF"))
    }
}
