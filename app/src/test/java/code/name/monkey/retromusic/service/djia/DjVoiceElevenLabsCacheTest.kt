/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import retrofit2.Response

/**
 * Pruebas puras de la lógica de caché de [DjVoiceElevenLabs].
 *
 * No toca red, ni MediaPlayer, ni Android: solo el nombre de archivo de caché (hash
 * estable de text+voiceId), la selección de voiceId por defecto, TTL/expiración y el
 * tope de entradas. Todas son JUnit 4 con {@code org.junit.Assert}.
 */
class DjVoiceElevenLabsCacheTest {

    // ---------- helpers ----------

    private val service = object : code.name.monkey.retromusic.network.ElevenLabsService {
        override suspend fun listVoices(
            apiKey: String
        ): Response<code.name.monkey.retromusic.network.ElevenLabsVoicesResponse> =
            throw UnsupportedOperationException()

        override suspend fun synthesize(
            apiKey: String,
            voiceId: String,
            outputFormat: String,
            request: code.name.monkey.retromusic.network.ElevenLabsTtsRequest
        ): Response<ResponseBody> =
            throw UnsupportedOperationException()
    }

    private val voice = DjVoiceElevenLabs(service)

    private fun tmpDir(): File =
        File(java.io.File.createTempFile("dj_voice_cache", "").absolutePath).apply {
            delete()
            mkdirs()
        }

    // ---------- hash determinista ----------

    @Test
    fun hashEsDeterminista() {
        val h1 = voice.sha256("Hola mundo|abc123")
        val h2 = voice.sha256("Hola mundo|abc123")
        assertNotNull("hash no nulo", h1)
        assertEquals("hash estable", h1, h2)
        assertTrue("hash hexadecimal de 64 chars", h1.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun cambiosDeTextoCambianHash() {
        val h1 = voice.sha256("Nota A|voz1")
        val h2 = voice.sha256("Nota B|voz1")
        assertNotEquals("texto distinto produce hash distinto", h1, h2)
    }

    @Test
    fun cambiosDeVoiceIdCambianHash() {
        val h1 = voice.sha256("Nota|voz1")
        val h2 = voice.sha256("Nota|voz2")
        assertNotEquals("voiceId distinto produce hash distinto", h1, h2)
    }

    // ---------- nombre de archivo de caché ----------

    @Test
    fun mismoTextoYVoiceIdMismoNombre() {
        val dir = tmpDir()
        val f1 = voice.cacheFileFor(dir, "Buenos días", "voz1")
        val f2 = voice.cacheFileFor(dir, "Buenos días", "voz1")
        assertEquals("mismo nombre de caché", f1.name, f2.name)
        assertTrue("terminación .mp3", f1.name.endsWith(".mp3"))
    }

    @Test
    fun distintoTextoDistintoNombre() {
        val dir = tmpDir()
        val f1 = voice.cacheFileFor(dir, "Texto uno", "voz1")
        val f2 = voice.cacheFileFor(dir, "Texto dos", "voz1")
        assertNotEquals("nombre distinto", f1.name, f2.name)
    }

    @Test
    fun nombreIncluyeHashHexadecimal() {
        val dir = tmpDir()
        val f = voice.cacheFileFor(dir, "cualquier texto", "cualquier voz")
        assertTrue("nombre es hash + .mp3",
            f.name.matches(Regex("[0-9a-f]{64}\\.mp3")))
    }

    // ---------- TTL / expiración ----------

    @Test
    fun archivoRecienteNoExpira() {
        val dir = tmpDir()
        val file = File(dir, "test.mp3").apply { createNewFile() }
        assertFalse("archivo reciente no expirado", voice.isExpired(file))
    }

    @Test
    fun archivoViejoExpira() {
        val dir = tmpDir()
        val file = File(dir, "test.mp3").apply {
            createNewFile()
            setLastModified(System.currentTimeMillis() -
                (DjVoiceElevenLabs.CACHE_TTL_MS + 1))
        }
        assertTrue("archivo viejo expirado", voice.isExpired(file))
    }

    // ---------- tope de entradas (eviction) ----------

    @Test
    fun evictIfOverLimitBorraLosMasAntiguos() {
        val dir = tmpDir()
        repeat(60) { i ->
            File(dir, "file${"%03d".format(i)}.mp3").apply {
                createNewFile()
                setLastModified(i.toLong())
            }
        }
        voice.evictIfOverLimit(dir)
        val restantes = dir.listFiles { f -> f.name.endsWith(".mp3") }?.size ?: 0
        assertEquals("se respetó el tope de 50",
            DjVoiceElevenLabs.MAX_CACHE_ENTRIES, restantes)
        assertFalse("el más antiguo se borró", File(dir, "file000.mp3").exists())
        assertTrue("el más nuevo permanece", File(dir, "file059.mp3").exists())
    }

    @Test
    fun evictSiNoExcedeNoBorraNada() {
        val dir = tmpDir()
        repeat(10) { i ->
            File(dir, "file${"%03d".format(i)}.mp3").apply { createNewFile() }
        }
        voice.evictIfOverLimit(dir)
        val restantes = dir.listFiles { f -> f.name.endsWith(".mp3") }?.size ?: 0
        assertEquals("no se borró nada por debajo del tope", 10, restantes)
    }

    // ---------- saveToCache escribe y lee ----------

    @Test
    fun saveToCacheEscribeArchivoConContenido() {
        val dir = tmpDir()
        val bytes = "audio mp3 ficticio".toByteArray()
        voice.saveToCache(dir, "Texto de prueba", "voz1", bytes)
        val expected = File(dir, voice.sha256("Texto de prueba|voz1") + ".mp3")
        assertTrue("archivo de caché creado", expected.exists())
        assertTrue("contenido coincide", bytes.contentEquals(expected.readBytes()))
    }

    // ---------- validaciones de entrada ----------

    @Test
    fun textoVacioNoRompeHash() {
        val h = voice.sha256("")
        assertNotNull("hash de vacío no nulo", h)
        assertEquals("64 chars", 64, h.length)
    }
}
