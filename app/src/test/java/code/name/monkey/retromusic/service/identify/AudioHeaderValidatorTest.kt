/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.identify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** K1-K3 — Pruebas puras de AudioHeaderValidator (sin Android). */
class AudioHeaderValidatorTest {

    private fun writeTempFile(name: String, bytes: ByteArray): File {
        val file = File(java.io.File.createTempFile("audio_test", null).absolutePath + "_" + name)
        file.delete()
        FileOutputStream(file).use { out -> out.write(bytes) }
        return file
    }

    @Test
    fun detectaMp3PorId3() {
        val file = writeTempFile("test.mp3", byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals("audio/mpeg", format.mimeType)
        assertEquals(".mp3", format.extension)
        file.delete()
    }

    @Test
    fun detectaMp3PorSincronizacionMpeg() {
        val file = writeTempFile("test.mp3", byteArrayOf(-1.toByte(), -1.toByte(), 0x00, 0x00))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals(AudioHeaderValidator.AudioFormat.MP3, format)
        file.delete()
    }

    @Test
    fun detectaFlac() {
        val file = writeTempFile("test.flac", byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0x00, 0x00, 0x00, 0x22))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals("audio/flac", format.mimeType)
        assertEquals(".flac", format.extension)
        file.delete()
    }

    @Test
    fun detectaOgg() {
        val file = writeTempFile("test.ogg", byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte(), 0x00, 0x00, 0x00, 0x00))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals("audio/ogg", format.mimeType)
        assertEquals(".ogg", format.extension)
        file.delete()
    }

    @Test
    fun detectaWav() {
        val file = writeTempFile("test.wav", byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x24, 0x00, 0x00, 0x00,
            'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte()
        ))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals("audio/wav", format.mimeType)
        assertEquals(".wav", format.extension)
        file.delete()
    }

    @Test
    fun detectaM4aPorFtyp() {
        val file = writeTempFile("test.m4a", byteArrayOf(
            0x00, 0x00, 0x00, 0x14,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            0x00, 0x00, 0x00, 0x00
        ))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals("audio/mp4", format.mimeType)
        assertEquals(".m4a", format.extension)
        file.delete()
    }

    @Test
    fun detectaAacAdts() {
        val file = writeTempFile("test.aac", byteArrayOf(-1.toByte(), 0xF1.toByte(), 0x00, 0x00))
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertEquals(AudioHeaderValidator.AudioFormat.AAC, format)
        file.delete()
    }

    @Test
    fun archivoVacioEsUnknown() {
        val file = writeTempFile("test.bin", byteArrayOf())
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertTrue(format is AudioHeaderValidator.AudioFormat.UNKNOWN)
        file.delete()
    }

    @Test
    fun archivoInexistenteEsUnknown() {
        val file = File("/no/existe/archivo.mp3")
        val format = AudioHeaderValidator.detectFormat(file)
        assertNotNull(format)
        assertTrue(format is AudioHeaderValidator.AudioFormat.UNKNOWN)
    }

    @Test
    fun isValidAudioFileRechazaNoAudio() {
        val file = writeTempFile("test.txt", byteArrayOf(0x48, 0x65, 0x6C, 0x6C, 0x6F)) // "Hello"
        assertFalse(AudioHeaderValidator.isValidAudioFile(file))
        file.delete()
    }

    @Test
    fun isValidAudioFileAceptaMp3() {
        val file = writeTempFile("test.mp3", byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        assertTrue(AudioHeaderValidator.isValidAudioFile(file))
        file.delete()
    }

    @Test
    fun mimeTypeOfDevuelveMimeCorrecto() {
        val file = writeTempFile("test.mp3", byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        assertEquals("audio/mpeg", AudioHeaderValidator.mimeTypeOf(file))
        file.delete()
    }

    @Test
    fun expectedExtensionDevuelveExtensionCorrecta() {
        val file = writeTempFile("test.flac", byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
        assertEquals(".flac", AudioHeaderValidator.expectedExtension(file))
        file.delete()
    }
}
