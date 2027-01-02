/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePublicationPolicyTest {

    @Test
    fun androidQSinCarpetaExigePublicacionEnBiblioteca() {
        val result = YouTubePublicationPolicy.evaluate(
            sdkInt = 29,
            hasCustomFolder = false,
            indexed = false
        )

        assertFalse(result.completed)
        assertFalse(result.savedToLibrary)
    }

    @Test
    fun androidQConPublicacionExitosaSeMarcaGuardada() {
        val result = YouTubePublicationPolicy.evaluate(
            sdkInt = 33,
            hasCustomFolder = false,
            indexed = true
        )

        assertTrue(result.completed)
        assertTrue(result.savedToLibrary)
    }

    @Test
    fun carpetaPersonalizadaConservaArchivoAunqueElEscaneoFalle() {
        val result = YouTubePublicationPolicy.evaluate(
            sdkInt = 33,
            hasCustomFolder = true,
            indexed = false
        )

        assertTrue(result.completed)
        assertFalse(result.savedToLibrary)
    }

    @Test
    fun legacyConservaArchivoSinExigirMediaStore() {
        val result = YouTubePublicationPolicy.evaluate(
            sdkInt = 28,
            hasCustomFolder = false,
            indexed = false
        )

        assertTrue(result.completed)
        assertFalse(result.savedToLibrary)
    }
}
