/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class YouTubeFileNamesTest {

    private lateinit var tempDir: File

    @Before
    fun crearDirectorioTemporal() {
        tempDir = Files.createTempDirectory("youtubefilenamestest").toFile()
    }

    @After
    fun limpiarDirectorioTemporal() {
        tempDir.deleteRecursively()
    }

    // --- sanitize ---

    @Test
    fun sanitizeTituloNormalSinCambios() {
        assertEquals("Título normal", YouTubeFileNames.sanitize("Título normal"))
    }

    @Test
    fun sanitizeReemplazaCadaCaracterInvalidoPorGuionBajo() {
        assertEquals("a_b_c_d_e_f_g_h_i",
            YouTubeFileNames.sanitize("a/b:c\"d*e?f<g>h|i"))
    }

    @Test
    fun sanitizeQuitaEspaciosYPuntosExtremos() {
        assertEquals("título", YouTubeFileNames.sanitize("  título  "))
        assertEquals("puntos", YouTubeFileNames.sanitize("...puntos..."))
    }

    @Test
    fun sanitizeVacioOBlancoOSoloPuntosUsaFallbackPorDefecto() {
        assertEquals("youtube_download", YouTubeFileNames.sanitize(""))
        assertEquals("youtube_download", YouTubeFileNames.sanitize("   "))
        assertEquals("youtube_download", YouTubeFileNames.sanitize("..."))
    }

    @Test
    fun sanitizeRespetaFallbackPersonalizado() {
        assertEquals("respaldo", YouTubeFileNames.sanitize("", "respaldo"))
    }

    @Test
    fun sanitizeRecortaLongitudMaxima() {
        val largo = "a".repeat(200)
        assertEquals(120, YouTubeFileNames.sanitize(largo).length)
        assertEquals("a".repeat(120), YouTubeFileNames.sanitize(largo))
    }

    // --- uniqueFile ---

    @Test
    fun uniqueFileCuandoNoExisteDevuelveBaseConSufijo() {
        val esperado = File(tempDir, "cancion.m4a")
        assertEquals(esperado, YouTubeFileNames.uniqueFile(tempDir, "cancion", "m4a"))
        assertFalse(esperado.exists())
    }

    @Test
    fun uniqueFileCuandoExisteDevuelveConDos() {
        File(tempDir, "cancion.m4a").createNewFile()
        val esperado = File(tempDir, "cancion (2).m4a")
        assertEquals(esperado, YouTubeFileNames.uniqueFile(tempDir, "cancion", "m4a"))
    }

    @Test
    fun uniqueFileSigueNumerandoSiExistenVarios() {
        File(tempDir, "cancion.m4a").createNewFile()
        File(tempDir, "cancion (2).m4a").createNewFile()
        val esperado = File(tempDir, "cancion (3).m4a")
        assertEquals(esperado, YouTubeFileNames.uniqueFile(tempDir, "cancion", "m4a"))
    }

    @Test
    fun uniqueFileLimpiaPuntoYUsaPredeterminadoEnSufijoVacio() {
        assertEquals(File(tempDir, "cancion.m4a"),
            YouTubeFileNames.uniqueFile(tempDir, "cancion", ".m4a"))
        assertEquals(File(tempDir, "cancion.m4a"),
            YouTubeFileNames.uniqueFile(tempDir, "cancion", ""))
    }

    // --- partFile ---

    @Test
    fun partFileAgregaSufijoPartManteniendoDirectorio() {
        val target = File(tempDir, "foo.m4a")
        val parte = YouTubeFileNames.partFile(target)
        assertEquals(File(tempDir, "foo.m4a.part"), parte)
        assertEquals(target.parentFile, parte.parentFile)
    }

    // --- mimeTypeForSuffix ---

    @Test
    fun mimeTypeForSuffixMp3YMp4() {
        assertEquals("audio/mpeg", YouTubeFileNames.mimeTypeForSuffix("mp3"))
        assertEquals("audio/mp4", YouTubeFileNames.mimeTypeForSuffix("m4a"))
        assertEquals("audio/mp4", YouTubeFileNames.mimeTypeForSuffix("mp4"))
    }

    @Test
    fun mimeTypeForSuffixWebmOpusOggOga() {
        assertEquals("audio/webm", YouTubeFileNames.mimeTypeForSuffix("webm"))
        assertEquals("audio/ogg", YouTubeFileNames.mimeTypeForSuffix("opus"))
        assertEquals("audio/ogg", YouTubeFileNames.mimeTypeForSuffix("ogg"))
        assertEquals("audio/ogg", YouTubeFileNames.mimeTypeForSuffix("oga"))
    }

    @Test
    fun mimeTypeForSuffixAacFlacWavDesconocido() {
        assertEquals("audio/aac", YouTubeFileNames.mimeTypeForSuffix("aac"))
        assertEquals("audio/flac", YouTubeFileNames.mimeTypeForSuffix("flac"))
        assertEquals("audio/x-wav", YouTubeFileNames.mimeTypeForSuffix("wav"))
        assertEquals("audio/mpeg", YouTubeFileNames.mimeTypeForSuffix("unknown"))
        assertEquals("audio/mpeg", YouTubeFileNames.mimeTypeForSuffix("MP3"))
    }

    // --- YouTubeExtractorInfo ---

    @Test
    fun extractorInfoLabelIncluyeNombreYVersion() {
        assertEquals("NewPipe Extractor v0.27.1", YouTubeExtractorInfo.label())
    }
}
